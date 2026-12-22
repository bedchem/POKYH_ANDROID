package dev.plattnericus.pokyh.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.plattnericus.pokyh.core.checks.AccountChecks
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge

/**
 * The periodic look at the accounts while the app is closed ([AccountChecks]); the system decides
 * when exactly. It signs in for itself instead of using the open session, which it could take away
 * from whatever the person is doing.
 */
@HiltWorker
class NotificationSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val checks: AccountChecks,
    private val widgets: WidgetDataBridge,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Best effort: what didn't work is due again next time, so there is nothing to retry or report.
        try {
            checks.run()
            // Lessons ended and days went by since the last look, whatever was read.
            widgets.redrawAll()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("POKYH", "Background check failed", e)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "pokyh_notification_sync"
    }
}
