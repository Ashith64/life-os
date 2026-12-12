package app.lifeos.core.rollups

import app.lifeos.core.db.dao.DailyRollupDao
import app.lifeos.core.db.dao.EventDao
import app.lifeos.core.db.dao.SleepNightDao
import app.lifeos.core.db.dao.TaskDao
import app.lifeos.core.db.entity.DailyRollupEntity
import app.lifeos.core.files.DayMirrorRegenerator
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.toEnvelope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DailyRollupRepository @Inject constructor(
    private val eventDao: EventDao,
    private val taskDao: TaskDao,
    private val sleepNightDao: SleepNightDao,
    private val dailyRollupDao: DailyRollupDao,
    private val dayMirrorRegenerator: DayMirrorRegenerator
) {
    private val json: Json = EventEnvelope.DefaultJson
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun rebuildDay(
        localDate: String,
        regenerateMirror: Boolean = true
    ): DailyRollupMetrics = withContext(ioDispatcher) {
        val events = eventDao.getByDate(localDate).map { it.toEnvelope(json) }
        val tasks = taskDao.getInstancesForDate(localDate)
        val sleepNights = sleepNightDao.getNightsForDate(localDate)
        val computedAtUtc = System.currentTimeMillis()

        val metrics = DailyRollupEngine.compute(
            localDate = localDate,
            events = events,
            tasks = tasks,
            computedAtUtc = computedAtUtc,
            sleepNights = sleepNights
        )

        val encodedMetrics = json.encodeToString(metrics)
        dailyRollupDao.upsertRollup(
            DailyRollupEntity(
                localDate = localDate,
                metrics = encodedMetrics,
                rollupVersion = DailyRollupMetrics.CURRENT_ROLLUP_VERSION
            )
        )

        if (regenerateMirror) {
            dayMirrorRegenerator.regenerateDay(localDate)
        }

        metrics
    }

    fun observeRollup(localDate: String): Flow<DailyRollupMetrics?> =
        dailyRollupDao.observeRollup(localDate)
            .map { entity -> entity?.let { decodeMetrics(it) } }
            .flowOn(ioDispatcher)

    fun observeRollupsInRange(
        startDate: String,
        endDate: String
    ): Flow<List<DailyRollupMetrics>> =
        dailyRollupDao.observeRollupsInRange(startDate, endDate)
            .map { entities -> entities.mapNotNull { decodeMetrics(it) } }
            .flowOn(ioDispatcher)

    fun observeLatestRollup(): Flow<DailyRollupMetrics?> =
        dailyRollupDao.observeLatestRollup()
            .map { entity -> entity?.let { decodeMetrics(it) } }
            .flowOn(ioDispatcher)

    private fun decodeMetrics(entity: DailyRollupEntity): DailyRollupMetrics? =
        runCatching {
            json.decodeFromString<DailyRollupMetrics>(entity.metrics)
        }.getOrNull()
}
