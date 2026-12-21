package fr.carreras.snotch

import android.content.Context
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * Historique par jour, gardé sur le téléphone seulement : temps d'écran total, craquages, et si
 * les règles perso ont été tenues (aucune forcée avec « Ouvrir quand même »). Android ne garde les relevés d'usage que quelques jours,
 * donc on range chaque jour terminé pour pouvoir comparer les semaines et compter une série.
 *
 * Un jour : {"t": ms d'écran, "c": craquages, "p": craquages sur une règle perso, "z": 1 si pause ce jour-là, "f": 1 si terminé, "h": 1 tenu / 0 non}.
 */
object History {

    private const val KEEP_DAYS = 60
    private const val EVERY = 10 * 60_000L
    private var lastUpdate = 0L

    /** Règles perso qui bloquent quelque chose : ce sont elles qui font la série. */
    private fun blocking(store: Store) = store.rules.filter { it.hasApps && (it.hasLimit || it.schedOn) }

    /**
     * Jour terminé tenu. « h » à 0 sans aucun craquage vient d'une ancienne version, qui comptait comme dépassé
     * un jour où l'appli s'était simplement fermée à la limite : il est tenu aussi.
     */
    private fun held(d: JSONObject?): Boolean = when (d?.optInt("h", -1)) {
        1 -> true
        0 -> d.optInt("c") == 0
        else -> false
    }

    /** Remet à jour les 7 derniers jours (au plus toutes les 10 min, sauf [force]). */
    @Synchronized
    fun update(ctx: Context, force: Boolean = false) {
        if (!Usage.available(ctx)) return
        val now = System.currentTimeMillis()
        if (!force && now - lastUpdate < EVERY) return
        lastUpdate = now
        val store = Store(ctx)
        if (store.paused) notePaused(ctx)
        val h = JSONObject(store.history)
        val b = Stats.bounds(Stats.State(week = true))
        val skip = Stats.skipSet(ctx)
        val rules = blocking(store)
        if (store.historySince == 0L) store.historySince = b[6]
        for (i in 0..6) {
            val key = Store.dayKey(b[i])
            val d = h.optJSONObject(key) ?: JSONObject()
            val past = i < 6
            if (past && d.optInt("f") == 1) continue
            val usage = Usage.range(ctx, b[i], minOf(b[i + 1], now))
            d.put("t", usage.entries.sumOf { (p, ms) -> if (p in skip) 0L else ms })
            if (past) {
                d.put("f", 1)
                // un jour passé en partie en pause ne compte ni pour ni contre la série
                if (d.optInt("z") == 1) d.remove("h")
                else if (rules.isNotEmpty() && b[i] >= store.historySince) d.put("h", if (d.optInt("p") == 0) 1 else 0)
            }
            h.put(key, d)
        }
        // On ne garde que deux mois.
        val keys = h.keys().asSequence().toList().sorted()
        keys.dropLast(KEEP_DAYS).forEach { h.remove(it) }
        store.history = h.toString()
    }

    /** Pour les appels depuis un service : la lecture des relevés ne bloque pas l'écran. */
    fun updateAsync(ctx: Context) {
        if (System.currentTimeMillis() - lastUpdate < EVERY) return
        val app = ctx.applicationContext
        thread { runCatching { update(app) } }
    }

    /** Marque aujourd'hui comme jour de pause : il ne casse pas la série et ne la fait pas avancer. */
    @Synchronized
    fun notePaused(ctx: Context) {
        val store = Store(ctx)
        val h = JSONObject(store.history)
        val key = Store.dayKey(Store.startOfDay())
        val d = h.optJSONObject(key) ?: JSONObject()
        if (d.optInt("z") == 1) return
        d.put("z", 1)
        h.put(key, d)
        store.history = h.toString()
    }

    /** Un craquage de plus aujourd'hui. [personal] : il force une règle perso, et pas seulement un groupe. */
    @Synchronized
    fun noteCraving(ctx: Context, personal: Boolean) {
        val store = Store(ctx)
        val h = JSONObject(store.history)
        val key = Store.dayKey(Store.startOfDay())
        val d = h.optJSONObject(key) ?: JSONObject()
        d.put("c", d.optInt("c") + 1)
        if (personal) d.put("p", d.optInt("p") + 1)
        h.put(key, d)
        store.history = h.toString()
    }

    /** Jour d'il y a [back] jours (0 = aujourd'hui), ou null s'il n'est pas dans l'historique. */
    fun day(ctx: Context, back: Int): JSONObject? {
        val c = java.util.Calendar.getInstance().apply {
            timeInMillis = Store.startOfDay(); add(java.util.Calendar.DAY_OF_YEAR, -back)
        }
        return JSONObject(Store(ctx).history).optJSONObject(Store.dayKey(c.timeInMillis))
    }

    /**
     * Jours de suite sans forcer aucune règle perso, aujourd'hui compris. Atteindre sa limite et s'arrêter là
     * ne casse rien. null si aucune règle ne bloque quoi que ce soit. 0 = une règle forcée aujourd'hui.
     */
    fun streak(ctx: Context): Int? {
        val store = Store(ctx)
        if (blocking(store).isEmpty() || !Usage.available(ctx)) return null
        update(ctx)
        val paused = store.paused
        if (!paused && (day(ctx, 0)?.optInt("p") ?: 0) > 0) return 0
        val h = JSONObject(store.history)
        val c = java.util.Calendar.getInstance().apply { timeInMillis = Store.startOfDay() }
        var n = if (paused) 0 else 1
        repeat(KEEP_DAYS) {
            c.add(java.util.Calendar.DAY_OF_YEAR, -1)
            val d = h.optJSONObject(Store.dayKey(c.timeInMillis))
            if (d?.optInt("z") == 1) return@repeat // jour de pause : la série ne bouge pas
            if (!held(d)) return n
            n++
        }
        return n
    }
}
