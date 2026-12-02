package fr.carreras.tempusfugit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Mise à jour automatique depuis la release "latest" du dépôt GitHub.
 * La première fois, Android demande une confirmation ; ensuite, TP Tempus Fugit étant devenu
 * l'installateur de sa propre appli, les mises à jour passent sans rien demander (Android 12+).
 */
object Updater {

    private const val BASE = "https://github.com/michelcarreras/tp-tempus-fugit/releases/download/latest/"
    const val EVERY = 6 * 60 * 60_000L

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var busy = false

    /** Variante GitHub : l'appli se met à jour elle-même. */
    const val ENABLED = true

    /** Hors Play Store, on peut demander directement l'exemption d'optimisation de batterie. */
    const val DIRECT_BATTERY_REQUEST = true

    fun installedVersion(ctx: Context): Long =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    fun summary(ctx: Context) =
        "Version ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}. " +
            "Les mises à jour s'installent toutes seules."

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /**
     * Vérifie s'il existe une version plus récente et l'installe.
     * [done] reçoit un message lisible (pour le bouton « Vérifier » de l'appli), sur le thread principal.
     */
    fun check(ctx: Context, interactive: Boolean, done: ((String) -> Unit)? = null) {
        val app = ctx.applicationContext
        val store = Store(app)
        if (busy) { done?.invoke("Vérification déjà en cours."); return }
        busy = true
        store.lastUpdateCheck = System.currentTimeMillis()
        io.execute {
            val msg = try {
                run(app, interactive)
            } catch (e: Exception) {
                "Impossible de vérifier : ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
            }
            done?.let { cb -> main.post { cb(msg) } }
        }
    }

    private fun run(ctx: Context, interactive: Boolean): String {
        val remote = get(BASE + "version.txt").toString(Charsets.UTF_8).trim().toLongOrNull()
            ?: return "Version en ligne illisible."
        val local = installedVersion(ctx)
        if (remote <= local) return "TP Tempus Fugit est à jour (version $local)."
        if (!canInstall(ctx)) {
            return "Version $remote disponible. Autorise TP Tempus Fugit à installer des applis pour la recevoir."
        }
        val apk = get(BASE + "tp-tempus-fugit.apk")
        install(ctx, apk)
        return if (interactive) "Installation de la version $remote…" else ""
    }

    private fun get(url: String): ByteArray {
        var target = url
        repeat(5) {
            val c = URL(target).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "TP Tempus Fugit")
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    target = c.getHeaderField("Location") ?: throw IllegalStateException("redirection vide")
                    return@repeat
                }
                if (code != 200) throw IllegalStateException("HTTP $code")
                return c.inputStream.use { it.readBytes() }
            } finally {
                c.disconnect()
            }
        }
        throw IllegalStateException("trop de redirections")
    }

    private fun install(ctx: Context, apk: ByteArray) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("tp-tempus-fugit.apk", 0, apk.size.toLong()).use { out ->
                out.write(apk)
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java), flags)
            session.commit(pi.intentSender)
        }
    }
}

/** Résultat d'une installation de mise à jour lancée par Updater. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) return
        val confirm: Intent = (if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        // Appli ouverte : on affiche directement la confirmation. Sinon, une notification.
        if (MainActivity.visible) {
            ctx.startActivity(confirm)
            return
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("update", "Mises à jour", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val pi = PendingIntent.getActivity(
            ctx, 2, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            2, Notification.Builder(ctx, "update")
                .setSmallIcon(ctx.resources.getIdentifier("ic_notif", "drawable", ctx.packageName))
                .setContentTitle("Mise à jour de TP Tempus Fugit prête")
                .setContentText("Touche pour l'installer.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
        )
    }
}
