package fr.carreras.snotch

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Toast

/** Réglages de l'appli, ouverts par la roue dentée de l'écran principal. */
class SettingsActivity : Activity() {


    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        tab = savedInstanceState?.getInt("tab") ?: 0
    }

    /** Aussi au retour des réglages d'Android : une autorisation facultative a pu changer. */
    override fun onResume() {
        super.onResume()
        render()
    }

    private val tabs = listOf("Concentration", "Blocage", "Groupe", "Affichage", "À propos")
    private var tab = 0

    /** Glisser sur l'écran passe à l'onglet voisin. */
    private val swipe by lazy { HSwipe(this) { d ->
        val n = tab + d
        if (n !in tabs.indices) HSwipe.NO else { tab = n; render(); HSwipe.PAGE }
    } }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { swipe.feed(ev); return super.dispatchTouchEvent(ev) }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    /** Onglets par thème, sous l'en-tête, défilables si l'écran est étroit. */
    private fun tabStrip(): View {
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        var selected: View? = null
        tabs.forEachIndexed { i, name ->
            val on = i == tab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener { if (tab != i) { tab = i; render() } }
            }
            item.addView(TextView(this).apply {
                text = name; textSize = 15f; isSingleLine = true
                typeface = if (on) Ui.BODY_BOLD else Ui.BODY
                setTextColor(if (on) Ui.ACCENT else Ui.MUTED)
                setPadding(dp(16), dp(12), dp(16), dp(10))
            })
            item.addView(View(this).apply { setBackgroundColor(if (on) Ui.ACCENT else Color.TRANSPARENT) },
                LinearLayout.LayoutParams(-1, dp(3)))
            bar.addView(item)
            if (on) selected = item
        }
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(bar) }
        // l'onglet choisi (au toucher ou en glissant) doit rester visible
        scroll.post { selected?.let { scroll.scrollTo(it.left - dp(24), 0) } }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll)
            addView(View(this@SettingsActivity).apply { setBackgroundColor(Ui.LINE) }, LinearLayout.LayoutParams(-1, dp(1)))
        }
    }

    private fun render() {
        Ui.applyTheme(this)
        val col = page("Paramètres", below = tabStrip())
        when (tab) {
            0 -> concentration(col)
            1 -> blocage(col)
            2 -> groupe(col)
            3 -> affichage(col)
            else -> apropos(col)
        }
    }

    private fun concentration(col: LinearLayout) {
        toggle(col, "Mode strict", store.strictFocus,
            "Une fois lancée, une concentration (pomodoro ou d'une traite) ne peut plus être arrêtée avant la fin."
        ) { store.strictFocus = it }
        stepper(col, "Durée de concentration (pomodoro)",
            { "${store.pomoFocusMin} min" }, 5) { store.pomoFocusMin += it }
        stepper(col, "Durée de la pause", { "${store.pomoBreakMin} min" }, 1) { store.pomoBreakMin += it }
        toggle(col, "Téléphone et SMS pendant une concentration", store.pomoCalls,
            "Les appels et l'appli Messages restent utilisables, le reste est fermé."
        ) { store.pomoCalls = it }
        col.wideButton("Applis autorisées pendant une concentration", top = 8) {
            startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.EXTRA_POMO, true))
        }

        col.label("Son et vibration")
        col.text(tv("Joués quand la concentration se termine (début de la pause) et quand la pause se termine.",
            "Joués quand la concentration se termine (début de la pause) et quand la pause se termine."), 14f, Ui.MUTED, top = 6)
        col.wideButton("Fin de concentration : ${PomoAlert.soundName(this, store.pomoSoundFocus)}", top = 10) { pickSound(REQ_SOUND_FOCUS, store.pomoSoundFocus) }
        col.wideButton("Fin de pause : ${PomoAlert.soundName(this, store.pomoSoundBreak)}", top = 8) { pickSound(REQ_SOUND_BREAK, store.pomoSoundBreak) }
        toggle(col, "Vibration", store.pomoVibrate, "Fait vibrer le téléphone à la fin de la concentration et de la pause.") { store.pomoVibrate = it }
    }

    private fun pickSound(req: Int, current: String) {
        val cur: Uri? = PomoAlert.soundUri(current)
        startActivityForResult(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE,
                android.media.RingtoneManager.TYPE_ALARM or android.media.RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM))
            .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, cur), req)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if ((requestCode != REQ_SOUND_FOCUS && requestCode != REQ_SOUND_BREAK) || resultCode != RESULT_OK || data == null) return
        val u: Uri? = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        val default = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
        val raw = when (u) { null -> "silent"; default -> ""; else -> u.toString() }
        if (requestCode == REQ_SOUND_FOCUS) store.pomoSoundFocus = raw else store.pomoSoundBreak = raw
        render()
    }

    private fun blocage(col: LinearLayout) {
        pause(col)
        col.label("Ouvrir quand même")
        col.text(
            tv("Combien de temps une appli reste ouverte après le compte à rebours, et combien de fois par jour tu peux le faire.",
                "Combien de temps une application reste ouverte après le compte à rebours, et combien de fois par jour vous pouvez le faire."),
            14f, Ui.MUTED, top = 6
        )
        col.text("Durée", 14f, Ui.INK, Ui.BODY_BOLD, 12)
        choice(col, listOf("1 min" to 1, "5 min" to 5, "10 min" to 10, "15 min" to 15), store.bypassMin) { store.bypassMin = it }
        col.text("Fois par jour", 14f, Ui.INK, Ui.BODY_BOLD, 12)
        choice(col, listOf("1" to 1, "3" to 3, "5" to 5, "Sans limite" to 0), store.bypassMax) { store.bypassMax = it }


        col.label("Compteur du jour")
        col.text(
            tv("Heure à laquelle le temps utilisé repart de zéro. Utile si tu te couches après minuit.",
                "Heure à laquelle le temps utilisé repart de zéro. Utile si vous vous couchez après minuit."),
            14f, Ui.MUTED, top = 6
        )
        choice(col, listOf("Minuit" to 0, "3 h" to 3, "4 h" to 4, "5 h" to 5, "6 h" to 6), store.dayStartHour, top = 8) {
            store.dayStartHour = it
        }

        col.label("Bilan de la semaine")
        toggle(col, "Bilan du dimanche soir", store.weeklyReport,
            tv("Dimanche vers 19 h, une notification résume ta semaine : temps d'écran, évolution, appli la plus utilisée, craquages. Tout reste sur ton téléphone.",
                "Dimanche vers 19 h, une notification résume votre semaine : temps d'écran, évolution, application la plus utilisée, craquages. Tout reste sur votre téléphone.")
        ) { store.weeklyReport = it; WeeklyReport.schedule(this, force = true); if (it && !Notif.allowed(this)) Notif.ask(this) }

        col.label("Autorisations facultatives")
        Guard.extras(this).forEach { step ->
            col.text(step.text, 14f, Ui.MUTED, top = 10)
            if (step.done) col.text("✓  Accordée", 14f, Ui.OK, Ui.BODY_BOLD, 4)
            else col.wideButton(step.button, top = 8) {
                runCatching { step.open(this) }.onFailure {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }
    }

    /** Mettre Snotch en pause (vacances, etc.) : plus aucun blocage, le groupe ne voit plus mon temps. */
    private fun pause(col: LinearLayout) {
        col.label("Pause", 10)
        if (store.paused) {
            val until = store.pauseUntil
            col.text(
                if (until == Store.PAUSE_MANUAL) tv("Snotch est en pause jusqu'à ce que tu le relances. Rien n'est bloqué.",
                    "Snotch est en pause jusqu'à ce que vous le relanciez. Rien n'est bloqué.")
                else "Snotch est en pause jusqu'au ${pauseDay(until - 1)} inclus. Rien n'est bloqué.",
                15f, Ui.ACCENT, Ui.BODY_BOLD, 6)
            col.wideButton("Reprendre maintenant", primary = true, top = 10) { store.pauseUntil = 0; render() }
        } else {
            col.text(tv("Pour les vacances ou une période sans règles : rien n'est bloqué, ton temps n'est plus envoyé aux groupes et ta série est gelée, ni cassée ni prolongée.",
                "Pour les vacances ou une période sans règles : rien n'est bloqué, votre temps n'est plus envoyé aux groupes et votre série est gelée, ni cassée ni prolongée."),
                14f, Ui.MUTED, top = 6)
        }
        col.text(if (store.paused) "Changer la durée" else "Mettre en pause", 14f, Ui.INK, Ui.BODY_BOLD, 12)
        col.buttonRow("1 jour" to { pauseDays(1) }, "3 jours" to { pauseDays(3) },
            "1 semaine" to { pauseDays(7) }, "2 semaines" to { pauseDays(14) }, top = 8)
        col.buttonRow("Jusqu'au…" to { pickPauseDate() },
            "Jusqu'à la reprise" to { setPause(Store.PAUSE_MANUAL) }, top = 8)
    }

    private fun pauseDay(ts: Long) =
        java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.FRANCE).format(java.util.Date(ts))

    /** Pause pour [n] jours entiers, aujourd'hui compris : elle finit au début de la journée Snotch suivante. */
    private fun pauseDays(n: Int) = setPause(startPlus(n))

    private fun startPlus(days: Int): Long = java.util.Calendar.getInstance().apply {
        timeInMillis = Store.startOfDay(); add(java.util.Calendar.DAY_OF_YEAR, days)
    }.timeInMillis

    /** Pause jusqu'au [last] inclus. */
    private fun pauseThrough(last: java.util.Calendar) {
        val first = java.util.Calendar.getInstance().apply { timeInMillis = Store.startOfDay(); set(java.util.Calendar.HOUR_OF_DAY, 12) }
        val days = Math.round((last.timeInMillis - first.timeInMillis) / 86_400_000.0).toInt() + 1
        setPause(startPlus(days.coerceAtLeast(1)))
    }

    private fun pickPauseDate() {
        val now = java.util.Calendar.getInstance()
        val dlg = android.app.DatePickerDialog(this, { _, y, m, d ->
            val c = java.util.Calendar.getInstance().apply { set(y, m, d, 12, 0, 0) }
            pauseThrough(c)
        }, now.get(java.util.Calendar.YEAR), now.get(java.util.Calendar.MONTH), now.get(java.util.Calendar.DAY_OF_MONTH))
        dlg.datePicker.minDate = System.currentTimeMillis() - 1000
        dlg.setTitle("Dernier jour de pause")
        dlg.show()
    }

    private fun setPause(until: Long) {
        store.pauseUntil = until
        History.notePaused(this)
        render()
    }

    private fun groupe(col: LinearLayout) {
        toggle(col, "Notifications du groupe", store.groupNotifs,
            "Une notification quand quelqu'un du groupe craque."
        ) { store.groupNotifs = it }
        col.text(tv("Le groupe voit ton temps total et combien de fois tu as craqué, jamais le nom des applis.",
            "Le groupe voit votre temps total et combien de fois vous avez craqué, jamais le nom des applications."), 14f, Ui.MUTED, top = 10)
    }

    private fun affichage(col: LinearLayout) {
        col.text("Thème", 14f, Ui.INK, Ui.BODY_BOLD, 6)
        choice(col, listOf("Automatique" to 0, "Clair" to 1, "Sombre" to 2), store.theme, top = 8) {
            store.theme = it; render()
        }
        col.text("Tutoiement ou vouvoiement", 14f, Ui.INK, Ui.BODY_BOLD, 16)
        choice(col, listOf("Tutoiement" to 0, "Vouvoiement" to 1), if (store.formal) 1 else 0, top = 8) {
            store.formal = it == 1; render()
        }
    }

    private fun apropos(col: LinearLayout) {
        val pi = packageManager.getPackageInfo(packageName, 0)
        col.label("Version", top = 10)
        col.text("Snotch ${pi.versionName}", 22f, Ui.INK, Ui.DISPLAY, 6)
        col.text("Build ${pi.longVersionCode}", 13f, Ui.MUTED, top = 2)
        val info = col.text(Updater.summary(this), 14f, Ui.MUTED, top = 8)
        col.wideButton("Vérifier les mises à jour", primary = true, top = 8) {
            info.text = "Vérification…"
            Updater.check(this, interactive = true) { msg -> info.text = msg }
        }


                col.wideButton("Revoir l'accueil", top = 8) {
            store.onboarded = false
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        col.wideButton("Politique de confidentialité", top = 8) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) }
                .onFailure { Toast.makeText(this, PRIVACY_URL, Toast.LENGTH_LONG).show() }
        }    }

    /** Interrupteur : un bouton plein quand c'est activé, avec une phrase d'explication. */
    private fun toggle(col: LinearLayout, label: String, on: Boolean, help: String, set: (Boolean) -> Unit) {
        var state = on
        fun text() = if (state) "$label : activé" else "$label : désactivé"
        col.text(help, 14f, Ui.MUTED, top = 8)
        val b = col.wideButton(text(), primary = state, top = 8) {}
        b.setOnClickListener {
            state = !state
            set(state)
            b.text = text()
            style(b, state)
        }
    }

    /** Un libellé, la valeur au milieu, − et + de part et d'autre. */
    private fun stepper(col: LinearLayout, label: String, value: () -> String, step: Int, change: (Int) -> Unit) {
        col.text(label, 14f, Ui.INK, Ui.BODY_BOLD, 14)
        val r = row()
        val v = android.widget.TextView(this).apply {
            text = value(); textSize = 22f; typeface = Ui.DISPLAY; setTextColor(Ui.INK)
        }
        val minus = button("−") { change(-step); v.text = value() }
        val plus = button("+") { change(step); v.text = value() }
        r.addView(minus, LinearLayout.LayoutParams(dp(56), -2))
        r.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
        v.gravity = android.view.Gravity.CENTER
        r.addView(plus, LinearLayout.LayoutParams(dp(56), -2))
        col.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
    }

    /** Une rangée de boutons dont un seul est choisi. */
    private fun choice(
        col: LinearLayout, options: List<Pair<String, Int>>, current: Int, top: Int = 6, pick: (Int) -> Unit
    ) {
        var selected = current
        lateinit var buttons: List<Button>
        fun paint() = buttons.forEachIndexed { i, b -> style(b, options[i].second == selected) }
        buttons = col.buttonRow(*options.map { (name, v) ->
            name to { selected = v; pick(v); paint() }
        }.toTypedArray(), top = top)
        buttons.forEach { it.setPadding(dp(4), 0, dp(4), 0) }
        paint()
    }

    companion object {
        const val PRIVACY_URL = "https://github.com/michelcarreras/snotch/blob/main/PRIVACY.md"
        private const val REQ_SOUND_FOCUS = 31
        private const val REQ_SOUND_BREAK = 32
    }
}
