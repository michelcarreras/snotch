package fr.carreras.snotch

import android.app.Activity
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView

/** Temps d'écran d'une seule appli : même graphique que l'onglet Temps. */
class StatsActivity : Activity() {
    companion object { const val EXTRA_PKG = "pkg" }

    private val state = Stats.State()
    private lateinit var pkg: String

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
        val col = page()
        val r = row()
        r.addView(ImageView(this).apply { setImageDrawable(Apps.icon(this@StatsActivity, pkg)) },
            android.widget.LinearLayout.LayoutParams(dp(36), dp(36)))
        r.addView(TextView(this).apply {
            text = Apps.label(this@StatsActivity, pkg); textSize = 26f
            setTextColor(Ui.INK); typeface = Ui.DISPLAY; isSingleLine = true
        }, android.widget.LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
        col.addView(r, android.widget.LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        Stats.build(this, col, state, pkg) { render() }
    }
}
