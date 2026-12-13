package com.example.messenger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.messenger.data.settings.MainHeaderLayout
import com.example.messenger.ui.theme.AppTheme

@Composable
fun DraggableMainHeader(
    searchContent: @Composable () -> Unit,
    actionsContent: @Composable () -> Unit,
    mainContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    savedLayout: MainHeaderLayout = MainHeaderLayout(),
    onLayoutChange: ((MainHeaderLayout) -> Unit)? = null
) {
    var displayOrder by rememberSaveable(savedLayout.order) { mutableStateOf(savedLayout.order) }
    var compact by rememberSaveable(savedLayout.compact) { mutableStateOf(savedLayout.compact) }

    var draggedBlock by remember {
        mutableStateOf<Int?>(null)
    }

    val useCompactLayout = compact && draggedBlock == null

    var dragStart by remember {
        mutableStateOf(Offset.Zero)
    }

    var pointerStart by remember {
        mutableStateOf(Offset.Zero)
    }

    var dragOffset by remember {
        mutableStateOf(Offset.Zero)
    }

    var mergeTarget by remember {
        mutableStateOf<Int?>(null)
    }

    val blockBounds = remember {
        mutableMapOf<Int, Rect>()
    }

    var layoutOrigin by remember {
        mutableStateOf(Offset.Zero)
    }

    fun findMergeTarget(
        point: Offset,
        dragged: Int
    ): Int? {
        val other = if (dragged == 0) 1 else 0
        val bounds = blockBounds[other] ?: return null

        val zoneTop = bounds.top + bounds.height * 0.25f
        val zoneBottom = bounds.bottom - bounds.height * 0.25f

        return if (
            point.x >= bounds.left &&
            point.x <= bounds.right &&
            point.y >= zoneTop &&
            point.y <= zoneBottom
        ) {
            other
        } else {
            null
        }
    }

    fun finishDrag() {
        val block = draggedBlock ?: return
        val point = pointerStart + dragOffset
        val target = findMergeTarget(point, block)

        val remaining = displayOrder
            .filter { it != block }
            .toMutableList()

        if (target != null) {
            val targetIndex = remaining.indexOf(target)
            val targetBounds = blockBounds.getValue(target)

            val insertionIndex = if (
                point.x < targetBounds.center.x
            ) {
                targetIndex
            } else {
                targetIndex + 1
            }

            remaining.add(insertionIndex, block)
        } else {
            val insertionIndex = remaining.count { other ->
                val center = blockBounds[other]?.center?.y
                    ?: Float.POSITIVE_INFINITY

                center < point.y
            }

            remaining.add(insertionIndex, block)
        }

        val layout = MainHeaderLayout(order = remaining.toList(), compact = target != null)
        displayOrder = layout.order
        compact = layout.compact
        onLayoutChange?.invoke(layout)
        draggedBlock = null
        dragOffset = Offset.Zero
        mergeTarget = null
    }

    Layout(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                layoutOrigin = coordinates.positionInRoot()
            },
        content = {
            for (block in 0..2) {
                key(block) {
                    if (block == 2) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coordinates ->
                                    blockBounds[block] =
                                        coordinates.boundsInRoot()
                                }
                        ) {
                            mainContent()
                        }
                    } else {
                        LongPressHeaderPanel(
                            isDragging = draggedBlock == block,
                            isMergeTarget = mergeTarget == block,
                            modifier = Modifier
                                .onGloballyPositioned { coordinates ->
                                    blockBounds[block] =
                                        coordinates.boundsInRoot()
                                },
                            onDragStart = { localPosition ->
                                val bounds = blockBounds[block]

                                if (bounds != null) {
                                    dragStart = bounds.topLeft
                                    pointerStart =
                                        bounds.topLeft + localPosition
                                    dragOffset = Offset.Zero
                                    draggedBlock = block
                                    mergeTarget = null
                                }
                            },
                            onDrag = { amount ->
                                if (draggedBlock == block) {
                                    dragOffset += amount
                                    mergeTarget = findMergeTarget(
                                        point = pointerStart + dragOffset,
                                        dragged = block
                                    )
                                }
                            },
                            onDragEnd = {
                                if (draggedBlock == block) {
                                    finishDrag()
                                }
                            },
                            onDragCancel = {
                                if (draggedBlock == block) {
                                    draggedBlock = null
                                    dragOffset = Offset.Zero
                                    mergeTarget = null
                                }
                            }
                        ) {
                            if (block == 0) {
                                searchContent()
                            } else {
                                actionsContent()
                            }
                        }
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight

        val gap = 8.dp.roundToPx()
            .coerceAtMost(height / 4)

        val panelHeight = 56.dp.roundToPx()
            .coerceAtMost(
                ((height - gap * 2) / 2).coerceAtLeast(0)
            )

        val actionsWidth = minOf(
            144.dp.roundToPx(),
            ((width - gap) / 2).coerceAtLeast(0)
        )

        val searchWidth = if (useCompactLayout) {
            (width - actionsWidth - gap).coerceAtLeast(0)
        } else {
            width
        }

        val mainHeight = if (useCompactLayout) {
            (height - panelHeight - gap).coerceAtLeast(0)
        } else {
            (height - panelHeight * 2 - gap * 2)
                .coerceAtLeast(0)
        }

        val search = measurables[0].measure(
            Constraints.fixed(searchWidth, panelHeight)
        )

        val actions = measurables[1].measure(
            Constraints.fixed(
                if (useCompactLayout) actionsWidth else width,
                panelHeight
            )
        )

        val main = measurables[2].measure(
            Constraints.fixed(width, mainHeight)
        )

        val placeables = listOf(search, actions, main)

        layout(width, height) {
            if (useCompactLayout) {
                val headerOrder = displayOrder.filter { it != 2 }
                val mainFirst = displayOrder.first() == 2

                val headerY = if (mainFirst) {
                    mainHeight + gap
                } else {
                    0
                }

                val mainY = if (mainFirst) {
                    0
                } else {
                    panelHeight + gap
                }

                var x = 0

                for (block in headerOrder) {
                    val placeable = placeables[block]

                    placeable.placeRelative(
                        x = x,
                        y = headerY
                    )

                    x += placeable.width + gap
                }

                main.placeRelative(0, mainY)
            } else {
                var y = 0

                for (block in displayOrder) {
                    val placeable = placeables[block]
                    val baseY = y

                    placeable.placeRelativeWithLayer(
                        x = 0,
                        y = baseY,
                        zIndex = if (draggedBlock == block) 1f else 0f
                    ) {
                        if (draggedBlock == block) {
                            val desiredY =
                                dragStart.y +
                                        dragOffset.y -
                                        layoutOrigin.y

                            val limitedY = desiredY.coerceIn(
                                0f,
                                (height - placeable.height)
                                    .coerceAtLeast(0)
                                    .toFloat()
                            )

                            translationY = limitedY - baseY
                        }
                    }

                    y += placeable.height + gap
                }
            }
        }
    }
}

@Composable
private fun LongPressHeaderPanel(
    isDragging: Boolean,
    isMergeTarget: Boolean,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val originalConfiguration = LocalViewConfiguration.current

    val dragConfiguration = remember(originalConfiguration) {
        object : ViewConfiguration by originalConfiguration {
            override val longPressTimeoutMillis: Long = 1000L
        }
    }

    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragCancel)

    CompositionLocalProvider(
        LocalViewConfiguration provides dragConfiguration
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    when {
                        isDragging ->
                            MaterialTheme.colorScheme.secondaryContainer

                        isMergeTarget ->
                            MaterialTheme.colorScheme.tertiaryContainer

                        else ->
                            AppTheme.colors.layoutBackground
                    }
                )
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { position ->
                            currentOnDragStart(position)
                        },
                        onDragEnd = {
                            currentOnDragEnd()
                        },
                        onDragCancel = {
                            currentOnDragCancel()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            currentOnDrag(amount)
                        }
                    )
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            content()
        }
    }
}