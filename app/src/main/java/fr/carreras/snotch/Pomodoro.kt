package fr.carreras.snotch

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/**
 * Un pomodoro : pendant la concentration, plus aucune notification (Ne pas déranger)
 * et plus aucune autre appli que celles qu'on laisse passer. Soit un seul pomodoro, qui s'arrête à la fin de la concentration,
 * soit une série où chaque pause est suivie d'une nouvelle concentration, jusqu'à l'arrêt.
 * On n'en sort qu'en l'arrêtant, après un avertissement (écran de blocage ou onglet Concentration).
 */
object Pomodoro {

    /** Une concentration est en cours. Fait avancer une série dont la pause est finie. */
    fun active(store: Store): Boolean {
        advance(store, System.currentTimeMillis())
        return store.focusUntil > System.currentTimeMillis()
    }

    /** Mode strict et session en cours : on ne peut ni l'arrêter ni assouplir ce qu'elle ferme. */
    fun locked(store: Store): Boolean = store.strictFocus && active(store)

    /** Série en cours : si la pause est finie à l'instant [now], passe à la concentration suivante (plusieurs d'un coup si besoin). */
    fun advance(store: Store, now: Long) {
        if (!store.pomoLoop || store.pomoEnd == 0L) return
        val focusMs = store.pomoFocusMin * 60_000L
        val breakMs = store.pomoBreakMin * 60_000L
        var start = store.focusStart
        var end = store.focusUntil
        if (now < end + breakMs) return
        while (now >= end + breakMs) { start = end + breakMs; end = start + focusMs }
        store.focusStart = start; store.focusUntil = end; store.pomoEnd = end
    }

    /** Lance un pomodoro (seul, ou le premier d'une série selon le réglage). */
    fun start(ctx: Context, store: Store) {
        val now = System.currentTimeMillis()
        store.focusStart = now
        store.focusUntil = now + store.pomoFocusMin * 60_000L
        store.pomoLoop = store.pomoChain
        store.pomoEnd = if (store.pomoChain) store.focusUntil else 0
        PomoAlert.schedule(ctx, store)
        sync(ctx)
    }

    /** Arrête le pomodoro ou la série, et rend les notifications. */
    fun stop(ctx: Context, store: Store) {
        store.focusUntil = 0
        store.pomoEnd = 0
        store.pomoLoop = false
        store.focusStart = 0
        PomoAlert.cancel(ctx)
        sync(ctx)
    }

    /** Applis qu'une session laisse ouvertes : accueil, système, claviers, Réglages, horloge, et téléphone/SMS si réglé ainsi. */
    private fun allowed(ctx: Context, store: Store): Set<String> =
        Apps.essentials(ctx, calls = store.pomoCalls) + store.alwaysAllowed

    /** null = autorisé. Sinon la phrase affichée sur l'écran de blocage. */
    fun blockReason(ctx: Context, store: Store, pkg: String): String? {
        if (!active(store) || pkg in allowed(ctx, store)) return null
        return ctx.tv("Pomodoro en cours jusqu'à ${Rules.clock(store.focusUntil)}. Ça peut attendre.",
            "Pomodoro en cours jusqu'à ${Rules.clock(store.focusUntil)}. Cela peut attendre.")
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
            // Android 15 : l'appli ne pilote plus que sa propre règle. « Tout » la désactive, sans toucher
            // au Ne pas déranger de l'utilisateur ; remettre l'ancien filtre la laisserait active.
            if (Build.VERSION.SDK_INT >= 35) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                return
            }
            val cur = nm.currentInterruptionFilter
            if (cur == NotificationManager.INTERRUPTION_FILTER_PRIORITY || cur == NotificationManager.INTERRUPTION_FILTER_ALARMS) {
                nm.setInterruptionFilter(if (prev == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else prev)
            }
        }
    }
}
