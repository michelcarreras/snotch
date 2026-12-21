package fr.carreras.snotch

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.DashPathEffect
import android.graphics.RectF
import android.app.Activity
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Graphique du temps d'écran : par heure (Jour) ou par jour (Semaine), pour toutes les applis ou une seule. */
object Stats {

    /** Ce qui est affiché. Les relevés Android ne remontent guère au-delà d'une semaine. */
    class State(var week: Boolean = false, var dayOffset: Int = 0)

    const val MAX_BACK = 6

    fun bounds(st: State): LongArray {
        val c = Calendar.getInstance().apply { timeInMillis = Store.startOfDay() }
        return if (st.week) {
            c.add(Calendar.DAY_OF_YEAR, -6)
            LongArray(8) { val t = c.timeInMillis; c.add(Calendar.DAY_OF_YEAR, 1); t }
        } else {
            c.add(Calendar.DAY_OF_YEAR, st.dayOffset)
            LongArray(25) { val t = c.timeInMillis; c.add(Calendar.HOUR_OF_DAY, 1); t }
        }
    }

    /**
     * Glisser le doigt sur l'écran change de jour : vers la droite on recule, vers la gauche on avance.
     * À brancher sur dispatchTouchEvent ; [onChange] redessine l'écran, puis le nouveau contenu entre en glissant.
     */
    class DaySwipe(private val act: Activity, private val st: State, private val onChange: () -> Unit) {
        private val detector = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null || st.week) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (Math.abs(dx) < act.dp(70) || Math.abs(dx) < Math.abs(dy) * 1.8f || Math.abs(vx) < 500f) return false
                val d = if (dx > 0) -1 else 1
                if (st.dayOffset + d > 0 || st.dayOffset + d < -MAX_BACK) return false
                st.dayOffset += d
                onChange()
                slideIn(d)
                return true
            }
        })

        fun feed(ev: MotionEvent) { detector.onTouchEvent(ev) }

        private fun slideIn(d: Int) {
            val v = act.findViewById<View>(android.R.id.content)?.let { (it as? android.view.ViewGroup)?.getChildAt(0) } ?: return
            v.translationX = -d * act.dp(72).toFloat()
            v.alpha = 0f
            v.animate().translationX(0f).alpha(1f).setDuration(220)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    fun skipSet(ctx: Context): Set<String> =
        Apps.launchers(ctx) + ctx.packageName + "com.android.systemui"

    /** Jour/Semaine, totaux, graphique. Renvoie les bornes de la période pour que l'écran en tire sa liste. */
    fun build(ctx: Context, col: LinearLayout, st: State, pkg: String?, onChange: () -> Unit): LongArray {
        val b = bounds(st)
        val vals = Usage.buckets(ctx, b, pkg, if (pkg == null) skipSet(ctx) else emptySet())
        val total = vals.sum()

        // Jour / Semaine
        val seg = ctx.row()
        listOf("Jour" to false, "Semaine" to true).forEachIndexed { i, (name, wk) ->
            val btn = ctx.button(name, primary = st.week == wk) {
                if (st.week != wk) { st.week = wk; st.dayOffset = 0; onChange() }
            }
            seg.addView(btn, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = ctx.dp(8) })
        }
        col.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(14) })

        // Période, avec flèches pour reculer de jour en jour
        val nav = ctx.row()
        fun arrow(s: String, on: Boolean, d: Int) = TextView(ctx).apply {
            text = s; textSize = 24f; gravity = Gravity.CENTER
            setTextColor(if (on) Ui.INK else Ui.LINE)
            if (on) setOnClickListener { st.dayOffset += d; onChange() }
        }
        val canBack = !st.week && st.dayOffset > -MAX_BACK
        val canFwd = !st.week && st.dayOffset < 0
        nav.addView(arrow("‹", canBack, -1), LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(44)))
        nav.addView(TextView(ctx).apply {
            text = periodLabel(st, b); textSize = 15f; setTextColor(Ui.INK); typeface = Ui.BODY_BOLD
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, -2, 1f))
        nav.addView(arrow("›", canFwd, 1), LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(44)))
        col.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(6) })

        // Total et moyenne
        val now = System.currentTimeMillis()
        val elapsed = b.indices.count { it < b.size - 1 && b[it] < now }.coerceAtLeast(1)
        val avg = total / elapsed
        val stats = ctx.row()
        fun cell(label: String, value: String) = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(ctx).apply { text = label.uppercase(); textSize = 11f; letterSpacing = 0.08f
                setTextColor(Ui.MUTED); typeface = Ui.BODY_BOLD })
            addView(TextView(ctx).apply { text = value; textSize = 30f; setTextColor(Ui.INK); typeface = Ui.DISPLAY },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = ctx.dp(2) })
        }
        stats.addView(cell("Total", Store.duration(total)), LinearLayout.LayoutParams(0, -2, 1f))
        stats.addView(cell(if (st.week) "Moyenne par jour" else "Moyenne par heure", Store.duration(avg)),
            LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(stats, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dp(14) })

        val labels = Array(vals.size) { i -> barLabel(st, b[i], i) }
        col.addView(ChartView(ctx, vals, labels, avg), LinearLayout.LayoutParams(-1, ctx.dp(230)).apply { topMargin = ctx.dp(14) })
        return b
    }

    private fun periodLabel(st: State, b: LongArray): String {
        val d = SimpleDateFormat("d MMM", Locale.getDefault())
        return if (st.week) "${d.format(Date(b.first()))} – ${d.format(Date(b[b.size - 2]))}"
        else when (st.dayOffset) {
            0 -> "Aujourd'hui"
            -1 -> "Hier"
            else -> SimpleDateFormat("EEEE d MMM", Locale.getDefault()).format(Date(b.first()))
                .replaceFirstChar { it.uppercase() }
        }
    }

    private fun barLabel(st: State, start: Long, i: Int): String =
        if (st.week) SimpleDateFormat("EEE", Locale.getDefault()).format(Date(start)).take(3).trimEnd('.')
        else if (i % 6 == 0) Calendar.getInstance().apply { timeInMillis = start }.get(Calendar.HOUR_OF_DAY).toString() + " h"
        else ""

    fun open(ctx: Context, pkg: String) =
        ctx.startActivity(Intent(ctx, StatsActivity::class.java).putExtra(StatsActivity.EXTRA_PKG, pkg))

    fun short(ms: Long): String {
        val m = ms / 60000
        return if (m < 60) "$m min" else if (m % 60 == 0L) "${m / 60} h" else "${m / 60} h ${"%02d".format(m % 60)}"
    }
}

