package fr.carreras.snotch

import android.app.Activity
import android.content.Context
import android.content.Intent

/**
 * Logique commune aux deux variantes : on lui signale l'appli au premier plan,
 * elle décide s'il faut afficher l'écran de blocage.
 * La variante GitHub l'alimente avec les données d'utilisation (BlockService),
 * la variante Play Store avec le service d'accessibilité (WatchService).
 */
class Watcher(private val ctx: Context) {

    private val store = Store(ctx)
    private var current: String? = null
    private var lastRuleCheck = 0L
    private var lastSyncTry = 0L
    private var lastBlock = 0L
    private var lastBlockedPkg: String? = null

    /** Une appli vient de passer devant : vérification immédiate si elle a changé. */
    fun onForeground(pkg: String) {
        if (pkg == current) return
        current = pkg
        lastRuleCheck = System.currentTimeMillis()
        check(pkg)
    }

    /**
     * À appeler régulièrement tant que l'écran est allumé : revérifie l'appli ouverte toutes
     * les 15 s (la limite peut s'épuiser en cours d'usage), synchronise le groupe, cherche les mises à jour.
     */
    fun tick() {
        val now = System.currentTimeMillis()
        Pomodoro.sync(ctx)
        History.updateAsync(ctx)
        WeeklyReport.schedule(ctx)
        val pkg = current
        if (pkg != null && now - lastRuleCheck > RULE_EVERY) {
            lastRuleCheck = now
            check(pkg)
        }
        // lastSync n'avance qu'à la fin d'une synchro : sans lastSyncTry, un réseau lent en empilerait une par seconde.
        if (now - maxOf(store.lastSync, lastSyncTry) > SYNC_EVERY) { lastSyncTry = now; Group.sync(ctx) }
        if (now - store.lastUpdateCheck > Updater.EVERY) Updater.check(ctx, interactive = false)
    }

    private fun check(pkg: String) {
        if (pkg == ctx.packageName) return
        val reason = Rules.blockReason(ctx, store, pkg) ?: return
        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastBlock < 1500) return
        lastBlock = now
        lastBlockedPkg = pkg
        ctx.startActivity(
            Intent(ctx, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(BlockActivity.EXTRA_PKG, pkg)
                .putExtra(BlockActivity.EXTRA_REASON, reason)
        )
    }

    companion object {
        const val RULE_EVERY = 15_000L
        private const val SYNC_EVERY = 5 * 60_000L
    }
}

/**
 * Une autorisation à donner. [done] = déjà accordée : l'accueil la montre cochée,
 * le bandeau « À régler » de l'écran principal ne montre que les autres.
 */
class Step(val text: String, val button: String, val done: Boolean, val open: (Activity) -> Unit)
