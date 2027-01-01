package fr.carreras.snotch

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Plage horaire : minutes depuis minuit, jours en bits (bit 0 = lundi ... bit 6 = dimanche).
 * [times] est vide quand tous les jours cochés ont les mêmes heures ([start], [end]). Sinon il donne
 * celles de chaque jour, « début-fin » de lundi à dimanche ; [start] et [end] gardent alors les heures
 * les plus fréquentes, pour les versions qui ne connaissent pas les horaires par jour.
 */
data class Schedule(val on: Boolean, val start: Int, val end: Int, val days: Int, val times: String = "") {

    /** Début et fin de chaque jour, lundi en premier. */
    fun hours(): List<Pair<Int, Int>> {
        val list = times.split(",").mapNotNull { t ->
            val p = t.split("-").mapNotNull { it.toIntOrNull()?.takeIf { m -> m in 0 until 24 * 60 } }
            if (p.size == 2) p[0] to p[1] else null
        }
        return if (list.size == 7) list else List(7) { start to end }
    }

    fun active(now: Calendar = Calendar.getInstance()): Boolean {
        if (!on) return false
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        // Calendar : dimanche = 1 ... samedi = 7  →  lundi = 0 ... dimanche = 6
        val day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val hours = hours()
        fun checked(d: Int) = days and (1 shl d) != 0
        if (checked(day)) {
            val (from, to) = hours[day]
            // Début et fin à la même heure : toute la journée.
            if (from == to) return true
            if (from < to && minutes in from until to) return true
            if (from > to && minutes >= from) return true
        }
        // Plage qui passe minuit : la partie après minuit appartient à la veille.
        val yesterday = (day + 6) % 7
        val (from, to) = hours[yesterday]
        return checked(yesterday) && from > to && minutes < to
    }

    /**
     * « de 09:00 à 17:00 en semaine ». Pour une plage qui passe minuit, les jours cochés sont les soirs
     * où elle commence : on dit donc de quel soir à quel matin, sinon « en semaine » ne veut rien dire.
     */
    fun describe(): String {
        val names = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
        val short = listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim")
        val picked = short.filterIndexed { i, _ -> days and (1 shl i) != 0 }
        if (times.isNotEmpty()) {
            val hours = hours()
            return (0..6).filter { days and (1 shl it) != 0 }.groupBy { hours[it] }.entries.joinToString(" ; ") { (h, d) ->
                val (from, to) = h
                d.joinToString(", ") { short[it] } + when {
                    from == to -> " toute la journée"
                    from < to -> " de ${Store.hhmm(from)} à ${Store.hhmm(to)}"
                    else -> " de ${Store.hhmm(from)} au lendemain ${Store.hhmm(to)}"
                }
            }.ifEmpty { "aucun jour coché" }
        }
        if (start == end) return "toute la journée" + when (days) {
            0b1111111 -> ""
            0 -> " (aucun jour coché)"
            else -> " (" + picked.joinToString(", ") + ")"
        }
        if (start < end) {
            val base = "de ${Store.hhmm(start)} à ${Store.hhmm(end)}"
            return when (days) {
                0 -> "$base (aucun jour coché)"
                0b1111111 -> base
                0b0011111 -> "$base en semaine"
                0b1100000 -> "$base le week-end"
                else -> "$base (" + picked.joinToString(", ") + ")"
            }
        }
        val night = "de ${Store.hhmm(start)} au lendemain ${Store.hhmm(end)}"
        // Jours cochés qui se suivent, même à cheval sur le dimanche : « du vendredi soir au lundi matin ».
        fun picks(d: Int) = days and (1 shl ((d + 7) % 7)) != 0
        val starts = (0..6).filter { picks(it) && !picks(it - 1) }
        return when {
            days == 0b1111111 -> "chaque nuit, $night"
            days == 0 -> "$night (aucun jour coché)"
            starts.size == 1 -> {
                val first = starts[0]
                var n = 0
                while (n < 7 && picks(first + n)) n++
                if (n == 1) "$night, le ${names[first]} soir"
                else "$night, du ${names[first]} soir au ${names[(first + n) % 7]} matin"
            }
            else -> "$night, les soirs : " + picked.joinToString(", ")
        }
    }

    companion object {
        /** Construit la plage à partir des heures de chaque jour ; [Schedule.times] reste vide si elles sont communes. */
        fun of(on: Boolean, days: Int, hours: List<Pair<Int, Int>>): Schedule {
            val checked = hours.filterIndexed { i, _ -> days and (1 shl i) != 0 }.ifEmpty { hours }
            val common = checked.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
            val times = if (checked.all { it == common }) "" else
                hours.mapIndexed { i, h -> if (days and (1 shl i) != 0) h else common }
                    .joinToString(",") { "${it.first}-${it.second}" }
            return Schedule(on, common.first, common.second, days, times)
        }
    }
}

/**
 * Une règle perso : une appli seule ou plusieurs applis ensemble, avec une limite par jour
 * (cumulée sur ses applis) et une plage horaire.
 */
