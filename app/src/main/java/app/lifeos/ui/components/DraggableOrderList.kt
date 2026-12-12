package app.lifeos.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Reusable 120Hz drag-and-drop column with live visual swapping and atomic reorder callback.
 * Keeping keyed items inside a Column ensures Compose never interrupts active pointer gestures
 * when adjacent rows swap positions.
 */
@Composable
fun <T> DraggableOrderColumn(
    items: List<T>,
    itemKey: (T) -> Long,
    onReorder: (List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 10.dp,
    itemContent: @Composable (item: T, isDragging: Boolean, dragHandleModifier: Modifier) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val spacingPx = with(LocalDensity.current) { spacing.toPx() }
    var localOrder by remember { mutableStateOf(items) }
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<Long, Int>() }
    val latestOnReorder by rememberUpdatedState(onReorder)

    LaunchedEffect(items, draggedId) {
        if (draggedId == null) {
            localOrder = items
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        localOrder.forEach { item ->
            val id = itemKey(item)
            key(id) {
                val isDragging = draggedId == id
                val dragScale by animateFloatAsState(
                    targetValue = if (isDragging) 1.025f else 1f,
                    animationSpec = tween(durationMillis = 120),
                    label = "dragItemScale"
                )

                val handleModifier = Modifier.pointerInput(id) {
                    detectDragGestures(
                        onDragStart = {
                            draggedId = id
                            dragOffsetY = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = {
                            val finalIds = localOrder.map(itemKey)
                            draggedId = null
                            dragOffsetY = 0f
                            latestOnReorder(finalIds)
                        },
                        onDragCancel = {
                            draggedId = null
                            dragOffsetY = 0f
                            localOrder = items
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetY += dragAmount.y

                            val currentIdx = localOrder.indexOfFirst { itemKey(it) == id }
                            if (currentIdx == -1) return@detectDragGestures

                            if (dragOffsetY > 0f && currentIdx < localOrder.lastIndex) {
                                val nextItem = localOrder[currentIdx + 1]
                                val nextStep = (itemHeights[itemKey(nextItem)] ?: 0) + spacingPx
                                if (nextStep > 0f && dragOffsetY > nextStep * 0.55f) {
                                    val mutable = localOrder.toMutableList()
                                    val moved = mutable.removeAt(currentIdx)
                                    mutable.add(currentIdx + 1, moved)
                                    localOrder = mutable
                                    dragOffsetY -= nextStep
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            } else if (dragOffsetY < 0f && currentIdx > 0) {
                                val prevItem = localOrder[currentIdx - 1]
                                val prevStep = (itemHeights[itemKey(prevItem)] ?: 0) + spacingPx
                                if (prevStep > 0f && dragOffsetY < -prevStep * 0.55f) {
                                    val mutable = localOrder.toMutableList()
                                    val moved = mutable.removeAt(currentIdx)
                                    mutable.add(currentIdx - 1, moved)
                                    localOrder = mutable
                                    dragOffsetY += prevStep
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 10f else 0f)
                        .onSizeChanged { itemHeights[id] = it.height }
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            scaleX = dragScale
                            scaleY = dragScale
                        }
                ) {
                    itemContent(item, isDragging, handleModifier)
                }
            }
        }
    }
}
