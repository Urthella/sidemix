package io.github.urthella.sidemix

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import rikka.shizuku.Shizuku

/** Three setup steps, and a way into the panel without the volume bar. */
class MainActivity : Activity() {
    private val mixer by lazy { Mixer.get(this) }
    private val received = Shizuku.OnBinderReceivedListener { show() }
    private val died = Shizuku.OnBinderDeadListener { show() }
    private val answered = Shizuku.OnRequestPermissionResultListener { _, _ -> show() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        Shizuku.addBinderReceivedListener(received)
        Shizuku.addBinderDeadListener(died)
        Shizuku.addRequestPermissionResultListener(answered)
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(received)
        Shizuku.removeBinderDeadListener(died)
        Shizuku.removeRequestPermissionResultListener(answered)
        super.onDestroy()
    }

    private fun show() {
        findViewById<Button>(R.id.panel_action).apply {
            visibility = if (mixer.shizukuAllowed && VolumeButtonService.openPanel != null) View.VISIBLE else View.GONE
            setOnClickListener { VolumeButtonService.openPanel?.invoke() }
        }

        val shizuku = findViewById<Button>(R.id.shizuku_action)
        findViewById<TextView>(R.id.shizuku_state).setText(
            when {
                mixer.shizukuAllowed -> R.string.shizuku_ready
                mixer.shizukuRunning -> R.string.shizuku_ask
                else -> R.string.shizuku_stopped
            },
        )
        shizuku.visibility = if (mixer.shizukuAllowed) View.GONE else View.VISIBLE
        shizuku.setText(if (mixer.shizukuRunning) R.string.allow else R.string.open_shizuku)
        shizuku.setOnClickListener {
            if (mixer.shizukuRunning) Shizuku.requestPermission(0) else openShizuku()
        }

        val enabled = buttonEnabled()
        findViewById<TextView>(R.id.button_state).setText(if (enabled) R.string.button_ready else R.string.button_off)
        findViewById<Button>(R.id.button_action).apply {
            visibility = if (enabled) View.GONE else View.VISIBLE
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }

        val awake = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        findViewById<TextView>(R.id.background_state).setText(if (awake) R.string.background_ready else R.string.background_off)
        findViewById<Button>(R.id.background_action).apply {
            visibility = if (awake) View.GONE else View.VISIBLE
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
    }

    private fun openShizuku() = startActivity(
        packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/")),
    )

    private fun buttonEnabled(): Boolean {
        val name = ComponentName(this, VolumeButtonService::class.java)
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == name }
    }
}
