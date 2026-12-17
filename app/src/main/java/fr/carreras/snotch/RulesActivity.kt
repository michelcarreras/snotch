package fr.carreras.snotch

import android.app.Activity
import android.app.TimePickerDialog
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/** Limite quotidienne, plage horaire, session de concentration. */
class RulesActivity : Activity() {

    private lateinit var store: Store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        render()
    }

    private fun render() {
        val col = page()
        col.title("Règles")

        // --- limite ---
        col.label("Temps autorisé par jour")
        col.text("Cumulé sur toutes les applis bloquées. À zéro, elles restent fermées toute la journée.", 14f, Ui.MUTED, top = 6)
        val value = col.text(limitText(), 40f, Ui.INK, Ui.DISPLAY, 8)
        fun change(delta: Int) {
            store.dailyLimitMin = store.dailyLimitMin + delta
            value.text = limitText()
        }
        col.buttonRow("− 15" to { change(-15) }, "− 5" to { change(-5) }, "+ 5" to { change(5) }, "+ 15" to { change(15) }, top = 8)
        col.buttonRow(
            "0" to { store.dailyLimitMin = 0; value.text = limitText() },
            "30 min" to { store.dailyLimitMin = 30; value.text = limitText() },
            "1 h" to { store.dailyLimitMin = 60; value.text = limitText() },
            "2 h" to { store.dailyLimitMin = 120; value.text = limitText() },
            top = 8
        )
        if (store.inGroup) {
            col.text(tv("Tant que tu es dans un groupe, c'est la limite commune du groupe qui compte.", "Tant que vous êtes dans un groupe, c'est la limite commune du groupe qui compte."), 14f, Ui.ACCENT, top = 8)
        }

        // --- plage horaire ---
        col.label("Plage bloquée")
        col.text("Pendant ce créneau, les applis choisies sont fermées quel que soit le temps restant.", 14f, Ui.MUTED, top = 6)
        val toggle = col.wideButton(if (store.scheduleOn) "Plage activée" else "Plage désactivée", primary = store.scheduleOn) {}
        toggle.setOnClickListener {
            store.scheduleOn = !store.scheduleOn
            toggle.text = if (store.scheduleOn) "Plage activée" else "Plage désactivée"
            style(toggle, store.scheduleOn)
        }
        val times = col.buttonRow(
            "De ${Store.hhmm(store.scheduleStart)}" to {},
            "À ${Store.hhmm(store.scheduleEnd)}" to {},
            top = 8
        )
        times[0].setOnClickListener {
            pickTime(store.scheduleStart) { store.scheduleStart = it; times[0].text = "De ${Store.hhmm(it)}" }
        }
        times[1].setOnClickListener {
            pickTime(store.scheduleEnd) { store.scheduleEnd = it; times[1].text = "À ${Store.hhmm(it)}" }
        }
        val days = listOf("L", "M", "M", "J", "V", "S", "D")
        val dayButtons = col.buttonRow(*days.map { it to {} }.toTypedArray(), top = 8)
        dayButtons.forEachIndexed { i, b ->
            b.setPadding(0, 0, 0, 0)
            paintDay(b, i)
            b.setOnClickListener {
                store.scheduleDays = store.scheduleDays xor (1 shl i)
                paintDay(b, i)
            }
        }

        // --- concentration ---
        col.label("Session de concentration")
        val focusInfo = col.text(focusText(), 15f, top = 6)
        col.buttonRow(
            "25 min" to { startFocus(25, focusInfo) },
            "1 h" to { startFocus(60, focusInfo) },
            "2 h" to { startFocus(120, focusInfo) },
            "Arrêter" to { store.focusUntil = 0; focusInfo.text = focusText() },
            top = 8
        )

        col.rule(28)
        col.text(tv("Quand une appli est bloquée, tu peux quand même l'ouvrir ${store.bypassMin} minutes après un compte à rebours (réglable dans les Paramètres). Si tu es dans un groupe, les autres sont prévenus.", "Quand une application est bloquée, vous pouvez quand même l'ouvrir ${store.bypassMin} minutes après un compte à rebours (réglable dans les Paramètres). Si vous êtes dans un groupe, les autres sont prévenus."), 14f, Ui.MUTED, top = 14)
    }

    private fun limitText() =
        if (store.dailyLimitMin == 0) "0 min" else Store.duration(store.dailyLimitMin * 60_000L)

    private fun focusText() =
        if (Rules.focusActive(store)) "En cours jusqu'à ${Rules.clock(store.focusUntil)}."
        else tv("Bloque tout de suite les applis choisies, sans toucher au temps du jour.", "Bloquez tout de suite les applications choisies, sans toucher au temps du jour.")

    private fun startFocus(min: Int, info: TextView) {
        store.focusUntil = System.currentTimeMillis() + min * 60_000L
        info.text = focusText()
    }

    private fun paintDay(b: Button, i: Int) = style(b, store.scheduleDays and (1 shl i) != 0)

    private fun pickTime(current: Int, done: (Int) -> Unit) {
        TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()
    }

}
