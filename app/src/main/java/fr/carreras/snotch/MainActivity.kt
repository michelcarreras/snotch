package fr.carreras.snotch

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

class MainActivity : Activity() {

    companion object {
        @Volatile var visible = false
        private const val PRIVACY_URL = "https://github.com/michelcarreras/snotch/blob/main/PRIVACY.md"
    }

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
        // Une seule demande au lancement ; ensuite l'écran Groupe propose de les réactiver.
        if ((Guard.NOTIFICATIONS_AT_START || store.inGroup) && !store.notifAsked) Notif.ask(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notif.onResult(this, requestCode, grantResults)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        Guard.start(this)
        render()
        if (System.currentTimeMillis() - store.lastUpdateCheck > 30 * 60_000) Updater.check(this, interactive = false)
        if (store.inGroup) Group.sync(this) { if (!isFinishing) render() }
    }

    private var tab = 0

    private val tabs = listOf(
        "Concentration" to R.drawable.ic_tab_focus,
        "Mes applis" to R.drawable.ic_tab_apps,
        "Groupes" to R.drawable.ic_tab_group,
        "Temps" to R.drawable.ic_tab_time,
    )

    private fun tabBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Ui.PAPER)
        }
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(View(this@MainActivity).apply { setBackgroundColor(Ui.LINE) },
                LinearLayout.LayoutParams(-1, dp(1)))
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        tabs.forEachIndexed { i, (name, res) ->
            val color = if (i == tab) Ui.ACCENT else Ui.MUTED
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(8))
                setOnClickListener { if (tab != i) { tab = i; render() } }
            }
            item.addView(ImageView(this).apply {
                setImageResource(res); setColorFilter(color)
            }, LinearLayout.LayoutParams(dp(24), dp(24)))
            item.addView(TextView(this).apply {
                text = name; textSize = 11f; setTextColor(color); typeface = Ui.BODY_BOLD
                gravity = Gravity.CENTER; isSingleLine = true
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2) })
            bar.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        return line
    }

    private fun render() {
        val ready = Usage.hasPermission(this)
        val col = page(back = false, bottom = if (ready) tabBar() else null)
        col.title(if (!ready) "Snotch" else tabs[tab].first)

        setup(col)
        if (!ready) {
            privacyLink(col)
            return
        }
        when (tab) {
            0 -> focusTab(col)
            1 -> appsTab(col)
            2 -> groupTab(col)
            else -> timeTab(col)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    private fun focusTab(col: LinearLayout) {
        val focus = Rules.focusActive(store)
        col.text(
            if (focus) "Concentration jusqu'à ${Rules.clock(store.focusUntil)}"
            else "Bloque tes applis pendant un temps donné. 25 minutes pour un pomodoro, 1 heure pour une séance longue.",
            16f, if (focus) Ui.ACCENT else Ui.MUTED, top = 10
        )
        if (store.blocked.isEmpty()) {
            col.text("Choisis d'abord les applis à bloquer dans l'onglet Mes applis.", 15f, Ui.INK, top = 14)
            return
        }
        if (focus) {
            col.wideButton("Arrêter", primary = true, top = 24) { store.focusUntil = 0; render() }
        } else {
            fun start(min: Int) { store.focusUntil = System.currentTimeMillis() + min * 60_000L; render() }
            col.wideButton("Pomodoro 25 min", primary = true, top = 24) { start(25) }
            col.buttonRow("50 min" to { start(50) }, "1 h" to { start(60) }, "2 h" to { start(120) })
        }
    }

    private fun appsTab(col: LinearLayout) {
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

        col.label("Règles")
        val lines = mutableListOf<String>()
        lines += if (store.dailyLimitMin == 0) "Bloquées toute la journée"
        else "Limite de ${Store.duration(store.dailyLimitMin * 60_000L)} par jour"
        if (store.scheduleOn) lines += "Plage bloquée de ${Store.hhmm(store.scheduleStart)} à ${Store.hhmm(store.scheduleEnd)}"
        col.text(lines.joinToString("\n"), 16f, top = 8)
        col.wideButton("Modifier les règles") { startActivity(Intent(this, RulesActivity::class.java)) }
    }

    private fun groupTab(col: LinearLayout) {
        if (store.inGroup) {
            val st = runCatching { JSONObject(store.groupStatus) }.getOrNull()
            val name = st?.optJSONObject("group")?.optString("name") ?: "…"
            val n = st?.optJSONArray("members")?.length() ?: 0
            col.text("$name · $n membre${if (n > 1) "s" else ""}", 18f, top = 10)
        } else {
            col.text("Réduisez votre temps d'écran à plusieurs : un temps commun, et le groupe est prévenu quand quelqu'un craque.", 15f, Ui.MUTED, top = 10)
        }
        col.wideButton(if (store.inGroup) "Voir le groupe" else "Créer ou rejoindre un groupe", primary = !store.inGroup, top = 20) {
            startActivity(Intent(this, GroupActivity::class.java))
        }
    }

    private fun timeTab(col: LinearLayout) {
        val usage = Usage.today(this)
        val skip = Apps.launchers(this) + packageName + "com.android.systemui"
        val top = usage.filterKeys { it !in skip }.entries.sortedByDescending { it.value }
        col.label("Aujourd'hui", 22)
        col.text(Store.duration(top.sumOf { it.value }), 40f, Ui.INK, Ui.DISPLAY, 6)
        if (top.isEmpty()) col.text("Rien à afficher pour l'instant.", 15f, Ui.MUTED, top = 8)
        top.forEach { (pkg, ms) -> appLine(col, pkg, Store.duration(ms)) }

        col.rule(30)
        val info = col.text(Updater.summary(this), 13f, Ui.MUTED, top = 14)
        if (Updater.ENABLED) col.wideButton("Vérifier maintenant", top = 8) {
            info.text = "Vérification…"
            Updater.check(this, interactive = true) { msg -> info.text = msg }
        }
        privacyLink(col)
    }

    private fun privacyLink(col: LinearLayout) {
        col.wideButton("Politique de confidentialité", top = 8) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
                .onFailure { Toast.makeText(this, PRIVACY_URL, Toast.LENGTH_LONG).show() }
        }
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    private fun setup(col: LinearLayout) {
        val steps = Guard.steps(this)
        if (steps.isEmpty()) return

        col.label("À régler une fois", 22)
        steps.forEachIndexed { n, step ->
            col.text(step.text, 15f, top = 12)
            col.wideButton(step.button, primary = n == 0, top = 8) {
                runCatching { step.open(this) }.onFailure {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()))
                }
            }
        }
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
