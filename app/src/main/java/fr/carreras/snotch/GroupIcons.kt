package fr.carreras.snotch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Icônes des applis d'un groupe. Chaque téléphone envoie celles de ses applis (petits PNG de 48 px),
 * les autres les récupèrent une fois et les gardent sur l'appareil.
 */
object GroupIcons {
    private const val SIZE = 48
    private val asked = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private fun key(label: String) = MessageDigest.getInstance("SHA-1")
        .digest(label.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }

    private fun file(ctx: Context, label: String) = File(File(ctx.filesDir, "gicons"), key(label) + ".png")

    /** Icône déjà reçue d'un autre téléphone, ou null. */
    fun cached(ctx: Context, label: String): Drawable? {
        val f = file(ctx, label)
        if (!f.exists()) return null
        val b = BitmapFactory.decodeFile(f.path) ?: return null
        return BitmapDrawable(ctx.resources, b)
    }

    private fun encode(d: Drawable): String? = runCatching {
        val b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, SIZE, SIZE)
        d.draw(Canvas(b))
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 100, out)
        val s = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        s.takeIf { it.length <= 7500 }
    }.getOrNull()

    /** Envoie les icônes de mes applis à ce groupe, une seule fois tant que ma liste ne change pas. */
    fun upload(ctx: Context, store: Store, g: GroupRef) {
        val labels = Rules.groupLabels(ctx, store, g)
        if (labels.isEmpty()) return
        val sig = key(labels.joinToString("|"))
        val prefs = ctx.getSharedPreferences("snotch_icons", Context.MODE_PRIVATE)
        if (prefs.getString(g.token, null) == sig) return
        val icons = JSONObject()
        for (l in labels) {
            val pkg = MemberBars.pkgFor(ctx, l) ?: continue
            Apps.icon(ctx, pkg)?.let { d -> encode(d)?.let { icons.put(l, it) } }
        }
        if (icons.length() == 0) return
        Group.call(store.serverUrl, JSONObject().put("action", "icons_put").put("token", g.token).put("icons", icons))
        prefs.edit().putString(g.token, sig).apply()
    }

    /** Va chercher les icônes qu'on n'a pas. [done] reçoit true si au moins une est arrivée. */
    fun fetch(ctx: Context, store: Store, token: String, labels: Collection<String>, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        val todo = labels.filter { asked.add(token + "|" + it.lowercase()) }
        if (todo.isEmpty()) return
        Group.async(store.serverUrl, JSONObject().put("action", "icons_get").put("token", token)
            .put("names", JSONArray(todo))) { r, _ ->
            val icons = r?.optJSONObject("icons")
            var got = false
            if (icons != null) {
                File(app.filesDir, "gicons").mkdirs()
                for (l in icons.keys()) {
                    val bytes = runCatching { Base64.decode(icons.getString(l), Base64.DEFAULT) }.getOrNull() ?: continue
                    if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) continue
                    file(app, l).writeBytes(bytes)
                    got = true
                }
            }
            // Un échec réseau ne doit pas bloquer la prochaine tentative.
            if (r == null) todo.forEach { asked.remove(token + "|" + it.lowercase()) }
            done(got)
        }
    }
}
