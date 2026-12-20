package com.creatz.music

import java.util.concurrent.Executor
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
        val saver = CoalescingSaver(executor, saved::add)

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
            onError = errors::add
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
        val saver = CoalescingSaver<String>(
            executor = executor,
            persist = { value ->
                if (value == "old") {
                    saverHolder!!.submit("new")
                    throw IllegalStateException("old snapshot failed")
                }
                saved += value
            }
        )
        saverHolder = saver

        saver.submit("old")
        executor.runNext()

        assertEquals(listOf("new"), saved)
        assertTrue(executor.size() == 0)
        saverHolder = null
    }

    companion object {
        private var saverHolder: CoalescingSaver<String>? = null
    }
}