/** Barres en encre, grille légère, moyenne en trait accent pointillé. */
class ChartView(ctx: Context, private val vals: LongArray, private val labels: Array<String>, private val avg: Long) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = ctx.resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        val d = density
        val left = 44 * d; val right = width - 6 * d
        val top = 8 * d; val bottom = height - 24 * d
        val peak = (vals.maxOrNull() ?: 0L).coerceAtLeast(5 * 60_000L)
        // pas de grille : 5, 10, 15, 30 min, 1 h, 2 h...
        val steps = longArrayOf(5, 10, 15, 30, 60, 120, 180, 240, 360, 480).map { it * 60_000L }
        val step = steps.firstOrNull { peak / it <= 3 } ?: steps.last()
        val max = ((peak + step - 1) / step) * step
        fun y(v: Long) = bottom - (bottom - top) * v / max

        p.strokeWidth = d
        p.textSize = 11 * d
        var v = 0L
        while (v <= max) {
            p.color = Ui.LINE; p.style = Paint.Style.STROKE
            c.drawLine(left, y(v), right, y(v), p)
            p.style = Paint.Style.FILL; p.color = Ui.MUTED; p.textAlign = Paint.Align.RIGHT
            c.drawText(if (v == 0L) "0" else Stats.short(v), left - 6 * d, y(v) + 4 * d, p)
            v += step
        }

        val n = vals.size
        val slot = (right - left) / n
        val bw = minOf(slot * 0.62f, 22 * d)
        p.color = Ui.INK
        for (i in 0 until n) {
            val cx = left + slot * (i + 0.5f)
            if (vals[i] > 0) {
                val r = RectF(cx - bw / 2, minOf(y(vals[i]), bottom - 2 * d), cx + bw / 2, bottom)
                c.drawRoundRect(r, 2 * d, 2 * d, p)
            }
            if (labels[i].isNotEmpty()) {
                p.color = Ui.MUTED; p.textAlign = Paint.Align.CENTER; p.style = Paint.Style.FILL
                c.drawText(labels[i], cx, height - 6 * d, p)
                p.color = Ui.INK
            }
        }

        if (avg > 0) {
            p.color = Ui.ACCENT; p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d
            p.pathEffect = DashPathEffect(floatArrayOf(6 * d, 4 * d), 0f)
            val path = Path().apply { moveTo(left, y(avg)); lineTo(right, y(avg)) }
            c.drawPath(path, p)
            p.pathEffect = null
        }
    }
}
