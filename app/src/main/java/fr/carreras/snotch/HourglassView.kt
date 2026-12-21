package fr.carreras.snotch

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View

/**
 * Le sablier de l'onglet Concentration, dessiné comme celui du logo.
 * Entre [start] et [end], le sable passe de la moitié haute à la moitié basse ;
 * hors session ([end] = 0) le sablier est plein en haut et fixe, avec [idleText] dessous.
 * La progression se calcule sur l'horloge : elle reste juste après une rotation d'écran ou un retour dans l'appli.
 */
class HourglassView(ctx: Context) : View(ctx) {

    var start = 0L
    var end = 0L
    var label = ""
    var idleText = ""
    var sandColor = Ui.ACCENT
    var onEnd: (() -> Unit)? = null

    private var fired = false
    private val running get() = end > start

    // Le verre du logo, ramené à l'origine : 112 de large, 232 de haut, col à y = 116.
    private val glass = Path().apply {
        moveTo(0f, 0f); lineTo(112f, 0f)
        cubicTo(112f, 60f, 64f, 96f, 62f, 116f)
        cubicTo(64f, 136f, 112f, 172f, 112f, 232f)
        lineTo(0f, 232f)
        cubicTo(0f, 172f, 48f, 136f, 50f, 116f)
        cubicTo(48f, 96f, 0f, 60f, 0f, 0f)
        close()
    }
    private val sand = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 9f; strokeJoin = Paint.Join.ROUND
    }
    private val stream = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Ui.DISPLAY }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Ui.BODY_BOLD; letterSpacing = 0.1f
    }

    /** Avancement de la session, de 0 (tout en haut) à 1 (tout en bas), continu : le sable coule en permanence. */
    fun progress(now: Long = System.currentTimeMillis()): Float {
        if (!running) return 0f
        val from = start + FLIP_MS
        if (now <= from || end <= from) return 0f
        return ((now - from).toFloat() / (end - from)).coerceIn(0f, 1f)
    }

    /** Angle du retournement : 180° au début de la session, 0° une fois le sablier remis droit. */
    private fun flipAngle(now: Long): Float {
        if (!running) return 0f
        val t = ((now - start).toFloat() / FLIP_MS).coerceIn(0f, 1f)
        val ease = t * t * (3f - 2f * t)
        return 180f * (1f - ease)
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val want = (width * 1.05f).toInt().coerceAtMost(context.dp(380))
        setMeasuredDimension(width, if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else want)
    }

    override fun onDraw(c: Canvas) {
        val now = System.currentTimeMillis()
        val p = progress(now)
        val textH = height * 0.30f
        val glassH = height - textH
        val s = minOf(width * 0.5f / 112f, glassH / 248f)
        val x0 = (width - 112f * s) / 2f
        val y0 = (glassH - 232f * s) / 2f + 4f * s

        c.save()
        val angle = flipAngle(now)
        if (angle > 0f) c.rotate(angle, width / 2f, glassH / 2f)
        c.translate(x0, y0)
        c.scale(s, s)

        // Sable : une moitié qui se vide, un petit tas qui monte, un filet entre les deux.
        c.save()
        c.clipPath(glass)
        fill.color = sandColor
        val top = 14f + (116f - 14f) * p
        if (p < 1f) c.drawRect(-10f, top, 122f, 118f, fill)
        // Le tas s'écoule à l'angle de repos du sable : deux pentes droites à 45° de part et d'autre du point de chute.
        val h = 116f * p
        if (p > 0f) {
            sand.reset()
            sand.moveTo(56f - h - 10f, 232f + 10f)
            sand.lineTo(56f - h - 10f, 232f - 0f)
            sand.lineTo(56f - h, 232f)
            sand.lineTo(56f, 232f - h)
            sand.lineTo(56f + h, 232f)
            sand.lineTo(56f + h + 10f, 232f)
            sand.lineTo(56f + h + 10f, 242f)
            sand.close()
            c.drawPath(sand, fill)
            if (p >= 1f) c.drawRect(-10f, 116f, 122f, 242f, fill)
        }
        if (running && p < 1f) {
            stream.color = sandColor
            stream.pathEffect = DashPathEffect(floatArrayOf(7f, 6f), -((now / 12) % 13).toFloat())
            c.drawLine(56f, 116f, 56f, 232f - h, stream)
        }
        c.restore()
        line.color = Ui.INK
        c.drawPath(glass, line)
        c.restore()

        // Le temps, au centre sous le verre.
        val shown = if (running) clock(((end - now).coerceAtLeast(0) + 999) / 1000) else idleText
        big.color = Ui.INK
        big.textSize = textH * 0.46f
        c.drawText(shown, width / 2f, glassH + textH * 0.52f, big)
        small.color = Ui.MUTED
        small.textSize = textH * 0.15f
        c.drawText(label.uppercase(), width / 2f, glassH + textH * 0.82f, small)

        if (running) {
            if (now >= end) {
                if (!fired) { fired = true; post { onEnd?.invoke() } }
            } else {
                if (now - start < FLIP_MS) postInvalidateOnAnimation() else postInvalidateDelayed(50)
            }
        }
    }

    private companion object { const val FLIP_MS = 1400L }

    private fun clock(sec: Long): String = "%02d:%02d".format(sec / 60, sec % 60)
}
