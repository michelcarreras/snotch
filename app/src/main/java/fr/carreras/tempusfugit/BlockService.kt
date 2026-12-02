package fr.carreras.tempusfugit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/**
 * Service de premier plan. Écran allumé, il regarde chaque seconde quelle appli est devant
 * (via les événements d'utilisation) et lance l'écran de blocage si une règle s'applique.
 * Écran éteint, il ne fait rien.
 */
class BlockService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var usm: UsageStatsManager
    private var current: String? = null
    private var lastQuery = 0L
    private var lastRuleCheck = 0L
    private var lastBlock = 0L
    private var lastBlockedPkg: String? = null
    private var running = false

    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            step()
            handler.postDelayed(this, POLL_MS)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> start()
                Intent.ACTION_SCREEN_OFF -> stop()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        goForeground()
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        })
        lastQuery = System.currentTimeMillis() - 10 * 60_000 // retrouve l'appli déjà ouverte
        if ((getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private fun start() {
        if (running) return
        running = true
        handler.post(poll)
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(poll)
    }

    private fun step() {
        val now = System.currentTimeMillis()
        val fg = latestForeground(now)
        val changed = fg != null && fg != current
        if (fg != null) current = fg
        val pkg = current ?: return

        // Vérifie à chaque changement d'appli, et toutes les 15 s pour la limite qui s'épuise en cours d'usage.
        if (changed || now - lastRuleCheck > 15_000) {
            lastRuleCheck = now
            check(pkg)
        }
        if (now - store.lastSync > SYNC_EVERY) Group.sync(this)
        if (now - store.lastUpdateCheck > Updater.EVERY) Updater.check(this, interactive = false)
    }

    /** Dernière appli passée au premier plan depuis la requête précédente. */
    @Suppress("DEPRECATION")
    private fun latestForeground(now: Long): String? {
        val events = usm.queryEvents(lastQuery, now) ?: return null
        lastQuery = now
        var pkg: String? = null
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) pkg = e.packageName
        }
        return pkg
    }

    private fun check(pkg: String) {
        if (pkg == packageName) return
        val reason = Rules.blockReason(this, store, pkg) ?: return
        val now = System.currentTimeMillis()
        if (pkg == lastBlockedPkg && now - lastBlock < 1500) return
        lastBlock = now
        lastBlockedPkg = pkg
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(BlockActivity.EXTRA_PKG, pkg)
                .putExtra(BlockActivity.EXTRA_REASON, reason)
        )
    }

    private fun goForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "TP Tempus Fugit actif", NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(resources.getIdentifier("ic_notif", "drawable", packageName))
            .setContentTitle("TP Tempus Fugit surveille tes applis")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onDestroy() {
        stop()
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        private const val POLL_MS = 1_000L
        private const val SYNC_EVERY = 5 * 60_000L
        private const val CHANNEL = "service"
        private const val NOTIF_ID = 1

        fun canRun(ctx: Context) = Usage.hasPermission(ctx) && Settings.canDrawOverlays(ctx)

        fun startIfReady(ctx: Context) {
            if (!canRun(ctx)) return
            runCatching {
                ctx.startForegroundService(Intent(ctx, BlockService::class.java))
            }
        }
    }
}
