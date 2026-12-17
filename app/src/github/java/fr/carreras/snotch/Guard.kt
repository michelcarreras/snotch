package fr.carreras.snotch

import android.content.Context
import android.content.Intent
import android.net.Uri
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

    fun start(ctx: Context) = BlockService.startIfReady(ctx)

    fun steps(ctx: Context): List<Step> {
        val pkg = Uri.parse("package:${ctx.packageName}")
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return listOf(
            Step(
                ctx.tv("Snotch doit voir quelle appli est ouverte et mesurer ton temps : accès aux données d'utilisation.",
                    "Snotch doit voir quelle application est ouverte et mesurer votre temps : accès aux données d'utilisation."),
                "Autoriser l'accès",
                Usage.hasPermission(ctx)
            ) { it.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
            Step(
                ctx.tv("Pour faire passer l'écran de blocage devant les autres applis, Snotch doit pouvoir s'afficher par-dessus.",
                    "Pour faire passer l'écran de blocage devant les autres applications, Snotch doit pouvoir s'afficher par-dessus."),
                "Autoriser l'affichage",
                Settings.canDrawOverlays(ctx)
            ) { it.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)) },
            Step(
                "Installation d'applis : pour que Snotch se mette à jour tout seul.",
                "Autoriser les mises à jour",
                Updater.canInstall(ctx)
            ) { it.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)) },
            Step(
                ctx.tv("Batterie sans restriction : sinon le téléphone peut couper Snotch en arrière-plan.",
                    "Batterie sans restriction : sinon le téléphone peut couper Snotch en arrière-plan."),
                "Retirer la restriction",
                pm.isIgnoringBatteryOptimizations(ctx.packageName)
            ) { it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)) },
        )
    }
}
