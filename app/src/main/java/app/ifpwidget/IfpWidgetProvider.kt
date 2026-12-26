package app.ifpwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

class IfpWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            mgr.updateAppWidget(id, fullViews(context, id))
        }
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE -> {
                intent.getStringExtra(EXTRA_KEY)?.let { Store(context).toggle(it) }
                notifyList(context)
            }
            ACTION_COLLAPSE -> {
                Store(context).setOpen(emptySet())
                notifyList(context)
            }
            ACTION_REFRESH -> SyncScheduler.syncNow(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onEnabled(context: Context) {
        SyncScheduler.schedule(context)
        SyncScheduler.syncNow(context)
    }

    override fun onDisabled(context: Context) {
        SyncScheduler.stop(context)
    }

    companion object {
        const val ACTION_TOGGLE = "app.ifpwidget.TOGGLE"
        const val ACTION_COLLAPSE = "app.ifpwidget.COLLAPSE"
        const val ACTION_REFRESH = "app.ifpwidget.REFRESH"
        const val EXTRA_KEY = "key"

        private fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, IfpWidgetProvider::class.java))

        /** Hanya daftar yang digambar ulang (posisi scroll tetap). */
        fun notifyList(context: Context) {
            val ids = widgetIds(context)
            if (ids.isEmpty()) return
            AppWidgetManager.getInstance(context).notifyAppWidgetViewDataChanged(ids, R.id.list)
        }

        /** Header + daftar, dipanggil setelah sinkron. Tidak menyentuh adapter, jadi scroll tidak reset. */
        fun refreshAll(context: Context) {
            val ids = widgetIds(context)
            if (ids.isEmpty()) return
            val mgr = AppWidgetManager.getInstance(context)
            val rv = RemoteViews(context.packageName, R.layout.widget_ifp)
            bindHeader(context, rv)
            mgr.partiallyUpdateAppWidget(ids, rv)
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
        }

        private fun bindHeader(context: Context, rv: RemoteViews) {
            val s = Store(context)
            rv.setTextViewText(R.id.title, "IFP Siap Instal · ${s.count} unit")
            val sub = when {
                s.status.isNotEmpty() ->
                    "⚠ " + s.status + if (s.lastSync > 0) " · data ${Fmt.time(s.lastSync)}" else ""
                s.lastSync == 0L -> "Belum sinkron"
                else -> "Update ${Fmt.time(s.lastSync)}"
            }
            rv.setTextViewText(R.id.subtitle, sub)
        }

        private fun broadcast(context: Context, code: Int, action: String, mutable: Boolean): PendingIntent {
            val intent = Intent(context, IfpWidgetProvider::class.java).setAction(action)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, code, intent, flags)
        }

        private fun fullViews(context: Context, widgetId: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_ifp)
            bindHeader(context, rv)

            val svc = Intent(context, IfpListService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            rv.setRemoteAdapter(R.id.list, svc)
            rv.setEmptyView(R.id.list, R.id.empty)

            // Template harus mutable karena tiap baris menambahkan EXTRA_KEY lewat fill-in intent.
            rv.setPendingIntentTemplate(R.id.list, broadcast(context, 0, ACTION_TOGGLE, true))
            rv.setOnClickPendingIntent(R.id.btnRefresh, broadcast(context, 1, ACTION_REFRESH, false))
            rv.setOnClickPendingIntent(R.id.btnCollapse, broadcast(context, 2, ACTION_COLLAPSE, false))
            rv.setOnClickPendingIntent(
                R.id.btnExport,
                PendingIntent.getActivity(
                    context, 4,
                    // Layar dasar baru: tombol back dari Export langsung keluar, tidak membuka layar login.
                    Intent(context, ExportActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            rv.setOnClickPendingIntent(
                R.id.titleBox,
                PendingIntent.getActivity(
                    context, 3, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            return rv
        }
    }
}
