package fr.carreras.snotch

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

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

    @Volatile private var settingsCache: Set<String>? = null

    /**
     * Les Réglages ne se bloquent jamais : c'est par là qu'on désactive ou désinstalle Snotch
     * (exigence de Google pour le service d'accessibilité).
     */
    fun settings(ctx: Context): Set<String> = settingsCache ?: (
        setOf("com.android.settings") + listOfNotNull(
            ctx.packageManager.resolveActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), 0)
                ?.activityInfo?.packageName
        )
    ).also { settingsCache = it }

    /** Applis qui ont une icône dans le tiroir, sauf Snotch et les Réglages. Triées par nom. */
    fun launchable(ctx: Context): List<Info> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != ctx.packageName && it !in settings(ctx) }
            .map { Info(it, label(ctx, it), null) }
            .sortedBy { it.label.lowercase() }
    }

    /** Lanceurs d'accueil : on ne les compte pas dans le temps d'écran. */
    fun launchers(ctx: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName }.toSet()
    }

    /**
     * Ce qui reste toujours ouvert quand on ferme « tout le téléphone » : accueil, système, Snotch,
     * claviers, Réglages, horloge (pour le réveil), désinstallation et autorisations, et le téléphone et les SMS si [calls].
     */
    fun essentials(ctx: Context, calls: Boolean): Set<String> {
        // Revu toutes les minutes au plus : l'écran de blocage le consulte à chaque changement d'appli.
        val now = System.currentTimeMillis()
        essentialsCache[calls]?.let { (at, set) -> if (now - at < 60_000L) return set }
        return computeEssentials(ctx, calls).also { essentialsCache[calls] = now to it }
    }

    private val essentialsCache = java.util.concurrent.ConcurrentHashMap<Boolean, Pair<Long, Set<String>>>()

    private fun computeEssentials(ctx: Context, calls: Boolean): Set<String> {
        val s = mutableSetOf("android", "com.android.systemui", ctx.packageName)
        s += launchers(ctx)
        s += settings(ctx)
        s += clocks(ctx)
        s += installers(ctx)
        runCatching {
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .enabledInputMethodList.forEach { s += it.packageName }
        }
        if (calls) {
            s += listOf("com.android.phone", "com.android.server.telecom", "com.android.emergency",
                // Écran d'appel, séparé de l'appli Téléphone sur certains appareils (Samsung).
                "com.android.incallui", "com.samsung.android.incallui")
            runCatching { (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage }
                .getOrNull()?.let { s += it }
            runCatching { Telephony.Sms.getDefaultSmsPackage(ctx) }.getOrNull()?.let { s += it }
        }
        return s
    }

    /**
     * Les fenêtres système qui désinstallent une appli ou demandent une autorisation. Les bloquer empêcherait
     * de désinstaller Snotch, ce que Google interdit à une appli d'accessibilité.
     */
    private fun installers(ctx: Context): Set<String> =
        setOf("com.android.packageinstaller", "com.google.android.packageinstaller", "com.samsung.android.packageinstaller",
            "com.miui.packageinstaller", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.samsung.android.permissioncontroller") +
            ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_DELETE, Uri.parse("package:${ctx.packageName}")), 0)
                .map { it.activityInfo.packageName }

    /** L'horloge : un réveil ou un minuteur qui sonne ne doit jamais se retrouver derrière l'écran de blocage. */
    private fun clocks(ctx: Context): Set<String> =
        setOf("com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage",
            "com.coloros.alarmclock", "com.oneplus.deskclock") +
            ctx.packageManager.queryIntentActivities(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), 0)
                .map { it.activityInfo.packageName }

    /** Suggestions par défaut : les réseaux qui mangent le plus de temps, s'ils sont installés. */
    val SUGGESTED = listOf(
        "com.instagram.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
        "com.google.android.youtube", "com.snapchat.android", "com.twitter.android",
        "com.facebook.katana", "com.reddit.frontpage", "com.linkedin.android",
        "com.pinterest", "tv.twitch.android.app", "com.netflix.mediaclient"
    )
}
