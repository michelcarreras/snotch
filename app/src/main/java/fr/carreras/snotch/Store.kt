package fr.carreras.snotch

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Tous les réglages de l'appli, rangés dans un seul SharedPreferences. */
class Store(context: Context) {
    private val app: Context = context.applicationContext
    private val p: SharedPreferences = app.getSharedPreferences("snotch", Context.MODE_PRIVATE)

    init { resetHour = p.getInt("reset_hour", 0) }

    // --- préférences ---
    /** false = tutoiement (par défaut), true = vouvoiement. */
    var formal: Boolean
        get() = p.getBoolean("formal", false)
        set(v) = p.edit().putBoolean("formal", v).apply()
    /** L'accueil du premier lancement a été fait (ou passé). */
    /** Dernier onglet ouvert de l'écran principal (0 = Mes applis, au premier lancement). */
    var lastTab: Int
        get() = p.getInt("lastTab", 0)
        set(v) = p.edit().putInt("lastTab", v).apply()

    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()
    /** 0 = automatique (système), 1 = clair, 2 = sombre. */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()
    /** Une concentration lancée ne peut plus être arrêtée avant la fin. */
    var strictFocus: Boolean
        get() = p.getBoolean("strict", false)
        set(v) = p.edit().putBoolean("strict", v).apply()
    /** Durée d'un contournement, en minutes. */
    var bypassMin: Int
        get() = p.getInt("bypass_min", 5)
        set(v) = p.edit().putInt("bypass_min", v.coerceIn(1, 30)).apply()
    /** Contournements autorisés par jour. 0 = sans limite. */
    var bypassMax: Int
        get() = p.getInt("bypass_max", 0)
        set(v) = p.edit().putInt("bypass_max", v.coerceIn(0, 50)).apply()
    val bypassLeft: Int? get() = if (bypassMax == 0) null else (bypassMax - cravedToday).coerceAtLeast(0)
    var pomoFocusMin: Int
        get() = p.getInt("pomo_focus", 25)
        set(v) = p.edit().putInt("pomo_focus", v.coerceIn(5, 120)).apply()
    var pomoBreakMin: Int
        get() = p.getInt("pomo_break", 5)
        set(v) = p.edit().putInt("pomo_break", v.coerceIn(1, 60)).apply()
    /** Fin du dernier pomodoro lancé : la pause commence à ce moment-là. */
    var pomoEnd: Long
        get() = p.getLong("pomo_end", 0)
        set(v) = p.edit().putLong("pomo_end", v).apply()
    /** Réglage : enchaîner concentration et pauses jusqu'à l'arrêt (sinon un seul pomodoro, sans pause). */
    var pomoChain: Boolean
        get() = p.getBoolean("pomo_chain", false)
        set(v) = p.edit().putBoolean("pomo_chain", v).apply()
    /** La session en cours enchaîne les pomodoros (réglage pris au lancement). */
    var pomoLoop: Boolean
        get() = p.getBoolean("pomo_loop", false)
        set(v) = p.edit().putBoolean("pomo_loop", v).apply()
    /** Début de la session de concentration en cours (sert à remplir le sablier). */
    var focusStart: Long
        get() = p.getLong("focus_start", 0)
        set(v) = p.edit().putLong("focus_start", v).apply()
    /** Pendant un pomodoro, le téléphone et les SMS restent utilisables. */
    var pomoCalls: Boolean
        get() = p.getBoolean("pomo_calls", true)
        set(v) = p.edit().putBoolean("pomo_calls", v).apply()
    /** Son de fin de concentration / de fin de pause : "" = alarme par défaut, "silent" = aucun, sinon une adresse. */
    var pomoSoundFocus: String
        get() = p.getString("pomo_sound_focus", "") ?: ""
        set(v) = p.edit().putString("pomo_sound_focus", v).apply()
    var pomoSoundBreak: String
        get() = p.getString("pomo_sound_break", "") ?: ""
        set(v) = p.edit().putString("pomo_sound_break", v).apply()
    /** Vibrer à la fin de la concentration et de la pause. */
    var pomoVibrate: Boolean
        get() = p.getBoolean("pomo_vibrate", true)
        set(v) = p.edit().putBoolean("pomo_vibrate", v).apply()
    /** Garde l'écran allumé pendant une session de concentration (écran Concentration au premier plan). */
    var pomoScreenOn: Boolean
        get() = p.getBoolean("pomo_screen_on", false)
        set(v) = p.edit().putBoolean("pomo_screen_on", v).apply()
    /** Applis toujours autorisées : ouvertes pendant un pomodoro et avec une règle « tout le téléphone ». */
    var alwaysAllowed: Set<String>
        get() = p.getStringSet("pomo_allowed", emptySet())!!.toSet()
        set(v) = p.edit().putStringSet("pomo_allowed", v).apply()
    /** Réglage Ne pas déranger d'avant le pomodoro, à remettre à la fin (-1 = rien à remettre). */
    var dndPrev: Int
        get() = p.getInt("dnd_prev", -1)
        set(v) = p.edit().putInt("dnd_prev", v).apply()
    /** On a déjà proposé d'autoriser Ne pas déranger. */
    var dndAsked: Boolean
        get() = p.getBoolean("dnd_asked", false)
        set(v) = p.edit().putBoolean("dnd_asked", v).apply()
    /** Heure de remise à zéro du compteur quotidien (0 = minuit). */
    var dayStartHour: Int
        get() = resetHour
        set(v) { resetHour = v.coerceIn(0, 12); p.edit().putInt("reset_hour", resetHour).apply() }
    /** On a déjà demandé l'autorisation des notifications (pour reconnaître un refus définitif). */
    var notifAsked: Boolean
        get() = p.getBoolean("notif_asked", false)
        set(v) = p.edit().putBoolean("notif_asked", v).apply()
    /** Bilan de la semaine en notification, le dimanche soir. */
    var weeklyReport: Boolean
        get() = p.getBoolean("weekly_report", true)
        set(v) = p.edit().putBoolean("weekly_report", v).apply()
    /** Jour (clé) du dernier bilan envoyé, pour ne pas l'envoyer deux fois. */
    var lastReportDay: String
        get() = p.getString("last_report", "")!!
        set(v) = p.edit().putString("last_report", v).apply()
    /** Historique par jour (JSON) : temps d'écran, craquages, jour tenu ou non. Voir [History]. */
    var history: String
        get() = p.getString("history", "{}")!!
        set(v) = p.edit().putString("history", v).apply()
    /** Premier jour suivi pour la série : on ne juge pas les jours d'avant l'installation. */
    var historySince: Long
        get() = p.getLong("history_since", 0)
        set(v) = p.edit().putLong("history_since", v).apply()
    var groupNotifs: Boolean
        get() = p.getBoolean("group_notifs", true)
        set(v) = p.edit().putBoolean("group_notifs", v).apply()

