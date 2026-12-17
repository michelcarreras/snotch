package fr.carreras.snotch

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import fr.carreras.snotch.Ui.PAPER
import fr.carreras.snotch.Ui.INK
import fr.carreras.snotch.Ui.MUTED
import fr.carreras.snotch.Ui.LINE
import fr.carreras.snotch.Ui.ACCENT
import fr.carreras.snotch.Ui.DISPLAY
import fr.carreras.snotch.Ui.BODY
import fr.carreras.snotch.Ui.BODY_BOLD

/** Petite boîte à outils pour construire les écrans en code, sans XML ni dépendance. */
object Ui {
    val PAPER = Color.parseColor("#F4F1EA")
    val INK = Color.parseColor("#1C1B18")
    val MUTED = Color.parseColor("#77736A")
    val LINE = Color.parseColor("#D9D4C7")
    val ACCENT = Color.parseColor("#E4572E")

    val DISPLAY: Typeface = Typeface.create("serif", Typeface.BOLD)
    val BODY: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val BODY_BOLD: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

    fun Context.dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    /** Flèche de retour en haut à gauche. */
    fun Activity.backBar(): View {
        val tv = TextView(this).apply {
            text = "←"
            textSize = 26f
            setTextColor(INK)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), 0, dp(22), 0)
            contentDescription = "Retour"
            setOnClickListener { finish() }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)))
        }
        return bar
    }

    /**
     * Page défilante avec marges. Renvoie la colonne où ajouter le contenu.
     * back = flèche de retour en haut ; bottom = barre fixe en bas (onglets).
     */
    fun Activity.page(back: Boolean = true, bottom: View? = null): LinearLayout {
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val col = column().apply { setPadding(dp(22), dp(if (back) 4 else 18), dp(22), dp(40)) }
        scroll.addView(col)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAPER)
            fitsSystemWindows = true
        }
        if (back) root.addView(backBar())
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (bottom != null) root.addView(bottom)
        setContentView(root)
        return col
    }

    fun Context.column(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    fun Context.row(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun LinearLayout.text(
        s: CharSequence, size: Float = 16f, color: Int = INK, face: Typeface = BODY, top: Int = 0
    ): TextView {
        val tv = TextView(context).apply {
            text = s
            textSize = size
            setTextColor(color)
            typeface = face
            setLineSpacing(0f, 1.15f)
        }
        addView(tv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dp(top) })
        return tv
    }

    fun LinearLayout.title(s: String) = text(s, 30f, INK, DISPLAY, 6)

    fun LinearLayout.label(s: String, top: Int = 28) =
        text(s.uppercase(), 12f, MUTED, BODY_BOLD, top).apply { letterSpacing = 0.08f }

    fun LinearLayout.rule(top: Int = 14) {
        val v = View(context).apply { setBackgroundColor(LINE) }
        addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(1))
            .apply { topMargin = context.dp(top) })
    }

    /** Bouton rectangulaire. primary = fond accent, sinon contour encre. */
    fun Context.button(s: String, primary: Boolean = false, onClick: () -> Unit): Button =
        Button(this).apply {
            text = s
            isAllCaps = false
            textSize = 15f
            typeface = BODY_BOLD
            stateListAnimator = null
            minHeight = dp(48)
            setPadding(dp(16), 0, dp(16), 0)
            style(this, primary)
            setOnClickListener { onClick() }
        }

    fun style(b: TextView, primary: Boolean) {
        val ctx = b.context
        b.background = GradientDrawable().apply {
            cornerRadius = ctx.dp(3).toFloat()
            if (primary) setColor(ACCENT) else { setColor(Color.TRANSPARENT); setStroke(ctx.dp(1), INK) }
        }
        b.setTextColor(if (primary) Color.WHITE else INK)
    }

    fun LinearLayout.wideButton(s: String, primary: Boolean = false, top: Int = 12, onClick: () -> Unit): Button {
        val b = context.button(s, primary, onClick)
        addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = context.dp(top) })
        return b
    }

    /** Ligne de boutons qui se partagent la largeur. */
    fun LinearLayout.buttonRow(vararg items: Pair<String, () -> Unit>, top: Int = 12): List<Button> {
        val r = context.row()
        val list = items.mapIndexed { i, (s, f) ->
            val b = context.button(s, false, f)
            r.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) leftMargin = context.dp(8)
            })
            b
        }
        addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = context.dp(top) })
        return list
    }

    fun LinearLayout.field(hint: String, value: String = "", top: Int = 10, numeric: Boolean = false): EditText {
        val e = EditText(context).apply {
            this.hint = hint
            setText(value)
            textSize = 16f
            setTextColor(INK)
            setHintTextColor(MUTED)
            isSingleLine = true
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            background = GradientDrawable().apply {
                setColor(Color.WHITE); setStroke(context.dp(1), LINE); cornerRadius = context.dp(3).toFloat()
            }
            setPadding(context.dp(12), context.dp(12), context.dp(12), context.dp(12))
        }
        addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = context.dp(top) })
        return e
    }

    /** Barre de progression plate : consommé en encre, dépassement en accent. */
    fun LinearLayout.bar(fraction: Float, top: Int = 12): View {
        val outer = LinearLayout(context).apply {
            background = GradientDrawable().apply { setColor(LINE); cornerRadius = context.dp(2).toFloat() }
        }
        val f = fraction.coerceIn(0f, 1f)
        val inner = View(context).apply {
            background = GradientDrawable().apply {
                setColor(if (fraction >= 1f) ACCENT else INK); cornerRadius = context.dp(2).toFloat()
            }
        }
        outer.weightSum = 1f
        outer.addView(inner, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, f))
        addView(outer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(8))
            .apply { topMargin = context.dp(top) })
        return outer
    }
