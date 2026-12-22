package fr.carreras.snotch

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * Choix des applis d'une règle. Sans [EXTRA_RULE], passe les applis cochées au réglage d'une nouvelle
 * règle, qui n'existe qu'une fois enregistrée. Avec [EXTRA_PICK], rend le choix à l'écran de la règle.
 */
class AppsActivity : Activity() {

    private lateinit var store: Store
    private var rule: AppRule? = null
    /** Pour chaque appli, les noms des autres règles où elle se trouve déjà. */
    private var elsewhere: Map<String, List<String>> = emptyMap()
    /** Le choix est rendu à [RuleActivity] sans rien écrire. */
    private val pick get() = intent.getBooleanExtra(EXTRA_PICK, false)
    /** Même écran pour choisir les applis toujours autorisées. */
    private val pomo get() = intent.getBooleanExtra(EXTRA_POMO, false)
    /** Et pour choisir les applis que je fais compter dans un groupe. */
    private val group: GroupRef? by lazy { store.group(intent.getStringExtra(EXTRA_GROUP)) }
    private var all: List<Apps.Info> = emptyList()
    private var shown: List<Apps.Info> = emptyList()
    private val selected = HashSet<String>()
    /** Pour une règle perso : tout le téléphone plutôt qu'une liste d'applis. */
    private var allPhone = false
    private val forRule get() = !pomo && group == null
    private lateinit var adapter: Adapter
    private lateinit var count: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        Ui.applyTheme(this)
        if (pomo && Pomodoro.locked(store)) {
            android.widget.Toast.makeText(this, "Mode strict : la liste ne change pas pendant la session.",
                android.widget.Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (pomo) {
            selected += store.alwaysAllowed
        } else if (group != null) {
            val g = group!!
            selected += if (g.scope == GroupRef.SCOPE_SOME) g.apps else store.blocked
        } else {
            rule = store.rule(intent.getStringExtra(EXTRA_RULE))
            if (pick) {
                selected += intent.getStringArrayExtra(EXTRA_APPS).orEmpty()
                allPhone = intent.getBooleanExtra(EXTRA_ALL, false)
            } else rule?.let { selected += it.apps; allPhone = it.allPhone }
            elsewhere = store.rules.filter { it.id != rule?.id }
                .flatMap { r -> r.apps.map { it to r.name } }
                .groupBy({ it.first }, { it.second })
        }

        val root = column().apply {
            setPadding(dp(22), dp(8), dp(22), dp(16))
        }
        if (pomo) root.text(tv("Ces applis restent ouvertes pendant un pomodoro et avec une règle « tout le téléphone », par exemple le GPS ou la banque. L'horloge l'est déjà, pour le réveil. Une règle qui cite l'appli, ou un groupe, peut toujours la fermer.",
            "Ces applications restent ouvertes pendant un pomodoro et avec une règle « tout le téléphone », par exemple le GPS ou la banque. L'horloge l'est déjà, pour le réveil. Une règle qui cite l'application, ou un groupe, peut toujours la fermer."), 14f, Ui.MUTED, top = 4)
        else if (group != null) root.text(tv("Ton temps sur ces applis compte dans le temps commun du groupe, et elles se ferment avec ses règles. Le groupe voit leurs noms.",
            "Votre temps sur ces applications compte dans le temps commun du groupe, et elles se ferment avec ses règles. Le groupe voit leurs noms."), 14f, Ui.MUTED, top = 4)
        else if (rule == null && !pick) root.text(tv("Coche une appli pour lui donner sa propre limite, ou plusieurs pour qu'elles partagent la même.",
            "Cochez une application pour lui donner sa propre limite, ou plusieurs pour qu'elles partagent la même."), 15f, Ui.MUTED, top = 6)
        val whole = if (forRule) wholePhoneRow(root) else null
        count = root.text("", 15f, Ui.MUTED, top = 4)
        val search = root.field("Rechercher", top = 14)

        val list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            setBackgroundColor(Color.TRANSPARENT)
            cacheColorHint = Color.TRANSPARENT
        }
        adapter = Adapter()
        list.adapter = adapter
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            .apply { topMargin = dp(8) })
        // Tout le téléphone coché : la liste ne sert plus à rien.
        fun showList() {
            val v = if (allPhone) View.GONE else View.VISIBLE
            search.visibility = v; list.visibility = v
            updateCount()
        }
        whole?.setOnCheckedChangeListener { _, checked -> allPhone = checked; showList() }
        showList()
        val head = backBar(
            if (pomo) "Toujours autorisées" else group?.let { "Applis qui comptent : ${it.name}" }
                ?: rule?.let { "Applis : ${it.name}" } ?: if (pick) "Applis" else "Nouvelle règle",
            (if (pick) "Valider" else if (!pomo && group == null && rule == null) "Suivant" else "Enregistrer") to {
                when {
                    pomo -> { store.alwaysAllowed = selected.toSet(); finish() }
                    group != null -> saveGroup(group!!)
                    else -> save()
                }
            })
        // fitsSystemWindows sur la colonne écraserait son padding : on le met sur le conteneur.
        setContentView(android.widget.FrameLayout(this).apply {
            setBackgroundColor(Ui.PAPER)
            fitsSystemWindows = true
            addView(android.widget.LinearLayout(this@AppsActivity).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                addView(head)
                addView(root, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            }, android.widget.FrameLayout.LayoutParams(-1, -1))
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = filter(s?.toString() ?: "")
        })