    // --- règles (une appli seule ou plusieurs applis ensemble) ---
    /**
     * Toutes les règles. Avant la 1.4 il n'y en avait qu'une, rangée dans « blocked », « limit »
     * et « sched_* » : elle devient la première règle au premier accès.
     */
    var rules: List<AppRule>
        get() {
            val raw = p.getString("rules", null) ?: return listOf(legacyRule()).also { rules = it }
            return AppRule.listFrom(raw)
        }
        set(v) = p.edit().putString("rules", AppRule.listTo(v)).apply()

    private fun legacyRule() = AppRule(
        id = AppRule.newId(),
        name = "Mes applis",
        apps = p.getStringSet("blocked", emptySet())!!.toMutableSet(),
        limitMin = p.getInt("limit", 30),
        schedOn = p.getBoolean("sched_on", false),
        schedStart = p.getInt("sched_start", 22 * 60),
        schedEnd = p.getInt("sched_end", 7 * 60),
        schedDays = p.getInt("sched_days", 0b1111111),
    )

    fun rule(id: String?): AppRule? = rules.firstOrNull { it.id == id }

    /** Remplace (ou ajoute) une règle, repérée par son id. */
    fun saveRule(r: AppRule) = synchronized(LOCK) {
        val list = rules.toMutableList()
        val i = list.indexOfFirst { it.id == r.id }
        if (i >= 0) list[i] = r else list += r
        rules = list
    }

