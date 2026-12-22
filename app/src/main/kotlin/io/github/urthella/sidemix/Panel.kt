package io.github.urthella.sidemix

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.window.OnBackInvokedDispatcher

class Panel(private val context: Context, private val windows: WindowManager, private val mixer: Mixer) {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            mixer.connect()
            mixer.requestState()
            handler.postDelayed(this, 500)
        }
    }
    private var root: View? = null
    private var shown = emptyList<Int>()
    private var loaded = false

    val isOpen get() = root != null

    /** Grows from the point on the screen that was touched. */
    fun open(from: Point?) {
        if (root != null) return
        val view = LayoutInflater.from(context).inflate(R.layout.panel, Window(context))
        root = view
        shown = emptyList()
        view.findViewById<View>(R.id.close).setOnClickListener { close() }
        view.findViewById<View>(R.id.phone).setOnClickListener { mixer.setOutput(Output.PHONE); mixer.requestState() }
        view.findViewById<View>(R.id.headset).setOnClickListener { mixer.setOutput(Output.HEADSET); mixer.requestState() }
        val density = context.resources.displayMetrics.density
        val place = LayoutParams(
            minOf(context.resources.displayMetrics.widthPixels - (24 * density).toInt(), (400 * density).toInt()), LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * density).toInt()
            y = (64 * density).toInt()
            title = context.getString(R.string.panel_title)
        }
        windows.addView(view, place)
        view.findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { close() }
        mixer.onState = ::update
        loaded = false
        mixer.loadApps {
            loaded = true
            update()
        }
        handler.post(refresh)
        update()
        val card = view.findViewById<View>(R.id.card)
        card.alpha = 0f
        card.post {
            if (from != null) {
                val corner = IntArray(2).also(card::getLocationOnScreen)
                card.pivotX = (from.x - corner[0]).toFloat().coerceIn(0f, card.width.toFloat())
                card.pivotY = (from.y - corner[1]).toFloat().coerceIn(0f, card.height.toFloat())
            }
            card.scaleX = 0.6f
            card.scaleY = 0.6f
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(PathInterpolator(0.16f, 1f, 0.3f, 1f))
        }
    }

    fun close() {
        val view = root ?: return
        root = null
        handler.removeCallbacks(refresh)
        mixer.onState = {}
        view.findViewById<View>(R.id.card).animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(100)
            .setInterpolator(PathInterpolator(0.7f, 0f, 0.84f, 0f)).withEndAction { windows.removeView(view) }
    }

    private fun update() {
        val view = root ?: return
        val state = mixer.state
        val message = view.findViewById<TextView>(R.id.message)
        view.findViewById<View>(R.id.outputs).visibility = if (state?.headset != null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.no_headset).visibility = if (state != null && state.headset == null) View.VISIBLE else View.GONE
        if (state != null) {
            view.findViewById<Button>(R.id.headset).apply { text = state.headset; isSelected = !state.phone }
            view.findViewById<Button>(R.id.phone).isSelected = state.phone
        }
        val playing = state?.playing.orEmpty().filter { it % USER >= FIRST_APP }
        val adjusted = mixer.adjusted.sortedBy { it.label }.map { it.uid }
        message.setText(if (state == null) R.string.not_connected else R.string.nothing_playing)
        val list = if (state == null || !loaded) emptyList() else (playing + adjusted).distinct()
        message.visibility = if (list.isEmpty() && (state == null || loaded)) View.VISIBLE else View.GONE
        // Rows stay where they are while the panel is open, so none moves away under a finger.
        val rows = view.findViewById<ViewGroup>(R.id.rows)
        for (uid in list.filter { it !in shown }) rows.addView(row(mixer.app(uid), rows))
        shown = (shown + list).distinct()
    }

    private fun row(app: AppRow, parent: ViewGroup): View {
        val row = LayoutInflater.from(context).inflate(R.layout.app_row, parent, false)
        val percent = row.findViewById<TextView>(R.id.percent)
        val slider = row.findViewById<SeekBar>(R.id.slider)
        val output = row.findViewById<Button>(R.id.output)
        val choices = row.findViewById<View>(R.id.choices)
        val hint = row.findViewById<TextView>(R.id.hint)
        val buttons = mapOf(
            Output.SYSTEM to row.findViewById<Button>(R.id.choose_system),
            Output.PHONE to row.findViewById(R.id.choose_phone),
            Output.HEADSET to row.findViewById(R.id.choose_headset),
        )
        row.findViewById<ImageView>(R.id.icon).setImageDrawable(app.icon)
        row.findViewById<TextView>(R.id.name).text = app.label

        fun showVolume(value: Int) {
            percent.text = context.getString(R.string.percent, value)
        }

        fun showOutput() {
            val chosen = mixer.output(app)
            output.text = buttons.getValue(chosen).text
            output.contentDescription = context.getString(R.string.app_output, app.label, output.text)
            buttons.forEach { (value, button) -> button.isSelected = value == chosen }
            hint.text = if (chosen == Output.SYSTEM) context.getString(R.string.follows_phone) else context.getString(R.string.moves_all, app.label)
        }

        slider.contentDescription = context.getString(R.string.app_volume, app.label)
        slider.progress = mixer.volume(app)
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                showVolume(value)
                if (fromUser) mixer.setVolume(app, value)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        showVolume(slider.progress)
        fun showChoices(open: Boolean) {
            choices.visibility = if (open) View.VISIBLE else View.GONE
            output.stateDescription = context.getString(if (open) R.string.expanded else R.string.collapsed)
        }
        showChoices(false)
        output.setOnClickListener { showChoices(choices.visibility != View.VISIBLE) }
        buttons.forEach { (value, button) ->
            button.setOnClickListener {
                mixer.setOutput(app, value)
                showOutput()
            }
        }
        showOutput()
        return row
    }

    /** Closes on Back and on a touch outside. */
    private inner class Window(context: Context) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_UP) close()
            return true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_OUTSIDE) close()
            return super.onTouchEvent(event)
        }
    }

    private companion object {
        /** Android numbers uids like this: user * 100000 + app, and apps start at 10000. */
        const val USER = 100_000
        const val FIRST_APP = 10_000
    }
}
