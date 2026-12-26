package app.ifpwidget

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.ListView
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class ExportActivity : Activity() {
    private val scales = floatArrayOf(2f, 3f, 4f)

    private lateinit var items: List<Item>
    private lateinit var roots: List<Node>
    private val selected = HashSet<String>()
    private val expanded = HashSet<String>()
    private var rows: List<Row> = emptyList()
    private val adapter = RowAdapter()

    private lateinit var list: ListView
    private lateinit var rbPng: RadioButton
    private lateinit var spRes: Spinner
    private lateinit var cbSchools: CheckBox
    private lateinit var cbDark: CheckBox
    private lateinit var cbLines: CheckBox
    private lateinit var tvSummary: TextView
    private lateinit var btnSave: Button
    private lateinit var btnShare: Button

    private var pendingSave: Pair<List<File>, Boolean>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_export)
        title = getString(R.string.export_title)

        val store = Store(this)
        items = store.loadItems()
        roots = Tree.build(items)
        items.forEach { selected.add(Tree.leafKey(it)) }
        roots.forEach { expanded.add(it.key) } // provinsi terbuka, sisanya tertutup
        rows = Tree.flatten(roots, expanded)

        list = findViewById(R.id.list)
        rbPng = findViewById(R.id.rbPng)
        spRes = findViewById(R.id.spRes)
        cbSchools = findViewById(R.id.cbSchools)
        cbDark = findViewById(R.id.cbDark)
        cbLines = findViewById(R.id.cbLines)
        tvSummary = findViewById(R.id.tvSummary)
        btnSave = findViewById(R.id.btnSave)
        btnShare = findViewById(R.id.btnShare)

        spRes.adapter = ArrayAdapter.createFromResource(
            this, R.array.resolutions, android.R.layout.simple_spinner_dropdown_item
        )
        spRes.setSelection(1)
        cbLines.isChecked = store.branchLines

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

        findViewById<Button>(R.id.btnAll).setOnClickListener {
            items.forEach { selected.add(Tree.leafKey(it)) }
            refreshRows()
        }
        findViewById<Button>(R.id.btnNone).setOnClickListener {
            selected.clear()
            refreshRows()
        }
        btnSave.setOnClickListener { export(false) }
        btnShare.setOnClickListener { export(true) }

        if (items.isEmpty()) {
            btnSave.isEnabled = false
            btnShare.isEnabled = false
        }
        updateSummary()
    }

    /** Back dari layar export langsung keluar aplikasi, apa pun cara layar ini dibuka. */
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        finishAffinity()
    }

    private fun refreshRows() {
        rows = Tree.flatten(roots, expanded)
        adapter.notifyDataSetChanged()
        updateSummary()
    }

    private fun selectedItems(): List<Item> = items.filter { Tree.leafKey(it) in selected }

    private fun updateSummary() {
        val chosen = selectedItems()
        val schools = chosen.map { Tree.leafKey(it) }.toSet().size
        tvSummary.text = "Dipilih: $schools sekolah, ${chosen.size} unit"
    }

    private fun setBusy(busy: Boolean) {
        btnSave.isEnabled = !busy
        btnShare.isEnabled = !busy
        if (busy) Toast.makeText(this, R.string.rendering, Toast.LENGTH_SHORT).show()
    }

    private fun export(share: Boolean) {
        val chosen = selectedItems()
        if (chosen.isEmpty()) {
            Toast.makeText(this, R.string.nothing_selected, Toast.LENGTH_SHORT).show()
            return
        }
        val opt = ExportOptions(
            png = rbPng.isChecked,
            scale = scales[spRes.selectedItemPosition],
            dark = cbDark.isChecked,
            lines = cbLines.isChecked,
            schools = cbSchools.isChecked
        )
        setBusy(true)
        val app = applicationContext
        Thread {
            try {
                val files = ImageExporter.render(app, chosen, opt)
                runOnUiThread {
                    setBusy(false)
                    if (share) shareFiles(files, opt.png) else saveFiles(files, opt.png)
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    setBusy(false)
                    val msg = if (e is OutOfMemoryError) getString(R.string.oom) else (e.message ?: e.javaClass.simpleName)
                    Toast.makeText(this, getString(R.string.render_failed, msg), Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun saveFiles(files: List<File>, png: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSave = files to png
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }
        val n = Gallery.save(this, files, png)
        Toast.makeText(
            this,
            if (n > 0) getString(R.string.saved_n, n) else getString(R.string.save_failed),
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == REQ_STORAGE) {
            val p = pendingSave
            pendingSave = null
            if (p != null && results.isNotEmpty() && results[0] == PackageManager.PERMISSION_GRANTED) {
                saveFiles(p.first, p.second)
            } else {
                Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun shareFiles(files: List<File>, png: Boolean) {
        val uris = ArrayList<Uri>()
        for (f in files) uris.add(FileProvider.getUriForFile(this, "$packageName.fileprovider", f))
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        intent.type = if (png) "image/png" else "image/jpeg"
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, getString(R.string.share_title)))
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
                updateSummary()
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

    companion object {
        private const val REQ_STORAGE = 100
    }
}
