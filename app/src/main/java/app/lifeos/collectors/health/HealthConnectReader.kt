package app.lifeos.collectors.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class HealthConnectSleepSession(
    val startTs: Long,
    val endTs: Long
)

/**
 * Reads daily [StepsRecord] totals and [SleepSessionRecord]s from Android Health Connect
 * (populated by Samsung Health / Android system) with zero extra sensor drain.
 */
@Singleton
class HealthConnectReader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    fun isAvailable(): Boolean =
        runCatching {
            HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
        }.getOrDefault(false)

    suspend fun hasAllPermissions(): Boolean = withContext(ioDispatcher) {
        if (!isAvailable()) return@withContext false
        runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            REQUIRED_PERMISSIONS.all { it in granted }
        }.getOrDefault(false)
    }

    suspend fun readStepsTotal(startMs: Long, endMs: Long): Long? = withContext(ioDispatcher) {
        if (endMs <= startMs || !hasAllPermissions()) return@withContext null
        runCatching {
            val client = HealthConnectClient.getOrCreate(context)
            val response = client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(
                        Instant.ofEpochMilli(startMs),
                        Instant.ofEpochMilli(endMs)
                    )
                )
            )
            response[StepsRecord.COUNT_TOTAL]
        }.getOrNull()
    }

    suspend fun readSleepSessions(startMs: Long, endMs: Long): List<HealthConnectSleepSession> =
        withContext(ioDispatcher) {
            if (endMs <= startMs || !hasAllPermissions()) return@withContext emptyList()
            runCatching {
                val client = HealthConnectClient.getOrCreate(context)
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = SleepSessionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(
                            Instant.ofEpochMilli(startMs),
                            Instant.ofEpochMilli(endMs)
                        )
                    )
                )
                response.records.mapNotNull { record ->
                    val s = record.startTime.toEpochMilli()
                    val e = record.endTime.toEpochMilli()
                    if (e > s) HealthConnectSleepSession(startTs = s, endTs = e) else null
                }
            }.getOrDefault(emptyList())
        }

    companion object {
        val REQUIRED_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class)
        )
    }
}