class AppRule(
    val id: String,
    var name: String,
    var apps: MutableSet<String>,
    /** Minutes par jour, cumulées sur les applis de la règle. -1 = pas de limite, 0 = bloquées toute la journée. */
    var limitMin: Int,
    var schedOn: Boolean,
    var schedStart: Int,
    var schedEnd: Int,
    var schedDays: Int,
    /** Toute la règle vaut pour tout le téléphone (sauf téléphone, SMS et l'indispensable) : [apps] est ignoré. */
    var allPhone: Boolean = false,
    /** Heures par jour quand elles diffèrent, voir [Schedule.times]. */
    var schedTimes: String = "",
) {
    val schedule get() = Schedule(schedOn, schedStart, schedEnd, schedDays, schedTimes)
    val hasLimit get() = limitMin >= 0
    /** La règle porte sur au moins une appli. */
    val hasApps get() = allPhone || apps.isNotEmpty()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("apps", JSONArray(apps.toList()))
        .put("limit", limitMin).put("sched_on", schedOn).put("sched_start", schedStart)
        .put("sched_end", schedEnd).put("sched_days", schedDays).put("all", allPhone)
        .put("sched_times", schedTimes)

    companion object {
        fun newId() = "r" + System.currentTimeMillis().toString(36) + (0..999).random()

        fun blank() = AppRule(newId(), "", mutableSetOf(), 30, false, 22 * 60, 7 * 60, 0b1111111)

        fun fromJson(o: JSONObject): AppRule {
            val a = o.optJSONArray("apps") ?: JSONArray()
            return AppRule(
                o.optString("id").ifEmpty { newId() },
                o.optString("name"),
                (0 until a.length()).map { a.getString(it) }.toMutableSet(),
                o.optInt("limit", 30),
                o.optBoolean("sched_on", false),
                o.optInt("sched_start", 22 * 60),
                o.optInt("sched_end", 7 * 60),
                o.optInt("sched_days", 0b1111111),
                o.optBoolean("all", false),
                o.optString("sched_times"),
            )
        }

        fun listFrom(raw: String): List<AppRule> = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        fun listTo(list: List<AppRule>): String = JSONArray(list.map { it.toJson() }).toString()
    }
}

/**
 * Un groupe rejoint : le jeton de membre, le dernier état reçu du serveur (JSON brut), et les
 * applis que je fais compter dans ce groupe. Chaque membre choisit les siennes.
 */
class GroupRef(
    val token: String,
    var status: String,
    var lastEvent: Long,
    /** [SCOPE_WATCHED] : mes applis surveillées ; [SCOPE_ALL] : tout le téléphone ; [SCOPE_SOME] : [apps]. */
    var scope: String = SCOPE_WATCHED,
    var apps: MutableSet<String> = mutableSetOf(),
) {

    /** Dernier état reçu, ou null tant que le serveur n'a pas répondu. */
    val st: JSONObject? get() = runCatching { JSONObject(status) }.getOrNull()
    private val g: JSONObject? get() = st?.optJSONObject("group")

    val name: String get() = g?.optString("name")?.ifEmpty { null } ?: "Groupe"
    val code: String get() = g?.optString("code") ?: ""
    val limitMin: Int get() = g?.optInt("limit_min", -1) ?: -1
    /** La limite vaut pour chaque membre, au lieu d'un temps commun à tout le groupe. */
    val perMember: Boolean get() = (g?.optInt("per_member") ?: 0) != 0
    val schedule: Schedule get() = Schedule(
        (g?.optInt("sched_on") ?: 0) != 0,
        g?.optInt("sched_start", 22 * 60) ?: (22 * 60),
        g?.optInt("sched_end", 7 * 60) ?: (7 * 60),
        g?.optInt("sched_days", 0b1111111) ?: 0b1111111,
        g?.optString("sched_times") ?: "",
    )
    /** Code d'invitation en cours, vide s'il n'y en a pas ou s'il a expiré. */
    val invite: String get() = g?.optString("invite") ?: ""
    /** Fin de validité du code d'invitation, en millisecondes. */
    val inviteUntil: Long get() = (g?.optLong("invite_until") ?: 0L) * 1000
    val memberCount: Int get() = st?.optJSONArray("members")?.length() ?: 0

    /** Minutes utilisées aujourd'hui par les autres membres (0 si l'état date d'un autre jour). */
    fun othersMinutes(): Long {
        val s = st ?: return 0
        if (s.optString("day") != Store.today()) return 0
        val me = s.optString("me")
        val members = s.optJSONArray("members") ?: return 0
        var total = 0L
        for (i in 0 until members.length()) {
            val m = members.getJSONObject(i)
            if (m.optString("id") != me) total += m.optLong("minutes")
        }
        return total
    }

    fun toJson(): JSONObject = JSONObject().put("token", token).put("status", status).put("last_event", lastEvent)
        .put("scope", scope).put("apps", JSONArray(apps.toList()))

    companion object {
        const val SCOPE_WATCHED = "watched"
        const val SCOPE_ALL = "all"
        const val SCOPE_SOME = "some"

        fun listFrom(raw: String): List<GroupRef> = runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                val apps = o.optJSONArray("apps") ?: JSONArray()
                GroupRef(o.getString("token"), o.optString("status"), o.optLong("last_event"),
                    o.optString("scope").ifEmpty { SCOPE_WATCHED },
                    (0 until apps.length()).map { i -> apps.getString(i) }.toMutableSet())
            }
        }.getOrDefault(emptyList())

        fun listTo(list: List<GroupRef>): String = JSONArray(list.map { it.toJson() }).toString()
    }
}
