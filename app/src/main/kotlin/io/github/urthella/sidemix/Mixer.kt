package io.github.urthella.sidemix

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Binder
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import rikka.shizuku.Shizuku

class AppRow(val uid: Int, val packageName: String, val label: String, val icon: Drawable)

class State(val playing: List<Int>, val headset: String?, val phone: Boolean)

/** The app's side of [MixerService]. Choices are saved by package name and sent again on every connection. */
class Mixer private constructor(private val context: Context) : ServiceConnection {
    private val saved = context.getSharedPreferences("mix", Context.MODE_PRIVATE)
    private val token = Binder()
    private var service: IMixer? = null
    private val args = Shizuku.UserServiceArgs(ComponentName(context, MixerService::class.java))
        .daemon(false).processNameSuffix("mixer").version(context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt())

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

    fun connect() {
        if (service == null && shizukuAllowed) Shizuku.bindUserService(args, this)
    }

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        service = IMixer.Stub.asInterface(binder)
        call {
            it.attach(token)
            for (app in apps.values) {
                if (volume(app) != 100) it.setVolume(app.uid, volume(app))
                if (output(app) != Output.SYSTEM) it.setAppOutput(app.uid, output(app).ordinal)
            }
        }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        service = null
    }

    fun state(): State? = call { service ->
        service.state().let { State(it.getIntArray("playing")!!.toList(), it.getString("headset"), it.getBoolean("phone")) }
    }

    fun setOutput(output: Output) = call { it.setOutput(output.ordinal) }

    fun volume(app: AppRow) = saved.getInt("volume:${app.packageName}", 100)

    fun setVolume(app: AppRow, percent: Int) {
        saved.edit().putInt("volume:${app.packageName}", percent).apply()
        call { it.setVolume(app.uid, percent) }
    }

    fun output(app: AppRow) = Output.valueOf(saved.getString("output:${app.packageName}", null) ?: Output.SYSTEM.name)

    fun setOutput(app: AppRow, output: Output) {
        saved.edit().putString("output:${app.packageName}", output.name).apply()
        call { it.setAppOutput(app.uid, output.ordinal) }
    }

    private fun <T> call(block: (IMixer) -> T): T? = try {
        service?.let(block)
    } catch (e: RemoteException) {
        Log.w("sidemix", "the mixer service is gone", e)
        service = null
        null
    }

    companion object {
        private var instance: Mixer? = null
        fun get(context: Context) = instance ?: Mixer(context.applicationContext).also { instance = it }
    }
}
