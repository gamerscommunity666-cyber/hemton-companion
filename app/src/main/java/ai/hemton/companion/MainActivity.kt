package ai.hemton.companion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Onboarding: overlay permission, start and stop. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var permissionButton: Button
    private lateinit var startButton: Button
    private lateinit var stopButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(32), dp(28), dp(32))
        }

        fun text(value: String, size: Float) = TextView(this).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(20, 44, 78))
            setPadding(0, 0, 0, dp(16))
            column.addView(this)
        }

        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value
            setOnClickListener { action() }
            column.addView(this, LinearLayout.LayoutParams(-1, -2))
        }

        text("HEMTON Companion", 28f)
        text(
            "Your floating orb. To stay visible above other apps, Android needs you to " +
                "allow \"Display over other apps\". You can turn it off at any time.\n\n" +
                "Drag the orb to move it. Tap it for the listening look, tap again to rest. " +
                "The microphone is not used.", 16f
        )
        status = text("", 15f)

        permissionButton = button("Open overlay permission") {
            val own = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            try {
                startActivity(own)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        startButton = button("Start floating orb") { requestStart() }
        stopButton = button("Stop floating orb") {
            stopService(Intent(this, OrbOverlayService::class.java))
        }

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(168, 192, 210), Color.rgb(219, 232, 244))
            )
            addView(column)
        })
    }

    override fun onResume() {
        super.onResume()
        OrbOverlayService.onChange = { refresh() }
        if (!Settings.canDrawOverlays(this)) stopService(Intent(this, OrbOverlayService::class.java))
        refresh()
    }

    override fun onPause() {
        OrbOverlayService.onChange = null
        super.onPause()
    }

    private fun refresh() {
        val allowed = Settings.canDrawOverlays(this)
        val running = OrbOverlayService.running
        status.text = when {
            !allowed -> "Overlay permission needed"
            running -> "Orb is floating"
            else -> "Ready to start"
        }
        permissionButton.isEnabled = !allowed
        startButton.isEnabled = allowed && !running
        stopButton.isEnabled = running
    }

    private fun requestStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            startOrb()
        }
    }

    // The orb may run even if notifications are refused.
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 1 && results.isNotEmpty()) startOrb()
    }

    private fun startOrb() {
        if (!Settings.canDrawOverlays(this)) return refresh()
        try {
            startForegroundService(Intent(this, OrbOverlayService::class.java))
        } catch (e: Exception) {
            Toast.makeText(this, "Android blocked the start. Try again.", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
