package app.lifeos.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifeos.features.reminders.ExactAlarmHelper
import app.lifeos.ui.theme.LifeOsColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun SlidingTimePickerDialog(
    title: String,
    accentColor: Color = LifeOsColors.Cyan,
    initialHour: Int,
    initialMinute: Int,
    showEnableSwitch: Boolean = false,
    initialEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (enabled: Boolean, hour24: Int, minute: Int) -> Unit
) {
    val context = LocalContext.current
    val cleanH24 = initialHour.coerceIn(0, 23)
    var enabled by remember(initialEnabled) { mutableStateOf(initialEnabled) }
    var isPm by remember(cleanH24) { mutableStateOf(cleanH24 >= 12) }
    var selectedHour12Index by remember(cleanH24) {
        // index 0..11 corresponds to hours 1..12
        val h12 = when (val mod = cleanH24 % 12) {
            0 -> 12
            else -> mod
        }
        mutableIntStateOf(h12 - 1)
    }
    var selectedMinute by remember(initialMinute) {
        mutableIntStateOf(initialMinute.coerceIn(0, 59))
    }

    val hour12 = selectedHour12Index + 1
    val resolvedHour24 = toHour24(hour12 = hour12, isPm = isPm)
    val canExactAlarm = remember { ExactAlarmHelper.canScheduleExact(context) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = LifeOsColors.SurfaceCard,
            border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        color = LifeOsColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (showEnableSwitch) {
                        Switch(
                            checked = enabled,
                            onCheckedChange = { enabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = accentColor,
                                uncheckedThumbColor = LifeOsColors.TextSecondary,
                                uncheckedTrackColor = Color(0xFF161B26),
                                uncheckedBorderColor = LifeOsColors.HairlineBorder
                            )
                        )
                    }
                }

                // Clean large AM/PM readout
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%d:%02d", hour12, selectedMinute),
                        color = if (enabled) accentColor else LifeOsColors.TextSecondary,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = if (isPm) "PM" else "AM",
                        color = if (enabled) LifeOsColors.TextPrimary else LifeOsColors.TextSecondary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                // Sliding AM / PM pill
                SlidingAmPmSelector(
                    isPm = isPm,
                    accentColor = accentColor,
                    onSelectPm = { isPm = it }
                )

                // Smooth 1..12 Hour & 00..59 Minute Sliding Wheels
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0C1018),
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accentColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(44.dp)
                        ) {}

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            WheelNumberColumn(
                                count = 12,
                                initialIndex = selectedHour12Index,
                                accentColor = accentColor,
                                formatValue = { idx -> (idx + 1).toString() },
                                modifier = Modifier.weight(1f),
                                onIndexChanged = { selectedHour12Index = it }
                            )

                            Text(
                                text = ":",
                                color = LifeOsColors.TextPrimary,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )

                            WheelNumberColumn(
                                count = 60,
                                initialIndex = selectedMinute,
                                accentColor = accentColor,
                                formatValue = { idx -> String.format(Locale.US, "%02d", idx) },
                                modifier = Modifier.weight(1f),
                                onIndexChanged = { selectedMinute = it }
                            )
                        }
                    }
                }

                if (!canExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LifeOsColors.Amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, LifeOsColors.Amber.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            }
                    ) {
                        Text(
                            text = "Tap to allow Exact Alarms for on-time alerts",
                            color = LifeOsColors.Amber,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = LifeOsColors.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(enabled, resolvedHour24, selectedMinute) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color.Black
                        )
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SlidingAmPmSelector(
    isPm: Boolean,
    accentColor: Color,
    onSelectPm: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0C1018),
        border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
        modifier = Modifier
            .width(164.dp)
            .height(38.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val slotWidth = maxWidth / 2f
            val indicatorOffset by animateDpAsState(
                targetValue = if (isPm) slotWidth else 0.dp,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                label = "amPmSlide"
            )

            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(11.dp))
                    .background(accentColor)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                val amText by animateColorAsState(
                    targetValue = if (!isPm) Color.Black else LifeOsColors.TextSecondary,
                    animationSpec = tween(180),
                    label = "amText"
                )
                val pmText by animateColorAsState(
                    targetValue = if (isPm) Color.Black else LifeOsColors.TextSecondary,
                    animationSpec = tween(180),
                    label = "pmText"
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSelectPm(false) }
                ) {
                    Text(
                        text = "AM",
                        color = amText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSelectPm(true) }
                ) {
                    Text(
                        text = "PM",
                        color = pmText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun WheelNumberColumn(
    count: Int,
    initialIndex: Int,
    accentColor: Color,
    formatValue: (Int) -> String,
    modifier: Modifier = Modifier,
    onIndexChanged: (Int) -> Unit
) {
    val multiplier = 200
    val totalItems = count * multiplier
    val middleOffset = (multiplier / 2) * count
    val startIndex = middleOffset + initialIndex.coerceIn(0, count - 1)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centeredItemIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo.minByOrNull { item ->
                abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: listState.firstVisibleItemIndex
        }
    }

    LaunchedEffect(centeredItemIndex) {
        val value = ((centeredItemIndex % count) + count) % count
        onIndexChanged(value)
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = 66.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(176.dp)
    ) {
        items(count = totalItems, key = { it }) { rawIdx ->
            val modIdx = rawIdx % count
            val distance = abs(rawIdx - centeredItemIndex)
            val isCentered = distance == 0
            val itemScale by animateFloatAsState(
                targetValue = if (isCentered) 1.0f else 0.86f,
                animationSpec = tween(durationMillis = 120),
                label = "wheelScale"
            )
            val itemAlpha = when (distance) {
                0 -> 1.0f
                1 -> 0.55f
                else -> 0.25f
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .graphicsLayer {
                        scaleX = itemScale
                        scaleY = itemScale
                        alpha = itemAlpha
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatValue(modIdx),
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = if (isCentered) accentColor else LifeOsColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

internal fun toHour24(hour12: Int, isPm: Boolean): Int {
    val clean12 = hour12.coerceIn(1, 12)
    return when {
        !isPm && clean12 == 12 -> 0
        !isPm -> clean12
        isPm && clean12 == 12 -> 12
        else -> clean12 + 12
    }
}

internal fun format24hAndAmPm(hour24: Int, minute: Int): Pair<String, String> {
    val cleanH = hour24.coerceIn(0, 23)
    val cleanM = minute.coerceIn(0, 59)
    val amPm = if (cleanH < 12) "AM" else "PM"
    val hour12 = when (val mod = cleanH % 12) {
        0 -> 12
        else -> mod
    }
    val amPmStr = String.format(Locale.US, "%d:%02d %s", hour12, cleanM, amPm)
    val militaryStr = String.format(Locale.US, "%02d:%02d", cleanH, cleanM)
    return amPmStr to militaryStr
}
