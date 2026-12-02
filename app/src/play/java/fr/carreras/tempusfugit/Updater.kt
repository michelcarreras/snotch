package fr.carreras.tempusfugit

import android.content.Context

/**
 * Variante Play Store : les mises à jour passent par le Play Store.
 * Aucune vérification ni téléchargement d'APK, même interface que la variante GitHub.
 */
object Updater {

    const val ENABLED = false
    const val EVERY = Long.MAX_VALUE

    fun summary(ctx: Context) =
        "Version ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}. " +
            "Les mises à jour arrivent par le Play Store."

    /** Pas de permission d'installation à demander dans cette variante. */
    fun canInstall(ctx: Context) = true

    /**
     * Le Play Store limite REQUEST_IGNORE_BATTERY_OPTIMIZATIONS : on ouvre la liste
     * des optimisations de batterie au lieu de la demande directe.
     */
    const val DIRECT_BATTERY_REQUEST = false

    fun check(ctx: Context, interactive: Boolean, done: ((String) -> Unit)? = null) {
        done?.invoke("Les mises à jour arrivent par le Play Store.")
    }
}
