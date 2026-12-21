package fr.carreras.snotch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Variante GitHub : surveillance par un service de premier plan qui lit les données d'utilisation
 * et affiche l'écran de blocage par-dessus les autres applis.
 */
object Guard {

    /** La notification permanente du service exige l'autorisation dès le premier lancement. */
    const val NOTIFICATIONS_AT_START = true

    fun ready(ctx: Context) = Usage.hasPermission(ctx) && Settings.canDrawOverlays(ctx)

    /** Le temps vient toujours des données d'utilisation d'Android. */
    fun measuresItself(ctx: Context) = false

    fun start(ctx: Context) = BlockService.startIfReady(ctx)

    /** Les deux autorisations sans lesquelles Snotch ne bloque rien. */
    fun steps(ctx: Context): List<Step> {
        val pkg = Uri.parse("package:${ctx.packageName}")
        return listOf(
            Step(
                ctx.tv("Snotch doit voir quelle appli est ouverte et mesurer ton temps : accès aux données d'utilisation.",
                    "Snotch doit voir quelle application est ouverte et mesurer votre temps : accès aux données d'utilisation.") +
                    restricted(ctx),
                "Autoriser l'accès",
                Usage.hasPermission(ctx)
            ) { Usage.openSettings(it) },
            Step(
                ctx.tv("Pour faire passer l'écran de blocage devant les autres applis, Snotch doit pouvoir s'afficher par-dessus.",
                    "Pour faire passer l'écran de blocage devant les autres applications, Snotch doit pouvoir s'afficher par-dessus.") +
                    restricted(ctx),
                "Autoriser l'affichage",
                Settings.canDrawOverlays(ctx)
            ) { it.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)) },
        )
    }

    /** Facultatif : Snotch bloque sans, mais marche mieux avec. */
    fun extras(ctx: Context): List<Step> {
        val pkg = Uri.parse("package:${ctx.packageName}")
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return listOf(
            Step(
                "Mises à jour automatiques : Snotch installe lui-même ses nouvelles versions.",
                "Autoriser les mises à jour",
                Updater.canInstall(ctx)
            ) { it.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)) },
            Step(
                "Batterie sans restriction : utile sur Xiaomi, OPPO, realme ou Samsung, qui coupent parfois les applis en arrière-plan.",
                "Retirer la restriction",
                pm.isIgnoringBatteryOptimizations(ctx.packageName)
            ) { it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)) },
        ) + PomoAlert.exactStep(ctx)
    }

    /** Android 13 et plus grisent ces réglages pour une appli installée par APK. */
    private fun restricted(ctx: Context) = if (Build.VERSION.SDK_INT < 33) "" else ctx.tv(
        "\n\nSi l'option est grisée : Infos de l'appli Snotch, menu ⋮ en haut à droite, « Autoriser les paramètres restreints », puis réessaie.",
        "\n\nSi l'option est grisée : Infos de l'application Snotch, menu ⋮ en haut à droite, « Autoriser les paramètres restreints », puis réessayez."
    )
}
