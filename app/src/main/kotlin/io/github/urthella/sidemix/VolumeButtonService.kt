package io.github.urthella.sidemix

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent

/** Shows the expand button while the system volume bar is on screen. Of the screen it reads only the bar's own messages. */
class VolumeButtonService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val hide = Runnable { hideButton() }
    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val themed by lazy { ContextThemeWrapper(this, R.style.Theme_Sidemix) }
    private val panel by lazy { Panel(themed, windows, Mixer.get(this)) }
    private var button: View? = null

    /** What HyperOS announces as its bar starts to slide away, about 350 ms before it reports the bar closed. */
    private val hidingMessage by lazy {
        runCatching {
            val bar = createPackageContext(BAR_PACKAGE, 0).resources
            bar.getString(bar.getIdentifier("volume_dialog_accessibility_dismissed_message", "string", BAR_PACKAGE))
        }.getOrNull()
    }

    /** Nothing may stay above the lock screen. */
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            hideButton()
            panel.close()
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onServiceConnected() {
        Mixer.get(this).connect()
        openPanel = { panel.open(null) }
    }

    /**
     * Only the system interface's own windows are reported, see volume_button.xml. This does not filter volume keys:
     * Android holds a key back for up to 500 ms when the filtering app is frozen in the background.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val closed = event.contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED != 0 ||
            event.text.any { it?.toString() == hidingMessage }
        val volumeBar = event.className?.contains("volume", ignoreCase = true) == true
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (closed) hideButton() else if (volumeBar && !locked && !panel.isOpen) showButton()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        openPanel = null
        unregisterReceiver(screenOff)
        hideButton()
        panel.close()
        super.onDestroy()
    }

    private fun showButton() {
        handler.removeCallbacks(hide)
        handler.postDelayed(hide, BAR_MILLIS)
        if (button != null) return
        val density = resources.displayMetrics.density
        // shortcut: placed under HyperOS's bar in portrait, make it movable when other phones need it
        val place = LayoutParams(
            (58 * density).toInt(), (56 * density).toInt(),
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            windowAnimations = R.style.ButtonMotion
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            x = (17.5f * density).toInt()
            y = (windows.maximumWindowMetrics.bounds.height() * 0.534f).toInt()
        }
        button = LayoutInflater.from(themed).inflate(R.layout.expand_button, null).also {
            it.setOnClickListener {
                val corner = IntArray(2).also(it::getLocationOnScreen)
                val center = Point(corner[0] + it.width / 2, corner[1] + it.height / 2)
                hideButton()
                panel.open(center)
            }
            windows.addView(it, place)
        }
    }

    private fun hideButton() {
        handler.removeCallbacks(hide)
        button?.let(windows::removeView)
        button = null
    }

    companion object {
        /** Null while the service is off, also when it is on in settings but the phone has killed it. */
        var openPanel: (() -> Unit)? = null
            private set(value) {
                field = value
                onChange()
            }
        var onChange: () -> Unit = {}

        private const val BAR_PACKAGE = "miui.systemui.plugin"

        /** For phones that do not report the bar closing. */
        private const val BAR_MILLIS = 30_000L
    }
}
