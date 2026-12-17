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

    /**
     * Avancement de la session, de 0 (tout en haut) à 1 (tout en bas), par crans :
     * un cran par minute, au plus [MAX_STEPS] sur la durée totale (une session de 2 h tombe par crans de 4 min).
     * Le sable glisse jusqu'au cran suivant en un instant, puis reste immobile.
     */
    fun progress(now: Long = System.currentTimeMillis()): Float {
        if (!running) return 0f
        val total = end - start
        val steps = (total / 60_000L).toInt().coerceIn(1, MAX_STEPS)
        val stepMs = total.toFloat() / steps
        val elapsed = (now - start).coerceIn(0, total).toFloat()
        val n = (elapsed / stepMs).toInt().coerceAtMost(steps)
        if (n >= steps) return 1f
        val glide = ((elapsed - n * stepMs) / GLIDE_MS).coerceIn(0f, 1f)
        val ease = 1f - (1f - glide) * (1f - glide)
        val from = if (n == 0) 0f else (n - 1f) / steps
        return from + ease * (n.toFloat() / steps - from)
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
        c.translate(x0, y0)
        c.scale(s, s)

        // Sable : une moitié qui se vide, un petit tas qui monte, un filet entre les deux.
        c.save()
        c.clipPath(glass)
        fill.color = sandColor
        val top = 14f + (116f - 14f) * p
        if (p < 1f) c.drawRect(-10f, top, 122f, 118f, fill)
        if (p > 0f) {
            val h = 104f * p
            sand.reset()
            sand.moveTo(-10f, 232f)
            sand.lineTo(-10f, 232f - h * 0.35f)
            sand.quadTo(40f, 232f - h * 0.55f, 56f, 232f - h)
            sand.quadTo(72f, 232f - h * 0.55f, 122f, 232f - h * 0.35f)
            sand.lineTo(122f, 232f)
            sand.close()
            c.drawPath(sand, fill)
            if (p < 1f) {
                stream.color = sandColor
                stream.pathEffect = DashPathEffect(floatArrayOf(7f, 6f), -((now / 12) % 13).toFloat())
                c.drawLine(56f, 116f, 56f, 232f - h, stream)
            }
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
                postInvalidateDelayed(50)
            }
        }
    }

    private companion object {
        const val MAX_STEPS = 30
        const val GLIDE_MS = 700f
    }

    private fun clock(sec: Long): String = "%02d:%02d".format(sec / 60, sec % 60)
}
