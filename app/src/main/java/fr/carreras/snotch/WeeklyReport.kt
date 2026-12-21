package fr.carreras.snotch

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Calendar
import kotlin.math.abs

/**
 * Bilan du dimanche soir : une notification locale, calculée sur le téléphone, qui résume
 * la semaine (7 jours jusqu'à aujourd'hui) et la compare à la précédente. Rien n'est envoyé nulle part.
 */
object WeeklyReport {

    private const val HOUR = 19
    private const val CHANNEL = "weekly"
    private const val ID = 4207
    private var lastScheduled = 0L

    /** Le prochain dimanche à 19 h, strictement après [now]. */
    fun nextSunday(now: Long): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, HOUR); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY || c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, WeeklyReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Programme (ou annule) le prochain bilan. Sans danger à répéter : l'alarme est remplacée. */
    fun schedule(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastScheduled < 6 * 3_600_000L) return
        lastScheduled = now
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!Store(ctx).weeklyReport) { am.cancel(pending(ctx)); return }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextSunday(now), pending(ctx))
    }

    private fun craquages(n: Int) = when (n) { 0 -> "aucun craquage"; 1 -> "1 craquage"; else -> "$n craquages" }

    /** Calcule et affiche le bilan. */
    fun send(ctx: Context) {
        val store = Store(ctx)
        if (!store.weeklyReport) return
        val key = Store.dayKey(Store.startOfDay())
        if (store.lastReportDay == key) return
        if (!Usage.available(ctx) || !Notif.allowed(ctx)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        History.update(ctx, force = true)

        var total = 0L; var craved = 0
        for (i in 0..6) History.day(ctx, i)?.let { total += it.optLong("t"); craved += it.optInt("c") }
        var prev = 0L; var prevDays = 0
        // Un jour à zéro n'a pas été mesuré (avant l'installation, blocage coupé) : on ne compare que deux semaines complètes.
        for (i in 7..13) History.day(ctx, i)?.let { if (it.optLong("t") > 0) { prev += it.optLong("t"); prevDays++ } }

        val start = Calendar.getInstance().apply { timeInMillis = Store.startOfDay(); add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
        val skip = Stats.skipSet(ctx)
        val top = Usage.range(ctx, start, System.currentTimeMillis())
            .filterKeys { it !in skip }.entries.maxByOrNull { it.value }

        val lines = mutableListOf<String>()
        if (prevDays == 7) {
            val diff = total - prev
            lines += when {
                abs(diff) < 5 * 60_000L -> ctx.tv("C'est comme la semaine dernière.", "C'est comme la semaine dernière.")
                diff < 0 -> ctx.tv("${Store.duration(-diff)} de moins que la semaine dernière.", "${Store.duration(-diff)} de moins que la semaine dernière.")
                else -> ctx.tv("${Store.duration(diff)} de plus que la semaine dernière.", "${Store.duration(diff)} de plus que la semaine dernière.")
            }
        }
        if (top != null && top.value >= 60_000L) lines += "Appli la plus utilisée : ${Apps.label(ctx, top.key)} (${Store.duration(top.value)})."
        lines += craquages(craved).replaceFirstChar { it.uppercase() } + "."
        History.streak(ctx)?.takeIf { it > 0 }?.let {
            lines += if (it == 1) "Série : 1 jour sans forcer de règle." else "Série : $it jours sans forcer de règle."
        }

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bilan de la semaine", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 8,
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_TIME).putExtra(MainActivity.EXTRA_WEEK, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val icon = ctx.resources.getIdentifier("ic_notif", "drawable", ctx.packageName)
        val title = ctx.tv("Ta semaine : ${Store.duration(total)} d'écran", "Votre semaine : ${Store.duration(total)} d'écran")
        val body = lines.joinToString(" ")
        nm.notify(ID, Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build())
        store.lastReportDay = key
    }
}

/** Reçoit l'alarme du dimanche soir, envoie le bilan, programme le suivant. */
class WeeklyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        runCatching { WeeklyReport.send(ctx) }
        WeeklyReport.schedule(ctx, force = true)
    }
}
