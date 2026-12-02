package fr.carreras.tempusfugit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Relance la surveillance après un redémarrage du téléphone ou une mise à jour de TP Tempus Fugit. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> BlockService.startIfReady(ctx)
        }
    }
}
