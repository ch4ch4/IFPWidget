package app.ifpwidget

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.IOException

/**
 * Assign teknisi per sekolah (NPSN): mencentang sekolah memilih semua ID transaksinya,
 * dan semuanya dikirim ke satu teknisi dalam satu request.
 */
class AssignActivity : Activity() {
    private var all: List<Item> = emptyList()          // semua titik SIAP DIINSTAL tanpa teknisi (punya ID)
    private var teknisi: List<Teknisi> = emptyList()
    private var chosen: Teknisi? = null
    private var fProv: String? = null
    private var fKab: String? = null
    private var query = ""
    private var onlyElectric = false
    private var loading = false

    private val selected = HashSet<String>()           // leafKey sekolah yang dicentang
    private val expanded = HashSet<String>()
    private var visible: List<Item> = emptyList()
    private var roots: List<Node> = emptyList()
    private var rows: List<Row> = emptyList()
    private val adapter = RowAdapter()

    private lateinit var tvBanner: TextView
    private lateinit var btnTek: Button
    private lateinit var btnReload: Button
    private lateinit var tvTek: TextView
    private lateinit var btnProv: Button
    private lateinit var btnKab: Button
    private lateinit var etSearch: EditText
    private lateinit var cbElectric: CheckBox
    private lateinit var tvSummary: TextView
    private lateinit var btnAssign: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_assign)
        title = "Assign teknisi"

        tvBanner = findViewById(R.id.tvBanner)
        btnTek = findViewById(R.id.btnTek)
        btnReload = findViewById(R.id.btnReload)
        tvTek = findViewById(R.id.tvTek)
        btnProv = findViewById(R.id.btnProv)
        btnKab = findViewById(R.id.btnKab)
        etSearch = findViewById(R.id.etSearch)
        cbElectric = findViewById(R.id.cbElectric)
        tvSummary = findViewById(R.id.tvSummary)
        btnAssign = findViewById(R.id.btnAssign)

        val list = findViewById<ListView>(R.id.list)
        list.emptyView = findViewById(R.id.empty)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            val n = rows[pos].node
            if (!n.isSchool) {
                if (!expanded.add(n.key)) {
                    expanded.remove(n.key)
                    expanded.removeAll { it.startsWith(n.key + Tree.SEP) }
                }
                refreshRows()
            }
        }

        btnTek.setOnClickListener { if (chosen == null) showTeknisiDialog() else removeTeknisi() }
        btnReload.setOnClickListener { reload(false) }
        btnProv.setOnClickListener { pickProvince() }
        btnKab.setOnClickListener { pickKab() }
        etSearch.addTextChangedListener(watcher {
            query = it
            applyFilters(true)
        })
        cbElectric.setOnCheckedChangeListener { _, checked ->
            onlyElectric = checked
            applyFilters(true)
        }
        findViewById<Button>(R.id.btnAll).setOnClickListener {
            visible.forEach { selected.add(Tree.leafKey(it)) }
            refreshRows()
        }
        findViewById<Button>(R.id.btnNone).setOnClickListener {
            selected.clear()
            refreshRows()
        }
        btnAssign.setOnClickListener { confirmAssign() }

        updateControls()
        reload(true)
    }

    override fun onResume() {
        super.onResume()
        title = if (Store(this).debug) "Assign teknisi (DEBUG)" else "Assign teknisi"
    }

    // ---------- Pemuatan data ----------

    private fun reload(resetExpand: Boolean) {
        loading = true
        showBanner("Memuat data…")
        updateControls()
        val app = applicationContext
        Thread {
            val synced = Syncer.sync(app)
            val store = Store(app)
            val status = store.status
            var tek: List<Teknisi>? = null
            var tekErr = ""
            try {
                tek = Assigner.loadTeknisi(app)
            } catch (e: ApiException) {
                tekErr = e.message ?: "error"
            } catch (e: IOException) {
                tekErr = "Tidak ada koneksi"
            } catch (e: Exception) {
                tekErr = e.message ?: e.javaClass.simpleName
            }
            val tekList = tek
            val items = store.loadItems()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                loading = false
                all = items.filter { it.id.isNotEmpty() }
                if (tekList != null) {
                    teknisi = tekList
                    chosen = chosen?.let { c -> tekList.firstOrNull { it.kode == c.kode } }
                }
                selected.retainAll(all.map { Tree.leafKey(it) }.toSet())

                val notes = ArrayList<String>()
                if (!synced) notes.add("⚠ Sinkron gagal: $status. Memakai data terakhir.")
                if (tekList == null) notes.add("⚠ Gagal memuat teknisi: $tekErr")
                if (items.isNotEmpty() && all.isEmpty()) notes.add("Data lama belum memuat ID transaksi. Tekan Muat ulang.")
                showBanner(if (notes.isEmpty()) null else notes.joinToString("\n"))
                applyFilters(resetExpand || expanded.isEmpty())
            }
        }.start()
    }

    private fun showBanner(text: String?) {
        if (text == null) {
            tvBanner.visibility = View.GONE
        } else {
            tvBanner.text = text
            tvBanner.visibility = View.VISIBLE
        }
    }

    // ---------- Filter dan pohon ----------

    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    private fun computeVisible(): List<Item> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val t = chosen
        return all.filter { x ->
            val regionOk = if (t != null) {
                // Teknisi dipilih: hanya titik di provinsi DAN kabupaten/kota yang sama (kecamatan tidak dipakai).
                same(x.prov, t.prov) && same(x.kab, t.kab)
            } else {
                (fProv == null || x.prov == fProv) && (fKab == null || x.kab == fKab)
            }
            if (!regionOk) return@filter false
            if (onlyElectric && !x.electric) return@filter false
            if (tokens.isEmpty()) return@filter true
            val hay = "${x.id} ${x.npsn} ${x.school} ${x.prov} ${x.kab} ${x.kec}".lowercase()
            tokens.all { tk -> hay.contains(tk) }
        }
    }

    private fun applyFilters(autoExpand: Boolean) {
        visible = computeVisible()
        roots = Tree.build(visible)
        if (autoExpand) {
            expanded.clear()
            val schools = roots.sumOf { Tree.leaves(it).size }
            if (schools <= 60) expanded.addAll(Tree.allOpenKeys(roots)) else roots.forEach { expanded.add(it.key) }
        }
        rows = Tree.flatten(roots, expanded)
        adapter.notifyDataSetChanged()
        updateControls()
    }

    private fun refreshRows() {
        rows = Tree.flatten(roots, expanded)
        adapter.notifyDataSetChanged()
        updateControls()
    }

    private fun selectedItems(): List<Item> = visible.filter { Tree.leafKey(it) in selected }

    private fun updateControls() {
        val t = chosen
        val sel = selectedItems()
        val schools = sel.map { Tree.leafKey(it) }.toSet().size
        val ids = sel.map { it.id }.distinct().size

        btnTek.text = if (t == null) "Pilih teknisi" else "Hapus teknisi"
        btnTek.isEnabled = !loading
        btnReload.isEnabled = !loading
        tvTek.text = if (t == null) "Teknisi: belum dipilih"
        else "Teknisi: ${t.nama} (${t.kode})\n${t.kab}, ${t.prov}"

        if (t != null) {
            btnProv.text = "Provinsi: ${t.prov}"
            btnKab.text = "Kab/Kota: ${t.kab}"
        } else {
            btnProv.text = "Provinsi: ${fProv ?: "Semua"}"
            btnKab.text = "Kab/Kota: ${fKab ?: "Semua"}"
        }
        // Filter alokasi terkunci selama teknisi dipilih.
        btnProv.isEnabled = !loading && t == null
        btnKab.isEnabled = !loading && t == null

        tvSummary.text = "Dipilih: $schools sekolah, $ids ID transaksi"
        btnAssign.isEnabled = !loading && t != null && ids > 0
    }

    private fun pickProvince() {
        val provs = all.map { it.prov }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        val labels = (listOf("Semua provinsi") + provs).toTypedArray()
        AlertDialog.Builder(this).setTitle("Provinsi").setItems(labels) { _, i ->
            fProv = if (i == 0) null else provs[i - 1]
            fKab = null
            applyFilters(true)
        }.show()
    }

    private fun pickKab() {
        val p = fProv
        if (p == null) {
            Toast.makeText(this, "Pilih provinsi dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val kabs = all.filter { it.prov == p }.map { it.kab }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
        val labels = (listOf("Semua kabupaten/kota") + kabs).toTypedArray()
        AlertDialog.Builder(this).setTitle("Kabupaten/Kota").setItems(labels) { _, i ->
            fKab = if (i == 0) null else kabs[i - 1]
            applyFilters(true)
        }.show()
    }

    // ---------- Teknisi ----------

    /**
     * Daftar teknisi mengikuti filter provinsi/kabupaten. Kalau filter kabupaten kosong tapi semua sekolah
     * yang dicentang berasal dari satu kabupaten/kota (dan satu provinsi), daftar mengikuti wilayah itu.
     */
    private fun teknisiCandidates(): List<Teknisi> {
        var prov = fProv
        var kab = fKab
        if (kab == null) {
            val regions = selectedItems().map { it.prov to it.kab }.toSet()
            if (regions.size == 1) {
                prov = regions.first().first
                kab = regions.first().second
            }
        }
        return teknisi.filter {
            (prov == null || same(it.prov, prov)) && (kab == null || same(it.kab, kab))
        }
    }

    private fun showTeknisiDialog() {
        if (teknisi.isEmpty()) {
            Toast.makeText(this, "Daftar teknisi kosong atau belum dimuat. Tekan Muat ulang.", Toast.LENGTH_LONG).show()
            return
        }
        val base = teknisiCandidates()
        val view = layoutInflater.inflate(R.layout.dialog_teknisi, null)
        val etFind = view.findViewById<EditText>(R.id.etFind)
        val lv = view.findViewById<ListView>(R.id.lvTek)
        lv.emptyView = view.findViewById(R.id.tvNone)

        val shown = ArrayList<Teknisi>(base)
        val ad = object : ArrayAdapter<Teknisi>(this, android.R.layout.simple_list_item_2, shown) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val t = getItem(position)!!
                v.findViewById<TextView>(android.R.id.text1).text = "${t.nama} (${t.kode})"
                v.findViewById<TextView>(android.R.id.text2).text =
                    "${t.kab}, ${t.prov} · ${t.ongoing} tugas berjalan"
                return v
            }
        }
        lv.adapter = ad

        val dlg = AlertDialog.Builder(this)
            .setTitle("Pilih teknisi (${base.size})")
            .setView(view)
            .setNegativeButton("Batal", null)
            .create()
        etFind.addTextChangedListener(watcher { s ->
            val q = s.trim().lowercase()
            ad.clear()
            ad.addAll(base.filter { q.isEmpty() || it.nama.lowercase().contains(q) || it.kode.lowercase().contains(q) })
            ad.notifyDataSetChanged()
        })
        lv.setOnItemClickListener { _, _, pos, _ ->
            ad.getItem(pos)?.let { choose(it) }
            dlg.dismiss()
        }
        dlg.show()
    }

    private fun choose(t: Teknisi) {
        chosen = t
        selected.clear()
        applyFilters(true)
    }

    private fun removeTeknisi() {
        chosen = null
        fProv = null
        fKab = null
        selected.clear()
        applyFilters(true)
    }

    // ---------- Assign ----------

    private fun confirmAssign() {
        val t = chosen ?: return
        val sel = selectedItems()
        if (sel.isEmpty()) return
        val ids = sel.map { it.id }.distinct()
        val schoolNames = sel.groupBy { Tree.leafKey(it) }.values.map { it.first().school }
        val shownNames = schoolNames.take(6).joinToString("\n") { "• $it" }
        val more = if (schoolNames.size > 6) "\n… dan ${schoolNames.size - 6} sekolah lainnya" else ""
        AlertDialog.Builder(this)
            .setTitle("Assign teknisi?")
            .setMessage(
                "Assign ${schoolNames.size} sekolah (${ids.size} ID transaksi) ke ${t.nama} (${t.kode})?\n\n$shownNames$more"
            )
            .setPositiveButton("Assign") { _, _ -> runAssign(t, ids) }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Mode debug: tampilkan request assign di popup, TANPA mengirimnya. Pilihan tetap utuh. */
    private fun showDebugRequest(t: Teknisi, ids: List<String>) {
        val text = ApiClient.describeAssign(ids, t.kode)
        AlertDialog.Builder(this)
            .setTitle("Mode debug: tidak dikirim")
            .setMessage("Request ini TIDAK dikirim ke server.\n\n$text")
            .setPositiveButton("Tutup", null)
            .setNeutralButton("Salin") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("assign", text))
                Toast.makeText(this, "Disalin", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun runAssign(t: Teknisi, ids: List<String>) {
        if (Store(this).debug) {
            showDebugRequest(t, ids)
            return
        }
        loading = true
        showBanner("Meng-assign ${ids.size} ID transaksi…")
        updateControls()
        val app = applicationContext
        Thread {
            try {
                val msg = Assigner.assign(app, ids, t.kode)
                // Segarkan data dan jumlah tugas teknisi. Kegagalan di sini tidak membatalkan hasil assign.
                val synced = Syncer.sync(app)
                val tek: List<Teknisi>? = try {
                    Assigner.loadTeknisi(app)
                } catch (e: Exception) {
                    null
                }
                val items = Store(app).loadItems()
                runOnUiThread { onAssigned(msg, synced, tek, items, ids.toSet()) }
            } catch (e: ApiException) {
                runOnUiThread { onAssignFailed(e.message ?: "Gagal assign teknisi.") }
            } catch (e: IOException) {
                runOnUiThread { onAssignFailed("Gagal assign teknisi: tidak ada koneksi.") }
            } catch (e: Exception) {
                runOnUiThread { onAssignFailed("Gagal assign teknisi: ${e.message ?: e.javaClass.simpleName}") }
            }
        }.start()
    }

    private fun onAssigned(msg: String, synced: Boolean, tek: List<Teknisi>?, items: List<Item>, assigned: Set<String>) {
        if (isFinishing || isDestroyed) return
        loading = false
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        selected.clear()
        var fresh = items.filter { it.id.isNotEmpty() }
        if (!synced) {
            // Data belum bisa disegarkan: buang sendiri ID yang barusan di-assign supaya tidak tampil lagi.
            fresh = fresh.filter { it.id !in assigned }
        }
        all = fresh
        if (tek != null) {
            teknisi = tek
            chosen = chosen?.let { c -> tek.firstOrNull { it.kode == c.kode } ?: c }
        }
        showBanner(if (synced) null else "Assign berhasil, tapi data belum bisa disegarkan. Tekan Muat ulang.")
        applyFilters(false) // teknisi tetap terpilih dan pohon tetap pada posisi bukaannya
    }

    private fun onAssignFailed(message: String) {
        if (isFinishing || isDestroyed) return
        loading = false
        showBanner(null)
        updateControls()
        AlertDialog.Builder(this)
            .setTitle("Assign gagal")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    // ---------- Util ----------

    private fun watcher(onChange: (String) -> Unit) = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            onChange(s?.toString() ?: "")
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private inner class RowAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.export_row, parent, false)
            val n = rows[position].node
            val leaves = Tree.leaves(n)
            val selUnits = leaves.filter { it.key in selected }.sumOf { it.units }

            v.setPadding(dp(4 + n.level * 18), dp(2), dp(8), dp(2))

            val cb = v.findViewById<CheckBox>(R.id.cb)
            cb.isChecked = leaves.isNotEmpty() && leaves.all { it.key in selected }
            cb.setOnClickListener {
                val keys = leaves.map { it.key }
                if (selected.containsAll(keys)) selected.removeAll(keys.toSet()) else selected.addAll(keys)
                adapter.notifyDataSetChanged()
                updateControls()
            }

            val arrow = v.findViewById<ImageView>(R.id.arrow)
            if (n.isSchool) {
                arrow.visibility = View.INVISIBLE
            } else {
                arrow.visibility = View.VISIBLE
                arrow.setImageResource(if (n.key in expanded) R.drawable.ic_arrow_down else R.drawable.ic_arrow_right)
                arrow.setColorFilter(Color.parseColor("#555555"))
            }

            val icon = v.findViewById<ImageView>(R.id.icon)
            icon.setImageResource(if (n.isSchool) R.drawable.ic_file else R.drawable.ic_folder)
            icon.setColorFilter(Color.parseColor(if (n.isSchool) "#546E7A" else "#78909C"))

            v.findViewById<TextView>(R.id.txt).text = Tree.name(n)
            v.findViewById<TextView>(R.id.cnt).text =
                if (!n.isSchool && selUnits != 0 && selUnits != n.units) "$selUnits / ${n.units} Unit"
                else Tree.countText(n)
            return v
        }
    }
}
