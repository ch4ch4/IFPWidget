package app.ifpwidget

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class ApiException(val code: Int, message: String) : Exception(message)

object ApiClient {
    private const val BASE = "https://ifp-api.pyxscreen.co.id/api"
    private const val MAX_PAGES = 20

    private fun request(method: String, url: String, token: String?, body: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return code to text
        } finally {
            c.disconnect()
        }
    }

    private fun str(o: JSONObject, key: String): String =
        if (o.isNull(key)) "" else o.optString(key, "")

    /** Login dan kembalikan token. */
    fun login(user: String, pass: String): String {
        val body = JSONObject()
            .put("username", user)
            .put("password", pass)
            .put("ip_address", "127.0.0.1")
            .toString()
        val (code, text) = request("POST", "$BASE/auth/login", null, body)
        if (code !in 200..299) throw ApiException(code, "Login gagal ($code)")
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw ApiException(code, "Respon login tidak dikenali")
        }
        val token = root.optJSONObject("data")?.optString("token", "")
            ?: root.optJSONObject("response_body")?.optJSONObject("data")?.optString("token", "")
            ?: ""
        if (token.isEmpty()) throw ApiException(code, "Token tidak ditemukan di respon login")
        return token
    }

    /** Ambil semua halaman unit SIAP DIINSTAL yang belum punya teknisi. */
    fun fetchItems(token: String, kode: String): List<Item> {
        val out = ArrayList<Item>()
        var page = 1
        var pageCount = 1
        do {
            val url = "$BASE/transaksi/jadwal?search=true" +
                "&kode_koordinator_teknisi=${URLEncoder.encode(kode, "UTF-8")}" +
                "&kode_status_progress=SIAP+DIINSTAL&has_koordinator=true&has_teknisi=false" +
                "&limit=100&page=$page&sort_by=id_transaksi&order=asc"
            val (code, text) = request("GET", url, token, null)
            if (code !in 200..299) throw ApiException(code, "Gagal ambil data ($code)")
            val parsed: JSONObject? = try {
                JSONObject(text).optJSONObject("data")
            } catch (e: Exception) {
                null
            }
            val data = parsed ?: throw ApiException(code, "Format data tidak dikenali")

            val arr = data.optJSONArray("data")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(
                        Item(
                            prov = str(o, "propinsi").removePrefix("Prov.").trim().ifEmpty { "-" },
                            kab = str(o, "kabupaten_kota").trim().ifEmpty { "-" },
                            kec = str(o, "kecamatan").removePrefix("Kec.").trim().ifEmpty { "-" },
                            npsn = str(o, "npsn").ifEmpty { str(o, "nama_sekolah") },
                            school = str(o, "nama_sekolah").ifEmpty { "-" },
                            electric = o.optBoolean("is_sasaran_listrik", false),
                            id = str(o, "id_transaksi")
                        )
                    )
                }
            }
            pageCount = data.optJSONObject("meta")?.optInt("page_count", 1) ?: 1
            page++
        } while (page <= pageCount && page <= MAX_PAGES)
        return out
    }

    const val ASSIGN_METHOD = "PATCH"
    const val ASSIGN_URL = "$BASE/transaksi/bulk/assign_teknisi"

    private fun assignBody(ids: List<String>, kodeTeknisi: String): JSONObject =
        JSONObject().put("ids", JSONArray(ids)).put("kode_teknisi", kodeTeknisi)

    /** Teks request assign persis seperti yang akan dikirim (tanpa token), untuk mode debug. */
    fun describeAssign(ids: List<String>, kodeTeknisi: String): String =
        "Method: $ASSIGN_METHOD\n" +
            "Endpoint: $ASSIGN_URL\n" +
            "Header: Authorization: Bearer <token>, Content-Type: application/json\n" +
            "Jumlah ID: ${ids.size}\n\n" +
            "Body:\n" + assignBody(ids, kodeTeknisi).toString(2)

    /** Teknisi anggota tim koordinator yang sudah tervalidasi dan boleh di-assign. */
    fun fetchTeknisi(token: String, kode: String): List<Teknisi> {
        val out = ArrayList<Teknisi>()
        var page = 1
        var pageCount = 1
        do {
            val url = "$BASE/reference/teknisi?limit=5000&page=$page" +
                "&is_validated=true&is_assignable=true" +
                "&kode_koordinator=${URLEncoder.encode(kode, "UTF-8")}"
            val (code, text) = request("GET", url, token, null)
            if (code !in 200..299) throw ApiException(code, "Gagal ambil teknisi ($code)")
            val parsed: JSONObject? = try {
                JSONObject(text).optJSONObject("data")
            } catch (e: Exception) {
                null
            }
            val data = parsed ?: throw ApiException(code, "Format data teknisi tidak dikenali")

            val arr = data.optJSONArray("data")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val kodeTek = str(o, "kode_teknisi")
                    if (kodeTek.isEmpty()) continue
                    // Server sudah menyaring, ini hanya pengaman kalau ada yang lolos.
                    if (o.has("is_validated") && !o.optBoolean("is_validated", true)) continue
                    if (o.has("is_assignable") && !o.optBoolean("is_assignable", true)) continue
                    out.add(
                        Teknisi(
                            kode = kodeTek,
                            nama = str(o, "nama_teknisi").ifEmpty { kodeTek },
                            prov = str(o, "propinsi").removePrefix("Prov.").trim(),
                            kab = str(o, "kabupaten_kota").trim(),
                            kec = str(o, "kecamatan").removePrefix("Kec.").trim(),
                            ongoing = o.optInt("total_ongoing", 0)
                        )
                    )
                }
            }
            pageCount = data.optJSONObject("meta")?.optInt("page_count", 1) ?: 1
            page++
        } while (page <= pageCount && page <= MAX_PAGES)
        return out.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.nama })
    }

    /**
     * Assign semua [ids] ke satu teknisi dalam satu request.
     * Mengembalikan pesan sukses dari server. Gagal: [ApiException] dengan pesan dari server,
     * atau "Gagal assign teknisi." kalau server tidak mengirim pesan.
     */
    fun assign(token: String, ids: List<String>, kodeTeknisi: String): String {
        val body = assignBody(ids, kodeTeknisi).toString()
        val (code, text) = request(ASSIGN_METHOD, ASSIGN_URL, token, body)
        val json: JSONObject? = try {
            JSONObject(text)
        } catch (e: Exception) {
            null
        }
        val message = if (json == null || json.isNull("message")) "" else json.optString("message", "")
        val ok = if (json != null && json.has("success")) json.optBoolean("success", false) else code in 200..299
        if (code in 200..299 && ok) return message.ifEmpty { "Berhasil assign teknisi." }
        throw ApiException(code, message.ifEmpty { "Gagal assign teknisi." })
    }
}
