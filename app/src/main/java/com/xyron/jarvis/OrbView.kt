package com.xyron.jarvis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Arc-reactor jaisa animated Jarvis orb. State ke hisaab se ghoomta, chamakta aur awaaz pe naachta hai. */
class OrbView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    var state: State = State.IDLE
        set(v) {
            field = v
            invalidate()
        }

    var paused = false
        set(v) {
            field = v
            if (!v) invalidate()
        }

    private val d = resources.displayMetrics.density
    private val cyan = Color.parseColor("#2BE3FF")
    private val amber = Color.parseColor("#FFB547")

    private var mix = 0f      // 0 = cyan, 1 = amber (thinking)
    private var level = 0f
    private var target = 0f
    private var phase = 0f
    private var lastFrame = 0L
    private val start = SystemClock.uptimeMillis()

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    private var cx = 0f
    private var cy = 0f
    private var rad = 0f
    private var glowCyan: Shader? = null
    private var glowAmber: Shader? = null
    private var coreCyan: Shader? = null
    private var coreAmber: Shader? = null

    /** SpeechRecognizer ka rms dB (-2..10) */
    fun setLevel(rmsDb: Float) {
        target = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)
    }

    private fun withAlpha(c: Int, a: Int) = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        rad = min(w, h) / 2f * 0.94f
        if (rad <= 0f) return
        glowCyan = glow(cyan)
        glowAmber = glow(amber)
        coreCyan = core(cyan)
        coreAmber = core(amber)
    }

    private fun glow(c: Int) = RadialGradient(
        cx, cy, rad,
        intArrayOf(withAlpha(c, 0x55), withAlpha(c, 0x16), Color.TRANSPARENT),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
    )

    private fun core(c: Int) = RadialGradient(
        cx, cy, rad * 0.30f,
        intArrayOf(Color.WHITE, c, withAlpha(c, 0x40), Color.TRANSPARENT),
        floatArrayOf(0f, 0.35f, 0.75f, 1f), Shader.TileMode.CLAMP
    )

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (rad <= 0f) return
        val now = SystemClock.uptimeMillis()
        val t = (now - start) / 1000f
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        lastFrame = now

        mix += ((if (state == State.THINKING) 1f else 0f) - mix) * 0.08f
        when (state) {
            State.IDLE -> target = 0.10f + 0.06f * sin(t * 1.6f)
            State.THINKING -> target = 0.25f + 0.10f * sin(t * 5f)
            State.SPEAKING -> target = 0.35f + 0.35f * abs(sin(t * 7.3f) * sin(t * 2.9f + 1f))
            State.LISTENING -> target *= 0.97f
        }
        level += (target - level) * 0.22f
        val speed = when (state) {
            State.THINKING -> 3f
            State.LISTENING -> 1.4f
            State.SPEAKING -> 1.1f
            State.IDLE -> 0.4f
        }
        phase += dt * speed

        val col = lerpColor(cyan, amber, mix)

        // Bahar ki glow
        val gs = 0.78f + 0.30f * level
        c.save()
        c.scale(gs, gs, cx, cy)
        fill.shader = glowCyan
        fill.alpha = ((1f - mix) * 255).toInt()
        c.drawCircle(cx, cy, rad, fill)
        fill.shader = glowAmber
        fill.alpha = (mix * 255).toInt()
        c.drawCircle(cx, cy, rad, fill)
        c.restore()

        // Tick ring
        ring.color = col
        ring.alpha = 0x60
        ring.strokeWidth = 1.2f * d
        val r0 = rad * 0.90f
        val tickRot = phase * 0.21f
        for (i in 0 until 72) {
            val len = (if (i % 6 == 0) 7f else 3.5f) * d
            val a = i * (2.0 * PI / 72) + tickRot
            val cs = cos(a).toFloat()
            val sn = sin(a).toFloat()
            c.drawLine(cx + cs * r0, cy + sn * r0, cx + cs * (r0 - len), cy + sn * (r0 - len), ring)
        }

        // Segment rings
        ring.alpha = 0xB0
        ring.strokeWidth = 2f * d
        arcs(c, rad * 0.78f, phase * 40f, 4, 62f)
        ring.alpha = 0x70
        ring.strokeWidth = 5f * d
        arcs(c, rad * 0.64f, -phase * 65f, 3, 80f)
        ring.alpha = 0x55
        ring.strokeWidth = 1f * d
        c.drawCircle(cx, cy, rad * 0.52f, ring)

        // Awaaz ki bars
        if (level > 0.12f) {
            ring.alpha = 0xCC
            ring.strokeWidth = 2.2f * d
            val n = 48
            val base = rad * 0.40f
            for (i in 0 until n) {
                val a = i * (2.0 * PI / n) + phase * 0.5
                val amp = (0.35f + 0.65f * abs(sin(i * 0.9f + t * 9f))) * level
                val len = amp * rad * 0.16f
                val cs = cos(a).toFloat()
                val sn = sin(a).toFloat()
                c.drawLine(cx + cs * base, cy + sn * base, cx + cs * (base + len), cy + sn * (base + len), ring)
            }
        }

        // Core
        val cs = 0.85f + 0.45f * level
        c.save()
        c.scale(cs, cs, cx, cy)
        fill.shader = coreCyan
        fill.alpha = ((1f - mix) * 255).toInt()
        c.drawCircle(cx, cy, rad * 0.30f, fill)
        fill.shader = coreAmber
        fill.alpha = (mix * 255).toInt()
        c.drawCircle(cx, cy, rad * 0.30f, fill)
        c.restore()
        fill.shader = null

        if (!paused && isShown) postInvalidateOnAnimation()
    }

    private fun arcs(c: Canvas, r: Float, rot: Float, segs: Int, sweep: Float) {
        oval.set(cx - r, cy - r, cx + r, cy + r)
        val step = 360f / segs
        for (i in 0 until segs) c.drawArc(oval, rot + i * step, sweep, false, ring)
    }
}
