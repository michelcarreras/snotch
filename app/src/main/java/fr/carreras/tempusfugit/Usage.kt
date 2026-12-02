package fr.carreras.tempusfugit

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

/** Temps passé par appli depuis minuit, calculé à partir des événements premier plan / arrière-plan. */
object Usage {

    @Volatile private var cache: Map<String, Long> = emptyMap()
    @Volatile private var cacheAt = 0L

    fun hasPermission(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** ms au premier plan aujourd'hui, par nom de paquet. Mis en cache 15 s. */
    fun today(ctx: Context, fresh: Boolean = false): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (!fresh && now - cacheAt < 15_000) return cache
        val result = compute(ctx, Store.startOfDay(), now)
        cache = result
        cacheAt = now
        return result
    }

    @Suppress("DEPRECATION")
    private fun compute(ctx: Context, from: Long, to: Long): Map<String, Long> {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = usm.queryEvents(from, to) ?: return emptyMap()
        val open = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    if (!open.containsKey(pkg)) open[pkg] = e.timeStamp
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val start = open.remove(pkg) ?: continue
                    total[pkg] = (total[pkg] ?: 0L) + (e.timeStamp - start)
                }
                // écran éteint : tout ce qui était ouvert s'arrête
                SCREEN_NON_INTERACTIVE -> {
                    for ((p, start) in open) total[p] = (total[p] ?: 0L) + (e.timeStamp - start)
                    open.clear()
                }
            }
        }
        for ((p, start) in open) total[p] = (total[p] ?: 0L) + (to - start)
        return total
    }

    fun blockedToday(ctx: Context, store: Store, fresh: Boolean = false): Long {
        val t = today(ctx, fresh)
        return store.blocked.sumOf { t[it] ?: 0L }
    }

    private const val SCREEN_NON_INTERACTIVE = 16
}
