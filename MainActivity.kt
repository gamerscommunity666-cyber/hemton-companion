package ai.hemton.companion

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.sin

/** Stage 1 test screen: all orb states, quality levels and activation. */
class MainActivity : Activity() {

    private lateinit var orbView: OrbView
    private val handler = Handler(Looper.getMainLooper())

    // Stand-in for voice amplitude until Stage 5
    private val fakeAudio = object : Runnable {
        override fun run() {
            val t = SystemClock.elapsedRealtime() / 1000f
            orbView.orb.level = (abs(sin(t * 5.3f) * sin(t * 2.1f)) + 0.1f).coerceAtMost(1f)
            handler.postDelayed(this, 30)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        orbView = OrbView(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(168, 192, 210), Color.rgb(219, 232, 244))
            )
            setPadding(dp(16), dp(32), dp(16), dp(32))
        }

        val size = minOf(resources.displayMetrics.widthPixels - dp(32), dp(340))
        root.addView(orbView, LinearLayout.LayoutParams(size, size))
        orbView.setOnClickListener { orbView.orb.activate() }

        root.addView(row(OrbState.entries.map { state ->
            state.name.lowercase() to { orbView.orb.state = state }
        }))
        root.addView(row(listOf(
            "low" to { orbView.quality = 0.5f },
            "medium" to { orbView.quality = 0.75f },
            "high" to { orbView.quality = 1f }
        )))
        setContentView(root)
    }

    private fun row(items: List<Pair<String, () -> Unit>>) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        items.forEach { (label, action) ->
            addView(Button(context).apply {
                text = label
                textSize = 11f
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        orbView.onResume()
        orbView.orb.activate()
        handler.post(fakeAudio)
    }

    override fun onPause() {
        handler.removeCallbacks(fakeAudio)
        orbView.onPause()
        super.onPause()
    }
}
