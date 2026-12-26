package app.ifpwidget

import android.content.Context
import java.io.IOException

object Syncer {
    /**
     * Login (kalau perlu), ambil data, simpan, lalu gambar ulang widget.
     * Blocking: panggil dari thread latar belakang. Mengembalikan true kalau berhasil.
     */
    @Synchronized
    fun sync(context: Context): Boolean {
        val ctx = context.applicationContext
        val store = Store(ctx)
        var ok = false
        try {
            val user = store.user
            val pass = store.pass
            if (user.isEmpty() || pass.isEmpty()) {
                store.status = "Belum login. Ketuk judul untuk mengisi akun."
            } else {
                var token = store.token
                if (token.isEmpty()) {
                    token = ApiClient.login(user, pass)
                    store.token = token
                }
                val items = try {
                    ApiClient.fetchItems(token, store.kode)
                } catch (e: ApiException) {
                    if (e.code == 401 || e.code == 403) {
                        token = ApiClient.login(user, pass)
                        store.token = token
                        ApiClient.fetchItems(token, store.kode)
                    } else {
                        throw e
                    }
                }
                store.saveItems(items)
                store.lastSync = System.currentTimeMillis()
                store.status = ""
                ok = true
            }
        } catch (e: ApiException) {
            store.status = e.message ?: "Error API"
        } catch (e: IOException) {
            store.status = "Tidak ada koneksi"
        } catch (e: Exception) {
            store.status = "Gagal: " + (e.message ?: e.javaClass.simpleName)
        }
        IfpWidgetProvider.refreshAll(ctx)
        return ok
    }
}
