package ai.hemton.companion

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class OrbRenderer(private val context: Context) : GLSurfaceView.Renderer {

    @Volatile var state = OrbState.IDLE
    /** Audio amplitude 0..1. Simulated in Stage 1, real microphone/TTS in Stage 5. */
    @Volatile var level = 0f
    @Volatile var intensity = 1f
    @Volatile private var activatePending = true

    private var program = 0
    private var width = 1
    private var height = 1
    private var lastMs = 0L

    private var phase = 0f
    private var swirl = 0f
    private var bobClock = 0f
    private var energy = 0f
    private var ripple = 0f
    private var think = 0f
    private var smoothLevel = 0f
    private var waveSpeed = 1f
    private var swirlSpeed = 0.15f
    private var age = 0f

    private val quad = ByteBuffer.allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    private val uniforms = HashMap<String, Int>()

    fun activate() {
        activatePending = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val fragment = context.resources.openRawResource(R.raw.orb)
            .bufferedReader().use { it.readText() }
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, VERTEX))
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glBindAttribLocation(program, 0, "aPos")
        GLES20.glLinkProgram(program)

        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { GLES20.glGetProgramInfoLog(program) }

        uniforms.clear()
        listOf("uRes", "uPhase", "uSwirl", "uEnergy", "uLevel", "uRipple", "uThink", "uScale", "uBob")
            .forEach { uniforms[it] = GLES20.glGetUniformLocation(program, it) }
        lastMs = SystemClock.elapsedRealtime()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w
        height = h
        GLES20.glViewport(0, 0, w, h)
    }

    override fun onDrawFrame(gl: GL10?) {
        // Idle runs at about 30 fps to save battery.
        if (state == OrbState.IDLE && age > 1f) {
            val spare = 33L - (SystemClock.elapsedRealtime() - lastMs)
            if (spare > 0) SystemClock.sleep(spare)
        }
        val now = SystemClock.elapsedRealtime()
        val dt = ((now - lastMs) / 1000f).coerceIn(0f, 0.1f)
        lastMs = now
        step(dt)

        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(program)

        // Activation: ease out with a small overshoot
        val t = (age / 0.7f).coerceAtMost(1f) - 1f
        val scale = (1f + 2.2f * t * t * t + 1.2f * t * t).coerceAtLeast(0.05f)

        GLES20.glUniform2f(loc("uRes"), width.toFloat(), height.toFloat())
        GLES20.glUniform1f(loc("uPhase"), phase)
        GLES20.glUniform1f(loc("uSwirl"), swirl)
        GLES20.glUniform1f(loc("uEnergy"), energy * intensity)
        GLES20.glUniform1f(loc("uLevel"), smoothLevel * intensity)
        GLES20.glUniform1f(loc("uRipple"), ripple)
        GLES20.glUniform1f(loc("uThink"), think)
        GLES20.glUniform1f(loc("uScale"), scale)
        GLES20.glUniform1f(loc("uBob"), 0.035f * sin(bobClock))

        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun step(dt: Float) {
        if (activatePending) {
            activatePending = false
            age = 0f
        }
        age += dt
        val s = state
        val k = 1f - exp(-dt * 4f)
        energy += (s.energy - energy) * k
        ripple += (s.ripple - ripple) * k
        think += (s.think - think) * k
        waveSpeed += (s.waveSpeed - waveSpeed) * k
        swirlSpeed += (s.swirlSpeed - swirlSpeed) * k

        val target = when (s) {
            OrbState.LISTENING, OrbState.SPEAKING -> level
            else -> 0f
        }
        // fast attack, slow release, like a real liquid settling
        val rate = if (target > smoothLevel) 18f else 5f
        smoothLevel += (target - smoothLevel) * (1f - exp(-dt * rate))

        // Every shader frequency is a multiple of 0.1, so wrapping at 20*PI is seamless
        phase = (phase + dt * waveSpeed) % (20f * PI.toFloat())
        swirl = (swirl + dt * swirlSpeed) % (2f * PI.toFloat())
        bobClock = (bobClock + dt * 1.1f) % (2f * PI.toFloat())
    }

    private fun loc(name: String) = uniforms[name] ?: -1

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] != 0) { GLES20.glGetShaderInfoLog(shader) }
        return shader
    }

    private companion object {
        const val VERTEX = "attribute vec2 aPos; void main() { gl_Position = vec4(aPos, 0.0, 1.0); }"
    }
}
