package app.lifeos.spikeb.receiver

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.spikeb.domain.SleepLogStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SleepLogWriteWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val lines = inputData.getStringArray(KEY_LOG_LINES)?.toList().orEmpty()
        if (lines.isEmpty()) {
            return Result.success()
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val store = SleepLogStore(
                    File(applicationContext.filesDir, SleepLogStore.LOG_FILE_NAME)
                )
                store.appendLines(lines)
            }.fold(
                onSuccess = { Result.success() },
                onFailure = { Result.retry() }
            )
        }
    }

    companion object {
        const val KEY_LOG_LINES = "sleep_log_lines"
    }
}
