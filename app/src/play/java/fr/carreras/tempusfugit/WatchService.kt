package fr.carreras.tempusfugit

import android.accessibilityservice.AccessibilityService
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
 */
class WatchService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var watcher: Watcher? = null
    private var ignored: Set<String> = emptySet()
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            watcher?.tick()
            handler.postDelayed(this, Watcher.RULE_EVERY)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> start()
                Intent.ACTION_SCREEN_OFF -> stop()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        watcher = Watcher(this)
        ignored = ignoredPackages()
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        })
        if ((getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Volet des notifications, clavier, dialogues système : l'appli ouverte reste la même.
        if (pkg in ignored) return
        watcher?.onForeground(pkg)
    }

    override fun onInterrupt() {}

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
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }
}
