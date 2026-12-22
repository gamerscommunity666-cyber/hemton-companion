package ai.hemton.companion

import android.content.Context
import android.graphics.PixelFormat
import android.opengl.GLSurfaceView

/** Transparent GL surface. Reused by the overlay service in Stage 2. */
class OrbView(context: Context) : GLSurfaceView(context) {

    val orb = OrbRenderer(context.applicationContext)

    /** Render resolution as a fraction of the view size. */
    var quality = 0.75f
        set(value) {
            field = value
            applyQuality()
        }

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        setZOrderOnTop(true)
        preserveEGLContextOnPause = true
        setRenderer(orb)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyQuality()
    }

    private fun applyQuality() {
        if (width > 0 && height > 0) {
            holder.setFixedSize((width * quality).toInt(), (height * quality).toInt())
        }
    }
}
