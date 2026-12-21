package fr.carreras.snotch

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/**
 * Une session de concentration, pomodoro (suivi d'une pause) ou bloc de 50 min à 2 h : pendant la session, plus aucune notification (Ne pas déranger)
 * et plus aucune autre appli que celles qu'on laisse passer. On n'en sort qu'en l'arrêtant,
 * après un avertissement (écran de blocage ou onglet Concentration).
 */
object Pomodoro {

    /** Une session de concentration est en cours, pomodoro ou bloc. */
    fun active(store: Store): Boolean = store.focusUntil > System.currentTimeMillis()

    /** Mode strict et session en cours : on ne peut ni l'arrêter ni assouplir ce qu'elle ferme. */
    fun locked(store: Store): Boolean = store.strictFocus && active(store)

    /** La session en cours est un pomodoro (une pause suivra), pas un bloc d'une traite. */
    fun isPomodoro(store: Store): Boolean = store.pomoEnd != 0L && store.pomoEnd == store.focusUntil

    /** Lance un pomodoro ([minutes] null : la durée réglée) ou un bloc de [minutes] sans pause. */
    fun start(ctx: Context, store: Store, minutes: Int? = null) {
        val now = System.currentTimeMillis()
        store.focusStart = now
        store.focusUntil = now + (minutes ?: store.pomoFocusMin) * 60_000L
        store.pomoEnd = if (minutes == null) store.focusUntil else 0
        PomoAlert.schedule(ctx, store)
        sync(ctx)
    }

    /** Arrête la session en cours, pomodoro ou non, et rend les notifications. */
    fun stop(ctx: Context, store: Store) {
        store.focusUntil = 0
        store.pomoEnd = 0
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
        val what = if (isPomodoro(store)) "Pomodoro" else "Concentration"
        return ctx.tv("$what en cours jusqu'à ${Rules.clock(store.focusUntil)}. Ça peut attendre.",
            "$what en cours jusqu'à ${Rules.clock(store.focusUntil)}. Cela peut attendre.")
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
