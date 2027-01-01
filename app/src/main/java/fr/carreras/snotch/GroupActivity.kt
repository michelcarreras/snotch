package fr.carreras.snotch

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Avec [EXTRA_TOKEN] : un groupe, ses règles, ses membres et son activité.
 * Avec [EXTRA_MODE] : le formulaire pour créer un groupe, ou pour en rejoindre un.
 * La liste des groupes est dans l'onglet Groupes de l'écran principal.
 */
class GroupActivity : Activity() {

    private lateinit var store: Store
    private var busy = false
    /** Groupe affiché, null = formulaire. */
    private var token: String? = null
    /** Règles du groupe en cours de modification (null = affichage). */
    private var editing: JSONObject? = null
    private val mode get() = intent.getStringExtra(EXTRA_MODE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        token = (savedInstanceState?.getString(EXTRA_TOKEN) ?: intent.getStringExtra(EXTRA_TOKEN))?.takeIf { store.group(it) != null }
        handleBack { if (editing != null) { editing = null; render() } else finish() }
        render()
        if (store.inGroup) refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_TOKEN, token)
    }

    override fun onResume() {
        super.onResume()
        // Retour des réglages de notifications : la mention « alertes coupées » se met à jour.
        // Sur un formulaire, redessiner effacerait ce qui est déjà saisi.
        if (editing == null && token != null) render()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notif.onResult(this, requestCode, grantResults)
        if (!isFinishing && editing == null && token != null) render()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            editing != null -> { editing = null; render() }
            else -> super.onBackPressed()
        }
    }

    private fun render() {
        val g = store.group(token)
        when {
            g == null && mode == MODE_CREATE -> renderCreate()
            g == null && mode == MODE_JOIN -> renderJoin()
            // Groupe quitté entre-temps (vieille notification) : retour à la liste.
            g == null -> {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_GROUP)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
            }
            editing != null -> renderEdit(g)
            else -> renderGroup(g)
        }
    }

    // ---------- créer ou rejoindre ----------

    private fun renderCreate() {
        val col = page("Créer un groupe")
        col.label(tv("Ton prénom", "Votre prénom"), 10)
        val name = col.field("Prénom", store.myName)
        col.label("Nom du groupe")
        val gName = col.field("Ex. La famille")

        val rules = JSONObject().put("limit_min", 120).put("per_member", 0).put("sched_on", 0)
            .put("sched_start", 22 * 60).put("sched_end", 7 * 60).put("sched_days", 0b1111111).put("sched_times", "")
        rulesEditor(col, rules)
        col.text("Tout membre pourra changer ces règles ensuite.", 14f, Ui.MUTED, top = 14)
        col.wideButton("Créer", primary = true, top = 24) {
            if (blocksNothing(rules) || !saveIdentity(name.text.toString())) return@wideButton
            val body = JSONObject(rules.toString()).put("action", "create").put("name", store.myName)
                .put("group_name", gName.text.toString().ifBlank { "Mon groupe" })
            askConsent { joinWith(body) }
        }
    }

    private fun renderJoin() {
        val col = page("Rejoindre un groupe")
        col.label(tv("Ton prénom", "Votre prénom"), 10)
        val name = col.field("Prénom", store.myName)
        col.label("Code d'invitation")
        col.text(tv("Demande-le à un membre du groupe. Il reste valable 12 h.",
            "Demandez-le à un membre du groupe. Il reste valable 12 h."), 14f, Ui.MUTED, top = 6)
        val code = col.field("6 caractères")
        col.wideButton("Rejoindre", primary = true, top = 24) {
            if (!saveIdentity(name.text.toString())) return@wideButton
            val c = code.text.toString().trim().uppercase()
            if (c.length < 4) { toast(tv("Entre le code donné par un membre du groupe.", "Entrez le code donné par un membre du groupe.")); return@wideButton }
            askConsent { joinWith(JSONObject().put("action", "join").put("name", store.myName).put("code", c)) }
        }
    }

    /** Les règles d'un groupe, à la création comme à la modification. Écrit dans [e] au fil des choix. */
    private fun rulesEditor(col: LinearLayout, e: JSONObject) {
        col.label("Quand bloquer ?")
        col.text("Sur les applis que chaque membre choisit de faire compter.", 14f, Ui.MUTED, top = 6)
        val initial = Schedule(e.optInt("sched_on") != 0, e.optInt("sched_start", 22 * 60),
            e.optInt("sched_end", 7 * 60), e.optInt("sched_days", 0b1111111), e.optString("sched_times"))
        val share: LinearLayout.() -> Unit = {
            label("Le temps par jour est", 18)
            shareChoice(this, e.optInt("per_member") != 0) { e.put("per_member", if (it) 1 else 0) }
        }
        whenEditor(col, e.optInt("limit_min", 120), initial, defaultMin = 120, underLimit = share) { limit, s ->
            e.put("limit_min", limit).put("sched_on", if (s.on) 1 else 0).put("sched_start", s.start)
                .put("sched_end", s.end).put("sched_days", s.days).put("sched_times", s.times)
        }
    }

    /** Ni temps par jour ni plage : le groupe ne bloquerait rien. */
    private fun blocksNothing(e: JSONObject): Boolean {
        if (e.optInt("limit_min") >= 0 || e.optInt("sched_on") != 0) return false
        toast(tv("Choisis quand bloquer : toujours, après un temps par jour ou à certaines heures.",
            "Choisissez quand bloquer : toujours, après un temps par jour ou à certaines heures."))
        return true
    }

    private fun saveIdentity(name: String): Boolean {
        if (name.isBlank()) { toast(tv("Indique ton prénom.", "Indiquez votre prénom.")); return false }
        store.myName = name
        return true
    }

    /** Dit ce qui va partir vers le serveur, avant le premier envoi. */
    private fun askConsent(accepted: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle("Ce que le groupe recevra")
            .setMessage(
                tv(
                    "Snotch enverra au serveur de Snotch :\n\n" +
                        "• ton prénom, et le nom du groupe et ses règles si tu le crées ou les modifies ;\n" +
                        "• le nom des applis que tu fais compter dans le groupe, et leurs icônes, pour que les autres sachent ce que tu limites ;\n" +
                        "• chaque jour, ton temps total sur ces applis et le nombre de fois où tu as forcé un blocage.\n\n" +
                        "Jamais le temps passé sur une appli en particulier.\n\n" +
                        "L'envoi continue en arrière-plan tant que tu restes dans le groupe. " +
                        "Les autres membres et l'éditeur de Snotch qui héberge le serveur voient ces informations.",
                    "Snotch enverra au serveur de Snotch :\n\n" +
                        "• votre prénom, et le nom du groupe et ses règles si vous le créez ou les modifiez ;\n" +
                        "• le nom des applications que vous faites compter dans le groupe, et leurs icônes, pour que les autres sachent ce que vous limitez ;\n" +
                        "• chaque jour, votre temps total sur ces applications et le nombre de fois où vous avez forcé un blocage.\n\n" +
                        "Jamais le temps passé sur une application en particulier.\n\n" +
                        "L'envoi continue en arrière-plan tant que vous restez dans le groupe. " +
                        "Les autres membres et l'éditeur de Snotch qui héberge le serveur voient ces informations."
                )
            )
            .setPositiveButton("Accepter") { _, _ -> accepted() }
            .setNegativeButton("Refuser", null)
            .show()
    }

    private fun joinWith(body: JSONObject) {
        if (busy) return
        busy = true
        Group.async(store.serverUrl, body) { r, err ->
            busy = false
            if (r == null) { toast("Échec : $err"); return@async }
            val t = r.getString("token")
            r.remove("token")
            r.put("day", Store.today())
            val joined = r.optJSONObject("group")?.optString("code")
            if (store.groups.any { it.code == joined }) {
                // Déjà membre : on retire aussitôt le doublon créé sur le serveur.
                Group.async(store.serverUrl, JSONObject().put("action", "leave").put("token", t)) { _, _ -> }
                toast(tv("Tu es déjà dans ce groupe.", "Vous êtes déjà dans ce groupe."))
                return@async
            }
            store.addGroup(GroupRef(t, r.toString(), 0))
            warnOldServer(body, r)
            token = t
            // Alertes du groupe (« X a craqué ») : demandées ici, au moment où elles servent.
            Notif.ask(this)
            refresh()
        }
    }

    /** Récupère les icônes des applis des autres membres, puis redessine l'écran si certaines sont arrivées. */
    private fun fetchIcons(g: GroupRef, labels: List<String>) {
        GroupIcons.fetch(this, store, g.token, labels) { got ->
            if (got && !isFinishing && !isDestroyed && editing == null) render()
        }
    }

    /** Le serveur n'a pas encore les fichiers à jour : il a ignoré « même limite pour chacun ». */
    private fun warnOldServer(sent: JSONObject, got: JSONObject) {
        if (sent.optInt("per_member") == 1 && got.optJSONObject("group")?.has("per_member") != true)
            toast("Le serveur n'est pas à jour : la limite reste un temps commun pour l'instant.")
        if (sent.optInt("limit_min") < 0 && (got.optJSONObject("group")?.optInt("limit_min") ?: -1) >= 0)
            toast("Le serveur n'est pas à jour : il a gardé une limite par jour.")
        if (sent.optString("sched_times").isNotEmpty() && got.optJSONObject("group")?.has("sched_times") != true)
            toast("Le serveur n'est pas à jour : il n'a pas gardé les horaires par jour.")
    }

    /** Une limite à partager, ou la même pour chacun. */
    private fun shareChoice(col: LinearLayout, each: Boolean, changed: (Boolean) -> Unit) {
        val help = TextView(this).apply { textSize = 14f; setTextColor(Ui.MUTED) }
        lateinit var b: List<android.widget.Button>
        fun paint(e: Boolean) {
            style(b[0], !e); style(b[1], e)
            help.text = if (e) "Chacun a son propre temps : si quelqu'un dépasse, les autres ne sont pas bloqués."
                else "Un seul temps à partager : quand il est écoulé, tout le monde est bloqué."
        }
        b = col.buttonRow("Temps commun" to { changed(false); paint(false) }, "Pareil pour chacun" to { changed(true); paint(true) }, top = 8)
        col.addView(help, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        paint(each)
    }

    // ---------- dans un groupe ----------

    private fun refresh() {
        Group.sync(this) { if (!isFinishing && editing == null && token != null) render() }
    }

    private fun renderGroup(ref: GroupRef) {
        val col = page(ref.name)
        val st = ref.st
        val g = st?.optJSONObject("group")
        if (st == null || g == null) {
            col.text("Connexion au serveur…", 15f, Ui.MUTED, top = 8)
            col.wideButton("Réessayer") { refresh() }
            leaveButton(col, ref)
            return
        }

        val limit = g.optInt("limit_min")
        val each = ref.perMember
        val members = st.optJSONArray("members")
        var total = 0
        if (members != null) for (i in 0 until members.length()) {
            val m = members.getJSONObject(i)
            // Même limite pour chacun : seul mon temps compte pour moi.
            if (!each || m.optString("id") == st.optString("me")) total += m.optInt("minutes")
        }
        // Sans temps par jour (plage seule), il n'y a rien à décompter.
        if (limit >= 0) {
            col.label(if (each) tv("Ton temps restant", "Votre temps restant") else "Temps restant pour le groupe", 22)
            val left = (limit - total).coerceAtLeast(0)
            col.text(Store.duration(left * 60_000L), 48f, if (left == 0) Ui.ACCENT else Ui.INK, Ui.DISPLAY, 2)
            col.bar(if (limit == 0) 1f else total.toFloat() / limit, 6)
            col.text("$total min utilisées sur $limit.", 15f, Ui.MUTED, top = 8)
        }

        col.label("Membres")
        MemberBars.add(col, st, limit, maxIcons = 10, missing = { fetchIcons(ref, it) }) { m, mine ->
            val n = m.optInt("craved")
            val craved = if (n > 0) "$n craquage${if (n > 1) "s" else ""}" else null
            val scope = memberScope(m, mine)
            // Les icônes montrent les applis ; le texte reste pour les noms que cet appareil ne connaît pas.
            listOfNotNull(craved, scope).joinToString(" · ").ifEmpty { null }
        }

        // Seul le membre le plus ancien peut retirer quelqu'un (le serveur le vérifie).
        if (st.optBoolean("admin") && members != null && members.length() > 1) {
            col.wideButton("Retirer un membre") { chooseMember(ref, members, st.optString("me")) }
        }

        col.label("Règles du groupe")
        val lines = mutableListOf(
            when {
                limit == 0 -> "Applis toujours bloquées"
                limit < 0 -> "Pas de temps limité par jour"
                each -> "Même limite pour chacun : ${Store.duration(limit * 60_000L)} par jour"
                else -> "Temps commun : ${Store.duration(limit * 60_000L)} par jour"
            }
        )
        if (limit != 0) lines += if (ref.schedule.on) "Plage bloquée ${ref.schedule.describe()}" else "Pas de plage horaire"
        col.text(lines.joinToString("\n"), 16f, top = 8)
        col.text(tv("Elles s'appliquent aux applis que tu fais compter ci-dessous, en plus de tes propres règles : la plus stricte bloque. Tout membre peut les modifier, le groupe est prévenu.",
            "Elles s'appliquent aux applications que vous faites compter ci-dessous, en plus de vos propres règles : la plus stricte bloque. Tout membre peut les modifier, le groupe est prévenu."), 14f, Ui.MUTED, top = 6)
        col.wideButton("Modifier les règles du groupe") {
            editing = JSONObject(g.toString())
            render()
        }

        scopeSection(col, ref)

        inviteSection(col, ref)

        if (!Notif.allowed(this)) {
            col.text(tv("Les alertes du groupe sont coupées : tu ne sauras pas quand quelqu'un craque.",
                "Les alertes du groupe sont coupées : vous ne saurez pas quand quelqu'un craque."), 15f, Ui.MUTED, top = 18)
            col.wideButton("Activer les alertes", top = 8) { Notif.openSettings(this) }
        }

        col.label("Activité")
        val events = st.optJSONArray("events")
        if (events == null || events.length() == 0) {
            col.text("Rien à signaler. Personne n'a craqué.", 15f, Ui.MUTED, top = 8)
        } else {
            val fmt = SimpleDateFormat("EEE HH:mm", Locale.FRANCE)
            for (i in 0 until events.length()) {
                val e = events.getJSONObject(i)
                val at = fmt.format(Date(e.optLong("at") * 1000))
                col.text("${e.optString("name")} ${e.optString("text")}", 15f, top = 8)
                col.text(at, 13f, Ui.MUTED)
            }
        }

        col.rule(26)
        col.wideButton("Actualiser", top = 16) { refresh() }
        leaveButton(col, ref)
    }

    private fun chooseMember(ref: GroupRef, members: JSONArray, me: String) {
        val others = (0 until members.length()).map { members.getJSONObject(it) }.filter { it.optString("id") != me }
        AlertDialog.Builder(this)
            .setTitle("Retirer qui ?")
            .setItems(others.map { it.optString("name") }.toTypedArray()) { _, i ->
                AlertDialog.Builder(this)
                    .setMessage("Retirer ${others[i].optString("name")} du groupe ${ref.name} ? Le code d'invitation en cours ne marchera plus.")
                    .setPositiveButton("Retirer") { _, _ -> kick(ref, others[i].optString("id")) }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun kick(ref: GroupRef, member: String) {
        if (busy) return
        busy = true
        val body = JSONObject().put("action", "kick").put("token", ref.token).put("member", member).put("day", Store.today())
        Group.async(store.serverUrl, body) { r, err ->
            busy = false
            if (r == null) { toast("Échec : $err"); return@async }
            Group.keep(this, store, ref.token, r, named = false)
            if (!isFinishing && !isDestroyed) render()
        }
    }

    // ---------- modifier les règles du groupe ----------

    private fun renderEdit(ref: GroupRef) {
        val e = editing ?: return
        val col = page("Règles de ${ref.name}", onBack = { editing = null; render() })
        rulesEditor(col, e)

        col.wideButton("Enregistrer", primary = true, top = 28) { saveRules(ref, e) }
        col.wideButton("Annuler", top = 10) { editing = null; render() }
    }

    private fun saveRules(ref: GroupRef, e: JSONObject) {
        if (busy || blocksNothing(e)) return
        busy = true
        val body = JSONObject().put("action", "rules").put("token", ref.token).put("day", Store.today())
        for (k in listOf("limit_min", "per_member", "sched_on", "sched_start", "sched_end", "sched_days", "sched_times")) body.put(k, e.opt(k) ?: "")
        Group.async(store.serverUrl, body) { r, err ->
            busy = false
            if (r == null) { toast("Échec : $err"); return@async }
            Group.keep(this, store, ref.token, r, named = false)
            warnOldServer(body, r)
            editing = null
            if (!isFinishing && !isDestroyed) render()
        }
    }

    // ---------- les applis que je fais compter ----------

    /** Mon choix pour ce groupe, et de quoi le changer. Les autres membres le voient. */
    private fun scopeSection(col: LinearLayout, ref: GroupRef) {
        col.label(tv("Tes applis qui comptent", "Vos applications qui comptent"))
        val labels = Rules.groupLabels(this, store, ref)
        val line = when (ref.scope) {
            GroupRef.SCOPE_ALL -> tv("Tout ton téléphone, sauf l'accueil, les Réglages, l'horloge, le téléphone et les SMS.",
                "Tout votre téléphone, sauf l'accueil, les Réglages, l'horloge, le téléphone et les SMS.")
            GroupRef.SCOPE_SOME -> if (labels.isEmpty()) "Aucune appli choisie." else labels.joinToString(", ")
            else -> tv("Tes applis surveillées", "Vos applications surveillées") + " : " +
                (if (labels.isEmpty()) "aucune pour l'instant." else labels.joinToString(", "))
        }
        col.text(line, 16f, top = 8)
        col.text(tv("Chacun choisit les siennes. Le groupe voit ce que tu as choisi, pas le temps passé sur chaque appli.",
            "Chacun choisit les siennes. Le groupe voit ce que vous avez choisi, pas le temps passé sur chaque application."), 14f, Ui.MUTED, top = 6)
        col.wideButton("Changer", top = 10) { chooseScope(ref) }
    }

    private fun chooseScope(ref: GroupRef) {
        val options = arrayOf(
            tv("Mes applis surveillées", "Mes applications surveillées"),
            "Tout le téléphone",
            "Choisir des applis…",
        )
        val current = when (ref.scope) { GroupRef.SCOPE_ALL -> 1; GroupRef.SCOPE_SOME -> 2; else -> 0 }
        AlertDialog.Builder(this)
            .setTitle(tv("Quelles applis comptent pour toi ?", "Quelles applications comptent pour vous ?"))
            .setSingleChoiceItems(options, current) { d, which ->
                d.dismiss()
                when (which) {
                    0 -> setScope(ref, GroupRef.SCOPE_WATCHED)
                    1 -> setScope(ref, GroupRef.SCOPE_ALL)
                    else -> startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_GROUP, ref.token))
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun setScope(ref: GroupRef, scope: String) {
        store.editGroup(ref.token) { it.scope = scope }
        render()
        Group.pushScope(this, ref.token) { err ->
            if (err != null) toast(tv("Choix gardé sur ton téléphone, mais pas encore envoyé au groupe : $err",
                "Choix gardé sur votre téléphone, mais pas encore envoyé au groupe : $err"))
            if (!isFinishing && !isDestroyed && editing == null) render()
        }
    }

    /** Ce qu'un membre a choisi de limiter. null pour une ancienne version de Snotch, qui ne le dit pas. */
    private fun memberScope(m: JSONObject, me: Boolean): String? {
        val a = m.optJSONArray("apps")
        val apps = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }
        val list = if (apps.isEmpty()) "aucune appli" else apps.joinToString(", ")
        return when (m.optString("scope")) {
            GroupRef.SCOPE_ALL -> if (me) tv("Tout ton téléphone", "Tout votre téléphone") else "Tout son téléphone"
            GroupRef.SCOPE_SOME -> list.replaceFirstChar { it.uppercase() }
            GroupRef.SCOPE_WATCHED -> (if (me) tv("Tes applis surveillées", "Vos applications surveillées") else "Ses applis surveillées") + " : $list"
            else -> null
        }
    }

    private fun leaveButton(col: LinearLayout, ref: GroupRef) {
        col.wideButton("Quitter le groupe", top = 10) {
            AlertDialog.Builder(this)
                .setMessage(tv("Quitter le groupe ${ref.name} ? Ses règles ne s'appliqueront plus à toi.",
                    "Quitter le groupe ${ref.name} ? Ses règles ne s'appliqueront plus à vous."))
                .setPositiveButton("Quitter") { _, _ -> leave(ref) }
                .setNegativeButton("Annuler", null)
                .show()
        }
    }

    /** On n'oublie le groupe que si le serveur a bien retiré le membre, sauf choix contraire. */
    private fun leave(ref: GroupRef) {
        if (busy) return
        busy = true
        val body = JSONObject().put("action", "leave").put("token", ref.token)
        Group.async(store.serverUrl, body) { r, err ->
            busy = false
            if (r != null || err == Group.NOT_A_MEMBER || err == Group.REMOVED) {
                forget(ref)
            } else if (!isFinishing && !isDestroyed) {
                AlertDialog.Builder(this)
                    .setMessage(tv("Le serveur n'a pas répondu ($err). Si tu quittes quand même, tu resteras dans la liste du groupe.", "Le serveur n'a pas répondu ($err). Si vous quittez quand même, vous resterez dans la liste du groupe."))
                    .setPositiveButton("Quitter quand même") { _, _ -> forget(ref) }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
        }
    }

    private fun forget(ref: GroupRef) {
        store.leaveGroup(ref.token)
        token = null
        if (!isFinishing && !isDestroyed) finish()
    }

    /**
     * Code d'invitation : seule façon d'entrer dans le groupe. Valable 12 h ; tout membre peut en
     * créer un nouveau, qui remplace l'ancien.
     */
    private fun inviteSection(col: LinearLayout, ref: GroupRef) {
        col.label("Inviter quelqu'un")
        val until = ref.inviteUntil
        if (ref.invite.isNotEmpty() && until > System.currentTimeMillis()) {
            col.text(ref.invite, 32f, Ui.INK, Ui.DISPLAY, 6).apply { letterSpacing = 0.12f }
            col.text("Valable jusqu'au ${untilText(until)}. Un nouveau code remplace celui-ci.", 14f, Ui.MUTED, top = 2)
            col.buttonRow(
                "Partager" to { share(ref.invite, until) },
                "Nouveau code" to { newInvite(ref) },
                top = 10
            )
        } else {
            col.text(tv("Pour faire entrer quelqu'un, crée un code. Il reste valable 12 h.",
                "Pour faire entrer quelqu'un, créez un code. Il reste valable 12 h."), 14f, Ui.MUTED, top = 6)
            col.wideButton("Créer un code d'invitation", top = 10) { newInvite(ref) }
        }
    }

    private fun untilText(ms: Long) = SimpleDateFormat("EEEE d MMMM 'à' HH:mm", Locale.FRANCE).format(Date(ms))

    private fun newInvite(ref: GroupRef) {
        if (busy) return
        busy = true
        Group.async(store.serverUrl, JSONObject().put("action", "invite").put("token", ref.token).put("day", Store.today())) { r, err ->
            busy = false
            if (r == null) { toast("Échec : $err"); return@async }
            Group.keep(this, store, ref.token, r, named = false)
            if (!isFinishing && !isDestroyed) render()
        }
    }

    private fun share(code: String, until: Long) {
        val text = tv("Rejoins mon groupe sur Snotch. Code : $code (valable jusqu'au ${untilText(until)}).",
            "Rejoignez mon groupe sur Snotch. Code : $code (valable jusqu'au ${untilText(until)}).")
        startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            "Inviter"
        ))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    companion object {
        const val EXTRA_TOKEN = "token"
        const val EXTRA_MODE = "mode"
        const val MODE_CREATE = "create"
        const val MODE_JOIN = "join"
    }
}
