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
     * Pour un groupe : temps de tout le monde sur les applis que chacun y fait compter, contre la limite commune,
     * ou mon seul temps si le groupe donne la même limite à chacun ([each]).
     */
    class Budget(val name: String, val usedMs: Long, val limitMs: Long, val group: Boolean, val each: Boolean = false, val covers: (String) -> Boolean) {
        val remainingMs: Long get() = (limitMs - usedMs).coerceAtLeast(0)
        val exhausted: Boolean get() = usedMs >= limitMs
    }

    /**
     * Les applis d'une règle perso : sa liste, ou tout le téléphone sauf l'indispensable
     * (accueil, système, claviers, Réglages, horloge, téléphone et SMS) et les applis toujours autorisées.
     * Les Réglages ne comptent jamais.
     */
    fun ruleCovers(ctx: Context, r: AppRule): (String) -> Boolean =
        if (r.allPhone) (Apps.essentials(ctx, calls = true) + Store(ctx).alwaysAllowed).let { keep -> { pkg: String -> pkg !in keep } }
        else (r.apps - Apps.settings(ctx)).let { set -> { pkg: String -> pkg in set } }

    /** Temps du jour (ou d'une période, d'après [usage]) passé sur les applis de la règle. */
    fun ruleUsedMs(ctx: Context, r: AppRule, usage: Map<String, Long>): Long {
        val covers = ruleCovers(ctx, r)
        return usage.entries.sumOf { (pkg, ms) -> if (covers(pkg)) ms else 0L }
    }

    /** Une appli est surveillée si au moins une règle perso la contient. */
    fun watchedCovers(ctx: Context, store: Store): (String) -> Boolean {
        // Mes applis toujours autorisées ne valent que pour moi : le groupe, à qui on annonce
        // « tout son téléphone », les compte quand même.
        if (watchesAll(store)) return wholePhone(ctx)
        val all = store.rules.filter { it.hasApps }.map { ruleCovers(ctx, it) }
        return { pkg -> all.any { it(pkg) } }
    }

    private fun wholePhone(ctx: Context): (String) -> Boolean =
        Apps.essentials(ctx, calls = true).let { keep -> { pkg: String -> pkg !in keep } }

    /** Au moins une règle perso porte sur tout le téléphone. */
    fun watchesAll(store: Store) = store.rules.any { it.allPhone }

    fun ruleBudget(ctx: Context, r: AppRule, fresh: Boolean = false): Budget? {
        if (!r.hasLimit || !r.hasApps) return null
        return Budget(r.name, ruleUsedMs(ctx, r, Usage.today(ctx, fresh)), r.limitMin * 60_000L, false, covers = ruleCovers(ctx, r))
    }

    fun groupBudget(ctx: Context, store: Store, g: GroupRef, fresh: Boolean = false): Budget? {
        val limit = g.limitMin
        if (limit < 0) return null
        val mine = groupMineMs(ctx, store, g, fresh)
        val used = if (g.perMember) mine else mine + g.othersMinutes() * 60_000
        return Budget(g.name, used, limit * 60_000L, true, g.perMember, groupCovers(ctx, store, g))
    }

    /**
     * Les applis que je fais compter dans ce groupe, choisies par moi seul : mes applis surveillées,
     * tout le téléphone (sauf accueil, système, claviers, Réglages, téléphone et SMS), ou une sélection.
     */
    fun groupCovers(ctx: Context, store: Store, g: GroupRef): (String) -> Boolean = when (g.scope) {
        GroupRef.SCOPE_ALL -> wholePhone(ctx)
        GroupRef.SCOPE_SOME -> (g.apps - Apps.settings(ctx)).let { set -> { pkg: String -> pkg in set } }
        else -> watchedCovers(ctx, store)
    }

    /** Mon temps du jour sur les applis qui comptent dans ce groupe, envoyé au serveur. */
    fun groupMineMs(ctx: Context, store: Store, g: GroupRef, fresh: Boolean = false): Long {
        if (store.paused) return 0L // en pause, le groupe ne voit pas mon temps
        val covers = groupCovers(ctx, store, g)
        return Usage.today(ctx, fresh).entries.sumOf { (pkg, ms) -> if (covers(pkg)) ms else 0L }
    }

    /** Noms des applis que je fais compter dans ce groupe, montrés aux autres membres (vide = tout le téléphone). */
    fun groupLabels(ctx: Context, store: Store, g: GroupRef): List<String> = when {
        g.scope == GroupRef.SCOPE_ALL -> emptySet<String>()
        g.scope == GroupRef.SCOPE_WATCHED && watchesAll(store) -> emptySet()
        g.scope == GroupRef.SCOPE_SOME -> g.apps - Apps.settings(ctx)
        else -> store.blocked
    }.map { Apps.label(ctx, it) }.sortedBy { it.lowercase() }

    /** Tous les budgets du jour : règles perso avec limite, puis groupes. */
    fun budgets(ctx: Context, store: Store, fresh: Boolean = false): List<Budget> =
        store.rules.mapNotNull { ruleBudget(ctx, it, fresh) } +
            store.groups.mapNotNull { groupBudget(ctx, store, it, fresh) }

    /** Le budget le plus serré qui concerne cette appli, ou le plus serré de tous si pkg est null. */
    fun tightest(ctx: Context, store: Store, pkg: String? = null, fresh: Boolean = false): Budget? =
        budgets(ctx, store, fresh).filter { pkg == null || it.covers(pkg) }.minByOrNull { it.remainingMs }

    /** Les groupes où cette appli compte, d'après mon choix d'applis dans chacun. */
    fun groupsCovering(ctx: Context, store: Store, pkg: String): List<GroupRef> =
        if (pkg in Apps.settings(ctx)) emptyList() else store.groups.filter { groupCovers(ctx, store, it)(pkg) }

    /**
     * Les groupes qui ferment cette appli en ce moment (plage ou temps commun épuisé).
     * Ce sont eux, et eux seuls, qu'on prévient si je force le blocage.
     */
    fun groupsBlocking(ctx: Context, store: Store, pkg: String): List<GroupRef> {
        val now = Calendar.getInstance()
        return groupsCovering(ctx, store, pkg).filter { g ->
            g.schedule.active(now) || groupBudget(ctx, store, g)?.exhausted == true
        }
    }

    /** Une de mes règles perso ferme cette appli en ce moment (plage ou temps épuisé). */
    fun ruleBlocks(ctx: Context, store: Store, pkg: String): Boolean {
        if (pkg in Apps.settings(ctx)) return false
        val now = Calendar.getInstance()
        return store.rules.any { r ->
            r.hasApps && ruleCovers(ctx, r)(pkg) && (r.schedule.active(now) || ruleBudget(ctx, r)?.exhausted == true)
        }
    }

    fun focusActive(store: Store) = store.focusUntil > System.currentTimeMillis()

    /** null = autorisé. Sinon, la phrase affichée sur l'écran de blocage. */
    fun blockReason(ctx: Context, store: Store, pkg: String): String? {
        Pomodoro.blockReason(ctx, store, pkg)?.let { return it }
        if (pkg in Apps.settings(ctx)) return null
        if (store.paused) return null
        val mine = store.rules.filter { it.hasApps && ruleCovers(ctx, it)(pkg) }
        val watched = mine.isNotEmpty()
        val groups = groupsCovering(ctx, store, pkg)
        if (!watched && groups.isEmpty()) return null
        // La concentration est réglée plus haut (Pomodoro) : une appli qu'elle laisse ouverte
        // reste soumise aux règles habituelles, contournement compris.
        if (store.passUntil(pkg) > System.currentTimeMillis()) return null
        val now = Calendar.getInstance()
        for (r in mine) {
            if (r.schedule.active(now)) return "Plage bloquée ${r.schedule.describe()}${tag(r.name, mine.size)}."
        }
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
            if (b.exhausted && b.each) return ctx.tv("Tu as utilisé tes ${Store.duration(b.limitMs)} du jour dans le groupe ${g.name}.",
                "Vous avez utilisé vos ${Store.duration(b.limitMs)} du jour dans le groupe ${g.name}.")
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
