package fr.carreras.snotch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/** Relance la surveillance après un redémarrage du téléphone ou une mise à jour de Snotch. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> BlockService.startIfReady(ctx)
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
                .setContentTitle("Mise à jour de Snotch prête")
                .setContentText("Touche pour l'installer.")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
        )
    }
}