    fun deleteRule(id: String) = synchronized(LOCK) { rules = rules.filter { it.id != id } }

    /** Les applis cochées dans les règles, toutes règles confondues (sans les règles « tout le téléphone »). */
    val blocked: Set<String>
        // Les Réglages sont écartés même s'ils avaient été cochés avec une ancienne version.
        get() = rules.flatMap { it.apps }.toSet() - Apps.settings(app)

    /** Applis de la première règle : c'est celle que règle l'accueil. */
    var mainApps: Set<String>
        get() = rules.firstOrNull()?.apps ?: emptySet()
        set(v) = editMain { it.apps = v.toMutableSet() }

    /** Limite de la première règle, en minutes (celle que règle l'accueil). */
    var dailyLimitMin: Int
        get() = rules.firstOrNull()?.limitMin?.coerceAtLeast(0) ?: 30
        set(v) = editMain { it.limitMin = v.coerceIn(0, 24 * 60) }

    private fun editMain(f: (AppRule) -> Unit) = synchronized(LOCK) {
        val list = rules.toMutableList()
        if (list.isEmpty()) list += legacyRule().apply { apps.clear() }
        f(list[0])
        rules = list
    }

    // --- session de concentration ---
    var focusUntil: Long
        get() = p.getLong("focus_until", 0)
        set(v) = p.edit().putLong("focus_until", v).apply()

    // --- pause (vacances, etc.) ---
    /** Fin de la pause en ms ; 0 = pas de pause ; [PAUSE_MANUAL] = jusqu'à ce que je la relance. */
    var pauseUntil: Long
        get() = p.getLong("pause_until", 0)
        set(v) = p.edit().putLong("pause_until", v).apply()

    val paused: Boolean get() = pauseUntil > System.currentTimeMillis()

    /** Périodes de pause passées et en cours, [début, fin] en ms : le temps d'écran de ces moments ne compte pas. */
    var pausePeriods: List<LongArray>
        get() = runCatching {
            val a = org.json.JSONArray(p.getString("pause_periods", "[]"))
            List(a.length()) { i -> a.getJSONArray(i).let { longArrayOf(it.getLong(0), it.getLong(1)) } }
        }.getOrDefault(emptyList())
        set(v) = p.edit().putString("pause_periods", org.json.JSONArray(v.map { org.json.JSONArray(listOf(it[0], it[1])) }).toString()).apply()

    /** Met en pause jusqu'à [until] (remplace la pause en cours, dont la fin devient maintenant). */
    fun startPause(until: Long) = synchronized(LOCK) {
        val now = System.currentTimeMillis()
        endPause()
        val old = pausePeriods.filter { it[1] > now - 90L * 86_400_000L }
        pausePeriods = old + longArrayOf(now, until)
        pauseUntil = until
        Usage.invalidate()
    }

    /** Reprend maintenant : la période de pause en cours s'arrête ici. */
    fun endPause() = synchronized(LOCK) {
        val now = System.currentTimeMillis()
        pausePeriods = pausePeriods.map { if (it[0] <= now && it[1] > now) longArrayOf(it[0], now) else it }
        pauseUntil = 0
        Usage.invalidate()
    }

    // --- passe-droits temporaires ("ouvrir quand même") ---
    fun passUntil(pkg: String): Long = p.getLong("pass_$pkg", 0)
    fun setPass(pkg: String, until: Long) = p.edit().putLong("pass_$pkg", until).apply()

