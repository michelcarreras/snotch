package fr.carreras.snotch

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent

/** Temps d'écran d'une seule appli : même graphique que l'onglet Temps. */
class StatsActivity : Activity() {
    companion object { const val EXTRA_PKG = "pkg" }

    private val state = Stats.State()
    private lateinit var pkg: String
    private val swipe by lazy { Stats.DaySwipe(this, state) { render() } }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { swipe.feed(ev); return super.dispatchTouchEvent(ev) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pkg = intent.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        state.week = savedInstanceState?.getBoolean("week") ?: false
        state.dayOffset = savedInstanceState?.getInt("off") ?: 0
    }

    override fun onResume() { super.onResume(); if (::pkg.isInitialized) render() }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("week", state.week); outState.putInt("off", state.dayOffset)
    }

    private fun render() {
        val col = page(Apps.label(this, pkg))
        Stats.build(this, col, state, pkg) { render() }
    }
}
