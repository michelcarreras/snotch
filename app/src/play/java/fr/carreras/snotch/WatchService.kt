package fr.carreras.snotch

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/**
 * Variante Play Store. Service d'accessibilité limité aux changements de fenêtre :
 * il ne garde que le nom de l'appli passée au premier plan et le transmet au [Watcher].
 * Il ne lit aucun contenu (canRetrieveWindowContent = false dans sa configuration).
 * Il tient aussi le [Journal] du temps passé, pour que Snotch n'ait pas besoin de l'accès
 * aux données d'utilisation.
 */
class WatchService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var watcher: Watcher? = null
    private var ignored: Set<String> = emptySet()
    private var running = false
    /** Dernière appli vue au premier plan : elle reprend son compte quand l'écran se déverrouille. */
    private var current: String? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            watcher?.tick()
            Journal.alive(this@WatchService)
            handler.postDelayed(this, Watcher.RULE_EVERY)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> {
                    start()
                    // Sans écran de verrouillage, l'appli d'avant est déjà devant.
                    val kg = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (!kg.isKeyguardLocked) resume()
                }
                Intent.ACTION_USER_PRESENT -> resume()
                Intent.ACTION_SCREEN_OFF -> { stop(); Journal.stop(this@WatchService) }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        watcher = Watcher(this)
        ignored = ignoredPackages()
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        // Ce qui précède un redémarrage du service n'est plus sûr : on referme le compte.
        Journal.stop(this)
        if ((getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Volet des notifications, clavier, dialogues système : l'appli ouverte reste la même.
        if (pkg in ignored) return
        current = pkg
        Journal.foreground(this, pkg)
        watcher?.onForeground(pkg)
    }

    override fun onInterrupt() {}

    private fun resume() {
        current?.let { Journal.foreground(this, it) }
    }

    private fun start() {
        if (running) return
        running = true
        handler.post(tick)
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }

    private fun ignoredPackages(): Set<String> {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return setOf("android", "com.android.systemui") +
            imm.enabledInputMethodList.map { it.packageName }
    }

    override fun onDestroy() {
        stop()
        Journal.stop(this)
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }
}
