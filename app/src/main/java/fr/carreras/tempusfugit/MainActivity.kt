package fr.carreras.tempusfugit

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class MainActivity : Activity() {

    companion object {
        @Volatile var visible = false
    }

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        visible = true
        BlockService.startIfReady(this)
        render()
        if (System.currentTimeMillis() - store.lastUpdateCheck > 30 * 60_000) Updater.check(this, interactive = false)
        if (store.inGroup) Group.sync(this) { if (!isFinishing) render() }
    }

    private fun render() {
        val col = page()
        col.title("TP Tempus Fugit")

        setup(col)
        if (!Usage.hasPermission(this)) return

        // --- temps restant ---
        val b = Rules.budget(this, store, fresh = true)
        val focus = Rules.focusActive(store)
        val sched = Rules.inSchedule(store)
        col.label(if (b.group) "Temps restant pour le groupe" else "Temps restant aujourd'hui", 22)
        val big = when {
            store.blocked.isEmpty() -> "—"
            focus || sched -> "0 min"
            else -> Store.duration(b.remainingMs)
        }
        col.text(big, 56f, if (b.exhausted || focus || sched) Ui.ACCENT else Ui.INK, Ui.DISPLAY, 2)
        val frac = if (b.limitMs == 0L) 1f else b.usedMs.toFloat() / b.limitMs
        col.bar(frac, 6)
        val status = when {
            store.blocked.isEmpty() -> "Choisis d'abord les applis à surveiller."
            focus -> "Concentration en cours jusqu'à ${Rules.clock(store.focusUntil)} : les applis choisies sont bloquées."
            sched -> "Plage bloquée jusqu'à ${Store.hhmm(store.scheduleEnd)}."
            else -> "${Store.duration(b.usedMs)} utilisées sur ${Store.duration(b.limitMs)}."
        }
        col.text(status, 15f, Ui.MUTED, top = 8)
        if (store.cravedToday > 0) {
            col.text("Tu as forcé le blocage ${store.cravedToday} fois aujourd'hui.", 15f, Ui.ACCENT, top = 4)
        }

        // --- applis surveillées ---
        col.label("Applis bloquées")
        val usage = Usage.today(this)
        if (store.blocked.isEmpty()) {
            col.text("Aucune pour l'instant.", 15f, Ui.MUTED, top = 8)
        } else {
            store.blocked.sortedByDescending { usage[it] ?: 0L }.forEach { pkg ->
                appLine(col, pkg, Store.duration(usage[pkg] ?: 0L))
            }
        }
        col.wideButton("Choisir les applis", primary = store.blocked.isEmpty()) {
            startActivity(Intent(this, AppsActivity::class.java))
        }

        // --- règles ---
        col.label("Règles")
        val lines = mutableListOf<String>()
        lines += if (store.dailyLimitMin == 0) "Bloquées toute la journée"
        else "Limite de ${Store.duration(store.dailyLimitMin * 60_000L)} par jour"
        if (store.scheduleOn) lines += "Plage bloquée de ${Store.hhmm(store.scheduleStart)} à ${Store.hhmm(store.scheduleEnd)}"
        col.text(lines.joinToString("\n"), 16f, top = 8)
        col.buttonRow(
            "Règles" to { startActivity(Intent(this, RulesActivity::class.java)) },
            (if (focus) "Arrêter" else "Concentration 1 h") to {
                store.focusUntil = if (focus) 0 else System.currentTimeMillis() + 60 * 60_000
                render()
            }
        )

        // --- groupe ---
        col.label("Groupe")
        if (store.inGroup) {
            val st = runCatching { JSONObject(store.groupStatus) }.getOrNull()
            val name = st?.optJSONObject("group")?.optString("name") ?: "…"
            val n = st?.optJSONArray("members")?.length() ?: 0
            col.text("$name · $n membre${if (n > 1) "s" else ""}", 16f, top = 8)
        } else {
            col.text("Réduisez votre temps d'écran à plusieurs : un temps commun, et le groupe est prévenu quand quelqu'un craque.", 15f, Ui.MUTED, top = 8)
        }
        col.wideButton(if (store.inGroup) "Voir le groupe" else "Créer ou rejoindre un groupe") {
            startActivity(Intent(this, GroupActivity::class.java))
        }

        // --- temps d'écran global ---
        col.label("Temps d'écran aujourd'hui")
        val skip = Apps.launchers(this) + packageName + "com.android.systemui"
        val top = usage.filterKeys { it !in skip }.entries.sortedByDescending { it.value }
        col.text(Store.duration(top.sumOf { it.value }), 28f, Ui.INK, Ui.DISPLAY, 6)
        top.take(6).forEach { (pkg, ms) -> appLine(col, pkg, Store.duration(ms)) }

        // --- version ---
        col.rule(30)
        val info = col.text(Updater.summary(this), 13f, Ui.MUTED, top = 14)
        if (Updater.ENABLED) col.wideButton("Vérifier maintenant", top = 8) {
            info.text = "Vérification…"
            Updater.check(this, interactive = true) { msg -> info.text = msg }
        }
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    private fun setup(col: LinearLayout) {
        val usageOk = Usage.hasPermission(this)
        val overlayOk = Settings.canDrawOverlays(this)
        val installOk = Updater.canInstall(this)
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batteryOk = pm.isIgnoringBatteryOptimizations(packageName)
        if (usageOk && overlayOk && installOk && batteryOk) return

        col.label("À régler une fois", 22)
        var first = true
        fun step(text: String, button: String, intent: Intent) {
            col.text(text, 15f, top = 12)
            col.wideButton(button, primary = first, top = 8) {
                runCatching { startActivity(intent) }.onFailure {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()))
                }
            }
            first = false
        }
        if (!usageOk) step(
            "Accès aux données d'utilisation : pour savoir quelle appli est ouverte et mesurer ton temps.",
            "Autoriser l'accès", Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        )
        if (!overlayOk) step(
            "Affichage par-dessus les autres applis : pour faire passer l'écran de blocage devant.",
            "Autoriser l'affichage", Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri())
        )
        if (!installOk) step(
            "Installation d'applis : pour que TP Tempus Fugit se mette à jour tout seul.",
            "Autoriser les mises à jour", Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri())
        )
        if (!batteryOk) step(
            "Batterie sans restriction : sinon le téléphone peut couper TP Tempus Fugit en arrière-plan.",
            "Retirer la restriction",
            if (Updater.DIRECT_BATTERY_REQUEST) Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri())
            else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        )
        col.rule(24)
    }

    private fun pkgUri(): Uri = Uri.parse("package:$packageName")

    private fun appLine(col: LinearLayout, pkg: String, right: String) {
        val r = row()
        r.setPadding(0, dp(10), 0, 0)
        val icon = ImageView(this).apply { setImageDrawable(Apps.icon(this@MainActivity, pkg)) }
        r.addView(icon, LinearLayout.LayoutParams(dp(28), dp(28)))
        val name = TextView(this).apply {
            text = Apps.label(this@MainActivity, pkg); textSize = 16f; setTextColor(Ui.INK)
            isSingleLine = true
        }
        r.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
        val t = TextView(this).apply {
            text = right; textSize = 15f; setTextColor(Ui.MUTED); gravity = Gravity.END
            fontFeatureSettings = "tnum"
        }
        r.addView(t)
        col.addView(r)
    }
}
