package fr.carreras.snotch

import android.content.Context
import java.util.Calendar

/**
 * Décide si une appli doit être bloquée maintenant, et pourquoi.
 * Tout s'additionne : chaque règle perso et chaque groupe peut bloquer, la plus stricte l'emporte.
 */
object Rules {

    /**
     * Un temps du jour à ne pas dépasser. Pour une règle perso : temps cumulé sur ses applis.
     * Pour un groupe : temps de tout le monde sur leurs applis surveillées, contre la limite commune.
     */
    class Budget(val name: String, val usedMs: Long, val limitMs: Long, val group: Boolean, val apps: Set<String>) {
        val remainingMs: Long get() = (limitMs - usedMs).coerceAtLeast(0)
        val exhausted: Boolean get() = usedMs >= limitMs
    }

    fun ruleBudget(ctx: Context, r: AppRule, fresh: Boolean = false): Budget? {
        if (!r.hasLimit) return null
        val t = Usage.today(ctx, fresh)
        return Budget(r.name, r.apps.sumOf { t[it] ?: 0L }, r.limitMin * 60_000L, false, r.apps)
    }

    fun groupBudget(ctx: Context, store: Store, g: GroupRef, fresh: Boolean = false): Budget? {
        val limit = g.limitMin
        if (limit < 0) return null
        val mine = Usage.blockedToday(ctx, store, fresh)
        return Budget(g.name, mine + g.othersMinutes() * 60_000, limit * 60_000L, true, store.blocked)
    }

    /** Tous les budgets du jour : règles perso avec limite, puis groupes. */
    fun budgets(ctx: Context, store: Store, fresh: Boolean = false): List<Budget> =
        store.rules.filter { it.apps.isNotEmpty() }.mapNotNull { ruleBudget(ctx, it, fresh) } +
            store.groups.mapNotNull { groupBudget(ctx, store, it, fresh) }

    /** Le budget le plus serré qui concerne cette appli, ou le plus serré de tous si pkg est null. */
    fun tightest(ctx: Context, store: Store, pkg: String? = null, fresh: Boolean = false): Budget? =
        budgets(ctx, store, fresh).filter { pkg == null || pkg in it.apps }.minByOrNull { it.remainingMs }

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
        val now = Calendar.getInstance()
        val mine = store.rules.filter { pkg in it.apps }
        for (r in mine) {
            if (r.schedule.active(now)) return "Plage bloquée ${r.schedule.describe()}${tag(r.name, mine.size)}."
        }
        val groups = store.groups
        for (g in groups) {
            if (g.schedule.active(now)) return "Plage bloquée par le groupe ${g.name} ${g.schedule.describe()}."
        }
        for (r in mine) {
            val b = ruleBudget(ctx, r) ?: continue
            if (!b.exhausted) continue
            return when {
                b.limitMs == 0L -> "Cette appli est bloquée toute la journée${tag(r.name, mine.size)}."
                else -> ctx.tv("Tu as utilisé tes ${Store.duration(b.limitMs)} du jour",
                    "Vous avez utilisé vos ${Store.duration(b.limitMs)} du jour") + tag(r.name, mine.size) + "."
            }
        }
        for (g in groups) {
            val b = groupBudget(ctx, store, g) ?: continue
            if (b.exhausted) return "Le groupe ${g.name} a épuisé son temps du jour (${Store.duration(b.limitMs)})."
        }
        return null
    }

    /** Nom de la règle en fin de phrase, quand l'appli est dans plusieurs règles ou que la règle a un nom. */
    private fun tag(name: String, count: Int) =
        if (name.isNotBlank() && (count > 1 || name != "Mes applis")) " (règle « $name »)" else ""

    fun clock(ts: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return Store.hhmm(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
    }
}
