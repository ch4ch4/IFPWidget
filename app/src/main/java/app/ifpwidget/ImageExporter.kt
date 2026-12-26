package app.ifpwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

class ExportOptions(
    val png: Boolean,
    /** Pengali resolusi: lebar gambar = 600 px x scale. */
    val scale: Float,
    val dark: Boolean,
    val lines: Boolean,
    val schools: Boolean
)

/**
 * Menggambar pohon langsung ke Canvas dalam satuan "logis" (lebar 600), lalu canvas diskalakan.
 * Teks dan garis jadi vektor yang tajam di resolusi berapa pun, dan nama panjang dibungkus ke baris
 * berikutnya, jadi tidak ada yang terpotong. Kalau terlalu tinggi, hasilnya dipecah jadi beberapa
 * halaman (tanpa memotong baris) supaya tidak kehabisan memori.
 */
object ImageExporter {
    private const val W = 600f
    private const val M = 20f
    private const val INDENT = 22f
    private const val ICON = 16f
    private const val MIN_ROW = 28f
    private const val PAD_V = 6f
    private const val HEADER_FIRST = 74f
    private const val HEADER_NEXT = 46f
    private const val MAX_PAGE_PX = 5000

    private class Theme(
        val bg: Int, val title: Int, val sub: Int,
        val c0: Int, val c1: Int, val c2: Int, val c3: Int,
        val cnt: Int, val line: Int, val folder: Int, val file: Int
    )

    private val DARK = Theme(
        0xFF1E1E2E.toInt(), 0xFFFFFFFF.toInt(), 0xFF9E9E9E.toInt(),
        0xFFFFD54F.toInt(), 0xFFFFFFFF.toInt(), 0xFFB0BEC5.toInt(), 0xFFE0E0E0.toInt(),
        0xFF90CAF9.toInt(), 0x99FFFFFF.toInt(), 0xFFC8C8C8.toInt(), 0xFFFFFFFF.toInt()
    )
    private val LIGHT = Theme(
        0xFFFFFFFF.toInt(), 0xFF111111.toInt(), 0xFF666666.toInt(),
        0xFFB26A00.toInt(), 0xFF111111.toInt(), 0xFF444444.toInt(), 0xFF222222.toInt(),
        0xFF1565C0.toInt(), 0xFF9E9E9E.toInt(), 0xFF78909C.toInt(), 0xFF546E7A.toInt()
    )

    private class Laid(val row: Row, val name: StaticLayout, val h: Float)

    private fun openKeys(roots: List<Node>, schools: Boolean): Set<String> {
        val out = HashSet<String>()
        fun walk(n: Node) {
            if (n.isSchool) return
            // Tanpa sekolah: buka sampai kabupaten saja, sehingga kecamatan tampil tapi tidak diperinci.
            if (schools || n.level < 2) out.add(n.key)
            n.children.forEach { walk(it) }
        }
        roots.forEach { walk(it) }
        return out
    }

