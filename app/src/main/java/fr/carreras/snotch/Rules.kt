package fr.carreras.snotch

import android.content.Context
import org.json.JSONObject
import java.util.Calendar

/** Décide si une appli doit être bloquée maintenant, et pourquoi. */
object Rules {

    class Budget(val usedMs: Long, val limitMs: Long, val group: Boolean) {
        val remainingMs: Long get() = (limitMs - usedMs).coerceAtLeast(0)
        val exhausted: Boolean get() = usedMs >= limitMs
    }

    /**
     * Budget du jour. En solo : temps cumulé sur les applis bloquées contre la limite perso.
     * En groupe : temps de tout le monde contre la limite commune (comme Snitch).
     */
    fun budget(ctx: Context, store: Store, fresh: Boolean = false): Budget {
        val mine = Usage.blockedToday(ctx, store, fresh)
        if (store.inGroup) {
            val st = runCatching { JSONObject(store.groupStatus) }.getOrNull()
            if (st != null && st.optString("day") == Store.today()) {
                val me = st.optString("me")
                val limit = st.optJSONObject("group")?.optInt("limit_min", -1) ?: -1
                if (limit >= 0) {
                    var others = 0L
                    val members = st.optJSONArray("members")
                    if (members != null) for (i in 0 until members.length()) {
                        val m = members.getJSONObject(i)
                        if (m.optString("id") != me) others += m.optLong("minutes") * 60_000
                    }
                    return Budget(mine + others, limit * 60_000L, true)
                }
            }
        }
        return Budget(mine, store.dailyLimitMin * 60_000L, false)
    }

    fun inSchedule(store: Store, now: Calendar = Calendar.getInstance()): Boolean {
        if (!store.scheduleOn) return false
        val minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        // Calendar : dimanche = 1 ... samedi = 7  →  lundi = 0 ... dimanche = 6
        val day = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val start = store.scheduleStart
        val end = store.scheduleEnd
        return if (start <= end) {
            minutes in start until end && store.scheduleDays and (1 shl day) != 0
        } else {
            // plage qui passe minuit : la partie après minuit appartient à la veille
            val yesterday = (day + 6) % 7
            (minutes >= start && store.scheduleDays and (1 shl day) != 0) ||
                (minutes < end && store.scheduleDays and (1 shl yesterday) != 0)
        }
    }

    fun focusActive(store: Store) = store.focusUntil > System.currentTimeMillis()

    /** null = autorisé. Sinon, la phrase affichée sur l'écran de blocage. */
    fun blockReason(ctx: Context, store: Store, pkg: String): String? {
        Pomodoro.blockReason(ctx, store, pkg)?.let { return it }
        if (pkg !in store.blocked) return null
        // En mode strict, un contournement accordé avant la concentration ne la traverse pas.
        val strictFocus = store.strictFocus && focusActive(store)
        if (store.passUntil(pkg) > System.currentTimeMillis() && !strictFocus) return null
        if (focusActive(store)) {
            return "Session de concentration jusqu'à ${clock(store.focusUntil)}."
        }
        if (inSchedule(store)) {
            return "Plage bloquée de ${Store.hhmm(store.scheduleStart)} à ${Store.hhmm(store.scheduleEnd)}."
        }
        val b = budget(ctx, store)
        if (b.exhausted) {
            return when {
                b.group -> "Le groupe a épuisé son temps du jour (${Store.duration(b.limitMs)})."
                b.limitMs == 0L -> "Cette appli est bloquée toute la journée."
                else -> ctx.tv("Tu as utilisé tes ${Store.duration(b.limitMs)} du jour.",
                    "Vous avez utilisé vos ${Store.duration(b.limitMs)} du jour.")
            }
        }
        return null
    }

    fun clock(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return Store.hhmm(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
    }
}
