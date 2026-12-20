package fr.carreras.snotch

import android.content.Context
import java.io.File

/**
 * Temps passé par appli, noté par Snotch lui-même quand il n'a pas l'accès aux données d'utilisation.
 * La variante Play l'alimente depuis son service d'accessibilité : une ligne à chaque appli qui passe
 * devant, une quand l'écran s'éteint, et un signe de vie chaque minute tant que l'écran est allumé.
 *
 * Fichier texte, une ligne par événement : « instant<TAB>paquet », « instant<TAB>- » (écran éteint,
 * service arrêté) ou « instant<TAB>+ » (toujours là). Le signe de vie sert après un arrêt brutal du
 * service : le temps d'une appli s'arrête au dernier signe de vie, pas à la ligne suivante.
 * Gardé [KEEP_DAYS] jours : au-delà, l'[History] a déjà rangé les totaux par jour.
 */
object Journal {

    private const val FILE = "journal.txt"
    private const val KEEP_DAYS = 9
    const val ALIVE_EVERY = 60_000L
    /** Sans signe de vie depuis ce délai, on considère que le service était arrêté. */
    private const val ALIVE_GRACE = ALIVE_EVERY + 30_000L
    private const val STOP = "-"
    private const val ALIVE = "+"

    private var last: String? = null
    private var lastWrite = 0L
    private var lastPrune = 0L

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    /** [pkg] vient de passer au premier plan. */
    fun foreground(ctx: Context, pkg: String) {
        if (pkg == last) return
        write(ctx, pkg)
    }

    /** Écran éteint ou service arrêté : plus rien ne compte jusqu'à la prochaine appli. */
    fun stop(ctx: Context) {
        if (last == STOP) return
        write(ctx, STOP)
    }

    /** À appeler régulièrement écran allumé ; n'écrit qu'une ligne par minute. */
    fun alive(ctx: Context) {
        val l = last ?: return
        if (l == STOP) return
        if (System.currentTimeMillis() - lastWrite < ALIVE_EVERY) return
        write(ctx, ALIVE)
    }

    @Synchronized
    private fun write(ctx: Context, what: String) {
        val now = System.currentTimeMillis()
        runCatching { file(ctx).appendText("$now\t$what\n") }
        if (what != ALIVE) last = what
        lastWrite = now
        if (now - lastPrune > 6 * 3600_000L) prune(ctx, now)
    }

    /** Retire les lignes trop anciennes (au plus quatre fois par jour). */
    private fun prune(ctx: Context, now: Long) {
        lastPrune = now
        val f = file(ctx)
        val limit = now - KEEP_DAYS * 86_400_000L
        val lines = runCatching { f.readLines() }.getOrNull() ?: return
        val keep = lines.dropWhile { (it.substringBefore('\t').toLongOrNull() ?: 0L) < limit }
        if (keep.size < lines.size) runCatching { f.writeText(keep.joinToString("") { "$it\n" }) }
    }

    /**
     * Passe à [add] chaque moment d'usage (paquet, début, fin) qui touche [from, to],
     * rogné à ces bornes.
     */
    @Synchronized
    fun intervals(ctx: Context, from: Long, to: Long, add: (String, Long, Long) -> Unit) {
        val f = file(ctx)
        if (!f.exists()) return
        var pkg: String? = null
        var start = 0L
        var seen = 0L
        fun close(at: Long) {
            val p = pkg ?: return
            val end = minOf(at, seen + ALIVE_GRACE, to)
            val a = maxOf(start, from)
            if (end > a) add(p, a, end)
            pkg = null
        }
        f.forEachLine { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) return@forEachLine
            val ts = line.substring(0, tab).toLongOrNull() ?: return@forEachLine
            if (ts > to && pkg == null) return@forEachLine
            when (val what = line.substring(tab + 1)) {
                ALIVE -> if (pkg != null) seen = ts
                STOP -> close(ts)
                else -> {
                    close(ts)
                    if (ts <= to) { pkg = what; start = ts; seen = ts }
                }
            }
        }
        close(System.currentTimeMillis())
    }
}
