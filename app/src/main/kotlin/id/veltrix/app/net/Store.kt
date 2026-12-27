package id.veltrix.app.net

import android.content.Context
import id.veltrix.app.api.HistoryEntry
import id.veltrix.app.api.SavedDevice
import org.json.JSONArray
import org.json.JSONObject

/** Saved peers and connection history. No secrets are stored: only public certificate fingerprints. */
class Store(context: Context, private val role: String) {
    private val prefs = context.getSharedPreferences("veltrix-$role", Context.MODE_PRIVATE)

    private fun array(key: String): List<JSONObject> {
        val a = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrDefault(JSONArray())
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    private fun put(key: String, items: List<JSONObject>) = prefs.edit().putString(key, JSONArray(items).toString()).apply()

    fun devices(): List<SavedDevice> = array("devices").map {
        SavedDevice(it.getString("fp"), it.getString("name"), it.getString("host"), it.getInt("port"), it.getLong("seen"), it.optBoolean("auto"))
    }

    @Synchronized
    fun save(d: SavedDevice) = put("devices", array("devices").filter { it.getString("fp") != d.fingerprint } +
        JSONObject().put("fp", d.fingerprint).put("name", d.name).put("host", d.host).put("port", d.port).put("seen", d.lastSeen).put("auto", d.autoAccept))

    @Synchronized
    fun forget(fingerprint: String) = put("devices", array("devices").filter { it.getString("fp") != fingerprint })

    fun history(): List<HistoryEntry> = array("history").map { HistoryEntry(it.getLong("time"), it.getString("name"), it.getString("event")) }

    @Synchronized
    fun log(name: String, event: String) =
        put("history", (array("history") + JSONObject().put("time", System.currentTimeMillis()).put("name", name).put("event", event)).takeLast(50))
}
