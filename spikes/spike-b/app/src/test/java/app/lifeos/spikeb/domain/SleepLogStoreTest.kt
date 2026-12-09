package app.lifeos.spikeb.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class SleepLogStoreTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun missingFile_returnsEmptyResultsWithoutThrowing() {
        val store = SleepLogStore(File(tempFolder.root, "non_existent.txt"))

        assertTrue(store.readLastLines(50).isEmpty())
        assertEquals("", store.readAllText())
        store.clear()
        assertTrue(store.readLastLines(50).isEmpty())
    }

    @Test
    fun fewerThanLimitLines_returnsAllInChronologicalOrder() {
        val store = SleepLogStore(File(tempFolder.root, SleepLogStore.LOG_FILE_NAME))
        val lines = (1..12).map { "line-$it" }
        store.appendLines(lines)

        assertEquals(lines, store.readLastLines(50))
        assertEquals(lines.joinToString("\n") + "\n", store.readAllText())
    }

    @Test
    fun moreThan50Lines_returnsStrictlyNewest50InChronologicalOrder() {
        val store = SleepLogStore(File(tempFolder.root, SleepLogStore.LOG_FILE_NAME))
        store.appendLines((1..75).map { "entry-$it" })
        store.appendLines((76..120).map { "entry-$it" })

        val last50 = store.readLastLines(50)
        assertEquals(50, last50.size)
        assertEquals("entry-71", last50.first())
        assertEquals("entry-120", last50.last())
        assertEquals((71..120).map { "entry-$it" }, last50)

        val allLines = store.readAllText().trimEnd().lines()
        assertEquals(120, allLines.size)
        assertEquals("entry-1", allLines.first())
        assertEquals("entry-120", allLines.last())
    }

    @Test
    fun clear_emptiesExistingFile() {
        val store = SleepLogStore(File(tempFolder.root, SleepLogStore.LOG_FILE_NAME))
        store.appendLines(listOf("first", "second"))
        assertEquals(2, store.readLastLines(50).size)

        store.clear()

        assertTrue(store.readLastLines(50).isEmpty())
        assertEquals("", store.readAllText())
    }

    @Test
    fun concurrentMultiThreadAppends_preserveEveryLineWithoutInterleaving() {
        val file = File(tempFolder.root, "concurrent_sleep_log.txt")
        val threadCount = 8
        val linesPerThread = 25
        val executor = Executors.newFixedThreadPool(threadCount)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(threadCount)

        for (t in 0 until threadCount) {
            executor.submit {
                try {
                    startLatch.await()
                    val localStore = SleepLogStore(file)
                    for (i in 0 until linesPerThread) {
                        localStore.appendLines(listOf("T$t-L$i"))
                    }
                } finally {
                    doneLatch.countDown()
                }
            }
        }

        startLatch.countDown()
        assertTrue("Concurrent writers timed out", doneLatch.await(10, TimeUnit.SECONDS))
        executor.shutdownNow()

        val verifyStore = SleepLogStore(file)
        val allLines = verifyStore.readAllText().trimEnd().lines()
        assertEquals(threadCount * linesPerThread, allLines.size)

        val expectedSet = buildSet {
            for (t in 0 until threadCount) {
                for (i in 0 until linesPerThread) {
                    add("T$t-L$i")
                }
            }
        }
        assertEquals(expectedSet, allLines.toSet())
    }
}
