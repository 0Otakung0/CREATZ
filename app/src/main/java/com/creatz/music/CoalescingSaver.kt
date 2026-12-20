package com.creatz.music

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicLong

/**
 * Serializes only the newest pending snapshot while keeping writes off the UI thread.
 * A failed snapshot is retained for the next submit; a newer snapshot supersedes it.
 */
internal class CoalescingSaver<T : Any>(
    private val executor: Executor,
    private val persist: (T) -> Unit,
    private val onError: (Exception) -> Unit = {}
) {
    private val pending = AtomicReference<T?>(null)
    private val running = AtomicBoolean(false)
    private val revision = AtomicLong(0L)

    fun submit(snapshot: T) {
        pending.set(snapshot)
        revision.incrementAndGet()
        schedule()
    }

    private fun schedule() {
        if (!running.compareAndSet(false, true)) return
        val revisionAtSchedule = revision.get()
        try {
            executor.execute(::drain)
        } catch (error: RejectedExecutionException) {
            running.set(false)
            // A concurrent submit may have observed running=true and therefore skipped
            // scheduling. Retry for that newer revision first; only report if the retry
            // cannot be superseded, avoiding a false warning when the newest save succeeds.
            if (revision.get() != revisionAtSchedule) schedule() else report(error)
        }
    }

    private fun drain() {
        var failedRevision: Long? = null
        try {
            while (true) {
                val snapshot = pending.getAndSet(null) ?: break
                try {
                    persist(snapshot)
                } catch (error: Exception) {
                    // Restore the failed snapshot only if no newer edit is already waiting.
                    val revisionAtFailure = revision.get()
                    if (pending.compareAndSet(null, snapshot)) {
                        failedRevision = revisionAtFailure
                        report(error)
                        break
                    }
                    // A newer snapshot arrived during the failed write; try that one instead.
                    // Report only if the newest pending snapshot also fails, avoiding a stale
                    // warning when the newer save successfully replaces the failed one.
                }
            }
        } finally {
            running.set(false)
            val waiting = pending.get()
            // Do not spin forever retrying an unchanged snapshot that repeatedly fails.
            // A newer snapshot, however, must not be stranded by that failure.
            if (waiting != null && (failedRevision == null || revision.get() != failedRevision)) {
                schedule()
            }
        }
    }

    private fun report(error: Exception) {
        runCatching { onError(error) }
    }
}
