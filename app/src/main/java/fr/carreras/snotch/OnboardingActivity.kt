package fr.carreras.snotch

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Accueil du premier lancement, en trois écrans : objectif, applis, autorisations (obligatoires d'abord, facultatives ensuite).
 * Revu depuis les Paramètres ([EXTRA_REVIEW]), il ne montre que les explications et les autorisations :
 * il ne touche à aucune règle.
 */
class OnboardingActivity : Activity() {

    private lateinit var store: Store
    private var screen = 0
    private val review get() = intent.getBooleanExtra(EXTRA_REVIEW, false)
    private var suggested: List<Apps.Info>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        screen = savedInstanceState?.getInt("screen") ?: 0
        handleBack { if (screen > 0) { screen--; render() } else finish() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("screen", screen)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (screen > 0) { screen--; render() } else finish()
    }

    private fun render() {
        val col = page(back = false)
        if (review) {
            col.label("Étape ${screen + 1} sur 2", 4)
            if (screen == 0) howScreen(col) else permissionsScreen(col)
            return
        }
        col.label("Étape ${screen + 1} sur 3", 4)
        when (screen) {
            0 -> goalScreen(col)
            1 -> appsScreen(col)
            else -> permissionsScreen(col)
        }
    }

    private fun nav(col: LinearLayout, primaryLabel: String, onNext: () -> Unit) {
        col.wideButton(primaryLabel, primary = true, top = 28) { onNext() }
        if (screen > 0) col.wideButton("Retour", top = 8) { screen--; render() }
    }

    // --- comment ça marche (revu depuis les Paramètres) ---

    private fun howScreen(col: LinearLayout) {
        col.title("Comment marche Snotch")
        col.label(tv("Tes règles", "Vos règles"))
        col.text(tv("Une règle ferme une ou plusieurs applis : toujours, après un temps par jour, ou à certaines heures. Si plusieurs règles touchent la même appli, la plus stricte bloque.",
            "Une règle ferme une ou plusieurs applications : toujours, après un temps par jour, ou à certaines heures. Si plusieurs règles touchent la même application, la plus stricte bloque."), 16f, top = 6)
        col.label("Ouvrir quand même")
        col.text(tv("Devant une appli fermée, tu peux attendre 15 secondes et l'ouvrir quelques minutes. C'est un craquage : ta série repart de zéro si la règle est à toi, et le groupe est prévenu si c'est lui qui bloque.",
            "Devant une application fermée, vous pouvez attendre 15 secondes et l'ouvrir quelques minutes. C'est un craquage : votre série repart de zéro si la règle est à vous, et le groupe est prévenu si c'est lui qui bloque."), 16f, top = 6)
        col.label("Groupes")
        col.text("Une limite à plusieurs : un temps commun à partager, ou la même limite pour chacun.", 16f, top = 6)
        col.label("Concentration")
        col.text(tv("Le pomodoro ferme tout sauf tes applis toujours autorisées, et coupe les notifications si tu l'as permis.",
            "Le pomodoro ferme tout sauf vos applications toujours autorisées, et coupe les notifications si vous l'avez permis."), 16f, top = 6)
        nav(col, "Suivant") { screen = 1; render() }
        col.wideButton("Fermer", top = 8) { finish() }
    }

    // --- 1. objectif ---

    private fun goalScreen(col: LinearLayout) {
        col.title("Bienvenue sur Snotch")
        col.text(
            tv("Combien de temps veux-tu passer par jour sur les applis qui te prennent trop de temps ? Par exemple 2 h sur les réseaux sociaux. Tu pourras changer ça quand tu veux.",
                "Combien de temps voulez-vous passer par jour sur les applications qui vous prennent trop de temps ? Par exemple 2 h sur les réseaux sociaux. Vous pourrez changer cela quand vous voulez."),
            16f, Ui.MUTED, top = 10
        )

        col.label(tv("Ton objectif par jour", "Votre objectif par jour"))
        val value = col.text(limitText(), 48f, Ui.INK, Ui.DISPLAY, 6)
        fun set(min: Int) { store.dailyLimitMin = min.coerceAtLeast(15); value.text = limitText() }
        col.buttonRow(
            "30 min" to { set(30) }, "1 h" to { set(60) }, "2 h" to { set(120) }, "3 h" to { set(180) }, top = 10
        )
        col.buttonRow(
            "− 15" to { set(store.dailyLimitMin - 15) }, "+ 15" to { set(store.dailyLimitMin + 15) }, top = 8
        )

        col.label("Tutoiement ou vouvoiement")
        val rows = col.buttonRow("Tutoiement" to {}, "Vouvoiement" to {}, top = 8)
        rows[0].setOnClickListener { store.formal = false; render() }
        rows[1].setOnClickListener { store.formal = true; render() }
        style(rows[0], !store.formal)
        style(rows[1], store.formal)

        nav(col, "Suivant") { screen = 1; render() }
    }

    private fun limitText() =
        Store.duration(store.dailyLimitMin * 60_000L)

    // --- 2. applis ---

    private fun appsScreen(col: LinearLayout) {
        col.title(tv("Tes applis", "Vos applications"))
        col.text(
            tv("Coche celles qui te prennent le plus de temps. Snotch les bloquera quand ta limite sera atteinte.",
                "Cochez celles qui vous prennent le plus de temps. Snotch les bloquera quand votre limite sera atteinte."),
            16f, Ui.MUTED, top = 10
        )
        val list = suggested ?: Apps.launchable(this)
            .filter { it.pkg in Apps.SUGGESTED || it.pkg in store.mainApps }
            .also { suggested = it }
        val selected = store.mainApps.toMutableSet()
        if (list.isEmpty()) {
            col.text(
                tv("Aucun réseau social connu n'est installé. Tu peux choisir dans toutes tes applis.",
                    "Aucun réseau social connu n'est installé. Vous pouvez choisir parmi toutes vos applications."),
                15f, Ui.INK, top = 16
            )
        }
        list.forEach { app ->
            val r = row().apply { setPadding(0, dp(10), 0, dp(2)) }
            r.addView(ImageView(this).apply { setImageDrawable(Apps.icon(this@OnboardingActivity, app.pkg)) },
                LinearLayout.LayoutParams(dp(36), dp(36)))
            r.addView(TextView(this).apply { text = app.label; textSize = 16f; setTextColor(Ui.INK); isSingleLine = true },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(14) })
            val box = CheckBox(this).apply {
                isChecked = app.pkg in selected
                setOnCheckedChangeListener { _, on ->
                    if (on) selected += app.pkg else selected -= app.pkg
                    store.mainApps = selected.toSet()
                }
            }
            r.addView(box)
            r.setOnClickListener { box.toggle() }
            col.addView(r)
        }
        col.wideButton(tv("Voir toutes mes applis", "Voir toutes mes applications"), top = 16) {
            store.mainApps = selected.toSet()
            startActivity(Intent(this, AppsActivity::class.java)
                .putExtra(AppsActivity.EXTRA_RULE, store.rules.firstOrNull()?.id))
        }
        nav(col, "Suivant") { screen = 2; render() }
    }

    // --- 3. autorisations ---

    private fun notificationsGranted() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun permissionsScreen(col: LinearLayout) {
        val required = Guard.steps(this)
        col.title(if (required.size == 1) "Une autorisation" else "Les autorisations")
        col.text(
            if (required.size == 1)
                tv("C'est la seule obligatoire. Android te demandera de confirmer dans ses réglages.",
                    "C'est la seule obligatoire. Android vous demandera de confirmer dans ses réglages.")
            else
                tv("Android demande ton accord pour chacune. Voilà à quoi elles servent.",
                    "Android demande votre accord pour chacune. Voici à quoi elles servent."),
            16f, Ui.MUTED, top = 10
        )
        val notifications = Step(
            tv("Notifications : le bilan du dimanche soir et, si tu rejoins un groupe, quand quelqu'un craque.",
                "Notifications : le bilan du dimanche soir et, si vous rejoignez un groupe, quand quelqu'un craque."),
            "Autoriser les notifications", notificationsGranted()
        ) {
            if (Build.VERSION.SDK_INT >= 33) {
                val denied = !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) &&
                    store.notifAsked
                if (denied) {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                } else {
                    store.notifAsked = true
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                }
            }
        }
        val optional = Guard.extras(this) + notifications
        val firstMissing = (required + optional).firstOrNull { !it.done }
        fun show(step: Step) {
            col.text(step.text, 15f, top = 20)
            if (step.done) {
                col.text("✓  " + "Accordée", 15f, Ui.OK, Ui.BODY_BOLD, 6)
            } else {
                col.wideButton(step.button, primary = step === firstMissing, top = 8) {
                    runCatching { step.open(this) }.onFailure {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                }
            }
        }
        required.forEach(::show)
        col.label("Facultatif", 28)
        optional.forEach(::show)
        val ready = Guard.ready(this)
        if (!ready && !review) {
            col.text(
                tv("Tu peux passer cette étape : Snotch s'ouvrira avec un bandeau qui te proposera de l'activer plus tard.",
                    "Vous pouvez passer cette étape : Snotch s'ouvrira avec un bandeau qui vous proposera de l'activer plus tard."),
                14f, Ui.MUTED, top = 24
            )
        }
        nav(col, if (ready || review) "Terminer" else "Terminer quand même") { finishOnboarding() }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    private fun finishOnboarding() {
        if (review) { finish(); return }
        store.onboarded = true
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    companion object {
        /** Revu depuis les Paramètres : explications et autorisations seulement. */
        const val EXTRA_REVIEW = "review"
    }
}
