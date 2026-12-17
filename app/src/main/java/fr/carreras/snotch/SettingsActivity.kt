package fr.carreras.snotch

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

/** Réglages de l'appli, ouverts par la roue dentée de l'écran principal. */
class SettingsActivity : Activity() {

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        render()
    }

    private fun render() {
        val col = page()
        col.title("Paramètres")

        // --- version et mise à jour ---
        val pi = packageManager.getPackageInfo(packageName, 0)
        col.label("Version", top = 12)
        col.text("Snotch ${pi.versionName}", 22f, Ui.INK, Ui.DISPLAY, 6)
        col.text("Build ${pi.longVersionCode}", 13f, Ui.MUTED, top = 2)
        val info = col.text(Updater.summary(this), 14f, Ui.MUTED, top = 8)
        if (Updater.ENABLED) col.wideButton("Vérifier les mises à jour", primary = true, top = 8) {
            info.text = "Vérification…"
            Updater.check(this, interactive = true) { msg -> info.text = msg }
        }

        // --- concentration ---
        col.label("Concentration")
        toggle(col, "Mode strict", store.strictFocus,
            "Pendant une concentration, le bouton « Ouvrir quand même » disparaît. Aucun contournement possible."
        ) { store.strictFocus = it }
        stepper(col, "Durée de concentration (pomodoro)",
            { "${store.pomoFocusMin} min" }, 5) { store.pomoFocusMin += it }
        stepper(col, "Durée de la pause", { "${store.pomoBreakMin} min" }, 1) { store.pomoBreakMin += it }
        toggle(col, "Téléphone et SMS pendant un pomodoro", store.pomoCalls,
            "Les appels et l'appli Messages restent utilisables, le reste est fermé."
        ) { store.pomoCalls = it }
        col.wideButton("Applis autorisées pendant un pomodoro", top = 8) {
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_POMO, true))
        }

        // --- contournements ---
        col.label("Ouvrir quand même")
        col.text(
            tv("Combien de temps une appli reste ouverte après le compte à rebours, et combien de fois par jour tu peux le faire.",
                "Combien de temps une application reste ouverte après le compte à rebours, et combien de fois par jour vous pouvez le faire."),
            14f, Ui.MUTED, top = 6
        )
        col.text("Durée", 14f, Ui.INK, Ui.BODY_BOLD, 12)
        choice(col, listOf("1 min" to 1, "5 min" to 5, "10 min" to 10, "15 min" to 15), store.bypassMin) { store.bypassMin = it }
        col.text("Fois par jour", 14f, Ui.INK, Ui.BODY_BOLD, 12)
        choice(col, listOf("1" to 1, "3" to 3, "5" to 5, "Sans limite" to 0), store.bypassMax) { store.bypassMax = it }

        // --- compteur ---
        col.label("Compteur du jour")
        col.text(
            tv("Heure à laquelle le temps utilisé repart de zéro. Utile si tu te couches après minuit.",
                "Heure à laquelle le temps utilisé repart de zéro. Utile si vous vous couchez après minuit."),
            14f, Ui.MUTED, top = 6
        )
        choice(col, listOf("Minuit" to 0, "3 h" to 3, "4 h" to 4, "5 h" to 5, "6 h" to 6), store.dayStartHour, top = 8) {
            store.dayStartHour = it
        }

        // --- groupe ---
        col.label("Groupe")
        toggle(col, "Notifications du groupe", store.groupNotifs,
            "Une notification quand quelqu'un du groupe craque."
        ) { store.groupNotifs = it }
        col.text(tv("Ce que les autres voient quand tu craques", "Ce que les autres voient quand vous craquez"), 14f, Ui.INK, Ui.BODY_BOLD, 16)
        choice(col, listOf("Nom de l'appli" to 1, "Seulement « a craqué »" to 0), if (store.shareAppName) 1 else 0, top = 8) {
            store.shareAppName = it == 1
        }

        // --- affichage ---
        col.label("Affichage")
        col.text("Thème", 14f, Ui.INK, Ui.BODY_BOLD, 6)
        choice(col, listOf("Automatique" to 0, "Clair" to 1, "Sombre" to 2), store.theme, top = 8) {
            store.theme = it; render()
        }
        col.text("Tutoiement ou vouvoiement", 14f, Ui.INK, Ui.BODY_BOLD, 16)
        choice(col, listOf("Tutoiement" to 0, "Vouvoiement" to 1), if (store.formal) 1 else 0, top = 8) {
            store.formal = it == 1; render()
        }

        // --- accueil, version, confidentialité ---
        col.label("À propos")
        col.wideButton("Revoir l'accueil", top = 8) {
            store.onboarded = false
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        col.wideButton("Politique de confidentialité", top = 8) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
                .onFailure { Toast.makeText(this, PRIVACY_URL, Toast.LENGTH_LONG).show() }
        }
    }

    /** Interrupteur : un bouton plein quand c'est activé, avec une phrase d'explication. */
    private fun toggle(col: LinearLayout, label: String, on: Boolean, help: String, set: (Boolean) -> Unit) {
        var state = on
        fun text() = if (state) "$label : activé" else "$label : désactivé"
        col.text(help, 14f, Ui.MUTED, top = 8)
        val b = col.wideButton(text(), primary = state, top = 8) {}
        b.setOnClickListener {
            state = !state
            set(state)
            b.text = text()
            style(b, state)
        }
    }

    /** Un libellé, la valeur au milieu, − et + de part et d'autre. */
    private fun stepper(col: LinearLayout, label: String, value: () -> String, step: Int, change: (Int) -> Unit) {
        col.text(label, 14f, Ui.INK, Ui.BODY_BOLD, 14)
        val r = row()
        val v = android.widget.TextView(this).apply {
            text = value(); textSize = 22f; typeface = Ui.DISPLAY; setTextColor(Ui.INK)
        }
        val minus = button("−") { change(-step); v.text = value() }
        val plus = button("+") { change(step); v.text = value() }
        r.addView(minus, LinearLayout.LayoutParams(dp(56), -2))
        r.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
        v.gravity = android.view.Gravity.CENTER
        r.addView(plus, LinearLayout.LayoutParams(dp(56), -2))
        col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    /** Une rangée de boutons dont un seul est choisi. */
    private fun choice(
        col: LinearLayout, options: List<Pair<String, Int>>, current: Int, top: Int = 6, pick: (Int) -> Unit
    ) {
        var selected = current
        lateinit var buttons: List<Button>
        fun paint() = buttons.forEachIndexed { i, b -> style(b, options[i].second == selected) }
        buttons = col.buttonRow(*options.map { (name, v) ->
            name to { selected = v; pick(v); paint() }
        }.toTypedArray(), top = top)
        buttons.forEach { it.setPadding(dp(4), 0, dp(4), 0) }
        paint()
    }

    companion object {
        const val PRIVACY_URL = "https://github.com/michelcarreras/snotch/blob/main/PRIVACY.md"
    }
}
