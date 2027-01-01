package fr.carreras.snotch

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListPopupWindow
import android.widget.Switch
import android.widget.TextView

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

/**
 * Les jours en pastilles, puis une ligne par jour coché avec son heure de début et de fin,
 * choisies dans une liste déroulante.
 */
private fun Activity.scheduleEditor(col: LinearLayout, initial: Schedule, changed: (Schedule) -> Unit) {
    val names = listOf("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche")
    var days = initial.days
    val hours = initial.hours().toMutableList()
    fun current() = Schedule.of(initial.on, days, hours)

    val dayRow = row()
    col.addView(dayRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    val list = column()
    col.addView(list, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    // Phrase qui dit exactement ce qui sera bloqué.
    val summary = col.text("", 14f, Ui.MUTED, top = 10)

    var render = {}
    fun update() { changed(current()); render() }

    val dots = names.mapIndexed { i, name ->
        val dot = TextView(this).apply {
            text = name.take(1).uppercase()
            textSize = 15f
            typeface = Ui.BODY_BOLD
            gravity = Gravity.CENTER
            contentDescription = name
            setOnClickListener { days = days xor (1 shl i); update() }
        }
        // Chaque pastille au centre d'un septième de la largeur.
        dayRow.addView(FrameLayout(this).apply { addView(dot, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER)) },
            LinearLayout.LayoutParams(0, dp(48), 1f))
        dot
    }

    render = {
        dots.forEachIndexed { i, dot ->
            val on = days and (1 shl i) != 0
            dot.isSelected = on
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (on) Ui.ACCENT else Ui.LINE)
            }
            dot.setTextColor(if (on) Color.WHITE else Ui.MUTED)
        }
        val checked = (0..6).filter { days and (1 shl it) != 0 }
        list.removeAllViews()
        checked.forEachIndexed { n, i ->
            if (n > 0) list.rule(2)
            dayLine(list, names[i], hours[i]) { hours[i] = it; update() }
        }
        val first = checked.firstOrNull()
        if (first != null && checked.any { hours[it] != hours[first] }) {
            list.wideButton("Mêmes horaires que ${names[first]} partout", top = 10) {
                hours.fill(hours[first])
                update()
            }
        }
        summary.text = "Bloqué ${current().describe()}."
    }
    render()
}

/** « lundi [21:00 ▾] à [07:00 ▾] », avec « le lendemain » quand la plage passe minuit. */
private fun Activity.dayLine(col: LinearLayout, name: String, value: Pair<Int, Int>, changed: (Pair<Int, Int>) -> Unit) {
    val (start, end) = value
    val line = row().apply { setPadding(0, dp(8), 0, 0) }
    line.addView(TextView(this).apply {
        text = name; textSize = 16f; typeface = Ui.BODY_BOLD; setTextColor(Ui.INK); isSingleLine = true
    }, LinearLayout.LayoutParams(0, -2, 1f))
    line.addView(timeBox("Début, $name", start) { changed(it to end) }, LinearLayout.LayoutParams(dp(96), dp(44)))
    line.addView(TextView(this).apply {
        text = "à"; textSize = 15f; setTextColor(Ui.MUTED); gravity = Gravity.CENTER
    }, LinearLayout.LayoutParams(dp(30), -2))
    line.addView(timeBox("Fin, $name", end) { changed(start to it) }, LinearLayout.LayoutParams(dp(96), dp(44)))
    col.addView(line)
    val note = when {
        start == end -> "toute la journée"
        start > end -> "le lendemain"
        else -> ""
    }
    // La ligne reste là même vide, pour que rien ne bouge quand la mention apparaît.
    col.text(note, 12f, Ui.MUTED, top = 2).gravity = Gravity.END
}

/** Case d'heure qui ouvre la liste des heures, de quart d'heure en quart d'heure. */
private fun Activity.timeBox(label: String, value: Int, picked: (Int) -> Unit): TextView {
    val box = TextView(this)
    box.text = "${Store.hhmm(value)}  ▾"
    box.textSize = 16f
    box.setTextColor(Ui.INK)
    box.fontFeatureSettings = "tnum"
    box.gravity = Gravity.CENTER
    box.contentDescription = "$label : ${Store.hhmm(value)}"
    box.background = GradientDrawable().apply {
        setColor(Ui.FIELD); setStroke(dp(1), Ui.LINE); cornerRadius = dp(3).toFloat()
    }
    box.setOnClickListener { timeList(box, value, picked) }
    return box
}

private fun Activity.timeList(anchor: View, value: Int, picked: (Int) -> Unit) {
    // Une heure réglée avant, hors des quarts d'heure, reste dans la liste.
    val times = ((0 until 24 * 60 step 15) + value).distinct().sorted()
    val popup = ListPopupWindow(this)
    popup.anchorView = anchor
    popup.width = dp(120)
    popup.height = dp(288)
    popup.isModal = true
    popup.setBackgroundDrawable(GradientDrawable().apply {
        setColor(Ui.FIELD); setStroke(dp(1), Ui.INK); cornerRadius = dp(3).toFloat()
    })
    popup.setAdapter(object : ArrayAdapter<Int>(this, 0, times) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (convertView as? TextView ?: TextView(context).apply {
                textSize = 16f
                fontFeatureSettings = "tnum"
                gravity = Gravity.CENTER
                minHeight = dp(48)
            }).apply {
                val t = times[position]
                text = Store.hhmm(t)
                setTextColor(if (t == value) Ui.ACCENT else Ui.INK)
                typeface = if (t == value) Ui.BODY_BOLD else Ui.BODY
            }
    })
    popup.setOnItemClickListener { _, _, position, _ -> popup.dismiss(); picked(times[position]) }
    popup.show()
    // La liste s'ouvre sur l'heure en cours.
    popup.setSelection((times.indexOf(value) - 2).coerceAtLeast(0))
}
