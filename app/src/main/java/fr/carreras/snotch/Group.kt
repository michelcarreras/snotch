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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Dialogue avec le petit serveur PHP du dossier server/. */
object Group {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    class ApiError(msg: String) : Exception(msg)

    /** Messages du serveur (api.php) quand le membre n'existe plus, ou a été retiré par un autre. */
    const val NOT_A_MEMBER = "Tu ne fais plus partie de ce groupe"
    const val REMOVED = "Tu as été retiré de ce groupe"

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

    /** Envoie mon temps du jour à chacun de mes groupes et récupère leur état. Silencieux en cas d'échec. */
    fun sync(ctx: Context, done: (() -> Unit)? = null) {
        val store = Store(ctx)
        if (!store.inGroup) { done?.invoke(); return }
        val app = ctx.applicationContext
        io.execute {
            // Le total du jour sur les applis qui comptent dans chaque groupe, le nombre de craquages
            // et les noms de ces applis : jamais le temps passé sur une appli en particulier.
            runCatching { Usage.today(app, fresh = true) }
            val groups = store.groups
            for (g in groups) {
                try {
                    val minutes = Rules.groupMineMs(app, store, g) / 60_000
                    val body = scope(app, store, g)
                        .put("action", "report")
                        .put("token", g.token)
                        .put("day", Store.today())
                        .put("minutes", minutes)
                        .put("craved", store.groupCraved(g.token))
                    keep(app, store, g.token, call(store.serverUrl, body), named = groups.size > 1)
                    runCatching { GroupIcons.upload(app, store, g) }
                } catch (e: Exception) {
                    // Retiré du groupe : ses règles ne doivent plus s'appliquer ici.
                    if (e.message == REMOVED) {
                        store.leaveGroup(g.token)
                        notify(app, g.token, g.token.hashCode(), app.tv("Tu as été retiré du groupe ${g.name}.",
                            "Vous avez été retiré du groupe ${g.name}."))
                    }
                }
            }
            store.lastSync = System.currentTimeMillis()
            done?.let { main.post(it) }
        }
    }

    /** Mon choix d'applis pour ce groupe, tel que les autres membres le voient. */
    private fun scope(ctx: Context, store: Store, g: GroupRef): JSONObject = JSONObject()
        .put("scope", g.scope)
        .put("apps", JSONArray(Rules.groupLabels(ctx, store, g)))

    /** Enregistre mon nouveau choix d'applis sur le serveur ; le groupe en est prévenu. */
    fun pushScope(ctx: Context, token: String, done: (String?) -> Unit) {
        val store = Store(ctx)
        val g = store.group(token) ?: return done(null)
        val app = ctx.applicationContext
        io.execute {
            val err = try {
                val body = scope(app, store, g).put("action", "scope").put("token", token).put("day", Store.today())
                keep(app, store, token, call(store.serverUrl, body), named = false)
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            main.post { done(err) }
        }
    }

    /** Range l'état reçu du serveur pour ce groupe et signale les nouveaux événements. */
    fun keep(ctx: Context, store: Store, token: String, st: JSONObject, named: Boolean) {
        st.put("day", Store.today())
        store.editGroup(token) { g ->
            g.status = st.toString()
            g.lastEvent = notifyNewEvents(ctx, store, token, st, g.lastEvent, if (named) g.name else null)
        }
    }

    /**
     * Prévient les groupes qui fermaient cette appli que j'ai forcé leur blocage, sans dire sur quelle appli.
     * Un craquage sur un blocage qui ne vient que de mes règles perso ne regarde pas les groupes.
     */
    fun snitch(ctx: Context, pkg: String) {
        val store = Store(ctx)
        val tokens = Rules.groupsBlocking(ctx, store, pkg).map { it.token }
        if (tokens.isEmpty()) return
        tokens.forEach { store.addGroupCraved(it) }
        io.execute {
            for (t in tokens) runCatching {
                call(store.serverUrl, JSONObject()
                    .put("action", "snitch")
                    .put("token", t))
            }
        }
    }

    /** Notifie les événements plus récents que [seen]. Renvoie le plus récent. */
    private fun notifyNewEvents(ctx: Context, store: Store, token: String, st: JSONObject, seen: Long, groupName: String?): Long {
        val events = st.optJSONArray("events") ?: return seen
        val me = st.optString("me")
        var newest = seen
        val first = seen == 0L
        for (i in 0 until events.length()) {
            val ev = events.getJSONObject(i)
            val at = ev.optLong("at")
            if (at <= seen) continue
            if (at > newest) newest = at
            // au premier passage on ne ressort pas tout l'historique
            if (first || ev.optString("member") == me) continue
            val text = ev.optString("name") + " " + ev.optString("text")
            if (store.groupNotifs) notify(ctx, token, at.toInt(), if (groupName != null) "$groupName : $text" else text)
        }
        return newest
    }

    private fun notify(ctx: Context, token: String, id: Int, text: String) {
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
                    ctx, token.hashCode(),
                    android.content.Intent(ctx, GroupActivity::class.java).putExtra(GroupActivity.EXTRA_TOKEN, token),
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
        nm.notify(id, n)
    }
}
