package app.ifpwidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Berbunyi tiap interval (<15 menit): sinkron lalu pasang alarm berikutnya. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!SyncScheduler.hasWidgets(context)) return
        SyncScheduler.syncNow(context)
        val minutes = Store(context).intervalMin
        if (minutes < 15) SyncScheduler.armAlarm(context, minutes)
    }
}

/** Alarm hilang saat reboot, jadi pasang ulang. WorkManager periodik tetap hidup sendiri. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED && SyncScheduler.hasWidgets(context)) {
            SyncScheduler.schedule(context)
            SyncScheduler.syncNow(context)
        }
    }
}
