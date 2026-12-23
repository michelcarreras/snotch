package fr.carreras.snotch

import android.app.Activity
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Process

/**
 * Temps passé par appli depuis minuit, à partir des événements premier plan / arrière-plan d'Android,
 * ou du [Journal] tenu par Snotch quand il n'a pas l'accès aux données d'utilisation.
 */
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

    /** Page de Snotch dans « Accès aux données d'utilisation » quand Android le permet, sinon la liste. */
    fun openSettings(activity: Activity) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${activity.packageName}"))
        if (runCatching { activity.startActivity(direct) }.isSuccess) return
        activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    /** ms au premier plan aujourd'hui, par nom de paquet. Mis en cache 15 s. */
    fun today(ctx: Context, fresh: Boolean = false): Map<String, Long> {
        val now = System.currentTimeMillis()
        if (!fresh && now - cacheAt < 15_000) return cache
        val result = compute(ctx, Store.startOfDay(), now, skipPauses = true)
        cache = result
        cacheAt = now
        return result
    }

    /** Oublie le cache : à appeler quand une pause commence ou se termine. */
    fun invalidate() { cacheAt = 0L }

    /** ms au premier plan par nom de paquet entre deux instants. */
    fun range(ctx: Context, from: Long, to: Long): Map<String, Long> = compute(ctx, from, to, skipPauses = false)

    /**
     * Temps au premier plan réparti dans les tranches délimitées par bounds (n+1 bornes pour n tranches).
     * pkg = une seule appli ; sinon toutes, sauf celles de skip.
     */
    fun buckets(ctx: Context, bounds: LongArray, pkg: String?, skip: Set<String>): LongArray {
        val out = LongArray(bounds.size - 1)
        val to = minOf(System.currentTimeMillis(), bounds.last())
        if (to <= bounds.first()) return out
        intervals(ctx, bounds.first(), to, skipPauses = false) { p, start, end ->
            if (if (pkg != null) p == pkg else p !in skip) {
                for (i in out.indices) {
                    val a = maxOf(start, bounds[i]); val b = minOf(end, bounds[i + 1])
                    if (b > a) out[i] += b - a
                }
            }
        }
        return out
    }

    private fun compute(ctx: Context, from: Long, to: Long, skipPauses: Boolean): Map<String, Long> {
        val total = HashMap<String, Long>()
        intervals(ctx, from, to, skipPauses) { p, start, end -> total[p] = (total[p] ?: 0L) + (end - start) }
        return total
    }

    /**
     * Snotch connaît le temps passé : par les données d'utilisation d'Android si elles sont autorisées,
     * sinon par son propre [Journal] (variante Play, service d'accessibilité activé).
     */
    fun available(ctx: Context) = hasPermission(ctx) || Guard.measuresItself(ctx)

    /** Chaque moment passé sur une appli entre from et to, depuis la meilleure source disponible. */
    private fun intervals(ctx: Context, from: Long, to: Long, skipPauses: Boolean, add: (String, Long, Long) -> Unit) {
        // Pendant une pause, le temps reste dans les statistiques mais n'entame ni les limites ni les groupes ([skipPauses]).
        val pauses = (if (skipPauses) Store(ctx).pausePeriods else emptyList()).filter { it[1] > from && it[0] < to }.sortedBy { it[0] }
        val sink: (String, Long, Long) -> Unit = if (pauses.isEmpty()) add else { p, start, end ->
            var a = start
            for (z in pauses) {
                if (z[1] <= a) continue
                if (z[0] >= end) break
                if (z[0] > a) add(p, a, z[0])
                a = maxOf(a, z[1])
                if (a >= end) break
            }
            if (a < end) add(p, a, end)
        }
        if (hasPermission(ctx)) system(ctx, from, to, sink) else Journal.intervals(ctx, from, to, sink)
    }

    /** Moments d'usage lus dans les événements premier plan / arrière-plan d'Android. */
    @Suppress("DEPRECATION")
    private fun system(ctx: Context, from: Long, to: Long, add: (String, Long, Long) -> Unit) {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        // On remonte avant [from] : une appli ouverte à minuit n'a son événement d'ouverture que la veille.
        val events = usm.queryEvents(from - LOOKBACK, to) ?: return
        fun count(p: String, start: Long, end: Long) {
            val a = maxOf(start, from)
            if (end > a) add(p, a, end)
        }
        val open = HashMap<String, Long>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val p = e.packageName ?: continue
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> if (!open.containsKey(p)) open[p] = e.timeStamp
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val start = open.remove(p) ?: continue
                    count(p, start, e.timeStamp)
                }
                // écran éteint : tout ce qui était ouvert s'arrête
                SCREEN_NON_INTERACTIVE, DEVICE_SHUTDOWN -> {
                    for ((q, start) in open) count(q, start, e.timeStamp)
                    open.clear()
                }
                // redémarrage brutal : ce qui était resté ouvert n'a pas tourné jusqu'ici
                DEVICE_STARTUP -> open.clear()
            }
        }
        for ((q, start) in open) count(q, start, to)
    }

    private const val SCREEN_NON_INTERACTIVE = 16
    private const val DEVICE_SHUTDOWN = 26
    private const val DEVICE_STARTUP = 27
    private const val LOOKBACK = 12 * 3_600_000L
}
