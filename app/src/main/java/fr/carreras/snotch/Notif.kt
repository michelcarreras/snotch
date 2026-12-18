package fr.carreras.snotch

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Autorisation des notifications (Android 13 et plus) : explication si Android la propose,
 * demande, puis renvoi vers les réglages si l'utilisateur a refusé pour de bon.
 */
object Notif {

    private const val PERMISSION = Manifest.permission.POST_NOTIFICATIONS
    const val REQUEST = 1

    /** Faux si l'autorisation manque ou si l'utilisateur a coupé les notifications de Snotch. */
    fun allowed(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()

    private fun granted(a: Activity) =
        Build.VERSION.SDK_INT < 33 || a.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Demande l'autorisation, avec une explication si l'utilisateur a déjà refusé une fois. */
    fun ask(a: Activity) {
        if (granted(a)) return
        Store(a).notifAsked = true
        if (a.shouldShowRequestPermissionRationale(PERMISSION)) {
            // Sans groupe, on ne parle pas d'alertes de groupe : les notifications servent au bilan du dimanche.
            val group = Store(a).inGroup
            AlertDialog.Builder(a)
                .setTitle(if (group) "Alertes du groupe" else "Notifications")
                .setMessage(when {
                    group -> a.tv(
                        "Snotch t'envoie une notification quand quelqu'un du groupe force un blocage. " +
                            "Sans cette autorisation, tu ne seras pas prévenu.",
                        "Snotch vous envoie une notification quand quelqu'un du groupe force un blocage. " +
                            "Sans cette autorisation, vous ne serez pas prévenu.")
                    else -> a.tv("Snotch t'envoie le bilan de ta semaine le dimanche soir. Sans cette autorisation, il n'arrivera pas.",
                        "Snotch vous envoie le bilan de votre semaine le dimanche soir. Sans cette autorisation, il n'arrivera pas.")
                })
                .setPositiveButton("Continuer") { _, _ -> a.requestPermissions(arrayOf(PERMISSION), REQUEST) }
                .setNegativeButton("Plus tard", null)
                .show()
        } else {
            a.requestPermissions(arrayOf(PERMISSION), REQUEST)
        }
    }

    /** À appeler depuis onRequestPermissionsResult. Refus définitif : on propose les réglages, une fois. */
    fun onResult(a: Activity, requestCode: Int, grantResults: IntArray) {
        if (requestCode != REQUEST || Build.VERSION.SDK_INT < 33) return
        val denied = grantResults.isNotEmpty() && grantResults[0] != PackageManager.PERMISSION_GRANTED
        if (!denied || a.shouldShowRequestPermissionRationale(PERMISSION)) return
        if (a.isFinishing || a.isDestroyed) return
        AlertDialog.Builder(a)
            .setTitle("Notifications coupées")
            .setMessage(a.tv("Android ne redemandera plus. Tu peux les réactiver dans les réglages de Snotch.",
                "Android ne redemandera plus. Vous pouvez les réactiver dans les réglages de Snotch."))
            .setPositiveButton("Ouvrir les réglages") { _, _ -> openSettings(a) }
            .setNegativeButton("Plus tard", null)
            .show()
    }

    fun openSettings(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        )
    }
}