    /** Render dan tulis ke cache. Hasilnya satu file per halaman. Blocking, jalankan di thread latar. */
    fun render(ctx: Context, items: List<Item>, opt: ExportOptions): List<File> {
        val th = if (opt.dark) DARK else LIGHT
        val roots = Tree.build(items)
        val rows = Tree.flatten(roots, openKeys(roots, opt.schools))
        val totalUnits = roots.sumOf { it.units }
        val totalSchools = roots.sumOf { Tree.leaves(it).size }

        val namePaints = Array(4) { level ->
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = when (level) { 0 -> th.c0; 1 -> th.c1; 2 -> th.c2; else -> th.c3 }
                textSize = when (level) { 0, 1 -> 15f; 2 -> 14f; else -> 13.5f }
                typeface = if (level <= 1) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        val cntPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = th.cnt
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val leftOff = if (opt.lines) 18f else 0f
        val cw = rows.maxOfOrNull { cntPaint.measureText(Tree.countText(it.node)) } ?: 0f

        // 1. Ukur tiap baris (nama dibungkus sesuai lebar yang tersedia).
        val laid = rows.map { r ->
            val n = r.node
            val textLeft = M + n.level * INDENT + leftOff + ICON + 8f
            val avail = (W - M - cw - 12f - textLeft).toInt().coerceAtLeast(80)
            val text = Tree.name(n)
            val paint = namePaints[n.level.coerceAtMost(3)]
            val sl = StaticLayout.Builder.obtain(text, 0, text.length, paint, avail)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .build()
            Laid(r, sl, max(MIN_ROW, sl.height + 2 * PAD_V))
        }

        // 2. Bagi ke halaman tanpa memotong baris.
        val maxH = MAX_PAGE_PX / opt.scale
        val pages = ArrayList<MutableList<Laid>>()
        var cur = ArrayList<Laid>()
        var used = HEADER_FIRST
        for (l in laid) {
            if (cur.isNotEmpty() && used + l.h + M > maxH) {
                pages.add(cur)
                cur = ArrayList()
                used = HEADER_NEXT
            }
            cur.add(l)
            used += l.h
        }
        pages.add(cur)

        // 3. Gambar tiap halaman.
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val made = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("id-ID")).format(Date())
        val ext = if (opt.png) "png" else "jpg"
        val files = ArrayList<File>()

        pages.forEachIndexed { idx, page ->
            val headerH = if (idx == 0) HEADER_FIRST else HEADER_NEXT
            val logicalH = headerH + page.sumOf { it.h.toDouble() }.toFloat() + M
            val bmp = Bitmap.createBitmap(
                (W * opt.scale).toInt(), ceil(logicalH * opt.scale).toInt(), Bitmap.Config.ARGB_8888
            )
            val c = Canvas(bmp)
            c.scale(opt.scale, opt.scale)
            c.drawColor(th.bg)

            val pageTag = if (pages.size > 1) " · halaman ${idx + 1}/${pages.size}" else ""
            val titleP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = th.title; textSize = 22f; typeface = Typeface.DEFAULT_BOLD
            }
            val subP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = th.sub; textSize = 12f }
            if (idx == 0) {
                c.drawText("IFP Siap Instal", M, M + 20f, titleP)
                c.drawText("Dibuat $made · $totalUnits unit · $totalSchools sekolah$pageTag", M, M + 40f, subP)
            } else {
                c.drawText("IFP Siap Instal$pageTag", M, M + 12f, subP)
            }

            var y = headerH
            for (l in page) {
                drawRow(c, l, y, th, cntPaint, leftOff, opt.lines)
                y += l.h
            }

            val f = File(dir, "IFP_${stamp}_${idx + 1}.$ext")
            FileOutputStream(f).use {
                if (opt.png) bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                else bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
            bmp.recycle()
            files.add(f)
        }
        return files
    }

    private fun drawRow(
        c: Canvas, l: Laid, top: Float, th: Theme, cntPaint: TextPaint, leftOff: Float, lines: Boolean
    ) {
        val r = l.row
        val n = r.node
        val firstBottom = l.name.getLineBottom(0).toFloat()
        val midY = top + PAD_V + firstBottom / 2f
        val iconLeft = M + n.level * INDENT + leftOff
        val textLeft = iconLeft + ICON + 8f

        if (lines) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = th.line; strokeWidth = 1f; style = Paint.Style.STROKE
            }
            r.cont.forEachIndexed { a, continues ->
                if (continues) {
                    val x = M + a * INDENT + 8f
                    c.drawLine(x, top, x, top + l.h, p)
                }
            }
            val x = M + n.level * INDENT + 8f
            c.drawLine(x, top, x, if (r.isLast) midY else top + l.h, p)
            c.drawLine(x, midY, iconLeft - 2f, midY, p)
        }

        // Ikon: folder untuk wilayah, file untuk sekolah.
        val iy = midY - ICON / 2f
        val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        if (n.isSchool) {
            ip.color = th.file
            val body = Path().apply {
                moveTo(iconLeft + 2f, iy)
                lineTo(iconLeft + 10f, iy)
                lineTo(iconLeft + 14f, iy + 4f)
                lineTo(iconLeft + 14f, iy + ICON)
                lineTo(iconLeft + 2f, iy + ICON)
                close()
            }
            c.drawPath(body, ip)
            val fold = Path().apply {
                moveTo(iconLeft + 10f, iy)
                lineTo(iconLeft + 10f, iy + 4f)
                lineTo(iconLeft + 14f, iy + 4f)
                close()
            }
            c.drawPath(fold, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = th.bg })
        } else {
            ip.color = th.folder
            c.drawRoundRect(RectF(iconLeft, iy + 1f, iconLeft + 7f, iy + 6f), 1.5f, 1.5f, ip)
            c.drawRoundRect(RectF(iconLeft, iy + 3f, iconLeft + ICON, iy + 14f), 1.5f, 1.5f, ip)
        }

        // Nama (boleh beberapa baris) dan jumlah unit di kolom kanan, sejajar baris pertama.
        c.save()
        c.translate(textLeft, top + PAD_V)
        l.name.draw(c)
        c.restore()
        c.drawText(
            Tree.countText(n), W - M,
            top + PAD_V + l.name.getLineBaseline(0), cntPaint
        )
    }
}
