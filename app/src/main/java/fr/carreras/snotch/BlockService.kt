package fr.carreras.snotch

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/**
 * Surveille l'appli au premier plan. Si elle fait partie des applis bloquées et qu'une règle
 * s'applique, l'écran de blocage passe devant.
 */
class BlockService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var current: String? = null
    private var ignored: Set<String> = emptySet()
    private var lastBlock = 0L
    private var lastBlockedPkg: String? = null

    private val tick = object : Runnable {
        override fun run() {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (pm.isInteractive) {
                current?.let { check(it) }
                if (System.currentTimeMillis() - store.lastSync > SYNC_EVERY) Group.sync(this@BlockService)
            }
            handler.postDelayed(this, TICK)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = Store(this)
        ignored = computeIgnored()
        handler.postDelayed(tick, TICK)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg in ignored) return
        current = pkg
        if (pkg == packageName) return
        check(pkg)
    }

    private fun check(pkg: String) {
        if (pkg == packageName) return
        val reason = Rules.blockReason(this, store, pkg) ?: return
        val now = System.currentTimeMillis()
        // évite de relancer l'écran en boucle pendant une transition
        if (pkg == lastBlockedPkg && now - lastBlock < 1500) return
        lastBlock = now
        lastBlockedPkg = pkg
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(BlockActivity.EXTRA_PKG, pkg)
                .putExtra(BlockActivity.EXTRA_REASON, reason)
        )
    }

    /** Claviers et interface système : ils changent de fenêtre sans changer d'appli. */
    private fun computeIgnored(): Set<String> {
        val set = HashSet<String>()
        set += "com.android.systemui"
        set += "android"
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.enabledInputMethodList.forEach { set += it.packageName }
        return set
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val TICK = 20_000L
        private const val SYNC_EVERY = 5 * 60_000L

        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            for (s in splitter) {
                if (s.startsWith(ctx.packageName + "/")) return true
            }
            return false
        }
    }
}
