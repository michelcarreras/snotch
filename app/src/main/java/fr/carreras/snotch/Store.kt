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

    // --- applis bloquées ---
    var blocked: Set<String>
        // Les Réglages sont écartés même s'ils avaient été cochés avec une ancienne version.
        get() = p.getStringSet("blocked", emptySet())!!.toSet() - Apps.settings(app)
        set(v) = p.edit().putStringSet("blocked", v).apply()

    // --- limite quotidienne (minutes cumulées sur les applis bloquées) ---
    var dailyLimitMin: Int
        get() = p.getInt("limit", 30)
        set(v) = p.edit().putInt("limit", v.coerceIn(0, 24 * 60)).apply()

    // --- plage horaire ---
    var scheduleOn: Boolean
        get() = p.getBoolean("sched_on", false)
        set(v) = p.edit().putBoolean("sched_on", v).apply()
    /** minutes depuis minuit */
    var scheduleStart: Int
        get() = p.getInt("sched_start", 22 * 60)
        set(v) = p.edit().putInt("sched_start", v).apply()
    var scheduleEnd: Int
        get() = p.getInt("sched_end", 7 * 60)
        set(v) = p.edit().putInt("sched_end", v).apply()
    /** bit 0 = lundi ... bit 6 = dimanche */
    var scheduleDays: Int
        get() = p.getInt("sched_days", 0b1111111)
        set(v) = p.edit().putInt("sched_days", v).apply()

    // --- session de concentration ---
    var focusUntil: Long
        get() = p.getLong("focus_until", 0)
        set(v) = p.edit().putLong("focus_until", v).apply()

    // --- passe-droits temporaires ("ouvrir quand même") ---
    fun passUntil(pkg: String): Long = p.getLong("pass_$pkg", 0)
    fun setPass(pkg: String, until: Long) = p.edit().putLong("pass_$pkg", until).apply()

    /** Nombre de fois où on a forcé un blocage aujourd'hui. */
    var cravedToday: Int
        get() = if (p.getString("craved_day", "") == today()) p.getInt("craved", 0) else 0
        set(v) = p.edit().putString("craved_day", today()).putInt("craved", v).apply()

    // --- groupe ---
    /** Serveur des groupes, hébergé par l'éditeur : l'utilisateur ne le saisit plus. */
    val serverUrl: String get() = SERVER_URL
    var myName: String
        get() = p.getString("name", "")!!
        set(v) = p.edit().putString("name", v.trim()).apply()
    var groupToken: String
        get() = p.getString("token", "")!!
        set(v) = p.edit().putString("token", v).apply()
    /** Dernier état du groupe reçu du serveur (JSON brut). */
    var groupStatus: String
        get() = p.getString("group_status", "")!!
        set(v) = p.edit().putString("group_status", v).apply()
    var lastSeenEvent: Long
        get() = p.getLong("last_event", 0)
        set(v) = p.edit().putLong("last_event", v).apply()
    var lastSync: Long
        get() = p.getLong("last_sync", 0)
        set(v) = p.edit().putLong("last_sync", v).apply()

    /** Vrai une fois l'autorisation des notifications demandée : on ne la redemande plus au lancement. */
    var notifAsked: Boolean
        get() = p.getBoolean("notif_asked", false)
        set(v) = p.edit().putBoolean("notif_asked", v).apply()

    var lastUpdateCheck: Long
        get() = p.getLong("last_update_check", 0)
        set(v) = p.edit().putLong("last_update_check", v).apply()

    val inGroup: Boolean get() = groupToken.isNotEmpty()

    fun leaveGroup() = p.edit()
        .remove("token").remove("group_status").remove("last_event").apply()

    companion object {
        const val SERVER_URL = "https://tarkalys.com/snotch/api.php"

        fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date())

        fun startOfDay(): Long = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        fun hhmm(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

        fun duration(ms: Long): String {
            val m = ms / 60000
            return if (m < 60) "$m min" else "${m / 60} h ${"%02d".format(m % 60)}"
        }
    }
}
