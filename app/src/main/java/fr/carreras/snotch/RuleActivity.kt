package fr.carreras.snotch

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * Réglage d'une règle perso : son nom, ses applis, quand elle bloque. On travaille sur un brouillon :
 * rien n'est créé ni changé avant « Enregistrer ». Sans [AppsActivity.EXTRA_RULE], c'est une nouvelle règle
 * sur les applis de [AppsActivity.EXTRA_APPS] (ou tout le téléphone, [AppsActivity.EXTRA_ALL]).
 */
class RuleActivity : Activity() {

    private lateinit var store: Store
    private lateinit var draft: AppRule
    private var isNew = false
    private var nameField: EditText? = null
    /** La règle telle qu'à l'ouverture, pour savoir si quelque chose a changé. */
    private var before = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val id = intent.getStringExtra(AppsActivity.EXTRA_RULE)
        isNew = id == null
        val start = if (id != null) store.rule(id) ?: run { finish(); return } else newRule()
        before = savedInstanceState?.getString("before") ?: start.toJson().toString()
        draft = savedInstanceState?.getString("draft")?.let { AppRule.fromJson(JSONObject(it)) } ?: start
        handleBack { leave() }
    }

    private fun newRule(): AppRule = AppRule.blank().apply {
        allPhone = intent.getBooleanExtra(AppsActivity.EXTRA_ALL, false)
        apps = intent.getStringArrayExtra(AppsActivity.EXTRA_APPS).orEmpty().toMutableSet()
        name = when {
            allPhone -> "Tout le téléphone"
            apps.size == 1 -> Apps.label(this@RuleActivity, apps.first())
            else -> "Règle ${store.rules.size + 1}"
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::draft.isInitialized) return
        // Règle supprimée entre-temps depuis un autre écran.
        if (!isNew && store.rule(draft.id) == null) { finish(); return }
        render()
    }

    override fun onPause() {
        readName()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::draft.isInitialized) return
        readName()
        outState.putString("draft", draft.toJson().toString())
        outState.putString("before", before)
    }

    private fun readName() { nameField?.text?.toString()?.let { draft.name = it.trim() } }

    /** Retour du choix des applis : il entre dans le brouillon, pas dans la règle enregistrée. */
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_APPS || resultCode != RESULT_OK || data == null || !::draft.isInitialized) return
        draft.allPhone = data.getBooleanExtra(AppsActivity.EXTRA_ALL, false)
        draft.apps = data.getStringArrayExtra(AppsActivity.EXTRA_APPS).orEmpty().toMutableSet()
    }

    private fun save() {
        readName()
        if (!draft.hasLimit && !draft.schedOn) {
            Toast.makeText(this, tv("Choisis quand bloquer : toujours, après un temps par jour ou à certaines heures.",
                "Choisissez quand bloquer : toujours, après un temps par jour ou à certaines heures."), Toast.LENGTH_LONG).show()
            return
        }
        if (draft.name.isEmpty()) draft.name = AppRule.fromJson(JSONObject(before)).name
        store.saveRule(draft)
        finish()
    }

    private fun leave() {
        readName()
        if (!isNew && draft.toJson().toString() == before) { finish(); return }
        AlertDialog.Builder(this)
            .setMessage(if (isNew) "Quitter sans enregistrer ? La règle ne sera pas créée."
                else tv("Tu as modifié cette règle sans l'enregistrer. Quitter sans enregistrer ?",
                    "Vous avez modifié cette règle sans l'enregistrer. Quitter sans enregistrer ?"))
            .setPositiveButton("Quitter") { _, _ -> finish() }
            .setNegativeButton("Rester", null)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = leave()

    private fun render() {
        val r = draft
        val col = page(if (isNew) "Nouvelle règle" else "Règle", onBack = { leave() })
        col.label("Nom", 10)
        nameField = col.field("Ex. Réseaux sociaux", r.name, top = 8)

        val usage = Usage.today(this)
        if (r.allPhone) {
            col.label("Tout le téléphone")
            col.text(tv("Toutes tes applis comptent et se ferment ensemble. Restent toujours ouverts : le téléphone, les SMS, les Réglages, l'horloge, le clavier, l'écran d'accueil et tes applis toujours autorisées.",
                "Toutes vos applications comptent et se ferment ensemble. Restent toujours ouverts : le téléphone, les SMS, les Réglages, l'horloge, le clavier, l'écran d'accueil et vos applications toujours autorisées."),
                14f, Ui.MUTED, top = 6)
            col.text("Aujourd'hui : ${Store.duration(Rules.ruleUsedMs(this, r, usage))}", 16f, Ui.INK, Ui.BODY_BOLD, 10)
            col.wideButton("Toujours autorisées (${store.alwaysAllowed.size})", top = 10) {
                startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_POMO, true))
            }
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
            readName()
            startActivityForResult(Intent(this, AppsActivity::class.java)
                .putExtra(AppsActivity.EXTRA_PICK, true).putExtra(AppsActivity.EXTRA_RULE, r.id)
                .putExtra(AppsActivity.EXTRA_APPS, r.apps.toTypedArray()).putExtra(AppsActivity.EXTRA_ALL, r.allPhone), REQ_APPS)
        }

        col.label("Quand bloquer ?")
        whenEditor(col, r.limitMin, r.schedule, defaultMin = 30) { limit, s ->
            r.limitMin = limit
            r.schedOn = s.on; r.schedStart = s.start; r.schedEnd = s.end; r.schedDays = s.days; r.schedTimes = s.times
        }
        if (r.allPhone || r.apps.size > 1) col.text("Le temps par jour est cumulé sur toutes les applis de la règle.", 14f, Ui.MUTED, top = 12)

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
        if (isNew) return
        col.rule(28)
        col.wideButton("Supprimer cette règle", top = 16) {
            AlertDialog.Builder(this)
                .setMessage(tv("Supprimer la règle « ${r.name} » ? Ses applis ne seront plus surveillées, sauf si une autre règle les contient.",
                    "Supprimer la règle « ${r.name} » ? Ses applications ne seront plus surveillées, sauf si une autre règle les contient."))
                .setPositiveButton("Supprimer") { _, _ -> store.deleteRule(r.id); finish() }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }

    private companion object { const val REQ_APPS = 41 }
}
