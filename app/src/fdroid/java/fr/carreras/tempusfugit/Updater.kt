package fr.carreras.tempusfugit

import android.content.Context

/**
 * Variante F-Droid : les mises à jour passent par F-Droid.
 * Aucune vérification ni téléchargement d'APK, même interface que la variante GitHub.
 */
object Updater {

    const val ENABLED = false
    const val EVERY = Long.MAX_VALUE

    fun summary(ctx: Context) =
        "Version ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}. " +
            "Les mises à jour arrivent par F-Droid."

    /** Pas de permission d'installation à demander dans cette variante. */
    fun canInstall(ctx: Context) = true

    fun check(ctx: Context, interactive: Boolean, done: ((String) -> Unit)? = null) {
        done?.invoke("Les mises à jour arrivent par F-Droid.")
    }
}
