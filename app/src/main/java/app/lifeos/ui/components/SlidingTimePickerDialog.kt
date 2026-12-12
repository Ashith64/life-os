package app.lifeos.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.lifeos.ui.theme.LifeOsColors
import java.util.Locale

@Composable
fun SlidingTimePickerDialog(
    title: String,
    accentColor: Color = LifeOsColors.Emerald,
    initialHour: Int,
    initialMinute: Int,
    showEnableSwitch: Boolean = false,
    initialEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (enabled: Boolean, hour24: Int, minute: Int) -> Unit
) {
    var enabled by remember(initialEnabled) { mutableStateOf(initialEnabled) }
    var selectedHour by remember(initialHour) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var selectedMinute by remember(initialMinute) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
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
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            color = LifeOsColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Slide any time (24h)",
                            color = LifeOsColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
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

                // Live digital AM/PM + 24h readout
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = format24hAndAmPm(selectedHour, selectedMinute).first,
                        color = if (enabled) accentColor else LifeOsColors.TextSecondary,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = "${format24hAndAmPm(selectedHour, selectedMinute).second} (24-hour)",
                        color = LifeOsColors.TextSecondary,
                        fontSize = 12.sp,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }

                // Two full-range smooth snap-scrolling wheel columns: Hours (00..23) & Minutes (00..59)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0E131D),
                    border = BorderStroke(1.dp, LifeOsColors.HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(176.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // Center selection highlight bar
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accentColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .height(44.dp)
                        ) {}

                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            WheelNumberColumn(
                                count = 24,
                                initialValue = initialHour.coerceIn(0, 23),
                                accentColor = accentColor,
                                labelSuffix = "h",
                                modifier = Modifier.weight(1f),
                                onValueChanged = { selectedHour = it }
                            )

                            Text(
                                text = ":",
                                color = LifeOsColors.TextPrimary,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            WheelNumberColumn(
                                count = 60,
                                initialValue = initialMinute.coerceIn(0, 59),
                                accentColor = accentColor,
                                labelSuffix = "m",
                                modifier = Modifier.weight(1f),
                                onValueChanged = { selectedMinute = it }
                            )
                        }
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
                        onClick = { onConfirm(enabled, selectedHour, selectedMinute) },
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
private fun WheelNumberColumn(
    count: Int,
    initialValue: Int,
    accentColor: Color,
    labelSuffix: String,
    modifier: Modifier = Modifier,
    onValueChanged: (Int) -> Unit
) {
    // Repeat items so the 24h / 60m wheel scrolls seamlessly like an infinite timer
    val multiplier = 200
    val totalItems = count * multiplier
    val middleOffset = (multiplier / 2) * count
    val startIndex = middleOffset + initialValue.coerceIn(0, count - 1)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    val centeredIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo.minByOrNull { item ->
                kotlin.math.abs((item.offset + item.size / 2) - viewportCenter)
            }?.index ?: listState.firstVisibleItemIndex
        }
    }

    LaunchedEffect(centeredIndex) {
        val value = ((centeredIndex % count) + count) % count
        onValueChanged(value)
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = 66.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(176.dp)
    ) {
        items(count = totalItems, key = { it }) { index ->
            val value = index % count
            val isCentered = index == centeredIndex
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(Locale.US, "%02d%s", value, if (isCentered) "" else labelSuffix),
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    color = if (isCentered) accentColor else LifeOsColors.TextSecondary.copy(alpha = 0.55f),
                    fontSize = if (isCentered) 22.sp else 16.sp,
                    fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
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
