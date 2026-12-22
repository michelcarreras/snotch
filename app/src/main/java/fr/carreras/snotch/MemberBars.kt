package fr.carreras.snotch

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Barre de temps d'un membre : elle se remplit de gauche à droite, puis un reflet la parcourt.
 * Le bout droit de la barre vaut le temps total dont dispose le groupe.
 */
class TimeBar(ctx: Context, private val fraction: Float) : View(ctx) {
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.LINE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (fraction >= 1f) Ui.ACCENT else Ui.INK }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val clip = android.graphics.Path()
    private var grown = 0f
    private var sweep = -1f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900
        interpolator = DecelerateInterpolator()
        addUpdateListener { grown = it.animatedValue as Float; invalidate() }
    }
    private val glint = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        startDelay = 700
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        grown = 0f
        anim.start()
        if (fraction > 0f) glint.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel(); glint.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = h / 2
        box.set(0f, 0f, w, h)
        c.drawRoundRect(box, r, r, track)
        val fw = w * fraction.coerceIn(0f, 1f) * grown
        if (fw <= 0f) return
        box.set(0f, 0f, fw, h)
        c.drawRoundRect(box, r, r, fill)
        if (sweep < 0f) return
        // Reflet : une bande claire qui traverse la partie remplie, découpée à ses bords.
        val band = (h * 5).coerceAtMost(fw)
        val x = -band + (fw + band) * sweep
        shine.shader = LinearGradient(x, 0f, x + band, 0f,
            intArrayOf(Color.TRANSPARENT, Color.argb(120, 255, 255, 255), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
        clip.reset(); clip.addRoundRect(box, r, r, android.graphics.Path.Direction.CW)
        c.save(); c.clipPath(clip)
        c.drawRect(x, 0f, x + band, h, shine)
        c.restore()
    }
}

object MemberBars {
    /** Libellé d'appli → paquet installé ici, pour retrouver l'icône d'une appli d'un autre membre. */
    @Volatile private var byLabel: Map<String, String>? = null

    fun pkgFor(ctx: Context, label: String): String? {
        val map = byLabel ?: Apps.launchable(ctx).associate { it.label.lowercase() to it.pkg }.also { byLabel = it }
        return map[label.lowercase()]
    }

    private fun appNames(m: JSONObject): List<String> {
        val a = m.optJSONArray("apps") ?: return emptyList()
        return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
    }

    /**
     * Les membres du groupe, du plus gros consommateur au plus petit : nom, temps, barre, icônes des applis.
     * [limitMin] est le temps total du groupe, c'est le bout droit des barres ; sans limite (-1),
     * les barres se comparent au plus gros consommateur.
     * [extra] ajoute une ligne sous chaque membre (craquages, choix d'applis).
     */
    fun add(col: LinearLayout, st: JSONObject, limitMin: Int, maxIcons: Int, missing: ((List<String>) -> Unit)? = null, extra: ((JSONObject, Boolean) -> String?)? = null) {
        val ctx = col.context
        val members = st.optJSONArray("members") ?: return
        val me = st.optString("me")
        val lost = mutableSetOf<String>()
        val sorted = (0 until members.length()).map { members.getJSONObject(it) }
            .sortedByDescending { it.optInt("minutes") }
        for (m in sorted) {
            val mine = m.optString("id") == me
            val minutes = m.optInt("minutes")
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(TextView(ctx).apply {
                text = m.optString("name") + if (mine) ctx.tv(" (toi)", " (vous)") else ""
                textSize = 16f; setTextColor(Ui.INK); typeface = Ui.BODY_BOLD
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            head.addView(TextView(ctx).apply {
                text = Store.duration(minutes * 60_000L)
                textSize = 15f; setTextColor(Ui.MUTED); gravity = Gravity.END; fontFeatureSettings = "tnum"
            })
            col.addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = ctx.dp(14) })

            val f = when {
                limitMin > 0 -> minutes.toFloat() / limitMin
                limitMin == 0 -> if (minutes > 0) 1f else 0f
                // pas de limite : jamais « plein » (couleur de dépassement)
                else -> minutes * 0.95f / sorted.first().optInt("minutes").coerceAtLeast(1)
            }
            col.addView(TimeBar(ctx, f), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(8))
                .apply { topMargin = ctx.dp(6) })

            val names = appNames(m)
            if (names.isNotEmpty() && m.optString("scope") != GroupRef.SCOPE_ALL) icons(col, names, maxIcons, lost)
            extra?.invoke(m, mine)?.let { line ->
                col.addView(TextView(ctx).apply { text = line; textSize = 14f; setTextColor(Ui.MUTED) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = ctx.dp(6) })
            }
        }
        if (lost.isNotEmpty()) missing?.invoke(lost.toList())
    }

    private fun icons(col: LinearLayout, names: List<String>, max: Int, lost: MutableSet<String>) {
        val ctx = col.context
        val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val size = ctx.dp(22)
        for (n in names.take(max)) {
            val d = pkgFor(ctx, n)?.let { Apps.icon(ctx, it) } ?: GroupIcons.cached(ctx, n)
            if (d == null) lost += n
            val v: View = if (d != null) ImageView(ctx).apply { setImageDrawable(d) } else TextView(ctx).apply {
                text = n.take(1).uppercase(); textSize = 11f; gravity = Gravity.CENTER
                setTextColor(Ui.PAPER); typeface = Typeface.DEFAULT_BOLD
                background = android.graphics.drawable.GradientDrawable().apply { setColor(Ui.MUTED); cornerRadius = ctx.dp(5).toFloat() }
            }
            line.addView(v, LinearLayout.LayoutParams(size, size).apply { rightMargin = ctx.dp(6) })
        }
        if (names.size > max) line.addView(TextView(ctx).apply {
            text = "+${names.size - max}"; textSize = 13f; setTextColor(Ui.MUTED)
        })
        col.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = ctx.dp(8) })
    }
}
