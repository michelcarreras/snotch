package fr.carreras.snotch

import android.app.Activity
import android.app.TimePickerDialog
import android.widget.LinearLayout

/** Morceaux d'écran partagés par l'édition d'une règle perso et celle des règles d'un groupe. */

/**
 * « Quand bloquer ? » : toujours, ou après un temps par jour et/ou à certaines heures.
 * Dans les données, « toujours » est une limite à 0 et « pas de limite » vaut -1.
 * [needLimit] : un groupe a forcément une limite (toujours, ou un temps par jour).
 */
fun Activity.whenEditor(col: LinearLayout, limit: Int, sched: Schedule, needLimit: Boolean, changed: (Int, Schedule) -> Unit) {
    var l = limit
    var s = sched
    var minutes = if (limit > 0) limit else if (needLimit) 120 else 30
    val box = column()
    col.addView(box, LinearLayout.LayoutParams(-1, -2))
    fun draw() {
        fun update(nl: Int, ns: Schedule) { l = nl; s = ns; changed(l, s); draw() }
        box.removeAllViews()
        val always = l == 0
        fun option(name: String, on: Boolean, top: Int, tap: () -> Unit) {
            box.wideButton((if (on) "✓  " else "") + name, primary = on, top = top) { tap() }
        }
        option("Toujours", always, 8) {
            if (!always) update(0, s.copy(on = false)) else update(minutes, s)
        }
        option("Après un temps par jour", l > 0, 10) {
            if (l <= 0) update(minutes, s) else if (!needLimit) update(-1, s)
        }
        if (l > 0) limitEditor(box, l) { minutes = it; l = it; changed(l, s) }
        // Toujours fermée : une plage n'ajoute rien.
        option("À certaines heures", s.on && !always, 10) {
            if (always) update(if (needLimit) minutes else -1, s.copy(on = true)) else update(l, s.copy(on = !s.on))
        }
        if (s.on && !always) scheduleEditor(box, s) { s = it; changed(l, s) }
        val note = when {
            always -> "Fermé toute la journée, tous les jours."
            l > 0 && s.on -> "Les deux s'ajoutent : fermé pendant ces heures, et aussi une fois le temps du jour écoulé."
            l < 0 && !s.on -> tv("Choisis au moins une option.", "Choisissez au moins une option.")
            else -> null
        }
        if (note != null) box.text(note, 14f, Ui.MUTED, top = 10)
    }
    draw()
}

/** Temps autorisé par jour, en minutes (5 au moins). [changed] est appelé à chaque modification. */
private fun Activity.limitEditor(col: LinearLayout, initial: Int, changed: (Int) -> Unit) {
    var v = initial
    val value = col.text(Store.duration(v * 60_000L), 40f, Ui.INK, Ui.DISPLAY, 8)
    fun set(n: Int) {
        v = n.coerceIn(5, 24 * 60)
        value.text = Store.duration(v * 60_000L)
        changed(v)
    }
    col.buttonRow(
        "− 15" to { set(v - 15) }, "− 5" to { set(v - 5) }, "+ 5" to { set(v + 5) }, "+ 15" to { set(v + 15) },
        top = 8
    )
    col.buttonRow(
        "15 min" to { set(15) }, "30 min" to { set(30) }, "1 h" to { set(60) }, "2 h" to { set(120) },
        top = 8
    ).forEach { it.setPadding(0, 0, 0, 0) }
}

/** Heures de début et de fin d'une plage, et ses jours. */
private fun Activity.scheduleEditor(col: LinearLayout, initial: Schedule, changed: (Schedule) -> Unit) {
    var s = initial
    // Phrase qui dit exactement ce qui sera bloqué, surtout quand la plage passe minuit.
    var summary: android.widget.TextView? = null
    fun update(n: Schedule) { s = n; changed(n); summary?.text = "Bloqué ${s.describe()}." }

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
    summary = col.text("Bloqué ${s.describe()}.", 14f, Ui.MUTED, top = 10)
    col.text(tv("Si la plage passe minuit, coche le soir où elle commence : vendredi coché bloque du vendredi soir au samedi matin.",
        "Si la plage passe minuit, cochez le soir où elle commence : vendredi coché bloque du vendredi soir au samedi matin."),
        13f, Ui.MUTED, top = 4)
}

private fun Activity.pickTime(current: Int, done: (Int) -> Unit) {
    TimePickerDialog(this, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()
}
