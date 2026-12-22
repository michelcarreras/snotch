package fr.carreras.snotch

import android.app.Activity
import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch

/** Morceaux d'écran partagés par l'édition d'une règle perso et celle des règles d'un groupe. */

/**
 * « Quand bloquer ? » : trois interrupteurs. « Toujours » éteint les deux autres, qui peuvent servir
 * seuls ou ensemble. Les réglages du dessous restent affichés, grisés tant que leur interrupteur est éteint.
 * Dans les données, « toujours » est une limite à 0 et « pas de limite » vaut -1.
 * [defaultMin] : temps proposé quand il n'y en a pas encore. [underLimit] ajoute des réglages qui
 * vont avec le temps par jour, grisés avec lui.
 */
fun Activity.whenEditor(
    col: LinearLayout, limit: Int, sched: Schedule, defaultMin: Int,
    underLimit: (LinearLayout.() -> Unit)? = null, changed: (Int, Schedule) -> Unit,
) {
    var l = limit
    var s = if (limit == 0) sched.copy(on = false) else sched
    var minutes = if (limit > 0) limit else defaultMin
    var painting = false
    var refresh = {}

    fun option(name: String, top: Int, flip: (Boolean) -> Unit) = col.switch(name, top) { on ->
        if (!painting) { flip(on); changed(l, s); refresh() }
    }

    val always = option("Toujours", 8) { on ->
        if (on) { l = 0; s = s.copy(on = false) } else l = -1
    }
    val daily = option("Après un temps par jour", 14) { on -> l = if (on) minutes else -1 }
    val limitBox = column()
    col.addView(limitBox, LinearLayout.LayoutParams(-1, -2))
    limitEditor(limitBox, minutes) { minutes = it; if (l > 0) { l = it; changed(l, s) } }
    underLimit?.invoke(limitBox)

    val hours = option("À certaines heures", 18) { on ->
        if (on && l == 0) l = -1
        s = s.copy(on = on)
    }
    val hoursBox = column()
    col.addView(hoursBox, LinearLayout.LayoutParams(-1, -2))
    scheduleEditor(hoursBox, s) { s = it.copy(on = s.on); changed(l, s) }

    val note = col.text("", 14f, Ui.MUTED, top = 14)
    refresh = {
        painting = true
        always.isChecked = l == 0
        daily.isChecked = l > 0
        hours.isChecked = s.on
        painting = false
        limitBox.greyed(l <= 0)
        hoursBox.greyed(!s.on)
        val line = when {
            l == 0 -> "Fermé toute la journée, tous les jours."
            l > 0 && s.on -> "Les deux s'ajoutent : fermé pendant ces heures, et aussi une fois le temps du jour écoulé."
            l < 0 && !s.on -> tv("Choisis au moins une option.", "Choisissez au moins une option.")
            else -> null
        }
        note.text = line ?: ""
        note.visibility = if (line == null) View.GONE else View.VISIBLE
    }
    refresh()
}

/** Un interrupteur sur toute la largeur, nom à gauche. */
private fun LinearLayout.switch(name: String, top: Int, changed: (Boolean) -> Unit): Switch {
    val on = intArrayOf(android.R.attr.state_checked)
    val off = intArrayOf()
    val sw = Switch(context).apply {
        text = name
        textSize = 17f
        typeface = Ui.BODY_BOLD
        setTextColor(Ui.INK)
        minHeight = context.dp(48)
        thumbTintList = ColorStateList(arrayOf(on, off), intArrayOf(Ui.ACCENT, Ui.MUTED))
        trackTintList = ColorStateList(arrayOf(on, off), intArrayOf(Ui.ACCENT, Ui.MUTED))
        setOnCheckedChangeListener { _, checked -> changed(checked) }
    }
    addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(top) })
    return sw
}

/** Grise un bloc de réglages et le rend inactif, sans le cacher. */
private fun View.greyed(off: Boolean) {
    fun enable(v: View) {
        v.isEnabled = !off
        if (v is ViewGroup) for (i in 0 until v.childCount) enable(v.getChildAt(i))
    }
    enable(this)
    alpha = if (off) 0.38f else 1f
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
