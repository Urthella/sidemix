package io.github.urthella.sidemix

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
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

    override fun onServiceConnected() {
        Mixer.get(this).connect()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val volumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (volumeKey && !panel.isOpen && !getSystemService(KeyguardManager::class.java).isKeyguardLocked) showButton()
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit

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
        // shortcut: placed beside HyperOS's bar on the right edge, make it movable when other phones need it
        val place = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (76 * density).toInt()
            y = (resources.displayMetrics.heightPixels * 0.3f).toInt()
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
        const val BAR_MILLIS = 3000L
    }
}
