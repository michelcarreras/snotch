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

class MainActivity : Activity() {

    companion object {
        @Volatile var visible = false
        /** Onglet à ouvrir (la notification du bilan ouvre « Temps », en vue Semaine). */
        const val EXTRA_TAB = "tab"
        const val TAB_APPS = 0
        const val TAB_GROUP = 1
        const val TAB_TIME = 2
        const val TAB_FOCUS = 3
        const val EXTRA_WEEK = "week"
    }

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        tab = savedInstanceState?.getInt("tab") ?: intent.getIntExtra(EXTRA_TAB, store.lastTab)
        if (intent.getBooleanExtra(EXTRA_WEEK, false)) stats.week = true
        // Avant l'accueil, c'est lui qui demande les autorisations, notifications comprises.
        // Qui a déjà donné l'accès aux données d'usage avait déjà installé l'appli : pas d'accueil.
        if (!store.onboarded && Usage.available(this)) store.onboarded = true
        // Une seule demande au lancement ; ensuite l'écran Groupe propose de les réactiver.
        if (store.onboarded && (Guard.NOTIFICATIONS_AT_START || store.inGroup) && !store.notifAsked) Notif.ask(this)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notif.onResult(this, requestCode, grantResults)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(EXTRA_TAB)) tab = intent.getIntExtra(EXTRA_TAB, store.lastTab)
        if (intent.getBooleanExtra(EXTRA_WEEK, false)) stats.week = true
    }

    override fun onResume() {
        super.onResume()
        if (!store.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        visible = true
        WeeklyReport.schedule(this)
        Pomodoro.sync(this)
        Guard.start(this)
        render()
        if (System.currentTimeMillis() - store.lastUpdateCheck > 30 * 60_000) Updater.check(this, interactive = false)
        if (store.inGroup) Group.sync(this) { if (!isFinishing) render() }
    }

    private var tab = 0

    private val tabs get() = listOf(
        tv("Mes applis", "Mes applications") to R.drawable.ic_tab_apps,
        "Groupes" to R.drawable.ic_tab_group,
        "Temps" to R.drawable.ic_tab_time,
        "Concentration" to R.drawable.ic_tab_focus,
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
        store.lastTab = tab
        val col = page(back = false, bottom = tabBar())
        header(col, tabs[tab].first)
        setup(col)
        when (tab) {
            TAB_APPS -> appsTab(col)
            TAB_GROUP -> groupTab(col)
            TAB_TIME -> timeTab(col)
            else -> focusTab(col)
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
        val focus = Pomodoro.active(store)
        val breakEnd = store.pomoEnd + store.pomoBreakMin * 60_000L
        val onBreak = !focus && store.pomoEnd != 0L && now >= store.pomoEnd && now < breakEnd
        val pomo = store.pomoFocusMin
        val dnd = Pomodoro.dndGranted(this)

        col.text(
            when {
                focus && dnd -> tv("Notifications coupées et autres applis fermées jusqu'à ${Rules.clock(store.focusUntil)}.",
                    "Notifications coupées et autres applications fermées jusqu'à ${Rules.clock(store.focusUntil)}.")
                focus -> tv("Autres applis fermées jusqu'à ${Rules.clock(store.focusUntil)}.",
                    "Autres applications fermées jusqu'à ${Rules.clock(store.focusUntil)}.")
                onBreak -> tv("Pause jusqu'à ${Rules.clock(breakEnd)}. Tu as bien bossé.", "Pause jusqu'à ${Rules.clock(breakEnd)}. Bon travail.")
                else -> tv("Un pomodoro coupe les notifications et ferme toutes les autres applis jusqu'à la fin.",
                    "Un pomodoro coupe les notifications et ferme toutes les autres applications jusqu'à la fin.")
            },
            16f, if (focus) Ui.ACCENT else Ui.MUTED, top = 10
        )

        val keepOn = store.pomoScreenOn && (focus || onBreak)
        if (keepOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val glass = HourglassView(this)
        when {
            focus -> {
                val t0 = store.focusStart
                glass.start = if (t0 in 1 until store.focusUntil) t0 else store.focusUntil - pomo * 60_000L
                glass.end = store.focusUntil
                glass.label = "Concentration"
            }
            onBreak -> {
                glass.start = store.pomoEnd; glass.end = breakEnd
                glass.label = "Pause"; glass.sandColor = Ui.OK
            }
            else -> { glass.idleText = "%02d:00".format(pomo); glass.label = "Pomodoro" }
        }
        glass.onEnd = { Pomodoro.sync(this); if (!isFinishing && tab == TAB_FOCUS) render() }
        col.addView(glass, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        col.addView(android.widget.Switch(this).apply {
            text = "Garder l'écran allumé"
            textSize = 15f
            setTextColor(Ui.INK)
            isChecked = store.pomoScreenOn
            setOnCheckedChangeListener { _, on -> store.pomoScreenOn = on; render() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })

        if (focus) {
            val stopLabel = "Arrêter le pomodoro"
            if (store.strictFocus) {
                col.text("Mode strict : impossible d'arrêter avant la fin.", 14f, Ui.MUTED, top = 16)
                return
            }
            col.wideButton(stopLabel, top = 16) {
                android.app.AlertDialog.Builder(this)
                    .setTitle("$stopLabel ?")
                    .setMessage(tv("La session s'arrête, les notifications reviennent et le sablier repart de zéro.",
                        "La session s'arrête, les notifications reviennent et le sablier repart de zéro."))
                    .setPositiveButton("Arrêter quand même") { _, _ -> Pomodoro.stop(this, store); render() }
                    .setNegativeButton("Continuer à bosser", null)
                    .show()
            }
            return
        }

        if (onBreak) {
            col.wideButton("Arrêter le pomodoro", top = 16) { Pomodoro.stop(this, store); render() }
        }
        col.wideButton("Lancer un pomodoro de $pomo min", primary = true, top = 16) { askThenStart() }
        stepperRow(col, "Concentration", "$pomo min") { store.pomoFocusMin += it * 5; render() }
        if (store.pomoChain) stepperRow(col, "Pause", "${store.pomoBreakMin} min") { store.pomoBreakMin += it; render() }
        col.addView(android.widget.Switch(this).apply {
            text = "Téléphone et SMS restent ouverts"
            textSize = 15f
            setTextColor(Ui.INK)
            isChecked = store.pomoCalls
            setOnCheckedChangeListener { _, on -> store.pomoCalls = on }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        col.wideButton("Toujours autorisées (${store.alwaysAllowed.size})", top = 10) {
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_POMO, true))
        }
        if (!dnd) {
            col.text(tv("Pour couper aussi les notifications, autorise Snotch à régler Ne pas déranger.",
                "Pour couper aussi les notifications, autorisez Snotch à régler Ne pas déranger."), 14f, Ui.MUTED, top = 14)
            col.wideButton("Autoriser Ne pas déranger", top = 8) { Pomodoro.openDndSettings(this) }
        }

        col.wideButton(if (store.pomoChain) "Mode : enchaîner avec des pauses" else "Mode : un seul pomodoro", top = 14) {
            store.pomoChain = !store.pomoChain; render()
        }
        col.text(
            if (store.pomoChain) tv("Concentration et pause se suivent jusqu'à ce que tu arrêtes. Touche le bouton pour ne faire qu'un seul pomodoro.",
                "Concentration et pause se suivent jusqu'à ce que vous arrêtiez. Touchez le bouton pour ne faire qu'un seul pomodoro.")
            else tv("Le pomodoro s'arrête à la fin de la concentration. Touche le bouton pour enchaîner avec des pauses.",
                "Le pomodoro s'arrête à la fin de la concentration. Touchez le bouton pour enchaîner avec des pauses."),
            14f, Ui.MUTED, top = 6)
    }

    /** Propose une fois d'autoriser Ne pas déranger avant la première session. */
    private fun askThenStart() {
        if (Pomodoro.dndGranted(this) || store.dndAsked) { Pomodoro.start(this, store); render(); return }
        store.dndAsked = true
        android.app.AlertDialog.Builder(this)
            .setTitle("Couper les notifications ?")
            .setMessage(tv("Pour couper les notifications pendant la session, Android demande d'autoriser Snotch à régler Ne pas déranger. Tu peux aussi lancer sans.",
                "Pour couper les notifications pendant la session, Android demande d'autoriser Snotch à régler Ne pas déranger. Vous pouvez aussi lancer sans."))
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
        val rules = store.rules
        val b = Rules.tightest(this, store, fresh = true)
        // Sans règle perso, un groupe qui compte tout le téléphone ou une sélection donne quand même un temps.
        val none = store.rules.none { it.hasApps } && b == null
        val focus = Rules.focusActive(store)
        val status = when {
            none -> tv("Crée une règle pour choisir les applis à surveiller.", "Créez une règle pour choisir les applications à surveiller.")
            store.paused -> if (store.pauseUntil == Store.PAUSE_MANUAL) "Snotch est en pause : rien n'est bloqué. Tu la relances dans Paramètres > Blocage."
                .let { tv(it, "Snotch est en pause : rien n'est bloqué. Vous la relancez dans Paramètres > Blocage.") }
                else "Snotch est en pause jusqu'au ${java.text.SimpleDateFormat("d MMMM", java.util.Locale.FRANCE).format(java.util.Date(store.pauseUntil - 1))} inclus : rien n'est bloqué."
            focus -> "Concentration en cours jusqu'à ${Rules.clock(store.focusUntil)} : tout est fermé sauf les applis autorisées."
            else -> null
        }
        if (status != null) col.text(status, 15f, Ui.MUTED, top = 16)
        History.streak(this)?.let { n ->
            col.text(
                when (n) {
                    0 -> tv("Série interrompue aujourd'hui : tu as forcé une de tes règles. Demain, on repart.",
                        "Série interrompue aujourd'hui : vous avez forcé une de vos règles. Demain, on repart.")
                    1 -> tv("1 jour sans forcer tes règles.", "1 jour sans forcer vos règles.")
                    else -> tv("$n jours de suite sans forcer tes règles.", "$n jours de suite sans forcer vos règles.")
                },
                15f, if (n == 0) Ui.MUTED else Ui.OK, Ui.BODY_BOLD, 6
            )
        }
        if (store.cravedToday > 0) {
            col.text(tv("Tu as forcé le blocage ${store.cravedToday} fois aujourd'hui.", "Vous avez forcé le blocage ${store.cravedToday} fois aujourd'hui."), 15f, Ui.ACCENT, top = 4)
        }

        col.label(tv("Tes règles", "Vos règles"))
        if (rules.isEmpty()) col.text("Aucune pour l'instant.", 15f, Ui.MUTED, top = 8)
        val usage = Usage.today(this)
        for (r in rules) ruleBlock(col, r, usage)
        col.wideButton("Nouvelle règle", primary = none, top = 20) {
            startActivity(Intent(this, AppsActivity::class.java))
        }
        col.text(tv("Une règle vaut pour une appli seule ou pour plusieurs applis ensemble. Si une appli est concernée par plusieurs règles, ou par un groupe, c'est la plus stricte qui bloque.",
            "Une règle vaut pour une application seule ou pour plusieurs applications ensemble. Si une application est concernée par plusieurs règles, ou par un groupe, c'est la plus stricte qui bloque."),
            14f, Ui.MUTED, top = 10)
    }

    /** Une règle : nom, temps utilisé sur sa limite, plage, puis ses applis. Toucher ouvre son réglage. */
    private fun ruleBlock(col: LinearLayout, r: AppRule, usage: Map<String, Long>) {
        val box = card {
            startActivity(Intent(this@MainActivity, RuleActivity::class.java).putExtra(AppsActivity.EXTRA_RULE, r.id))
        }
        val head = row()
        head.addView(TextView(this).apply {
            text = r.name; textSize = 17f; setTextColor(Ui.INK); typeface = Ui.BODY_BOLD; isSingleLine = true
        }, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(TextView(this).apply { text = "Modifier"; textSize = 14f; setTextColor(Ui.ACCENT) })
        box.addView(head)

        val used = Rules.ruleUsedMs(this, r, usage)
        box.text(when {
            r.limitMin == 0 -> "Toujours bloquée"
            !r.hasLimit && r.schedOn -> "Bloquée à certaines heures"
            !r.hasLimit -> "Ne bloque rien pour l'instant"
            else -> "${Store.duration(used)} sur ${Store.duration(r.limitMin * 60_000L)} par jour"
        }, 18f, Ui.INK, Ui.BODY_BOLD, 4)
        if (r.schedOn && r.limitMin != 0) box.text("Plage bloquée ${r.schedule.describe()}", 14f, Ui.MUTED, top = 2)
        if (r.hasLimit && r.limitMin > 0) box.bar(used.toFloat() / (r.limitMin * 60_000L), 6)
        if (r.hasApps && !r.hasLimit && !r.schedOn) {
            box.text(tv("Touche-la pour choisir quand elle bloque.", "Touchez-la pour choisir quand elle bloque."), 14f, Ui.MUTED, top = 4)
        }
        if (r.allPhone) {
            box.text("Tout le téléphone, sauf appels, SMS et applis toujours autorisées", 14f, Ui.MUTED, top = 4)
            // Les trois applis qui pèsent le plus aujourd'hui, pour voir où part le temps.
            val covers = Rules.ruleCovers(this, r)
            usage.entries.filter { covers(it.key) && it.value >= 60_000L }.sortedByDescending { it.value }.take(3)
                .forEach { (pkg, ms) -> appLine(box, pkg, Store.duration(ms)) }
        } else {
            if (r.apps.isEmpty()) box.text("Aucune appli.", 14f, Ui.MUTED, top = 4)
            r.apps.sortedByDescending { usage[it] ?: 0L }.forEach { pkg ->
                appLine(box, pkg, Store.duration(usage[pkg] ?: 0L))
            }
        }
        col.addCard(box)
    }

    private fun groupTab(col: LinearLayout) {
        val groups = store.groups
        if (groups.isEmpty()) {
            col.text(tv("Réduis ton temps d'écran à plusieurs : un temps commun ou la même limite pour chacun, et le groupe est prévenu quand quelqu'un craque.",
                "Réduisez votre temps d'écran à plusieurs : un temps commun ou la même limite pour chacun, et le groupe est prévenu quand quelqu'un craque."), 15f, Ui.MUTED, top = 10)
        }
        for (g in groups) {
            val box = card {
                startActivity(Intent(this@MainActivity, GroupActivity::class.java).putExtra(GroupActivity.EXTRA_TOKEN, g.token))
            }
            val n = g.memberCount
            box.text(g.name, 18f, Ui.INK, Ui.BODY_BOLD)
            val lines = mutableListOf("$n membre${if (n > 1) "s" else ""}")
            Rules.groupBudget(this, store, g)?.let {
                val left = "${Store.duration(it.remainingMs)} sur ${Store.duration(it.limitMs)}"
                lines += if (it.each) tv("il te reste $left", "il vous reste $left") else "il reste $left en commun"
            }
            if (g.schedule.on) lines += "plage bloquée ${g.schedule.describe()}"
            box.text(lines.joinToString(" · "), 14f, Ui.MUTED, top = 2)
            // Chaque membre avec son temps, sa barre et les icônes de ses applis.
            g.st?.let { st ->
                MemberBars.add(box, st, g.limitMin, maxIcons = 5, missing = { l ->
                    GroupIcons.fetch(this, store, g.token, l) { got ->
                        if (got && !isFinishing && !isDestroyed && tab == TAB_GROUP) render()
                    }
                })
            }
            col.addCard(box)
        }
        val open = { mode: String ->
            startActivity(Intent(this, GroupActivity::class.java).putExtra(GroupActivity.EXTRA_MODE, mode))
        }
        col.wideButton("Créer un groupe", primary = groups.isEmpty(), top = 20) { open(GroupActivity.MODE_CREATE) }
        col.wideButton("Rejoindre un groupe", top = 8) { open(GroupActivity.MODE_JOIN) }
    }

    private val stats = Stats.State()
    /**
     * Glisser sur l'écran passe à l'onglet voisin. Sur Temps en vue Jour, le glissement change d'abord de jour,
     * et ne passe à l'onglet voisin qu'une fois au bout de la plage (aujourd'hui, ou 6 jours en arrière).
     */
    private val swipe by lazy {
        HSwipe(this, follow = true, canGo = { d ->
            val off = stats.dayOffset + d
            (tab == TAB_TIME && !stats.week && off <= 0 && off >= -Stats.MAX_BACK) || tab + d in tabs.indices
        }) { d ->
            val off = stats.dayOffset + d
            if (tab == TAB_TIME && !stats.week && off <= 0 && off >= -Stats.MAX_BACK) {
                stats.dayOffset = off; render(); HSwipe.PART
            } else {
                val n = tab + d
                if (n !in tabs.indices) HSwipe.NO else { tab = n; render(); HSwipe.PAGE }
            }
        }
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        return swipe.handle(ev) { super@MainActivity.dispatchTouchEvent(it) } || super.dispatchTouchEvent(ev)
    }

    private fun timeTab(col: LinearLayout) {
        val b = Stats.build(this, col, stats, null) { render() }
        val skip = Stats.skipSet(this)
        val to = minOf(System.currentTimeMillis(), b.last())
        val top = Usage.range(this, b.first(), to).filterKeys { it !in skip }.filterValues { it >= 2 * 60_000L }
            .entries.sortedByDescending { it.value }
        col.label(if (stats.week) "Sur la semaine" else "Par appli", 24)
        if (top.isEmpty()) col.text("Rien à afficher pour l'instant.", 15f, Ui.MUTED, top = 8).tag = HSwipe.SLIDE
        top.forEach { (pkg, ms) -> appLine(col, pkg, Store.duration(ms)).apply { tag = HSwipe.SLIDE; setOnClickListener { Stats.open(this@MainActivity, pkg) } } }
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    /** Bandeau « À régler » : les autorisations qui manquent encore. */
    private fun setup(col: LinearLayout) {
        val steps = Guard.steps(this).filter { !it.done }
        if (steps.isEmpty()) return

        if (!Usage.available(this)) {
            col.text(
                if (steps.size == 1) tv("Snotch ne mesure pas encore ton temps et ne bloque rien : il lui manque l'autorisation ci-dessous.",
                    "Snotch ne mesure pas encore votre temps et ne bloque rien : il lui manque l'autorisation ci-dessous.")
                else tv("Snotch ne mesure pas encore ton temps et ne bloque rien : il lui manque les autorisations ci-dessous.",
                    "Snotch ne mesure pas encore votre temps et ne bloque rien : il lui manque les autorisations ci-dessous."),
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
