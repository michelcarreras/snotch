package fr.carreras.snotch

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

class MainActivity : Activity() {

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
        render()
        if (store.inGroup) Group.sync(this) { if (!isFinishing) render() }
    }

    private fun render() {
        val col = page()
        col.title("Snotch")

        val usageOk = Usage.hasPermission(this)
        val serviceOk = BlockService.isEnabled(this)
        if (!usageOk || !serviceOk) setup(col, usageOk, serviceOk)
        if (!usageOk) return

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
    }

    private fun setup(col: LinearLayout, usageOk: Boolean, serviceOk: Boolean) {
        col.label("À régler une fois", 22)
        if (!usageOk) {
            col.text("1. Accès aux données d'utilisation, pour mesurer ton temps par appli.", 15f, top = 8)
            col.wideButton("Autoriser l'accès", primary = true, top = 8) {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }
        }
        if (!serviceOk) {
            col.text("2. Service d'accessibilité Snotch, pour bloquer les applis. Il voit seulement quelle appli est ouverte.", 15f, top = 14)
            col.wideButton("Activer le blocage", primary = usageOk, top = 8) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            if (Build.VERSION.SDK_INT >= 33) {
                col.text("Si l'option est grisée : ouvre les infos de l'appli, menu ⋮, « Autoriser les paramètres restreints », puis reviens ici.", 14f, Ui.MUTED, top = 8)
                col.wideButton("Infos de l'appli", top = 8) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }
        col.rule(24)
    }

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