        updateCount()
        Thread {
            val apps = Apps.launchable(this)
            runOnUiThread {
                // les réseaux sociaux connus en premier, le reste par ordre alphabétique
                all = apps.sortedBy { if ((!pomo && it.pkg in Apps.SUGGESTED) || it.pkg in selected) 0 else 1 }
                filter(search.text.toString())
            }
        }.start()
    }

    /** Le choix est gardé tout de suite ; l'envoi au groupe se fait en arrière-plan. */
    private fun saveGroup(g: GroupRef) {
        store.editGroup(g.token) { it.scope = GroupRef.SCOPE_SOME; it.apps = selected.toMutableSet() }
        val app = applicationContext
        Group.pushScope(app, g.token) { err ->
            if (err != null) android.widget.Toast.makeText(app, app.tv("Choix gardé sur ton téléphone, mais pas encore envoyé au groupe : $err",
                "Choix gardé sur votre téléphone, mais pas encore envoyé au groupe : $err"), android.widget.Toast.LENGTH_LONG).show()
        }
        finish()
    }

    private fun save() {
        if (!allPhone && selected.isEmpty()) {
            android.widget.Toast.makeText(this, tv("Coche au moins une appli.", "Cochez au moins une application."), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val apps = if (allPhone) emptySet<String>() else selected.toSet()
        val r = rule
        if (pick) {
            setResult(RESULT_OK, android.content.Intent().putExtra(EXTRA_APPS, apps.toTypedArray()).putExtra(EXTRA_ALL, allPhone))
        } else if (r != null) {
            r.allPhone = allPhone
            r.apps = apps.toMutableSet()
            store.saveRule(r)
        } else {
            // Rien n'est créé ici : la règle existe quand on l'enregistre, à l'écran suivant.
            startActivity(android.content.Intent(this, RuleActivity::class.java)
                .putExtra(EXTRA_APPS, apps.toTypedArray()).putExtra(EXTRA_ALL, allPhone))
        }
        finish()
    }

    private fun filter(q: String) {
        val needle = q.trim().lowercase()
        shown = if (needle.isEmpty()) all else all.filter { it.label.lowercase().contains(needle) }
        adapter.notifyDataSetChanged()
    }

    /** Case « Tout le téléphone », en tête du choix des applis d'une règle. */
    private fun wholePhoneRow(root: LinearLayout): CheckBox {
        val line = row().apply { setPadding(0, dp(12), 0, dp(4)) }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply { text = "Tout le téléphone"; textSize = 16f; setTextColor(Ui.INK); typeface = Ui.BODY_BOLD })
        texts.addView(TextView(this).apply {
            text = "Toutes les applis ensemble, sauf téléphone, SMS, Réglages, horloge, clavier et applis toujours autorisées"
            textSize = 13f; setTextColor(Ui.MUTED)
        })
        line.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val box = CheckBox(this).apply { isChecked = allPhone }
        line.addView(box)
        line.setOnClickListener { box.toggle() }
        root.addView(line)
        return box
    }

    private fun updateCount() {
        if (allPhone) { count.text = "Toutes les applis comptent ensemble"; return }
        val n = selected.size
        count.text = if (n == 0) (if (pomo) "Aucune appli autorisée" else "Aucune appli sélectionnée") else "$n appli${if (n > 1) "s" else ""} sélectionnée${if (n > 1) "s" else ""}"
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder = (convertView?.tag as? Holder) ?: Holder()
            val app = shown[position]
            holder.icon.setImageDrawable(Apps.icon(this@AppsActivity, app.pkg))
            holder.name.text = app.label
            val other = elsewhere[app.pkg]
            holder.sub.text = if (other == null) "" else "Aussi dans : " + other.joinToString(", ")
            holder.sub.visibility = if (other == null) View.GONE else View.VISIBLE
            holder.box.setOnCheckedChangeListener(null)
            holder.box.isChecked = app.pkg in selected
            holder.box.setOnCheckedChangeListener { _, checked ->
                if (checked) selected += app.pkg else selected -= app.pkg
                updateCount()
            }
            holder.row.setOnClickListener { holder.box.toggle() }
            return holder.row
        }
    }

    private inner class Holder {
        val row: LinearLayout = row().apply { setPadding(0, dp(8), 0, dp(8)) }
        val icon = ImageView(this@AppsActivity)
        val name = TextView(this@AppsActivity).apply { textSize = 16f; setTextColor(Ui.INK); isSingleLine = true }
        val sub = TextView(this@AppsActivity).apply { textSize = 13f; setTextColor(Ui.MUTED); isSingleLine = true }
        val box = CheckBox(this@AppsActivity)

        init {
            row.addView(icon, LinearLayout.LayoutParams(dp(36), dp(36)))
            val texts = LinearLayout(this@AppsActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(name); addView(sub)
            }
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { leftMargin = dp(14) })
            row.addView(box)
            row.tag = this
        }
    }

    companion object {
        const val EXTRA_RULE = "rule"
        const val EXTRA_PICK = "pick"
        const val EXTRA_APPS = "apps"
        const val EXTRA_ALL = "all"
        const val EXTRA_POMO = "pomo"
        const val EXTRA_GROUP = "group"
    }
}
