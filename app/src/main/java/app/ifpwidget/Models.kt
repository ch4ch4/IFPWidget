package app.ifpwidget

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Satu unit (satu transaksi) dari API, sudah dipadatkan. */
data class Item(
    val prov: String,
    val kab: String,
    val kec: String,
    val npsn: String,
    val school: String,
    val electric: Boolean,
    /** id_transaksi. Kosong pada data lama yang disimpan sebelum fitur Assign ada. */
    val id: String = ""
)

/** Anggota tim koordinator yang boleh menerima assign. */
data class Teknisi(
    val kode: String,
    val nama: String,
    /** Sudah tanpa awalan "Prov.", sama formatnya dengan [Item.prov]. */
    val prov: String,
    val kab: String,
    val kec: String,
    val ongoing: Int
)

/** Simpul pohon: provinsi (0) -> kabupaten/kota (1) -> kecamatan (2) -> sekolah (3). */
class Node(
    val name: String,
    val key: String,
    val level: Int,
    val isSchool: Boolean = false,
    val electric: Boolean = false
) {
    var units = 0
    var children: List<Node> = emptyList()
    private val index = LinkedHashMap<String, Node>()

    fun child(name: String, key: String, school: Boolean = false, electric: Boolean = false): Node =
        index.getOrPut(key) { Node(name, key, level + 1, school, electric) }

    fun finish() {
        children = index.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        children.forEach { it.finish() }
    }
}

object Tree {
    /** Pemisah antar-level di key. Harus karakter yang aman untuk XML dan tidak ada di nama wilayah. */
    const val SEP = "›"

    /** Sama persis dengan key simpul sekolah yang dibuat oleh [build]. */
    fun leafKey(i: Item): String = i.prov + SEP + i.kab + SEP + i.kec + SEP + i.npsn

    fun build(items: List<Item>): List<Node> {
        val roots = LinkedHashMap<String, Node>()
        for (item in items) {
            val p = roots.getOrPut(item.prov) { Node(item.prov, item.prov, 0) }
            p.units++
            val k = p.child(item.kab, item.prov + SEP + item.kab)
            k.units++
            val c = k.child(item.kec, k.key + SEP + item.kec)
            c.units++
            val s = c.child(item.school, c.key + SEP + item.npsn, true, item.electric)
            s.units++
        }
        val list = roots.values.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        list.forEach { it.finish() }
        return list
    }

    /**
     * Ratakan pohon menjadi baris yang terlihat.
     * Row.cont[a] = true kalau leluhur di level a bukan anak terakhir (garis vertikalnya masih berlanjut).
     */
    fun flatten(roots: List<Node>, open: Set<String>): List<Row> {
        val out = ArrayList<Row>()
        fun walk(nodes: List<Node>, cont: List<Boolean>) {
            nodes.forEachIndexed { i, n ->
                val last = i == nodes.size - 1
                out.add(Row(n, cont, last))
                if (!n.isSchool && n.key in open) {
                    walk(n.children, cont + !last)
                }
            }
        }
        walk(roots, emptyList())
        return out
    }

    /** Nama untuk ditampilkan (provinsi huruf besar). */
    fun name(n: Node): String = if (n.level == 0) n.name.uppercase(Locale.ROOT) else n.name

    /** Teks kolom kanan, misalnya "3 Unit" atau "⚡ 3 Unit". */
    fun countText(n: Node, units: Int = n.units): String =
        (if (n.isSchool && n.electric) "⚡ " else "") + "$units Unit"

    /** Semua sekolah (daun) di bawah simpul ini. */
    fun leaves(n: Node): List<Node> =
        if (n.isSchool) listOf(n) else n.children.flatMap { leaves(it) }

    /** Key semua simpul non-sekolah, untuk menampilkan pohon terbuka penuh. */
    fun allOpenKeys(roots: List<Node>): Set<String> {
        val out = HashSet<String>()
        fun walk(n: Node) {
            if (!n.isSchool) {
                out.add(n.key)
                n.children.forEach { walk(it) }
            }
        }
        roots.forEach { walk(it) }
        return out
    }
}

class Row(val node: Node, val cont: List<Boolean>, val isLast: Boolean)

object Fmt {
    fun time(ms: Long): String =
        SimpleDateFormat("HH:mm dd/MM", Locale.forLanguageTag("id-ID")).format(Date(ms))
}
