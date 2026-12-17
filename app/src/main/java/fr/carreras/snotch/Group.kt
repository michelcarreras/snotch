package fr.carreras.snotch

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Dialogue avec le petit serveur PHP du dossier server/. */
object Group {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    class ApiError(msg: String) : Exception(msg)

    /** Appel bloquant. À lancer hors du thread principal. */
    fun call(server: String, body: JSONObject): JSONObject {
        val conn = URL(server).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: throw ApiError("Réponse illisible du serveur (code $code)")
            if (json.has("error")) throw ApiError(json.getString("error"))
            return json
        } finally {
            conn.disconnect()
        }
    }

    /** Appel asynchrone, résultat rendu sur le thread principal. */
    fun async(server: String, body: JSONObject, done: (JSONObject?, String?) -> Unit) {
        io.execute {
            try {
                val r = call(server, body)
                main.post { done(r, null) }
            } catch (e: Exception) {
                main.post { done(null, e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Envoie mon temps du jour et récupère l'état du groupe. Silencieux en cas d'échec. */
    fun sync(ctx: Context, done: (() -> Unit)? = null) {
        val store = Store(ctx)
        if (!store.inGroup) { done?.invoke(); return }
        val app = ctx.applicationContext
        io.execute {
            try {
                val minutes = Usage.blockedToday(app, store, fresh = true) / 60_000
                val body = JSONObject()
                    .put("action", "report")
                    .put("token", store.groupToken)
                    .put("day", Store.today())
                    .put("minutes", minutes)
                val st = call(store.serverUrl, body)
                st.put("day", Store.today())
                store.groupStatus = st.toString()
                store.lastSync = System.currentTimeMillis()
                notifyNewEvents(app, store, st)
            } catch (_: Exception) {
            }
            done?.let { main.post(it) }
        }
    }

    /** Prévient le groupe que j'ai forcé un blocage. */
    fun snitch(ctx: Context, appLabel: String) {
        val store = Store(ctx)
        if (!store.inGroup) return
        io.execute {
            runCatching {
                call(store.serverUrl, JSONObject()
                    .put("action", "snitch")
                    .put("token", store.groupToken)
                    .put("app", appLabel))
            }
        }
    }

    private fun notifyNewEvents(ctx: Context, store: Store, st: JSONObject) {
        val events = st.optJSONArray("events") ?: return
        val me = st.optString("me")
        var newest = store.lastSeenEvent
        val first = newest == 0L
        for (i in 0 until events.length()) {
            val ev = events.getJSONObject(i)
            val at = ev.optLong("at")
            if (at <= store.lastSeenEvent) continue
            if (at > newest) newest = at
            // au premier passage on ne ressort pas tout l'historique
            if (first || ev.optString("member") == me) continue
            if (store.groupNotifs) notify(ctx, at.toInt(), ev.optString("name") + " " + ev.optString("text"))
        }
        store.lastSeenEvent = newest
    }

    private fun notify(ctx: Context, id: Int, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("group", "Activité du groupe", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val icon = ctx.resources.getIdentifier("ic_notif", "drawable", ctx.packageName)
        val n = Notification.Builder(ctx, "group")
            .setSmallIcon(icon)
            .setContentTitle("Snotch")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(
                android.app.PendingIntent.getActivity(
                    ctx, 0,
                    android.content.Intent(ctx, GroupActivity::class.java),
                    android.app.PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        nm.notify(id, n)
    }
}
