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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        id = intent.getStringExtra(AppsActivity.EXTRA_RULE) ?: run { finish(); return }
    }

    override fun onResume() {
        super.onResume()
        // Retour du choix des applis : la liste a pu changer.
        if (store.rule(id) == null) { finish(); return }
        render()
    }

    override fun onPause() {
        saveName()
        super.onPause()
    }

    private fun edit(f: (AppRule) -> Unit) {
        val r = store.rule(id) ?: return
        f(r)
        store.saveRule(r)
    }

    private fun saveName() {
        val n = nameField?.text?.toString()?.trim() ?: return
        if (n.isNotEmpty() && store.rule(id)?.name != n) edit { it.name = n }
    }

    private fun render() {
        val r = store.rule(id) ?: return
        val col = page()
        col.title("Règle")
        col.label("Nom", 18)
        nameField = col.field("Ex. Réseaux sociaux", r.name, top = 8)

        col.label(if (r.apps.size > 1) "${r.apps.size} applis" else "Appli")
        if (r.apps.isEmpty()) col.text("Aucune appli dans cette règle.", 15f, Ui.MUTED, top = 8)
        val usage = Usage.today(this)
        r.apps.sortedBy { Apps.label(this, it).lowercase() }.forEach { pkg ->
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
            saveName()
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_RULE, id))
        }

        col.label("Temps autorisé par jour")
        col.text(
            if (r.apps.size > 1) "Cumulé sur les applis de cette règle. À zéro, elles restent fermées toute la journée."
            else "À zéro, l'appli reste fermée toute la journée.",
            14f, Ui.MUTED, top = 6
        )
        limitEditor(col, r.limitMin, allowNone = true) { v -> edit { it.limitMin = v } }

        col.label("Plage bloquée")
        col.text("Pendant ce créneau, ces applis sont fermées quel que soit le temps restant.", 14f, Ui.MUTED, top = 6)
        scheduleEditor(col, r.schedule) { s ->
            edit { it.schedOn = s.on; it.schedStart = s.start; it.schedEnd = s.end; it.schedDays = s.days }
        }

        if (store.inGroup) {
            col.text(tv("Les règles de tes groupes s'ajoutent à celle-ci : c'est la plus stricte qui bloque.",
                "Les règles de vos groupes s'ajoutent à celle-ci : c'est la plus stricte qui bloque."), 14f, Ui.MUTED, top = 18)
        }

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
