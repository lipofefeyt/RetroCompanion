package com.example.retrocompanion.data.polling

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.example.retrocompanion.data.local.UserPreferencesRepository
import com.example.retrocompanion.data.repository.RetroAchievementsRepository

/**
 * WorkManager entry point for [UnlockPoller]. Deliberately thin and silent: it logs nothing,
 * since requests carry the API key and the poller's results are fixed strings anyway.
 */
class UnlockPollWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val poller =
            UnlockPoller(
                credentialsSource = UserPreferencesRepository(applicationContext),
                repository = RetroAchievementsRepository(),
                stateStore = DataStorePollingStateStore(applicationContext),
                notifier = AndroidUnlockNotifier(applicationContext),
            )
        return workResultFor(poller.poll(), runAttemptCount)
    }
}

private const val MAX_ATTEMPTS = 3

/** Maps a poll outcome to the WorkManager result; pure so it can be unit tested. */
internal fun workResultFor(
    outcome: PollOutcome,
    runAttemptCount: Int,
): ListenableWorker.Result =
    when (outcome) {
        is PollOutcome.Completed, PollOutcome.NoCredentials -> ListenableWorker.Result.success()
        is PollOutcome.Retry ->
            // Give up on this period after a few tries; the next periodic run starts fresh.
            if (runAttemptCount < MAX_ATTEMPTS) ListenableWorker.Result.retry() else ListenableWorker.Result.success()
        // A periodic work request keeps its schedule after a failure; only this run ends.
        is PollOutcome.Failed -> ListenableWorker.Result.failure()
    }
