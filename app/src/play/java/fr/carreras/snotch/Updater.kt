package fr.carreras.snotch

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Variante Play Store : les mises à jour passent par le Play Store.
 * Aucune vérification ni téléchargement d'APK, même interface que la variante GitHub.
 */
object Updater {

    const val ENABLED = false
    const val EVERY = Long.MAX_VALUE

    fun summary(ctx: Context) = "Les mises à jour arrivent par le Play Store."

    /** Pas de permission d'installation à demander dans cette variante. */
    fun canInstall(ctx: Context) = true

    private fun storeUrl(ctx: Context) = "https://play.google.com/store/apps/details?id=${ctx.packageName}"

    /**
     * Demande au Play Store si une version plus récente existe. Si oui, pop-up avec le lien vers la fiche
     * (une seule fois par version quand la vérification est automatique).
     */
    fun check(ctx: Context, interactive: Boolean, done: ((String) -> Unit)? = null) {
        val store = Store(ctx.applicationContext)
        store.lastUpdateCheck = System.currentTimeMillis()
        AppUpdateManagerFactory.create(ctx.applicationContext).appUpdateInfo
            .addOnSuccessListener { info ->
                val available = info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE ||
                    info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
                val activity = ctx as? Activity
                if (!available) {
                    done?.invoke("Snotch est à jour.")
                } else if (activity != null && !activity.isFinishing &&
                    (interactive || store.promptedUpdate != info.availableVersionCode())
                ) {
                    store.promptedUpdate = info.availableVersionCode()
                    prompt(activity)
                    done?.invoke("Une nouvelle version est disponible.")
                } else {
                    done?.invoke("Une nouvelle version est disponible sur le Play Store.")
                }
            }
            .addOnFailureListener {
                done?.invoke("Les mises à jour arrivent par le Play Store.")
            }
    }

    private fun prompt(a: Activity) {
        AlertDialog.Builder(a)
            .setTitle("Nouvelle version disponible")
            .setMessage(a.tv("Une mise à jour de Snotch t'attend sur le Play Store.",
                "Une mise à jour de Snotch vous attend sur le Play Store."))
            .setPositiveButton("Ouvrir le Play Store") { _, _ ->
                runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(storeUrl(a)))) }
            }
            .setNegativeButton("Plus tard", null)
            .show()
    }
}
