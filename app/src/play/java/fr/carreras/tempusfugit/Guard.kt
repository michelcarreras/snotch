package fr.carreras.tempusfugit

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Variante Play Store : surveillance par le service d'accessibilité [WatchService].
 * Pas de service de premier plan, pas d'affichage par-dessus les autres applis,
 * pas d'exemption de batterie : Android garde le service d'accessibilité actif.
 */
object Guard {

    /** Pas de notification permanente : l'autorisation n'est demandée que pour les alertes du groupe. */
    const val NOTIFICATIONS_AT_START = false

    fun ready(ctx: Context) = Usage.hasPermission(ctx) && accessibilityOn(ctx)

    /** Rien à lancer : Android démarre lui-même le service d'accessibilité quand il est activé. */
    fun start(ctx: Context) {}

    fun accessibilityOn(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = ComponentName(ctx, WatchService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun steps(ctx: Context): List<Step> {
        val list = ArrayList<Step>()
        if (!Usage.hasPermission(ctx)) list += Step(
            "Accès aux données d'utilisation : pour mesurer le temps que tu passes sur chaque appli.",
            "Autoriser l'accès"
        ) { it.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        if (!accessibilityOn(ctx)) list += Step(
            "Service d'accessibilité : pour voir quelle appli s'ouvre et afficher l'écran de blocage. " +
                "Il ne lit pas le contenu de l'écran.",
            "Activer le blocage"
        ) { activity ->
            // Divulgation exigée par Google avant d'envoyer vers les réglages d'accessibilité.
            AlertDialog.Builder(activity)
                .setTitle("Service d'accessibilité")
                .setMessage(DISCLOSURE)
                .setPositiveButton("Accepter") { _, _ ->
                    activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                .setNegativeButton("Refuser", null)
                .show()
        }
        return list
    }

    private const val DISCLOSURE =
        "TP Tempus Fugit utilise le service d'accessibilité d'Android pour une seule chose : " +
            "savoir quelle appli vient de s'ouvrir, afin d'afficher l'écran de blocage quand une de tes règles s'applique.\n\n" +
            "Le service lit uniquement le nom de l'appli au premier plan. Il ne lit pas le contenu de l'écran, " +
            "ni ce que tu tapes, ni tes messages. Rien de ce qu'il voit ne quitte ton téléphone.\n\n" +
            "Dans les réglages qui vont s'ouvrir, touche TP Tempus Fugit (parfois sous « Applis installées » " +
            "ou « Services téléchargés ») puis active-le.\n\n" +
            "Tu pourras le désactiver à tout moment au même endroit : le blocage s'arrêtera alors."
}
