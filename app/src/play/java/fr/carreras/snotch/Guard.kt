package fr.carreras.snotch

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

    fun steps(ctx: Context): List<Step> = listOf(
        Step(
            ctx.tv("Snotch doit mesurer le temps que tu passes sur chaque appli : accès aux données d'utilisation.",
                "Snotch doit mesurer le temps que vous passez sur chaque application : accès aux données d'utilisation."),
            "Autoriser l'accès",
            Usage.hasPermission(ctx)
        ) { it.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
        Step(
            ctx.tv("Snotch doit voir quelle appli s'ouvre pour pouvoir la bloquer : service d'accessibilité. Il ne lit pas le contenu de l'écran.",
                "Snotch doit voir quelle application s'ouvre pour pouvoir la bloquer : service d'accessibilité. Il ne lit pas le contenu de l'écran."),
            "Activer le blocage",
            accessibilityOn(ctx)
        ) { activity ->
            // Divulgation exigée par Google avant d'envoyer vers les réglages d'accessibilité.
            AlertDialog.Builder(activity)
                .setTitle("Service d'accessibilité")
                .setMessage(disclosure(activity))
                .setPositiveButton("Accepter") { _, _ ->
                    activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                .setNegativeButton("Refuser", null)
                .show()
        },
    )

    private fun disclosure(ctx: Context): String = ctx.tv(
        "Snotch utilise le service d'accessibilité d'Android pour une seule chose : " +
            "savoir quelle appli vient de s'ouvrir, afin d'afficher l'écran de blocage quand une de tes règles s'applique.\n\n" +
            "Le service lit uniquement le nom de l'appli au premier plan. Il ne lit pas le contenu de l'écran, " +
            "ni ce que tu tapes, ni tes messages. Ce nom reste sur ton téléphone, sauf en mode groupe : " +
            "si tu forces un blocage, le nom de l'appli est envoyé au serveur de ton groupe.\n\n" +
            "Dans les réglages qui vont s'ouvrir, touche Snotch (parfois sous « Applis installées » " +
            "ou « Services téléchargés ») puis active-le.\n\n" +
            "Tu pourras le désactiver à tout moment au même endroit : le blocage s'arrêtera alors.",
        "Snotch utilise le service d'accessibilité d'Android pour une seule chose : " +
            "savoir quelle application vient de s'ouvrir, afin d'afficher l'écran de blocage quand une de vos règles s'applique.\n\n" +
            "Le service lit uniquement le nom de l'application au premier plan. Il ne lit pas le contenu de l'écran, " +
            "ni ce que vous tapez, ni vos messages. Ce nom reste sur votre téléphone, sauf en mode groupe : " +
            "si vous forcez un blocage, le nom de l'application est envoyé au serveur de votre groupe.\n\n" +
            "Dans les réglages qui vont s'ouvrir, touchez Snotch (parfois sous « Applications installées » " +
            "ou « Services téléchargés ») puis activez-le.\n\n" +
            "Vous pourrez le désactiver à tout moment au même endroit : le blocage s'arrêtera alors."
    )
}
