package fr.carreras.snotch

import android.app.Activity
import android.app.TimePickerDialog
import android.widget.LinearLayout

/** Morceaux d'écran partagés par l'édition d'une règle perso et celle des règles d'un groupe. */

/**
 * Limite par jour, en minutes. Avec [allowNone], le choix « Sans limite » donne -1.
 * [changed] est appelé à chaque modification.
 */
fun Activity.limitEditor(col: LinearLayout, initial: Int, allowNone: Boolean, changed: (Int) -> Unit) {
    var v = initial
    fun text() = when {
        v < 0 -> "Sans limite"
        v == 0 -> "0 min"
        else -> Store.duration(v * 60_000L)
    }
    val value = col.text(text(), 40f, Ui.INK, Ui.DISPLAY, 8)
    fun set(n: Int) {
        v = if (n < 0 && allowNone) -1 else n.coerceIn(0, 24 * 60)
        value.text = text()
        changed(v)
    }
    col.buttonRow(
        "− 15" to { set(if (v < 0) 0 else v - 15) }, "− 5" to { set(if (v < 0) 0 else v - 5) },
        "+ 5" to { set(if (v < 0) 5 else v + 5) }, "+ 15" to { set(if (v < 0) 15 else v + 15) },
        top = 8
    )
    val presets = mutableListOf<Pair<String, () -> Unit>>(
        "0" to { set(0) }, "30 min" to { set(30) }, "1 h" to { set(60) }, "2 h" to { set(120) },
    )
    if (allowNone) presets += "Aucune" to { set(-1) }
    col.buttonRow(*presets.toTypedArray(), top = 8).forEach { it.setPadding(0, 0, 0, 0) }
}

/** Plage horaire : activée ou non, heures de début et de fin, jours. */
fun Activity.scheduleEditor(col: LinearLayout, initial: Schedule, changed: (Schedule) -> Unit) {
    var s = initial
    // Phrase qui dit exactement ce qui sera bloqué, surtout quand la plage passe minuit.
    var summary: android.widget.TextView? = null
    fun said() = if (s.on) "Bloqué ${s.describe()}." else "Rien n'est bloqué tant que la plage est désactivée."
    fun update(n: Schedule) { s = n; changed(n); summary?.text = said() }

    val toggle = col.wideButton(if (s.on) "Plage activée" else "Plage désactivée", primary = s.on) {}
    toggle.setOnClickListener {
        update(s.copy(on = !s.on))
        toggle.text = if (s.on) "Plage activée" else "Plage désactivée"
        style(toggle, s.on)
    }
    val times = col.buttonRow("De ${Store.hhmm(s.start)}" to {}, "À ${Store.hhmm(s.end)}" to {}, top = 8)
    times[0].setOnClickListener {
        pickTime(s.start) { update(s.copy(start = it)); times[0].text = "De ${Store.hhmm(it)}" }
    }
    times[1].setOnClickListener {
        pickTime(s.end) { update(s.copy(end = it)); times[1].text = "À ${Store.hhmm(it)}" }
    }
    val days = listOf("L", "M", "M", "J", "V", "S", "D")
    val dayButtons = col.buttonRow(*days.map { it to {} }.toTypedArray(), top = 8)
    dayButtons.forEachIndexed { i, b ->
        b.setPadding(0, 0, 0, 0)
        style(b, s.days and (1 shl i) != 0)
        b.setOnClickListener {
            update(s.copy(days = s.days xor (1 shl i)))
            style(b, s.days and (1 shl i) != 0)
        }
    }
    summary = col.text(said(), 14f, Ui.MUTED, top = 10)
    col.text(tv("Si la plage passe minuit, coche le soir où elle commence : vendredi coché bloque du vendredi soir au samedi matin.",
        "Si la plage passe minuit, cochez le soir où elle commence : vendredi coché bloque du vendredi soir au samedi matin."),
        13f, Ui.MUTED, top = 4)
}

private fun Activity.pickTime(current: Int, done: (Int) -> Unit) {
    TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()
}
