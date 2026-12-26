package app.ifpwidget

import android.content.Context

/** Menjalankan panggilan API dengan token tersimpan, dan login ulang sekali kalau token ditolak. */
object Session {
    fun <T> call(context: Context, block: (String) -> T): T {
        val store = Store(context.applicationContext)
        val user = store.user
        val pass = store.pass
        if (user.isEmpty() || pass.isEmpty()) {
            throw ApiException(0, "Belum login. Isi akun di layar utama.")
        }
        var token = store.token
        if (token.isEmpty()) {
            token = ApiClient.login(user, pass)
            store.token = token
        }
        return try {
            block(token)
        } catch (e: ApiException) {
            if (e.code == 401 || e.code == 403) {
                token = ApiClient.login(user, pass)
                store.token = token
                block(token)
            } else {
                throw e
            }
        }
    }
}

/** Blocking: panggil dari thread latar belakang. */
object Assigner {
    fun loadTeknisi(context: Context): List<Teknisi> {
        val kode = Store(context.applicationContext).kode
        return Session.call(context) { ApiClient.fetchTeknisi(it, kode) }
    }

    fun assign(context: Context, ids: List<String>, kodeTeknisi: String): String =
        Session.call(context) { ApiClient.assign(it, ids, kodeTeknisi) }
}
