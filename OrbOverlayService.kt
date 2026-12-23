package ai.hemton.companion

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Owns the floating orb window: lifecycle, dragging, settling and tap. */
class OrbOverlayService : Service() {

    companion object {
        var running = false
            private set
        var onChange: (() -> Unit)? = null
        private const val ACTION_STOP = "ai.hemton.companion.STOP"
        private const val CHANNEL = "orb"
        private const val SIZE_DP = 128
        private const val LISTEN_MS = 10_000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var windowContext: Context
    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var orbView: OrbView? = null
    private var screenReceiver: BroadcastReceiver? = null

    // position and speed in pixels, inside the usable screen area
    private var x = 0f
    private var y = 0f
    private var vx = 0f
    private var vy = 0f
    private var targetX = 0f
    private var targetY = 0f
    private var maxX = 0f
    private var maxY = 0f
    private var lastFrame = 0L
    private var settling = false

    private val rest = Runnable { orbView?.orb?.state = OrbState.IDLE }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        goForeground()
        if (!Settings.canDrawOverlays(this)) stopSelf()
        else if (orbView == null) showOrb()
        return START_NOT_STICKY
    }

    private fun goForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Floating orb", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, OrbOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_orb)
            .setContentTitle("HEMTON Companion")
            .setContentText("The orb is floating")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrb() {
        windowContext = if (Build.VERSION.SDK_INT >= 30) {
            val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else this
        windowManager = windowContext.getSystemService(WindowManager::class.java)

        params = WindowManager.LayoutParams(
            0, 0,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        if (Build.VERSION.SDK_INT >= 30) {
            params.fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        }
        measure()
        val prefs = getSharedPreferences("orb", MODE_PRIVATE)
        x = prefs.getFloat("fx", 1f) * maxX
        y = prefs.getFloat("fy", 0.35f) * maxY
        params.x = x.roundToInt()
        params.y = y.roundToInt()

        val view = OrbView(windowContext)
        if (getSystemService(ActivityManager::class.java).isLowRamDevice) view.quality = 0.6f
        view.contentDescription = "HEMTON orb"
        view.setOnClickListener { toggleListening() }
        view.setOnTouchListener(DragListener())
        try {
            windowManager.addView(view, params)
        } catch (e: RuntimeException) {
            stopSelf()
            return
        }
        orbView = view
        watchScreen()
        running = true
        onChange?.invoke()
    }

    private fun toggleListening() {
        val orb = orbView?.orb ?: return
        handler.removeCallbacks(rest)
        if (orb.state == OrbState.IDLE) {
            orb.state = OrbState.LISTENING
            orb.activate()
            handler.postDelayed(rest, LISTEN_MS)
        } else {
            orb.state = OrbState.IDLE
        }
    }

    /** Window size and the range the orb may occupy. */
    @Suppress("DEPRECATION")
    private fun measure() {
        val res = windowContext.resources
        val area = Point()
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = windowManager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            area.set(
                metrics.bounds.width() - insets.left - insets.right,
                metrics.bounds.height() - insets.top - insets.bottom
            )
        } else {
            windowManager.defaultDisplay.getSize(area)
            val id = res.getIdentifier("status_bar_height", "dimen", "android")
            if (id > 0) area.y -= res.getDimensionPixelSize(id)
        }
        val size = minOf((SIZE_DP * res.displayMetrics.density).roundToInt(), area.x, area.y)
        params.width = size
        params.height = size
        maxX = (area.x - size).coerceAtLeast(0).toFloat()
        maxY = (area.y - size).coerceAtLeast(0).toFloat()
    }

    private fun moveTo(newX: Float, newY: Float) {
        x = newX.coerceIn(0f, maxX)
        y = newY.coerceIn(0f, maxY)
        params.x = x.roundToInt()
        params.y = y.roundToInt()
        orbView?.let { windowManager.updateViewLayout(it, params) }
    }

    // Damped spring toward the resting point
    private val settle = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1e9f).coerceAtMost(0.032f)
            lastFrame = now
            vx += (120f * (targetX - x) - 19f * vx) * dt
            vy += (120f * (targetY - y) - 19f * vy) * dt
            moveTo(x + vx * dt, y + vy * dt)
            if (abs(targetX - x) < 1f && abs(targetY - y) < 1f && hypot(vx, vy) < 20f) {
                stopSettling()
                savePosition()
            } else {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun startSettling(speedX: Float, speedY: Float) {
        stopSettling()
        vx = speedX
        vy = speedY
        targetX = (x + vx * 0.12f).coerceIn(0f, maxX)
        targetY = (y + vy * 0.12f).coerceIn(0f, maxY)
        settling = true
        Choreographer.getInstance().postFrameCallback(settle)
    }

    private fun stopSettling() {
        Choreographer.getInstance().removeFrameCallback(settle)
        settling = false
        lastFrame = 0L
    }

    private fun savePosition() {
        getSharedPreferences("orb", MODE_PRIVATE).edit()
            .putFloat("fx", if (maxX > 0) x / maxX else 0f)
            .putFloat("fy", if (maxY > 0) y / maxY else 0f)
            .apply()
    }

    private inner class DragListener : android.view.View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var dragging = false
        private var caught = false
        private var tracker: VelocityTracker? = null

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: android.view.View, event: MotionEvent): Boolean {
            // Track screen coordinates: view coordinates move with the window.
            val raw = MotionEvent.obtain(event)
            raw.setLocation(event.rawX, event.rawY)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    caught = settling
                    stopSettling()
                    downX = event.rawX
                    downY = event.rawY
                    startX = x
                    startY = y
                    dragging = false
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain().apply { addMovement(raw) }
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(raw)
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (hypot(dx, dy) > ViewConfiguration.get(view.context).scaledTouchSlop) dragging = true
                    if (dragging) moveTo(startX + dx, startY + dy)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracker?.addMovement(raw)
                    if (dragging) {
                        tracker?.computeCurrentVelocity(1000, 3000f)
                        startSettling(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f)
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && !caught) {
                        view.performClick()
                    }
                    tracker?.recycle()
                    tracker = null
                }
            }
            raw.recycle()
            return true
        }
    }

    /** No rendering while the screen is off. */
    private fun watchScreen() {
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    stopSettling()
                    handler.removeCallbacks(rest)
                    rest.run()
                    orbView?.onPause()
                } else {
                    orbView?.onResume()
                }
            }
        }
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (orbView == null) return
        stopSettling()
        val fx = if (maxX > 0) x / maxX else 0f
        val fy = if (maxY > 0) y / maxY else 0f
        handler.post {
            if (orbView == null) return@post
            measure()
            moveTo(fx * maxX, fy * maxY)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSettling()
        screenReceiver?.let { unregisterReceiver(it) }
        screenReceiver = null
        orbView?.let {
            savePosition()
            windowManager.removeView(it)
        }
        orbView = null
        running = false
        onChange?.invoke()
        super.onDestroy()
    }
}
