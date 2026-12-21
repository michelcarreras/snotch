package fr.carreras.snotch

import android.app.Activity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.view.animation.DecelerateInterpolator

/**
 * Glissement horizontal sur tout l'écran. [accept] reçoit -1 (doigt vers la droite : précédent) ou 1 (vers la gauche : suivant),
 * change l'état et redessine l'écran ; il renvoie faux si le glissement n'a pas lieu d'être. Le nouveau contenu entre en glissant.
 * À brancher sur dispatchTouchEvent de l'activité, qui continue de traiter le geste normalement.
 */
class HSwipe(private val act: Activity, private val accept: (Int) -> Int) {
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

    fun feed(ev: MotionEvent) { detector.onTouchEvent(ev) }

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
