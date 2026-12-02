package fr.carreras.tempusfugit

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable

object Apps {
    class Info(val pkg: String, val label: String, val icon: Drawable?)

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    fun icon(ctx: Context, pkg: String): Drawable? =
        try { ctx.packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null }

    /** Applis qui ont une icône dans le tiroir, sauf TP Tempus Fugit. Triées par nom. */
    fun launchable(ctx: Context): List<Info> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ctx.packageName }
            .map { Info(it, label(ctx, it), null) }
            .sortedBy { it.label.lowercase() }
    }

    /** Lanceurs d'accueil : on ne les compte pas dans le temps d'écran. */
    fun launchers(ctx: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }.toSet()
    }

    /** Suggestions par défaut : les réseaux qui mangent le plus de temps, s'ils sont installés. */
    val SUGGESTED = listOf(
        "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
        "com.google.android.youtube", "com.snapchat.android", "com.twitter.android",
        "com.facebook.katana", "com.reddit.frontpage", "com.linkedin.android",
        "com.pinterest", "tv.twitch.android.app", "com.netflix.mediaclient"
    )
}
