package fr.carreras.tempusfugit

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
        val list = ArrayList<Step>()
        if (!Usage.hasPermission(ctx)) list += Step(
            "Accès aux données d'utilisation : pour savoir quelle appli est ouverte et mesurer ton temps.",
            "Autoriser l'accès"
        ) { it.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        if (!Settings.canDrawOverlays(ctx)) list += Step(
            "Affichage par-dessus les autres applis : pour faire passer l'écran de blocage devant.",
            "Autoriser l'affichage"
        ) { it.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)) }
        if (!Updater.canInstall(ctx)) list += Step(
            "Installation d'applis : pour que TP Tempus Fugit se mette à jour tout seul.",
            "Autoriser les mises à jour"
        ) { it.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg)) }
        if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) list += Step(
            "Batterie sans restriction : sinon le téléphone peut couper TP Tempus Fugit en arrière-plan.",
            "Retirer la restriction"
        ) { it.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)) }
        return list
    }
}