    /** Nombre de fois où on a forcé un blocage aujourd'hui. */
    var cravedToday: Int
        get() = if (p.getString("craved_day", "") == today()) p.getInt("craved", 0) else 0
        set(v) = p.edit().putString("craved_day", today()).putInt("craved", v).apply()

    /** Craquages du jour sur des applis qui comptent dans ce groupe : c'est ce nombre que le groupe voit. */
    fun groupCraved(token: String): Int =
        if (p.getString("gcraved_day_$token", "") == today()) p.getInt("gcraved_$token", 0) else 0

    fun addGroupCraved(token: String) =
        p.edit().putString("gcraved_day_$token", today()).putInt("gcraved_$token", groupCraved(token) + 1).apply()

    // --- groupe ---
    /** Serveur des groupes, hébergé par l'éditeur : l'utilisateur ne le saisit plus. */
    val serverUrl: String get() = SERVER_URL
    var myName: String
        get() = p.getString("name", "")!!
        set(v) = p.edit().putString("name", v.trim()).apply()
    /**
     * Les groupes rejoints. Avant la 1.4 il n'y en avait qu'un (« token », « group_status »,
     * « last_event ») : il devient le premier de la liste au premier accès.
     */
    var groups: List<GroupRef>
        get() {
            val raw = p.getString("groups", null)
            if (raw != null) return GroupRef.listFrom(raw)
            val token = p.getString("token", "")!!
            val list = if (token.isEmpty()) emptyList()
            else listOf(GroupRef(token, p.getString("group_status", "")!!, p.getLong("last_event", 0)))
            p.edit().putString("groups", GroupRef.listTo(list))
                .remove("token").remove("group_status").remove("last_event").apply()
            return list
        }
        set(v) = p.edit().putString("groups", GroupRef.listTo(v)).apply()

    fun group(token: String?): GroupRef? = groups.firstOrNull { it.token == token }

    /** Modifie un groupe sous verrou (la synchro tourne en arrière-plan). */
    fun editGroup(token: String, f: (GroupRef) -> Unit) = synchronized(LOCK) {
        val list = groups
        list.firstOrNull { it.token == token }?.let { f(it); groups = list }
    }

    fun addGroup(g: GroupRef) = synchronized(LOCK) { groups = groups.filter { it.token != g.token } + g }

    fun leaveGroup(token: String) = synchronized(LOCK) { groups = groups.filter { it.token != token } }

    var lastSync: Long
        get() = p.getLong("last_sync", 0)
        set(v) = p.edit().putLong("last_sync", v).apply()

    /** Dernière version du Play Store pour laquelle le pop-up a été montré. */
    var promptedUpdate: Int
        get() = p.getInt("prompted_update", 0)
        set(v) = p.edit().putInt("prompted_update", v).apply()

    var lastUpdateCheck: Long
        get() = p.getLong("last_update_check", 0)
        set(v) = p.edit().putLong("last_update_check", v).apply()

    val inGroup: Boolean get() = groups.isNotEmpty()

    companion object {
        const val PAUSE_MANUAL = Long.MAX_VALUE

        const val SERVER_URL = "https://tarkalys.com/snotch/api.php"
        private val LOCK = Any()

        /** Heure de remise à zéro du jour (réglage), lue au premier Store créé. */
        @Volatile var resetHour = 0

        fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE)
            .format(Date(System.currentTimeMillis() - resetHour * 3_600_000L))

        /** Clé « aaaa-mm-jj » du jour qui commence à cet instant (début de journée, remise à zéro comprise). */
        fun dayKey(start: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE)
            .format(Date(start + 6 * 3_600_000L - resetHour * 3_600_000L))

        fun startOfDay(): Long = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, -resetHour)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.HOUR_OF_DAY, resetHour)
        }.timeInMillis

        fun hhmm(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

        fun duration(ms: Long): String {
            val m = ms / 60000
            return if (m < 60) "$m min" else "${m / 60} h ${"%02d".format(m % 60)}"
        }
    }
}
