package fr.carreras.snotch

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Réglage d'une règle perso : son nom, ses applis, sa limite par jour, sa plage horaire. */
class RuleActivity : Activity() {

    private lateinit var store: Store
    private lateinit var id: String
    private var nameField: EditText? = null
    /** Réglages en cours de modification : rien n'est écrit avant « Enregistrer ». */
    private var limit = 0
    private var sched = Schedule(false, 22 * 60, 7 * 60, 0b1111111)
    private var name = ""
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        id = intent.getStringExtra(AppsActivity.EXTRA_RULE) ?: run { finish(); return }
    }

    override fun onResume() {
        super.onResume()
        // Retour du choix des applis : la liste a pu changer, pas les réglages en cours.
        val r = store.rule(id) ?: run { finish(); return }
        if (!loaded) { loaded = true; limit = r.limitMin; sched = r.schedule; name = r.name }
        render()
    }

    override fun onPause() {
        nameField?.text?.toString()?.let { name = it }
        super.onPause()
    }

    private fun dirty(): Boolean {
        val r = store.rule(id) ?: return false
        val n = nameField?.text?.toString() ?: name
        return n.trim() != r.name || limit != r.limitMin || sched != r.schedule
    }

    private fun save() {
        val r = store.rule(id) ?: run { finish(); return }
        val n = (nameField?.text?.toString() ?: name).trim()
        if (n.isNotEmpty()) r.name = n
        r.limitMin = limit
        r.schedOn = sched.on; r.schedStart = sched.start; r.schedEnd = sched.end; r.schedDays = sched.days
        store.saveRule(r)
        nameField = null
        finish()
    }

    private fun leave() {
        if (!dirty()) { finish(); return }
        AlertDialog.Builder(this)
            .setMessage(tv("Tu as modifié cette règle sans l'enregistrer. Quitter sans enregistrer ?",
                "Vous avez modifié cette règle sans l'enregistrer. Quitter sans enregistrer ?"))
            .setPositiveButton("Quitter") { _, _ -> nameField = null; finish() }
            .setNegativeButton("Rester", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = leave()

    private fun render() {
        val r = store.rule(id) ?: return
        val col = page("Règle", onBack = { leave() })
        col.label("Nom", 10)
        nameField = col.field("Ex. Réseaux sociaux", name, top = 8)

        val usage = Usage.today(this)
        if (r.allPhone) {
            col.label("Tout le téléphone")
            col.text(tv("Toutes tes applis comptent et se ferment ensemble. Restent toujours ouverts : le téléphone, les SMS, les Réglages, le clavier et l'écran d'accueil.",
                "Toutes vos applications comptent et se ferment ensemble. Restent toujours ouverts : le téléphone, les SMS, les Réglages, le clavier et l'écran d'accueil."),
                14f, Ui.MUTED, top = 6)
            col.text("Aujourd'hui : ${Store.duration(Rules.ruleUsedMs(this, r, usage))}", 16f, Ui.INK, Ui.BODY_BOLD, 10)
        } else {
            col.label(if (r.apps.size > 1) "${r.apps.size} applis" else "Appli")
            if (r.apps.isEmpty()) col.text("Aucune appli dans cette règle.", 15f, Ui.MUTED, top = 8)
        }
        (if (r.allPhone) emptyList() else r.apps.sortedBy { Apps.label(this, it).lowercase() }).forEach { pkg ->
            val line = row().apply { setPadding(0, dp(10), 0, 0) }
            line.addView(ImageView(this).apply { setImageDrawable(Apps.icon(this@RuleActivity, pkg)) },
                LinearLayout.LayoutParams(dp(28), dp(28)))
            line.addView(TextView(this).apply {
                text = Apps.label(this@RuleActivity, pkg); textSize = 16f; setTextColor(Ui.INK); isSingleLine = true
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(12) })
            line.addView(TextView(this).apply {
                text = Store.duration(usage[pkg] ?: 0L); textSize = 15f; setTextColor(Ui.MUTED)
                fontFeatureSettings = "tnum"
            })
            col.addView(line)
        }
        col.wideButton("Changer les applis") {
            name = nameField?.text?.toString() ?: name
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_RULE, id))
        }

        col.label("Temps autorisé par jour")
        col.text(
            when {
                r.allPhone -> "Cumulé sur tout le téléphone. À zéro, tout reste fermé la journée, sauf le téléphone et les SMS."
                r.apps.size > 1 -> "Cumulé sur les applis de cette règle. À zéro, elles restent fermées toute la journée."
                else -> "À zéro, l'appli reste fermée toute la journée."
            },
            14f, Ui.MUTED, top = 6
        )
        limitEditor(col, limit, allowNone = true) { v -> limit = v }

        col.label("Plage bloquée")
        col.text(if (r.allPhone) "Pendant ce créneau, tout le téléphone est fermé (sauf appels et SMS), quel que soit le temps restant."
            else "Pendant ce créneau, ces applis sont fermées quel que soit le temps restant.", 14f, Ui.MUTED, top = 6)
        scheduleEditor(col, sched) { s -> sched = s }

        // Le rappel n'a de sens que si un groupe compte au moins une appli de cette règle : un groupe
        // réglé sur « mes applis surveillées » ou « tout le téléphone » les compte toutes.
        val covers = Rules.ruleCovers(this, r)
        val shared = r.hasApps && store.groups.any { g ->
            g.scope != GroupRef.SCOPE_SOME || (g.apps - Apps.settings(this)).any(covers)
        }
        if (shared) {
            col.text(tv("Les règles de tes groupes s'ajoutent à celle-ci : c'est la plus stricte qui bloque.",
                "Les règles de vos groupes s'ajoutent à celle-ci : c'est la plus stricte qui bloque."), 14f, Ui.MUTED, top = 18)
        }

        col.wideButton("Enregistrer", primary = true, top = 28) { save() }
        col.rule(28)
        col.wideButton("Supprimer cette règle", top = 16) {
            AlertDialog.Builder(this)
                .setMessage(tv("Supprimer la règle « ${r.name} » ? Ses applis ne seront plus surveillées, sauf si une autre règle les contient.",
                    "Supprimer la règle « ${r.name} » ? Ses applications ne seront plus surveillées, sauf si une autre règle les contient."))
                .setPositiveButton("Supprimer") { _, _ -> nameField = null; store.deleteRule(id); finish() }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }
}
