package app.ifpwidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val intervals = intArrayOf(5, 15, 30, 60)

    private lateinit var store: Store
    private lateinit var etUser: EditText
    private lateinit var etPass: EditText
    private lateinit var etKode: EditText
    private lateinit var spInterval: Spinner
    private lateinit var cbLines: CheckBox
    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = Store(this)

        etUser = findViewById(R.id.etUser)
        etPass = findViewById(R.id.etPass)
        etKode = findViewById(R.id.etKode)
        spInterval = findViewById(R.id.spInterval)
        cbLines = findViewById(R.id.cbLines)
        tvStatus = findViewById(R.id.tvStatus)

        val adapter = ArrayAdapter.createFromResource(
            this, R.array.intervals, android.R.layout.simple_spinner_item
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spInterval.adapter = adapter

        etUser.setText(store.user)
        etKode.setText(store.kode)
        if (store.pass.isNotEmpty()) etPass.hint = getString(R.string.pass_saved_hint)
        spInterval.setSelection(intervals.indexOf(store.intervalMin).coerceAtLeast(0))
        cbLines.isChecked = store.branchLines

        findViewById<Button>(R.id.btnSave).setOnClickListener { saveAndSync() }
        findViewById<Button>(R.id.btnPin).setOnClickListener { pinWidget() }
        findViewById<Button>(R.id.btnAssign).setOnClickListener {
            startActivity(android.content.Intent(this, AssignActivity::class.java))
        }
        findViewById<Switch>(R.id.swDebug).apply {
            isChecked = store.debug
            setOnCheckedChangeListener { _, checked -> store.debug = checked }
        }
        findViewById<Button>(R.id.btnExport).setOnClickListener {
            startActivity(android.content.Intent(this, ExportActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        showStatus()
    }

    private fun saveAndSync() {
        store.user = etUser.text.toString().trim()
        val newPass = etPass.text.toString()
        if (newPass.isNotEmpty()) store.pass = newPass
        store.kode = etKode.text.toString().trim().ifEmpty { Store.DEFAULT_KODE }
        store.intervalMin = intervals[spInterval.selectedItemPosition]
        store.branchLines = cbLines.isChecked
        store.token = "" // paksa login ulang dengan akun baru

        etPass.setText("")
        if (store.pass.isNotEmpty()) etPass.hint = getString(R.string.pass_saved_hint)

        SyncScheduler.schedule(this)
        tvStatus.text = getString(R.string.syncing)
        Thread {
            Syncer.sync(applicationContext)
            runOnUiThread { showStatus() }
        }.start()
    }

    private fun pinWidget() {
        val mgr = AppWidgetManager.getInstance(this)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(ComponentName(this, IfpWidgetProvider::class.java), null, null)
        } else {
            Toast.makeText(this, R.string.pin_manual, Toast.LENGTH_LONG).show()
        }
    }

    private fun showStatus() {
        val sb = StringBuilder()
        if (store.lastSync > 0) {
            sb.append("Sinkron terakhir: ").append(Fmt.time(store.lastSync))
                .append("\nJumlah unit: ").append(store.count)
        } else {
            sb.append("Belum pernah sinkron.")
        }
        if (store.status.isNotEmpty()) sb.append("\n⚠ ").append(store.status)
        tvStatus.text = sb.toString()
    }
}
