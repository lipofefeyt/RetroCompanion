package com.example.retrocompanion.data.polling

import androidx.work.ListenableWorker
import org.junit.Assert.assertEquals
import org.junit.Test

class UnlockPollWorkerResultTest {
    private val success = ListenableWorker.Result.success()
    private val retry = ListenableWorker.Result.retry()
    private val failure = ListenableWorker.Result.failure()

    @Test
    fun `a completed poll succeeds`() {
        assertEquals(success, workResultFor(PollOutcome.Completed(newUnlockCount = 2, wasBaseline = false), 0))
        assertEquals(success, workResultFor(PollOutcome.Completed(newUnlockCount = 0, wasBaseline = true), 0))
    }

    @Test
    fun `no stored credentials succeeds quietly so the schedule keeps running`() {
        assertEquals(success, workResultFor(PollOutcome.NoCredentials, 0))
    }

    @Test
    fun `a transient problem is retried for the first attempts`() {
        assertEquals(retry, workResultFor(PollOutcome.Retry("offline"), 0))
        assertEquals(retry, workResultFor(PollOutcome.Retry("offline"), 2))
    }

    @Test
    fun `a transient problem gives up after three attempts and waits for the next period`() {
        assertEquals(success, workResultFor(PollOutcome.Retry("offline"), 3))
        assertEquals(success, workResultFor(PollOutcome.Retry("offline"), 10))
    }

    @Test
    fun `a permanent problem fails this run only`() {
        assertEquals(failure, workResultFor(PollOutcome.Failed("rejected key"), 0))
        assertEquals(failure, workResultFor(PollOutcome.Failed("rejected key"), 5))
    }
}
