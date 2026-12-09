package app.lifeos.spikeb.domain

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class SleepLogStore(
    private val logFile: File
) {

    private val lock: ReentrantLock = lockFor(logFile)

    fun appendLines(lines: List<String>) {
        if (lines.isEmpty()) return
        val sanitized = lines.mapNotNull { line ->
            val cleaned = line.replace('\r', ' ').replace('\n', ' ').trimEnd()
            cleaned.takeIf { it.isNotEmpty() }
        }
        if (sanitized.isEmpty()) return

        lock.withLock {
            logFile.parentFile?.let { parent ->
                if (!parent.exists()) {
                    parent.mkdirs()
                }
            }
            FileOutputStream(logFile, true).use { fos ->
                OutputStreamWriter(fos, StandardCharsets.UTF_8).use { writer ->
                    for (line in sanitized) {
                        writer.write(line)
                        writer.write("\n")
                    }
                    writer.flush()
                }
            }
        }
    }

    fun readLastLines(limit: Int = DEFAULT_TAIL_LIMIT): List<String> {
        if (limit <= 0) return emptyList()
        return lock.withLock {
            if (!logFile.exists()) return@withLock emptyList()
            val deque = ArrayDeque<String>(minOf(limit, 128))
            logFile.bufferedReader(StandardCharsets.UTF_8).useLines { sequence ->
                sequence.forEach { line ->
                    if (deque.size == limit) {
                        deque.removeFirst()
                    }
                    deque.addLast(line)
                }
            }
            deque.toList()
        }
    }

    fun readAllText(): String = lock.withLock {
        if (!logFile.exists()) return@withLock ""
        logFile.readText(StandardCharsets.UTF_8)
    }

    fun clear() {
        lock.withLock {
            if (logFile.exists()) {
                logFile.writeText("", StandardCharsets.UTF_8)
            }
        }
    }

    companion object {
        const val DEFAULT_TAIL_LIMIT = 50
        const val LOG_FILE_NAME = "sleep_spike_log.txt"

        private val fileLocks = ConcurrentHashMap<String, ReentrantLock>()

        private fun lockFor(file: File): ReentrantLock {
            val key = try {
                file.canonicalPath
            } catch (_: Exception) {
                file.absolutePath
            }
            return fileLocks.computeIfAbsent(key) { ReentrantLock() }
        }
    }
}
