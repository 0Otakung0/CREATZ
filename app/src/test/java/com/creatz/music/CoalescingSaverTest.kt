package com.creatz.music

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoalescingSaverTest {
    private class QueuedExecutor : Executor {
        private val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { tasks.addLast(command) }
        fun runNext() { tasks.removeFirst().run() }
        fun size(): Int = tasks.size
    }

    @Test fun rapidSubmissionsPersistOnlyTheNewestPendingSnapshot() {
        val executor = QueuedExecutor()
        val saved = mutableListOf<String>()
        val saver = CoalescingSaver<String>(executor = executor, persist = { saved.add(it) })

        saver.submit("first")
        saver.submit("second")
        saver.submit("latest")

        assertEquals(1, executor.size())
        executor.runNext()
        assertEquals(listOf("latest"), saved)
        assertEquals(0, executor.size())
    }

    @Test fun failedSnapshotDoesNotWedgeFutureSaves() {
        val executor = QueuedExecutor()
        val saved = mutableListOf<String>()
        var shouldFail = true
        val errors = mutableListOf<Exception>()
        val saver = CoalescingSaver<String>(
            executor = executor,
            persist = {
                if (shouldFail) throw IllegalStateException("disk failure")
                saved += it
            },
            onError = { errors.add(it) }
        )

        saver.submit("first")
        executor.runNext()
        assertEquals(1, errors.size)
        assertEquals(0, executor.size())

        shouldFail = false
        saver.submit("recovered")
        executor.runNext()
        assertEquals(listOf("recovered"), saved)
    }

    @Test fun newerSnapshotReplacesOneThatFailedWhileWriting() {
        val executor = QueuedExecutor()
        val saved = mutableListOf<String>()
        lateinit var saver: CoalescingSaver<String>
        val errors = mutableListOf<Exception>()
        saver = CoalescingSaver(
            executor = executor,
            persist = { value ->
                if (value == "old") {
                    saver.submit("new")
                    throw IllegalStateException("old snapshot failed")
                }
                saved += value
            },
            onError = { errors.add(it) }
        )

        saver.submit("old")
        executor.runNext()

        assertEquals(listOf("new"), saved)
        assertTrue(errors.isEmpty())
        assertTrue(executor.size() == 0)
    }
    @Test fun rejectedSubmissionCanBeRecoveredByALaterSave() {
        val tasks = ArrayDeque<Runnable>()
        var reject = true
        val executor = Executor { command ->
            if (reject) throw RejectedExecutionException("executor is shutting down")
            tasks.addLast(command)
        }
        val saved = mutableListOf<String>()
        val errors = mutableListOf<Exception>()
        val saver = CoalescingSaver<String>(
            executor = executor,
            persist = { saved.add(it) },
            onError = { errors.add(it) }
        )

        saver.submit("pending")
        assertEquals(1, errors.size)
        assertTrue(tasks.isEmpty())

        reject = false
        saver.submit("newest")
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()

        assertEquals(listOf("newest"), saved)
        assertTrue(tasks.isEmpty())
    }

    @Test fun concurrentSubmitDuringRejectedSchedulingIsNotStranded() {
        val tasks = ArrayDeque<Runnable>()
        lateinit var saver: CoalescingSaver<String>
        var firstAttempt = true
        val executor = Executor { command ->
            if (firstAttempt) {
                firstAttempt = false
                saver.submit("newest")
                throw RejectedExecutionException("temporary rejection")
            }
            tasks.addLast(command)
        }
        val saved = mutableListOf<String>()
        val errors = mutableListOf<Exception>()
        saver = CoalescingSaver(
            executor = executor,
            persist = { saved.add(it) },
            onError = { errors.add(it) }
        )

        saver.submit("initial")

        assertEquals(1, errors.size)
        assertEquals(1, tasks.size)
        tasks.removeFirst().run()
        assertEquals(listOf("newest"), saved)
    }

}
