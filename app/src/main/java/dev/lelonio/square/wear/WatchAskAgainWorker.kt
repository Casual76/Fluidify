package dev.lelonio.square.wear

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.lelonio.square.SquareApplication
import java.util.concurrent.TimeUnit

/** Has a 2.0.1 watch ask again for the lists it keeps; see [WatchDownloadsRemote.askAgain]. Once: the night does the rest. */
class WatchAskAgainWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as SquareApplication).wearBridge.watchDownloads.startOldWatch()
        return Result.success()
    }

    companion object {
        const val WORK = "watch-ask-again"

        /** The watch is still going through its lists: a new start while it does is no start at all. */
        private const val DELAY_SECONDS = 90L

        /** For the last of the lists read in one go: one start is enough for them all. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WatchAskAgainWorker>().setInitialDelay(DELAY_SECONDS, TimeUnit.SECONDS).build())
        }
    }
}
