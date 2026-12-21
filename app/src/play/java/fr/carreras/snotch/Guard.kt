package fr.carreras.snotch

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/**
 * Variante Play Store : surveillance par le service d'accessibilité [WatchService].
 * Pas de service de premier plan, pas d'affichage par-dessus les autres applis,
 * pas d'exemption de batterie : Android garde le service d'accessibilité actif.
 */
object Guard {

    /** Pas de notification permanente : l'autorisation n'est demandée que pour les alertes du groupe. */
    const val NOTIFICATIONS_AT_START = false

    /** Une seule autorisation obligatoire : le service d'accessibilité bloque et compte le temps. */
    fun ready(ctx: Context) = accessibilityOn(ctx)

    /** Sans l'accès aux données d'utilisation, le service tient lui-même le [Journal] du temps passé. */
    fun measuresItself(ctx: Context) = accessibilityOn(ctx)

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
            ctx.tv("Pour bloquer tes applis et compter ton temps, Snotch a besoin du service d'accessibilité. Il voit seulement quelle appli s'ouvre, jamais le contenu de l'écran.",
                "Pour bloquer vos applications et compter votre temps, Snotch a besoin du service d'accessibilité. Il voit seulement quelle application s'ouvre, jamais le contenu de l'écran."),
            "Activer le blocage",
            accessibilityOn(ctx)
        ) { activity ->
            // Divulgation exigée par Google avant d'envoyer vers les réglages d'accessibilité.
            AlertDialog.Builder(activity)
                .setTitle("Service d'accessibilité")
                .setMessage(disclosure(activity))
                .setPositiveButton("Accepter") { _, _ -> openAccessibility(activity) }
                .setNegativeButton("Refuser", null)
                .show()
        },
    )

    /** Facultatif : l'historique d'avant l'installation et un comptage tenu par Android. */
    fun extras(ctx: Context): List<Step> = listOf(
        Step(
            ctx.tv("Historique complet : avec l'accès aux données d'utilisation, Snotch montre aussi ton temps d'avant l'installation et compte avec les chiffres d'Android.",
                "Historique complet : avec l'accès aux données d'utilisation, Snotch montre aussi votre temps d'avant l'installation et compte avec les chiffres d'Android."),
            "Autoriser l'accès",
            Usage.hasPermission(ctx)
        ) { Usage.openSettings(it) },
    ) + PomoAlert.exactStep(ctx)

    /** Page de Snotch dans les réglages d'accessibilité quand Android le permet, sinon la liste. */
    private fun openAccessibility(activity: Activity) {
        val me = ComponentName(activity, WatchService::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            val direct = Intent(ACTION_ACCESSIBILITY_DETAILS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, me.flattenToString())
            if (runCatching { activity.startActivity(direct) }.isSuccess) return
        }
        activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private const val ACTION_ACCESSIBILITY_DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"

    private fun disclosure(ctx: Context): String = ctx.tv(
        "Snotch utilise le service d'accessibilité d'Android pour deux choses : " +
            "savoir quelle appli vient de s'ouvrir, afin d'afficher l'écran de blocage quand une de tes règles s'applique, " +
            "et compter le temps que tu passes sur chaque appli.\n\n" +
            "Le service lit uniquement le nom de l'appli au premier plan et l'heure à laquelle elle s'ouvre. " +
            "Il ne lit pas le contenu de l'écran, ni ce que tu tapes, ni tes messages. Ces informations restent " +
            "sur ton téléphone, sauf en mode groupe : ton groupe voit ton temps total du jour, le nombre " +
            "de fois où tu as forcé un blocage et le nom des applis que tu choisis d'y faire compter.\n\n" +
            "Dans les réglages qui vont s'ouvrir, active Snotch (s'il n'apparaît pas tout de suite, " +
            "cherche-le sous « Applis installées » ou « Services téléchargés »).\n\n" +
            "Tu pourras le désactiver à tout moment au même endroit : le blocage et le comptage s'arrêteront alors.",
        "Snotch utilise le service d'accessibilité d'Android pour deux choses : " +
            "savoir quelle application vient de s'ouvrir, afin d'afficher l'écran de blocage quand une de vos règles s'applique, " +
            "et compter le temps que vous passez sur chaque application.\n\n" +
            "Le service lit uniquement le nom de l'application au premier plan et l'heure à laquelle elle s'ouvre. " +
            "Il ne lit pas le contenu de l'écran, ni ce que vous tapez, ni vos messages. Ces informations restent " +
            "sur votre téléphone, sauf en mode groupe : votre groupe voit votre temps total du jour, le nombre " +
            "de fois où vous avez forcé un blocage et le nom des applications que vous choisissez d'y faire compter.\n\n" +
            "Dans les réglages qui vont s'ouvrir, activez Snotch (s'il n'apparaît pas tout de suite, " +
            "cherchez-le sous « Applications installées » ou « Services téléchargés »).\n\n" +
            "Vous pourrez le désactiver à tout moment au même endroit : le blocage et le comptage s'arrêteront alors."
    )
}
