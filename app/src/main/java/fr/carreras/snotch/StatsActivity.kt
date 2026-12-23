package fr.carreras.snotch

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent

/** Temps d'écran d'une seule appli : même graphique que l'onglet Temps. */
class StatsActivity : Activity() {
    companion object { const val EXTRA_PKG = "pkg" }

    private val state = Stats.State()
    private lateinit var pkg: String
    private val swipe by lazy { Stats.daySwipe(this, state) { render() } }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean =
        swipe.handle(ev) { super@StatsActivity.dispatchTouchEvent(it) } || super.dispatchTouchEvent(ev)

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
        if (pkg == packageName || pkg in Apps.settings(this)) return
        val rules = Store(this).rules.filter { it.hasApps && Rules.ruleCovers(this, it)(pkg) }
        if (rules.isNotEmpty()) col.label(if (rules.size > 1) "Déjà dans ces règles" else "Déjà dans cette règle")
        rules.forEach { r ->
            col.wideButton(r.name.ifBlank { "Règle sans nom" }, top = 8) {
                startActivity(Intent(this, RuleActivity::class.java).putExtra(AppsActivity.EXTRA_RULE, r.id))
            }
        }
        col.wideButton(if (rules.isEmpty()) "Limiter cette appli" else "Ajouter une règle pour elle seule",
            primary = rules.isEmpty(), top = 20) {
            startActivity(Intent(this, RuleActivity::class.java).putExtra(AppsActivity.EXTRA_APPS, arrayOf(pkg)))
        }
    }
}
