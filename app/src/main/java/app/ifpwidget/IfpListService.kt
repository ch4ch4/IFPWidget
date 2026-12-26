package app.ifpwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService

private const val INDENT_DP = 18   // geser per level
private const val ARROW_DP = 16    // lebar slot panah
private const val ROW_H_DP = 30    // tinggi baris (tetap, supaya garis cabang menyambung)

class IfpListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val ctx: Context) : RemoteViewsFactory {
        private var rows: List<Row> = emptyList()
        private var open: Set<String> = emptySet()
        private var lines = false
        private val cache = HashMap<String, Bitmap>()

        private val density = ctx.resources.displayMetrics.density
        private fun dp(v: Int) = (v * density).toInt()

        override fun onCreate() {}

        override fun onDataSetChanged() {
            val store = Store(ctx)
            open = store.openSet()
            lines = store.branchLines
            rows = Tree.flatten(Tree.build(store.loadItems()), open)
        }

        override fun onDestroy() {
            rows = emptyList()
            cache.clear()
        }

        override fun getCount(): Int = rows.size

        override fun getViewAt(position: Int): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_row)
            val r = rows.getOrNull(position) ?: return rv
            val n = r.node

            // Nama dan jumlah unit dipisah: nama boleh terpotong, jumlah unit tidak.
            rv.setTextViewText(R.id.txt, Tree.name(n))
            rv.setTextViewTextSize(R.id.txt, TypedValue.COMPLEX_UNIT_SP, 14f)
            rv.setTextViewText(R.id.cnt, Tree.countText(n))
            rv.setTextViewTextSize(R.id.cnt, TypedValue.COMPLEX_UNIT_SP, 13f)
            rv.setImageViewResource(R.id.icon, if (n.isSchool) R.drawable.ic_file else R.drawable.ic_folder)

            if (n.isSchool) {
                // Sekolah: tidak ada panah. Dengan garis cabang slotnya dibuang (garis memanjang
                // ke ikon), tanpa garis slotnya dibiarkan kosong supaya ikon sejajar dengan folder.
                rv.setViewVisibility(R.id.arrow, if (lines) View.GONE else View.INVISIBLE)
            } else {
                rv.setViewVisibility(R.id.arrow, View.VISIBLE)
                rv.setImageViewResource(
                    R.id.arrow,
                    if (n.key in open) R.drawable.ic_arrow_down else R.drawable.ic_arrow_right
                )
            }

            if (lines) {
                rv.setViewVisibility(R.id.guides, View.VISIBLE)
                rv.setImageViewBitmap(R.id.guides, guides(r))
                rv.setViewPadding(R.id.row, dp(2), 0, dp(6), 0)
            } else {
                rv.setViewVisibility(R.id.guides, View.GONE)
                rv.setViewPadding(R.id.row, dp(6 + n.level * INDENT_DP), 0, dp(6), 0)
            }

            if (!n.isSchool) {
                rv.setOnClickFillInIntent(R.id.row, Intent().putExtra(IfpWidgetProvider.EXTRA_KEY, n.key))
            }
            return rv
        }

        /** Gambar garis cabang untuk satu baris. Hasilnya di-cache per pola yang sama. */
        private fun guides(r: Row): Bitmap {
            val n = r.node
            val key = "${n.level}|${r.isLast}|${n.isSchool}|" +
                r.cont.joinToString("") { if (it) "1" else "0" }
            return cache.getOrPut(key) { draw(r) }
        }

        private fun draw(r: Row): Bitmap {
            val level = r.node.level
            val w = dp((level + 1) * INDENT_DP + if (r.node.isSchool) ARROW_DP else 0)
            val h = dp(ROW_H_DP)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#80FFFFFF")
                strokeWidth = maxOf(1f, density)
                style = Paint.Style.STROKE
            }
            val hf = h.toFloat()
            val mid = hf / 2f

            // Garis leluhur yang masih berlanjut ke bawah.
            r.cont.forEachIndexed { a, continues ->
                if (continues) {
                    val x = dp(a * INDENT_DP + ARROW_DP / 2).toFloat()
                    c.drawLine(x, 0f, x, hf, p)
                }
            }
            // Sambungan milik baris ini: turun dari atas, berlanjut ke bawah kalau bukan anak terakhir,
            // lalu mendatar ke panah/ikon.
            val x = dp(level * INDENT_DP + ARROW_DP / 2).toFloat()
            c.drawLine(x, 0f, x, if (r.isLast) mid else hf, p)
            c.drawLine(x, mid, w.toFloat(), mid, p)
            return bmp
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = position.toLong()
        override fun hasStableIds(): Boolean = false
    }
}
