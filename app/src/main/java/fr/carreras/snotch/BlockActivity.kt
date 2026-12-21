package fr.carreras.snotch

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.window.OnBackInvokedDispatcher

/** L'écran qui passe devant une appli bloquée. */
class BlockActivity : Activity() {

    private lateinit var store: Store
    private var timer: CountDownTimer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        // Android 16 (cible 36) n'appelle plus onBackPressed : sans ce rappel,
        // le bouton retour fermerait l'écran et laisserait voir l'appli bloquée.
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { goHome() }
        }
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(intent)
    }

    private fun render(i: Intent) {
        timer?.cancel()
        val pkg = i.getStringExtra(EXTRA_PKG) ?: run { finish(); return }
        val reason = i.getStringExtra(EXTRA_REASON) ?: ""
        val label = Apps.label(this, pkg)
        if (Pomodoro.blockReason(this, store, pkg) != null) { renderPomodoro(pkg, label); return }

        val col = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(32))
        }
        val icon = ImageView(this).apply {
            setImageDrawable(Apps.icon(this@BlockActivity, pkg))
            alpha = 0.5f
        }
        col.addView(icon, LinearLayout.LayoutParams(dp(56), dp(56)))
        col.text("Refusé.", 52f, Ui.ACCENT, Ui.DISPLAY, 18)
        col.text("$label est bloquée par Snotch.", 20f, Color.WHITE, Ui.BODY_BOLD, 8)
        col.text(reason, 16f, Color.parseColor("#B8B3A7"), top = 10)

        // Le temps du jour n'est montré que s'il est la cause du blocage : bloquée par une plage, l'appli
        // n'a rien à voir avec le temps d'un groupe ou d'une autre règle qui la compte aussi.
        val b = Rules.tightest(this, store, pkg)
        if (b != null && b.limitMs > 0 && b.exhausted) {
            val whose = when {
                b.each -> tv("Ton temps dans le groupe ${b.name}", "Votre temps dans le groupe ${b.name}")
                b.group -> "Groupe ${b.name}, aujourd'hui"
                else -> "Aujourd'hui"
            }
            col.text("$whose : ${Store.duration(b.usedMs)} sur ${Store.duration(b.limitMs)}.", 14f, Color.parseColor("#8A857A"), top = 6)
        }

        val close = col.wideButton("Fermer", primary = true, top = 40) { goHome() }
        close.minHeight = dp(54)

        // Pas de contournement : quota du jour atteint.
        val left = store.bypassLeft
        if (left == 0) {
            col.text(
                tv("Tu as déjà forcé le blocage ${store.bypassMax} fois aujourd'hui. C'est fini pour aujourd'hui.",
                    "Vous avez déjà forcé le blocage ${store.bypassMax} fois aujourd'hui. C'est fini pour aujourd'hui."),
                14f, Color.parseColor("#8A857A"), top = 18
            )
        } else {
            val force = col.wideButton("Ouvrir quand même", top = 10) {}
            whiteOutline(force)
            force.setOnClickListener {
                force.isEnabled = false
                // Seuls les groupes qui ferment cette appli maintenant sont prévenus.
                val told = Rules.groupsBlocking(this, store, pkg)
                val warn = when {
                    told.isEmpty() -> ""
                    told.size == 1 && store.groups.size == 1 -> tv(" Ton groupe sera prévenu.", " Votre groupe sera prévenu.")
                    told.size == 1 -> " Le groupe ${told[0].name} sera prévenu."
                    else -> tv(" Tes groupes seront prévenus.", " Vos groupes seront prévenus.")
                }
                timer = object : CountDownTimer(WAIT_MS, 1000) {
                    override fun onTick(left: Long) {
                        force.text = tv("Patiente", "Patientez") + " ${(left + 999) / 1000} s…$warn"
                    }
                    override fun onFinish() {
                        force.isEnabled = true
                        force.text = "Ouvrir $label pour ${store.bypassMin} minutes"
                        force.setOnClickListener { openAnyway(pkg, label) }
                    }
                }.start()
            }
        }
        show(col)
    }

    // fitsSystemWindows sur la colonne écraserait son padding : on le met sur le conteneur.
    private fun show(col: LinearLayout) {
        setContentView(android.widget.FrameLayout(this).apply {
            setBackgroundColor(Ui.DARK)
            fitsSystemWindows = true
            addView(col, android.widget.FrameLayout.LayoutParams(-1, -1))
        })
    }

    /** Pendant une concentration : on ne sort qu'en l'arrêtant, après un avertissement (jamais en mode strict). */
    private fun renderPomodoro(pkg: String, label: String) {
        val col = column().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(32))
        }
        col.addView(ImageView(this).apply {
            setImageDrawable(Apps.icon(this@BlockActivity, pkg))
            alpha = 0.5f
        }, LinearLayout.LayoutParams(dp(56), dp(56)))
        val pomo = Pomodoro.isPomodoro(store)
        val stopLabel = if (pomo) "Arrêter le pomodoro" else "Arrêter la concentration"
        col.text("Pas maintenant.", 48f, Ui.ACCENT, Ui.DISPLAY, 18)
        col.text(if (pomo) tv("Tu es en plein pomodoro, $label peut attendre.", "Vous êtes en plein pomodoro, $label peut attendre.")
            else tv("Tu es en pleine concentration, $label peut attendre.", "Vous êtes en pleine concentration, $label peut attendre."),
            20f, Color.WHITE, Ui.BODY_BOLD, 8)
        val left = ((store.focusUntil - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1)
        col.text("Encore $left min, jusqu'à ${Rules.clock(store.focusUntil)}.", 16f, Color.parseColor("#B8B3A7"), top = 10)
        col.wideButton(if (pomo) "Retourner au pomodoro" else "Retourner à la concentration", primary = true, top = 40) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }.minHeight = dp(54)
        if (store.strictFocus) {
            col.text("Mode strict : impossible d'arrêter avant la fin.",
                14f, Color.parseColor("#8A857A"), top = 18)
            show(col)
            return
        }
        val stop = col.wideButton(stopLabel, top = 10) {
            android.app.AlertDialog.Builder(this)
                .setTitle("$stopLabel ?")
                .setMessage(tv("La session s'arrête, les notifications reviennent et tu pourras ouvrir $label. Le sablier repart de zéro.",
                    "La session s'arrête, les notifications reviennent et vous pourrez ouvrir $label. Le sablier repart de zéro."))
                .setPositiveButton("Arrêter quand même") { _, _ ->
                    Pomodoro.stop(this, store)
                    packageManager.getLaunchIntentForPackage(pkg)
                        ?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    finish()
                }
                .setNegativeButton("Continuer à bosser", null)
                .show()
        }
        whiteOutline(stop)
        show(col)
    }

    private fun whiteOutline(b: android.widget.Button) {
        b.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(3).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(dp(1), Color.parseColor("#6B675E"))
        }
        b.setTextColor(Color.parseColor("#D8D3C7"))
    }

    private fun openAnyway(pkg: String, label: String) {
        // À lire avant le passe-droit, qui lève le blocage.
        val personal = Rules.ruleBlocks(this, store, pkg)
        store.setPass(pkg, System.currentTimeMillis() + store.bypassMin * 60_000L)
        store.cravedToday = store.cravedToday + 1
        History.noteCraving(this, personal)
        Group.snitch(this, pkg)
        Group.sync(this)
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = goHome()

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PKG = "pkg"
        const val EXTRA_REASON = "reason"
        private const val WAIT_MS = 15_000L
    }
}
