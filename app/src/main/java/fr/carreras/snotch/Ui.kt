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
    // Couleurs du thème courant : réécrites par apply() au début de chaque écran.
    var PAPER = Color.parseColor("#F4F1EA")
    var INK = Color.parseColor("#1C1B18")
    var MUTED = Color.parseColor("#77736A")
    var LINE = Color.parseColor("#D9D4C7")
    var ACCENT = Color.parseColor("#E4572E")
    var FIELD = Color.WHITE
    var OK = Color.parseColor("#2E7D4F")
    /** Fond de l'écran de blocage, toujours sombre. */
    val DARK = Color.parseColor("#1C1B18")

    fun isDark(ctx: Context): Boolean = when (Store(ctx).theme) {
        1 -> false
        2 -> true
        else -> ctx.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    /** Choisit les couleurs (clair ou sombre) et peint fenêtre et barres système. À appeler avant de construire l'écran. */
    fun applyTheme(a: Activity) {
        val dark = isDark(a)
        if (dark) {
            PAPER = Color.parseColor("#17160F"); INK = Color.parseColor("#F1EEE6")
            MUTED = Color.parseColor("#A29D90"); LINE = Color.parseColor("#3A382F")
            ACCENT = Color.parseColor("#F06A3F"); FIELD = Color.parseColor("#26241D")
            OK = Color.parseColor("#5CBF86")
        } else {
            PAPER = Color.parseColor("#F4F1EA"); INK = Color.parseColor("#1C1B18")
            MUTED = Color.parseColor("#77736A"); LINE = Color.parseColor("#D9D4C7")
            ACCENT = Color.parseColor("#E4572E"); FIELD = Color.WHITE
            OK = Color.parseColor("#2E7D4F")
        }
        val w = a.window
        w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(PAPER))
        w.statusBarColor = PAPER
        w.navigationBarColor = PAPER
        val light = if (dark) 0 else
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        @Suppress("DEPRECATION")
        w.decorView.systemUiVisibility = light
    }

    val DISPLAY: Typeface = Typeface.create("serif", Typeface.BOLD)
    val BODY: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val BODY_BOLD: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}

    /** Un texte en deux formes : tutoiement (par défaut) ou vouvoiement, selon le réglage. */
    fun Context.tv(tu: String, vous: String): String = if (Store(this).formal) vous else tu

    /** Numéro de build installé ; `longVersionCode` n'existe qu'à partir d'Android 9. */
    fun Context.versionCode(): Long {
        val pi = packageManager.getPackageInfo(packageName, 0)
        @Suppress("DEPRECATION")
        return if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }

    fun Context.dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    /**
     * En-tête fixe : flèche de retour nue à gauche, titre à côté, et si besoin
     * une action (ex. Enregistrer) à droite. [onBack] remplace le simple finish().
     */
    fun Activity.backBar(title: String? = null, action: Pair<String, () -> Unit>? = null, onBack: (() -> Unit)? = null): View {
        val arrow = TextView(this).apply {
            text = "←"
            textSize = 30f
            typeface = BODY_BOLD
            setTextColor(INK)
            gravity = Gravity.CENTER
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) setBackgroundResource(tv.resourceId)
            contentDescription = "Retour"
            setOnClickListener { onBack?.invoke() ?: finish() }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        bar.addView(arrow, LinearLayout.LayoutParams(dp(48), dp(44)))
        val t = TextView(this).apply {
            text = title ?: ""
            textSize = 22f
            typeface = DISPLAY
            setTextColor(INK)
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        bar.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(14) })
        if (action != null) {
            val b = button(action.first, primary = true, onClick = action.second).apply {
                minHeight = dp(40); minimumHeight = dp(40); textSize = 14f
                setPadding(dp(14), 0, dp(14), 0)
            }
            bar.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply { leftMargin = dp(10) })
        }
        return bar
    }

    /**
     * Page défilante avec marges. Renvoie la colonne où ajouter le contenu.
     * back = en-tête fixe avec flèche de retour (et [title], [action] à droite) ;
     * below = vue fixe sous l'en-tête (onglets) ; bottom = barre fixe en bas.
     */
    fun Activity.page(
        title: String? = null, back: Boolean = true, bottom: View? = null,
        action: Pair<String, () -> Unit>? = null, onBack: (() -> Unit)? = null, below: View? = null,
    ): LinearLayout {
        Ui.applyTheme(this)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val col = column().apply { setPadding(dp(22), dp(if (back) 8 else 18), dp(22), dp(40)) }
        scroll.addView(col)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAPER)
            fitsSystemWindows = true
        }
        if (back) root.addView(backBar(title, action, onBack))
        if (below != null) root.addView(below)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (bottom != null) root.addView(bottom)
        setContentView(root)
        return col
    }

    /** Cadre à bordure qui entoure une règle ou un groupe ; toucher le cadre appelle [onClick]. */
    fun Context.card(onClick: () -> Unit): LinearLayout = column().apply {
        setPadding(dp(14), dp(14), dp(14), dp(10))
        background = GradientDrawable().apply {
            setColor(Ui.FIELD); setStroke(dp(1), Ui.INK); cornerRadius = dp(6).toFloat()
        }
        setOnClickListener { onClick() }
    }

    fun LinearLayout.addCard(box: View) =
        addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = context.dp(12) })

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

    /** Retour système : Android 16 n'appelle plus onBackPressed, il faut aussi s'inscrire ici. */
    fun Activity.handleBack(f: () -> Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { f() }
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
                setColor(Ui.FIELD); setStroke(context.dp(1), LINE); cornerRadius = context.dp(3).toFloat()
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
