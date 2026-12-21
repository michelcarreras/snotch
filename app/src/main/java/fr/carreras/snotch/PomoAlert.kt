package fr.carreras.snotch

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Son et vibration de fin de concentration (début de la pause) et de fin de pause.
 * Réglages : "" = son d'alarme par défaut du téléphone, "silent" = aucun, sinon l'adresse du son choisi.
 */
object PomoAlert {

    const val FOCUS_END = 1
    const val BREAK_END = 2
    private const val CHANNEL = "pomo"
    private const val ID = 4208

    fun soundUri(raw: String): Uri? = when (raw) {
        "silent" -> null
        "" -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        else -> Uri.parse(raw)
    }

    /** Nom affiché dans les réglages. */
    fun soundName(ctx: Context, raw: String): String = when (raw) {
        "silent" -> "Aucun son"
        "" -> "Alarme par défaut"
        else -> runCatching { RingtoneManager.getRingtone(ctx, Uri.parse(raw)).getTitle(ctx) }.getOrDefault("Son choisi")
    }

    private fun pending(ctx: Context, kind: Int, flags: Int = PendingIntent.FLAG_UPDATE_CURRENT) = PendingIntent.getBroadcast(
        ctx, 20 + kind, Intent(ctx, PomoReceiver::class.java).putExtra("kind", kind), PendingIntent.FLAG_IMMUTABLE or flags
    )

    private fun canExact(am: AlarmManager) = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    /** À l'heure pile si Android le permet, sinon quand il veut (parfois plusieurs minutes après). */
    private fun ring(am: AlarmManager, at: Long, pi: PendingIntent) {
        if (canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** L'autorisation facultative « Alarmes et rappels » (Android 12 et plus). */
    fun exactStep(ctx: Context): List<Step> {
        if (Build.VERSION.SDK_INT < 31) return emptyList()
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return listOf(Step(
            ctx.tv("Pomodoro à l'heure : sans l'autorisation « Alarmes et rappels », la sonnerie de fin peut arriver en retard quand l'écran est éteint.",
                "Pomodoro à l'heure : sans l'autorisation « Alarmes et rappels », la sonnerie de fin peut arriver en retard quand l'écran est éteint."),
            "Autoriser les alarmes",
            canExact(am)
        ) { it.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${it.packageName}"))) })
    }

    /** Programme les alarmes de la session en cours (remplace les précédentes). */
    fun schedule(ctx: Context, store: Store) {
        cancel(ctx)
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (store.focusUntil <= System.currentTimeMillis()) return
        ring(am, store.focusUntil, pending(ctx, FOCUS_END))
        if (store.pomoEnd != 0L)
            ring(am, store.pomoEnd + store.pomoBreakMin * 60_000L, pending(ctx, BREAK_END))
    }

    fun cancel(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx, FOCUS_END)); am.cancel(pending(ctx, BREAK_END))
    }

    /** Joue le son choisi (quelques secondes), vibre si c'est permis, affiche une notification discrète. */
    fun fire(ctx: Context, kind: Int, done: () -> Unit) {
        val store = Store(ctx)
        val pomo = store.pomoEnd != 0L
        val (title, text, raw) = if (kind == FOCUS_END) {
            if (pomo) Triple("Pause", "Concentration terminée, c'est la pause.", store.pomoSoundFocus)
            else Triple("Pomodoro terminé", ctx.tv("Tu peux reprendre ton téléphone.", "Vous pouvez reprendre votre téléphone."), store.pomoSoundFocus)
        } else Triple("Pause terminée", if (store.pomoLoop) "C'est reparti pour une concentration." else "On reprend ?", store.pomoSoundBreak)

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Fin de concentration et de pause", NotificationManager.IMPORTANCE_DEFAULT).apply {
            setSound(null, null); enableVibration(false)
        })
        if (Notif.allowed(ctx)) {
            val icon = ctx.resources.getIdentifier("ic_notif", "drawable", ctx.packageName)
            val open = PendingIntent.getActivity(
                ctx, 9, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_FOCUS),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            nm.notify(ID, Notification.Builder(ctx, CHANNEL).setSmallIcon(icon)
                .setContentTitle(title).setContentText(text).setAutoCancel(true).setContentIntent(open).build())
        }

        val ringtone = soundUri(raw)?.let { u ->
            runCatching {
                RingtoneManager.getRingtone(ctx, u)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    if (Build.VERSION.SDK_INT >= 28) isLooping = false
                    play()
                }
            }.getOrNull()
        }
        if (store.pomoVibrate) runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31)
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
        }
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { ringtone?.stop() }; done() }, 6_000)
    }
}

/** Reçoit l'alarme de fin de concentration ou de pause. */
class PomoReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val kind = intent.getIntExtra("kind", 0)
        if (kind == 0) return
        val store = Store(ctx)
        val now = System.currentTimeMillis()
        // Session arrêtée entre-temps : on ne sonne pas.
        val valid = if (kind == PomoAlert.FOCUS_END) store.focusUntil != 0L && now >= store.focusUntil - 5_000
        else store.pomoEnd != 0L && (store.pomoLoop || now >= store.pomoEnd + store.pomoBreakMin * 60_000L - 5_000)
        if (!valid) return
        if (kind == PomoAlert.BREAK_END && store.pomoLoop) {
            Pomodoro.advance(store, now + 5_000)
            PomoAlert.schedule(ctx, store)
        }
        Pomodoro.sync(ctx)
        val pr = goAsync()
        PomoAlert.fire(ctx, kind) { pr.finish() }
    }
}
