package io.github.urthella.sidemix

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.accessibility.AccessibilityEvent

/** Shows the expand button while the system volume bar is on screen. It reads no screen content. */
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

    override fun onServiceConnected() {
        Mixer.get(this).connect()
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
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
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
                hideButton()
                panel.open()
            }
            windows.addView(it, place)
        }
    }

    private fun hideButton() {
        handler.removeCallbacks(hide)
        button?.let(windows::removeView)
        button = null
    }

    private companion object {
        const val BAR_PACKAGE = "miui.systemui.plugin"

        /** For phones that do not report the bar closing. */
        const val BAR_MILLIS = 10_000L
    }
}
