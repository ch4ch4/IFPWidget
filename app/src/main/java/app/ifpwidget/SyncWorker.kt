package app.ifpwidget

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class SyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        Syncer.sync(applicationContext)
        // Selalu success: kegagalan sudah dicatat di Store.status dan jadwal berikutnya jalan normal.
        return Result.success()
    }
}
