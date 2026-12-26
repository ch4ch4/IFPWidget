package app.ifpwidget

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object Gallery {
    /** Salin file gambar ke galeri (Pictures/IFP). Mengembalikan jumlah yang berhasil. */
    fun save(ctx: Context, files: List<File>, png: Boolean): Int {
        val mime = if (png) "image/png" else "image/jpeg"
        var ok = 0
        for (f in files) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/IFP")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = ctx.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    if (uri == null) continue
                    resolver.openOutputStream(uri)?.use { out ->
                        f.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "IFP")
                    dir.mkdirs()
                    val dest = File(dir, f.name)
                    f.copyTo(dest, overwrite = true)
                    MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), arrayOf(mime), null)
                }
                ok++
            } catch (e: Exception) {
                // lanjut ke file berikutnya
            }
        }
        return ok
    }
}
