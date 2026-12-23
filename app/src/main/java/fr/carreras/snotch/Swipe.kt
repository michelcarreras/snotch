package fr.carreras.snotch

import android.app.Activity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ScrollView
import android.view.animation.DecelerateInterpolator

/**
 * Glissement horizontal sur tout l'écran. [accept] reçoit -1 (doigt vers la droite : précédent) ou 1 (vers la gauche : suivant),
 * change l'état et redessine l'écran ; il renvoie faux si le glissement n'a pas lieu d'être. Le nouveau contenu entre en glissant.
 * À brancher sur dispatchTouchEvent de l'activité, qui continue de traiter le geste normalement.
 */
class HSwipe(
    private val act: Activity,
    /** Si vrai, la page suit le doigt pendant le glissement (voir [handle]) au lieu d'attendre un geste rapide. */
    private val follow: Boolean = false,
    /** Dit si une page existe dans cette direction (sinon la page résiste, comme en butée). */
    private val canGo: (Int) -> Boolean = { true },
    private val accept: (Int) -> Int
) {
    companion object {
        const val NO = 0      // rien n'a changé
        const val PAGE = 1    // tout le contenu de la page change
        const val PART = 2    // seuls changent les éléments marqués SLIDE (et les barres du graphique)
        const val SLIDE = "slide"
    }

    private val detector = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (e1 == null) return false
            val dx = e2.x - e1.x
            val dy = e2.y - e1.y
            if (Math.abs(dx) < act.dp(70) || Math.abs(dx) < Math.abs(dy) * 1.8f || Math.abs(vx) < 500f) return false
            val d = if (dx > 0) -1 else 1
            val r = accept(d)
            if (r == NO) return false
            slideIn(d, r == PART)
            return true
        }
    })

    fun feed(ev: MotionEvent) { if (!follow) detector.onTouchEvent(ev) }

    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var dragging = false
    private var busy = false
    private var velocity: VelocityTracker? = null

    /** Page qui bouge : le contenu du ScrollView (l'en-tête et les onglets restent en place). */
    private fun pageView(): Pair<View, ScrollView?>? {
        val content = act.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return null
        val scroll = (content as? ViewGroup)?.let { g -> (0 until g.childCount).map { g.getChildAt(it) }.firstOrNull { it is ScrollView } } as? ScrollView
        return Pair(scroll?.getChildAt(0) ?: content, scroll)
    }

    /**
     * À appeler en tête de dispatchTouchEvent ; [dispatch] est le traitement normal de l'activité. Renvoie vrai quand le geste
     * est pris en charge (la page suit alors le doigt, puis part ou revient selon la distance et la vitesse).
     */
    fun handle(ev: MotionEvent, dispatch: (MotionEvent) -> Boolean): Boolean {
        if (!follow) { feed(ev); return false }
        if (busy) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY; dragging = false
                val scroll = pageView()?.second
                val loc = IntArray(2)
                scroll?.getLocationOnScreen(loc)
                // seul le corps de la page compte : pas la barre d'onglets, qui défile à part
                tracking = scroll != null && ev.rawY >= loc[1]
                velocity?.recycle(); velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                velocity?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!dragging) {
                    val slop = ViewConfiguration.get(act).scaledTouchSlop
                    if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        dragging = true
                        // les boutons et le défilement ne doivent plus recevoir ce geste
                        val c = MotionEvent.obtain(ev); c.action = MotionEvent.ACTION_CANCEL
                        dispatch(c); c.recycle()
                    }
                }
                if (dragging) {
                    val v = pageView()?.first ?: return true
                    val d = if (dx > 0) -1 else 1
                    val w = act.resources.displayMetrics.widthPixels.toFloat()
                    v.translationX = if (canGo(d)) dx else dx * 0.25f
                    v.alpha = 1f - 0.5f * Math.min(1f, Math.abs(v.translationX) / w)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocity?.addMovement(ev)
                val was = dragging
                dragging = false; tracking = false
                if (!was) { velocity?.recycle(); velocity = null; return false }
                velocity?.computeCurrentVelocity(1000)
                val vx = velocity?.xVelocity ?: 0f
                velocity?.recycle(); velocity = null
                val dx = ev.rawX - downX
                val d = if (dx > 0) -1 else 1
                val w = act.resources.displayMetrics.widthPixels.toFloat()
                val fast = Math.abs(vx) > 800f && (vx > 0) == (dx > 0)
                val commit = ev.actionMasked == MotionEvent.ACTION_UP && canGo(d) && (Math.abs(dx) > w * 0.33f || fast)
                finish(d, commit, w)
                return true
            }
        }
        return dragging
    }

    private fun finish(d: Int, commit: Boolean, w: Float) {
        val v = pageView()?.first ?: return
        if (!commit) {
            v.animate().translationX(0f).alpha(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
            return
        }
        busy = true
        v.animate().translationX(-d * w).alpha(0f).setDuration(140).setInterpolator(DecelerateInterpolator()).withEndAction {
            val r = accept(d)
            val n = pageView()?.first
            if (r != NO && n != null) {
                // la nouvelle page arrive du côté d'où le doigt l'a tirée
                n.translationX = d * w * 0.4f; n.alpha = 0f
                n.animate().translationX(0f).alpha(1f).setDuration(200).setInterpolator(DecelerateInterpolator()).start()
            }
            busy = false
        }.start()
    }

    private fun slideIn(d: Int, part: Boolean) {
        val content = act.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return
        val from = -d * act.dp(72).toFloat()
        fun fade(v: View) {
            v.translationX = from; v.alpha = 0f
            v.animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
        }
        if (!part) {
            // la page change, mais la barre d'onglets du bas et celle des Paramètres restent en place
            val scroll = (content as? ViewGroup)?.let { g -> (0 until g.childCount).map { g.getChildAt(it) }.firstOrNull { it is ScrollView } }
            fade((scroll as? ScrollView)?.getChildAt(0) ?: content)
            return
        }
        fun walk(v: View) {
            if (v is ChartView) v.slideIn(d) else if (v.tag == SLIDE) fade(v)
            else if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(content)
    }
}
