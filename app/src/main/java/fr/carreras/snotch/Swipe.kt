package fr.carreras.snotch

import android.app.Activity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator

/**
 * Glissement horizontal sur tout l'écran. [accept] reçoit -1 (doigt vers la droite : précédent) ou 1 (vers la gauche : suivant),
 * change l'état et redessine l'écran ; il renvoie faux si le glissement n'a pas lieu d'être. Le nouveau contenu entre en glissant.
 * À brancher sur dispatchTouchEvent de l'activité, qui continue de traiter le geste normalement.
 */
class HSwipe(private val act: Activity, private val accept: (Int) -> Boolean) {
    private val detector = GestureDetector(act, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (e1 == null) return false
            val dx = e2.x - e1.x
            val dy = e2.y - e1.y
            if (Math.abs(dx) < act.dp(70) || Math.abs(dx) < Math.abs(dy) * 1.8f || Math.abs(vx) < 500f) return false
            val d = if (dx > 0) -1 else 1
            if (!accept(d)) return false
            slideIn(d)
            return true
        }
    })

    fun feed(ev: MotionEvent) { detector.onTouchEvent(ev) }

    private fun slideIn(d: Int) {
        val v = act.findViewById<View>(android.R.id.content)?.let { (it as? ViewGroup)?.getChildAt(0) } ?: return
        v.translationX = -d * act.dp(72).toFloat()
        v.alpha = 0f
        v.animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
    }
}
