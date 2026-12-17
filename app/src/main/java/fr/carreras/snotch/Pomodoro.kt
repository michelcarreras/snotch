package fr.carreras.snotch

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * Le pomodoro : pendant la phase de concentration, plus aucune notification (Ne pas déranger)
 * et plus aucune autre appli que celles qu'on laisse passer. On n'en sort qu'en l'arrêtant,
 * après un avertissement (écran de blocage ou onglet Concentration).
 */
object Pomodoro {

    /** Une phase de concentration lancée en pomodoro est en cours. */
    fun active(store: Store): Boolean =
        store.pomoEnd != 0L && store.focusUntil == store.pomoEnd && store.pomoEnd > System.currentTimeMillis()

    fun start(ctx: Context, store: Store) {
        val now = System.currentTimeMillis()
        store.focusStart = now
        store.focusUntil = now + store.pomoFocusMin * 60_000L
        store.pomoEnd = store.focusUntil
        sync(ctx)
    }

    /** Arrête la session en cours, pomodoro ou non, et rend les notifications. */
    fun stop(ctx: Context, store: Store) {
        store.focusUntil = 0
        store.pomoEnd = 0
        store.focusStart = 0
        sync(ctx)
    }

    /** Applis qu'un pomodoro laisse ouvertes : accueil, système, claviers, Réglages, et téléphone/SMS si réglé ainsi. */
    private fun allowed(ctx: Context, store: Store): Set<String> {
        val s = mutableSetOf("android", "com.android.systemui", ctx.packageName)
        s += Apps.launchers(ctx)
        s += Apps.settings(ctx)
        s += store.pomoAllowed
        runCatching {
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .enabledInputMethodList.forEach { s += it.packageName }
        }
        if (store.pomoCalls) {
            s += listOf("com.android.phone", "com.android.server.telecom", "com.android.emergency")
            runCatching { (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage }
                .getOrNull()?.let { s += it }
            runCatching { Telephony.Sms.getDefaultSmsPackage(ctx) }.getOrNull()?.let { s += it }
        }
        return s
    }

    /** null = autorisé. Sinon la phrase affichée sur l'écran de blocage. */
    fun blockReason(ctx: Context, store: Store, pkg: String): String? {
        if (!active(store) || pkg in allowed(ctx, store)) return null
        return ctx.tv("Pomodoro en cours jusqu'à ${Rules.clock(store.pomoEnd)}. Ça peut attendre.",
            "Pomodoro en cours jusqu'à ${Rules.clock(store.pomoEnd)}. Cela peut attendre.")
    }

    // --- Ne pas déranger ---

    fun dndGranted(ctx: Context): Boolean =
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).isNotificationPolicyAccessGranted

    fun openDndSettings(ctx: Context) =
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /**
     * Met Ne pas déranger en accord avec l'état du pomodoro. Sans danger à rappeler souvent :
     * on active une fois au début, on remet le réglage d'avant à la fin (sauf si l'utilisateur l'a changé entre-temps).
     */
    fun sync(ctx: Context) {
        val store = Store(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) { store.dndPrev = -1; return }
        val want = if (store.pomoCalls) NotificationManager.INTERRUPTION_FILTER_PRIORITY
        else NotificationManager.INTERRUPTION_FILTER_ALARMS
        if (active(store)) {
            if (store.dndPrev == -1) {
                store.dndPrev = nm.currentInterruptionFilter
                nm.setInterruptionFilter(want)
            }
        } else if (store.dndPrev != -1) {
            val prev = store.dndPrev
            store.dndPrev = -1
            val cur = nm.currentInterruptionFilter
            if (cur == NotificationManager.INTERRUPTION_FILTER_PRIORITY || cur == NotificationManager.INTERRUPTION_FILTER_ALARMS) {
                nm.setInterruptionFilter(if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else prev)
            }
        }
    }
}
