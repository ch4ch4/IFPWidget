package app.ifpwidget

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * Penyimpanan lokal.
 * - Data jadwal, state buka/tutup, status: SharedPreferences biasa.
 * - Username, password, token: EncryptedSharedPreferences (kunci di Android Keystore).
 */
class Store(context: Context) {
    private val app = context.applicationContext
    private val prefs: SharedPreferences = app.getSharedPreferences("ifp", Context.MODE_PRIVATE)

    private val secure: SharedPreferences by lazy {
        val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            app,
            "ifp_secure",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var user: String
        get() = secure.getString("user", "") ?: ""
        set(v) = secure.edit().putString("user", v).apply()

    var pass: String
        get() = secure.getString("pass", "") ?: ""
        set(v) = secure.edit().putString("pass", v).apply()

    var token: String
        get() = secure.getString("token", "") ?: ""
        set(v) = secure.edit().putString("token", v).apply()

    var kode: String
        get() = prefs.getString("kode", DEFAULT_KODE) ?: DEFAULT_KODE
        set(v) = prefs.edit().putString("kode", v).apply()

    var intervalMin: Int
        get() = prefs.getInt("interval", 15)
        set(v) = prefs.edit().putInt("interval", v).apply()

    /** true = tampilan dengan garis cabang, false = tanpa garis (hanya indentasi). */
    var branchLines: Boolean
        get() = prefs.getBoolean("branchLines", false)
        set(v) = prefs.edit().putBoolean("branchLines", v).apply()

    /** Mode debug: assign tidak dikirim, request ditampilkan di popup. */
    var debug: Boolean
        get() = prefs.getBoolean("debug", false)
        set(v) = prefs.edit().putBoolean("debug", v).apply()

    var lastSync: Long
        get() = prefs.getLong("lastSync", 0L)
        set(v) = prefs.edit().putLong("lastSync", v).apply()

    /** Kosong kalau sinkron terakhir berhasil, selain itu pesan error singkat. */
    var status: String
        get() = prefs.getString("status", "") ?: ""
        set(v) = prefs.edit().putString("status", v).apply()

    val count: Int get() = prefs.getInt("count", 0)

    fun saveItems(items: List<Item>) {
        val arr = JSONArray()
        for (i in items) {
            arr.put(
                JSONObject()
                    .put("p", i.prov).put("k", i.kab).put("c", i.kec)
                    .put("s", i.npsn).put("n", i.school).put("e", i.electric)
                    .put("i", i.id)
            )
        }
        prefs.edit().putString("items", arr.toString()).putInt("count", items.size).apply()
    }

    fun loadItems(): List<Item> {
        val raw = prefs.getString("items", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                Item(
                    o.getString("p"), o.getString("k"), o.getString("c"),
                    o.getString("s"), o.getString("n"), o.optBoolean("e"),
                    o.optString("i", "")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun openSet(): Set<String> = HashSet(prefs.getStringSet("open", emptySet()) ?: emptySet())

    fun setOpen(keys: Set<String>) {
        prefs.edit().putStringSet("open", HashSet(keys)).apply()
    }

    /** Buka/tutup satu simpul. Menutup simpul ikut menutup semua turunannya. */
    fun toggle(key: String) {
        val open = openSet().toMutableSet()
        if (key in open) {
            open.remove(key)
            open.removeAll { it.startsWith(key + Tree.SEP) }
        } else {
            open.add(key)
        }
        setOpen(open)
    }

    companion object {
        const val DEFAULT_KODE = "KD-2026-00000031"
    }
}
