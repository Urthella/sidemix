package io.github.urthella.sidemix

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.ParcelFileDescriptor.AutoCloseOutputStream
import android.util.Log
import java.io.IOException
import java.io.OutputStream
import kotlin.concurrent.thread
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

class AppRow(val uid: Int, val packageName: String, val label: String, val icon: Drawable)

/** The app's side of [MixerService]. Choices are saved by package name and sent again on every connection. */
class Mixer private constructor(private val context: Context) {
    private val saved = context.getSharedPreferences("mix", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var commands: OutputStream? = null

    /** Null when the service is not running. */
    var state: State? = null
        private set
    var onState: () -> Unit = {}

    val shizukuRunning get() = Shizuku.pingBinder()
    val shizukuAllowed get() = shizukuRunning && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    /** Apps with a home screen icon, by uid. */
    val apps: Map<Int, AppRow> by lazy {
        val packages = context.packageManager
        packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }
            .associate { it.uid to AppRow(it.uid, it.packageName, it.loadLabel(packages).toString(), it.loadIcon(packages)) }
    }

    init {
        Shizuku.addBinderReceivedListenerSticky { connect() }
        Shizuku.addRequestPermissionResultListener { _, result -> if (result == PackageManager.PERMISSION_GRANTED) connect() }
    }

    /**
     * A plain process, because Shizuku 13.6 cannot start user services on Android 16 and on some HyperOS versions
     * (RikkaApps/Shizuku issue 2871). Shizuku ends it with SIGTERM when this app dies; ignoring that leaves the
     * service time to put the sound back.
     */
    fun connect() {
        if (commands != null || !shizukuAllowed) return
        val start = "trap '' TERM; CLASSPATH='${context.applicationInfo.sourceDir}' exec app_process / io.github.urthella.sidemix.MixerMain 2>/dev/null"
        val process = IShizukuService.Stub.asInterface(Shizuku.getBinder()).newProcess(arrayOf("sh", "-c", start), null, null)
        val input = AutoCloseOutputStream(process.outputStream)
        commands = input
        for (app in apps.values) {
            if (volume(app) != 100) send("volume ${app.uid} ${volume(app)}")
            if (output(app) != Output.SYSTEM) send("app ${app.uid} ${output(app)}")
        }
        thread(name = "mixer") {
            try {
                AutoCloseInputStream(process.inputStream).bufferedReader().forEachLine { line ->
                    State.decode(line)?.let { main.post { show(input, it) } }
                }
            } catch (e: IOException) {
                Log.w("sidemix", "lost the mixer service", e)
            }
            main.post { closed(input) }
        }
    }

    fun requestState() = send("state")

    private fun show(from: OutputStream, new: State) {
        if (from !== commands) return
        state = new
        onState()
    }

    private fun closed(input: OutputStream) {
        if (input !== commands) return
        commands = null
        state = null
        onState()
    }

    private fun send(command: String) {
        val input = commands ?: return
        try {
            input.write("$command\n".toByteArray())
        } catch (e: IOException) {
            Log.w("sidemix", "the mixer service is gone", e)
            closed(input)
        }
    }

    fun setOutput(output: Output) = send("output $output")

    fun volume(app: AppRow) = saved.getInt("volume:${app.packageName}", 100)

    fun setVolume(app: AppRow, percent: Int) {
        saved.edit().putInt("volume:${app.packageName}", percent).apply()
        send("volume ${app.uid} $percent")
    }

    fun output(app: AppRow) = Output.valueOf(saved.getString("output:${app.packageName}", null) ?: Output.SYSTEM.name)

    fun setOutput(app: AppRow, output: Output) {
        saved.edit().putString("output:${app.packageName}", output.name).apply()
        send("app ${app.uid} $output")
    }

    companion object {
        private var instance: Mixer? = null
        fun get(context: Context) = instance ?: Mixer(context.applicationContext).also { instance = it }
    }
}
