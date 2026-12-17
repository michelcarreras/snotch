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
import org.json.JSONObject

class MainActivity : Activity() {

    companion object {
        @Volatile var visible = false
    }

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
        // Avant l'accueil, c'est lui qui demande les autorisations, notifications comprises.
        // Qui a déjà donné l'accès aux données d'usage avait déjà installé l'appli : pas d'accueil.
        if (!store.onboarded && Usage.hasPermission(this)) store.onboarded = true
        // Une seule demande au lancement ; ensuite l'écran Groupe propose de les réactiver.
        if (store.onboarded && (Guard.NOTIFICATIONS_AT_START || store.inGroup) && !store.notifAsked) Notif.ask(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notif.onResult(this, requestCode, grantResults)
    }

    override fun onResume() {
        super.onResume()
        if (!store.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        visible = true
        Pomodoro.sync(this)
        Guard.start(this)
        render()
        if (System.currentTimeMillis() - store.lastUpdateCheck > 30 * 60_000) Updater.check(this, interactive = false)
        if (store.inGroup) Group.sync(this) { if (!isFinishing) render() }
    }

    private var tab = 0

    private val tabs get() = listOf(
        "Concentration" to R.drawable.ic_tab_focus,
        tv("Mes applis", "Mes applications") to R.drawable.ic_tab_apps,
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
        Ui.applyTheme(this)
        val col = page(back = false, bottom = tabBar())
        header(col, tabs[tab].first)
        setup(col)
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

    /** Titre de l'écran, avec la roue dentée des paramètres à droite. */
    private fun header(col: LinearLayout, title: String) {
        val r = row()
        r.addView(TextView(this).apply {
            text = title; textSize = 30f; setTextColor(Ui.INK); typeface = Ui.DISPLAY
        }, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_settings)
            setColorFilter(Ui.INK)
            contentDescription = "Paramètres"
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    private fun focusTab(col: LinearLayout) {
        val now = System.currentTimeMillis()
        val pomoOn = Pomodoro.active(store)
        val focus = Rules.focusActive(store)
        val breakEnd = store.pomoEnd + store.pomoBreakMin * 60_000L
        val onBreak = !focus && store.pomoEnd != 0L && now >= store.pomoEnd && now < breakEnd
        val pomo = store.pomoFocusMin
        val dnd = Pomodoro.dndGranted(this)

        col.text(
            when {
                pomoOn && dnd -> tv("Notifications coupées et autres applis fermées jusqu'à ${Rules.clock(store.focusUntil)}.",
                    "Notifications coupées et autres applications fermées jusqu'à ${Rules.clock(store.focusUntil)}.")
                pomoOn -> tv("Autres applis fermées jusqu'à ${Rules.clock(store.focusUntil)}.",
                    "Autres applications fermées jusqu'à ${Rules.clock(store.focusUntil)}.")
                focus -> "Concentration jusqu'à ${Rules.clock(store.focusUntil)}"
                onBreak -> tv("Pause jusqu'à ${Rules.clock(breakEnd)}. Tu as bien bossé.", "Pause jusqu'à ${Rules.clock(breakEnd)}. Bon travail.")
                else -> tv("Un pomodoro coupe les notifications et ferme toutes les autres applis jusqu'à la fin.",
                    "Un pomodoro coupe les notifications et ferme toutes les autres applications jusqu'à la fin.")
            },
            16f, if (focus) Ui.ACCENT else Ui.MUTED, top = 10
        )

        val glass = HourglassView(this)
        when {
            focus -> {
                val t0 = store.focusStart
                glass.start = if (t0 in 1 until store.focusUntil) t0 else store.focusUntil - pomo * 60_000L
                glass.end = store.focusUntil
                glass.label = if (pomoOn) "Concentration" else "Session"
            }
            onBreak -> {
                glass.start = store.pomoEnd; glass.end = breakEnd
                glass.label = "Pause"; glass.sandColor = Ui.OK
            }
            else -> { glass.idleText = "%02d:00".format(pomo); glass.label = "Pomodoro" }
        }
        glass.onEnd = { Pomodoro.sync(this); if (!isFinishing && tab == 0) render() }
        col.addView(glass, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        if (pomoOn) {
            col.wideButton("Arrêter le pomodoro", top = 16) {
                android.app.AlertDialog.Builder(this)
                    .setTitle("Arrêter le pomodoro ?")
                    .setMessage(tv("La session s'arrête, les notifications reviennent et le sablier repart de zéro.",
                        "La session s'arrête, les notifications reviennent et le sablier repart de zéro."))
                    .setPositiveButton("Arrêter quand même") { _, _ -> Pomodoro.stop(this, store); render() }
                    .setNegativeButton("Continuer à bosser", null)
                    .show()
            }
            return
        }
        if (focus) {
            col.wideButton("Arrêter", primary = true, top = 16) { Pomodoro.stop(this, store); render() }
            return
        }

        col.wideButton("Lancer un pomodoro de $pomo min", primary = true, top = 16) { askThenStart() }
        stepperRow(col, "Concentration", "$pomo min") { store.pomoFocusMin += it * 5; render() }
        stepperRow(col, "Pause", "${store.pomoBreakMin} min") { store.pomoBreakMin += it; render() }
        col.addView(android.widget.Switch(this).apply {
            text = "Téléphone et SMS restent ouverts"
            textSize = 15f
            setTextColor(Ui.INK)
            isChecked = store.pomoCalls
            setOnCheckedChangeListener { _, on -> store.pomoCalls = on }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        col.wideButton("Applis autorisées (${store.pomoAllowed.size})", top = 10) {
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_POMO, true))
        }
        if (!dnd) {
            col.text(tv("Pour couper aussi les notifications, autorise Snotch à régler Ne pas déranger.",
                "Pour couper aussi les notifications, autorisez Snotch à régler Ne pas déranger."), 14f, Ui.MUTED, top = 14)
            col.wideButton("Autoriser Ne pas déranger", top = 8) { Pomodoro.openDndSettings(this) }
        }

        col.label("Autres sessions")
        if (store.blocked.isEmpty()) {
            col.text(tv("Choisis d'abord les applis à bloquer dans l'onglet Mes applis.",
                "Choisissez d'abord les applications à bloquer dans l'onglet Mes applications."), 15f, Ui.INK, top = 8)
        } else {
            fun start(min: Int) {
                store.focusStart = System.currentTimeMillis()
                store.focusUntil = store.focusStart + min * 60_000L
                store.pomoEnd = 0
                render()
            }
            col.text("Seules tes applis bloquées sont fermées, les notifications restent actives."
                .let { tv(it, "Seules vos applications bloquées sont fermées, les notifications restent actives.") }, 14f, Ui.MUTED, top = 6)
            col.buttonRow("50 min" to { start(50) }, "1 h" to { start(60) }, "2 h" to { start(120) })
        }
    }

    /** Propose une fois d'autoriser Ne pas déranger avant le premier pomodoro. */
    private fun askThenStart() {
        if (Pomodoro.dndGranted(this) || store.dndAsked) { Pomodoro.start(this, store); render(); return }
        store.dndAsked = true
        android.app.AlertDialog.Builder(this)
            .setTitle("Couper les notifications ?")
            .setMessage(tv("Pour couper les notifications pendant le pomodoro, Android demande d'autoriser Snotch à régler Ne pas déranger. Tu peux aussi lancer sans.",
                "Pour couper les notifications pendant le pomodoro, Android demande d'autoriser Snotch à régler Ne pas déranger. Vous pouvez aussi lancer sans."))
            .setPositiveButton("Autoriser") { _, _ -> Pomodoro.openDndSettings(this) }
            .setNegativeButton("Lancer sans") { _, _ -> Pomodoro.start(this, store); render() }
            .show()
    }

    /** Ligne « nom  −  valeur  + ». */
    private fun stepperRow(col: LinearLayout, name: String, value: String, change: (Int) -> Unit) {
        val r = row()
        r.addView(TextView(this).apply { text = name; textSize = 15f; setTextColor(Ui.INK); typeface = Ui.BODY },
            LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(button("−") { change(-1) }.apply { minWidth = dp(44); minimumWidth = dp(44) }, LinearLayout.LayoutParams(dp(48), dp(44)))
        r.addView(TextView(this).apply {
            text = value; textSize = 15f; setTextColor(Ui.INK); typeface = Ui.BODY_BOLD; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(72), -2))
        r.addView(button("+") { change(1) }.apply { minWidth = dp(44); minimumWidth = dp(44) }, LinearLayout.LayoutParams(dp(48), dp(44)))
        col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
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
            store.blocked.isEmpty() -> tv("Choisis d'abord les applis à surveiller.", "Choisissez d'abord les applications à surveiller.")
            focus -> "Concentration en cours jusqu'à ${Rules.clock(store.focusUntil)} : les applis choisies sont bloquées."
            sched -> "Plage bloquée jusqu'à ${Store.hhmm(store.scheduleEnd)}."
            else -> "${Store.duration(b.usedMs)} utilisées sur ${Store.duration(b.limitMs)}."
        }
        col.text(status, 15f, Ui.MUTED, top = 8)
        if (store.cravedToday > 0) {
            col.text(tv("Tu as forcé le blocage ${store.cravedToday} fois aujourd'hui.", "Vous avez forcé le blocage ${store.cravedToday} fois aujourd'hui."), 15f, Ui.ACCENT, top = 4)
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
            col.text(tv("Réduis ton temps d'écran à plusieurs : un temps commun, et le groupe est prévenu quand quelqu'un craque.",
                "Réduisez votre temps d'écran à plusieurs : un temps commun, et le groupe est prévenu quand quelqu'un craque."), 15f, Ui.MUTED, top = 10)
        }
        col.wideButton(if (store.inGroup) "Voir le groupe" else "Créer ou rejoindre un groupe", primary = !store.inGroup, top = 20) {
            startActivity(Intent(this, GroupActivity::class.java))
        }
    }

    private val stats = Stats.State()

    private fun timeTab(col: LinearLayout) {
        val b = Stats.build(this, col, stats, null) { render() }
        val skip = Stats.skipSet(this)
        val to = minOf(System.currentTimeMillis(), b.last())
        val top = Usage.range(this, b.first(), to).filterKeys { it !in skip }
            .entries.sortedByDescending { it.value }
        col.label(if (stats.week) "Sur la semaine" else "Par appli", 24)
        if (top.isEmpty()) col.text("Rien à afficher pour l'instant.", 15f, Ui.MUTED, top = 8)
        top.forEach { (pkg, ms) -> appLine(col, pkg, Store.duration(ms)).setOnClickListener { Stats.open(this, pkg) } }
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    /** Bandeau « À régler » : les autorisations qui manquent encore. */
    private fun setup(col: LinearLayout) {
        val steps = Guard.steps(this).filter { !it.done }
        if (steps.isEmpty()) return

        if (!Usage.hasPermission(this)) {
            col.text(
                tv("Snotch ne mesure pas encore ton temps : autorise l'accès aux données d'utilisation pour qu'il puisse bloquer tes applis.",
                    "Snotch ne mesure pas encore votre temps : autorisez l'accès aux données d'utilisation pour qu'il puisse bloquer vos applications."),
                15f, Ui.ACCENT, Ui.BODY_BOLD, 12
            )
        }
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

    private fun appLine(col: LinearLayout, pkg: String, right: String): View {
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
        return r
    }
}
