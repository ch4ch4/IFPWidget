package app.ifpwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * - Interval >= 15 menit: WorkManager periodik.
 * - Interval < 15 menit: WorkManager 15 menit sebagai cadangan, ditambah rantai alarm
 *   (AlarmManager.setAndAllowWhileIdle) yang menjadwalkan dirinya lagi setiap kali berbunyi.
 *   Android tetap boleh menunda alarm ini saat Doze, jadi 5 menit adalah target, bukan jaminan.
 */
object SyncScheduler {
    private const val PERIODIC = "ifp-periodic"
    private const val NOW = "ifp-now"

    private fun network(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedule(context: Context) {
        val app = context.applicationContext
        val minutes = Store(app).intervalMin
        cancelAlarm(app)

        val req = PeriodicWorkRequestBuilder<SyncWorker>(maxOf(minutes, 15).toLong(), TimeUnit.MINUTES)
            .setConstraints(network())
            .build()
        WorkManager.getInstance(app)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)

        if (minutes < 15) armAlarm(app, minutes)
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        cancelAlarm(app)
        WorkManager.getInstance(app).cancelUniqueWork(PERIODIC)
    }

    fun syncNow(context: Context) {
        val app = context.applicationContext
        val req = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(network()).build()
        WorkManager.getInstance(app).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }

    fun armAlarm(context: Context, minutes: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + minutes * 60_000L,
            alarmIntent(context)
        )
    }

    fun cancelAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(alarmIntent(context))
    }

    fun hasWidgets(context: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(context)
        return mgr.getAppWidgetIds(ComponentName(context, IfpWidgetProvider::class.java)).isNotEmpty()
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, 10,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
