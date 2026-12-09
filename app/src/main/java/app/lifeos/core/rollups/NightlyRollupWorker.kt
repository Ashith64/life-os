package app.lifeos.core.rollups

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lifeos.core.prefs.UserPreferencesRepository
import app.lifeos.core.time.DayCutoff
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@HiltWorker
class NightlyRollupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val dailyRollupRepository: DailyRollupRepository,
    private val preferencesRepository: UserPreferencesRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val prefs = preferencesRepository.preferences.first()
            val nowMs = System.currentTimeMillis()
            val tzOffsetMin = ZoneId.systemDefault().rules
                .getOffset(Instant.ofEpochMilli(nowMs))
                .totalSeconds / 60

            val todayDate = DayCutoff.deriveLocalDate(nowMs, tzOffsetMin, prefs.dayCutoffHour)
            val yesterdayDate = LocalDate.parse(todayDate)
                .minusDays(1)
                .format(DateTimeFormatter.ISO_LOCAL_DATE)

            dailyRollupRepository.rebuildDay(yesterdayDate, regenerateMirror = true)
            dailyRollupRepository.rebuildDay(todayDate, regenerateMirror = true)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}
