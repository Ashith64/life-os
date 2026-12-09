package app.lifeos.collectors.usage

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import app.lifeos.core.model.EventEnvelope
import app.lifeos.core.model.EventStreams
import app.lifeos.core.time.DayCutoff
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class BatterySnapshotPayload(
    @SerialName("level")
    val level: Int,
    @SerialName("scale")
    val scale: Int,
    @SerialName("pct")
    val pct: Int,
    @SerialName("is_charging")
    val isCharging: Boolean,
    @SerialName("plugged_type")
    val pluggedType: String
)

@Singleton
class BatterySnapshotReader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json: Json = EventEnvelope.DefaultJson

    fun captureSnapshot(
        nowUtcMs: Long,
        tzOffsetMin: Int,
        cutoffHour: Int,
        appVersion: String
    ): EventEnvelope? {
        val intent = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ) ?: return null

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            -1
        }

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val pluggedType = when {
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "ac"
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "usb"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "wireless"
            (plugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> "dock"
            else -> "none"
        }

        val localDate = DayCutoff.deriveLocalDate(nowUtcMs, tzOffsetMin, cutoffHour)
        val payload = BatterySnapshotPayload(
            level = level,
            scale = scale,
            pct = pct,
            isCharging = isCharging,
            pluggedType = pluggedType
        )

        return EventEnvelope(
            id = UUID.randomUUID().toString(),
            tsUtc = nowUtcMs,
            tzOffsetMin = tzOffsetMin,
            localDate = localDate,
            stream = EventStreams.BATTERY,
            type = TYPE_BATTERY_SNAPSHOT,
            payload = json.encodeToJsonElement(payload),
            source = SOURCE_BATTERY_MANAGER,
            schemaVersion = EventEnvelope.CURRENT_SCHEMA_VERSION,
            appVersion = appVersion
        )
    }

    companion object {
        const val TYPE_BATTERY_SNAPSHOT = "BATTERY_SNAPSHOT"
        const val SOURCE_BATTERY_MANAGER = "battery_manager"
    }
}
