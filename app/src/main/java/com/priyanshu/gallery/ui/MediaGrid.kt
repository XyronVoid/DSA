package com.priyanshu.gallery.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import com.priyanshu.gallery.Fmt
import com.priyanshu.gallery.data.Media
import com.priyanshu.gallery.data.Thumb
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

sealed interface GridEntry
data class HeaderEntry(val key: String, val label: String, val keys: List<String>) : GridEntry
data class CellEntry(val media: Media) : GridEntry

/** Turns a newest-first list into rows with "Today / Yesterday / date" headers. */
fun buildEntries(items: List<Media>, grouped: Boolean): List<GridEntry> {
    if (!grouped) return items.map { CellEntry(it) }
    val out = ArrayList<GridEntry>(items.size + items.size / 6 + 1)
    var i = 0
    while (i < items.size) {
        val day = Fmt.localDate(items[i].date)
        var j = i
        val keys = ArrayList<String>()
        while (j < items.size && Fmt.localDate(items[j].date) == day) {
            keys += items[j].key
            j++
        }
        out += HeaderEntry("h_" + day.toEpochDay(), Fmt.dayLabel(items[i].date), keys)
        for (k in i until j) out += CellEntry(items[k])
        i = j
    }
    return out
}

@Composable
fun MediaGrid(
    entries: List<GridEntry>,
    columns: Int,
    state: LazyGridState,
    selection: Set<String>,
    favorites: Set<String>,
    onOpen: (Media) -> Unit,
    onToggle: (String) -> Unit,
    onSelectKeys: (List<String>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    onColumnsChange: ((Int) -> Unit)? = null,
    badgeFor: ((Media) -> String?)? = null,
    revealKey: String? = null,
    onRevealed: () -> Unit = {},
    topCount: Int = 0,
    top: LazyGridScope.() -> Unit = {},
) {
    val selecting = selection.isNotEmpty()
    val grouped = entries.firstOrNull() is HeaderEntry
    val headerLabels = remember(entries) {
        val arr = arrayOfNulls<String>(entries.size)
        var cur: String? = null
        entries.forEachIndexed { i, e ->
            if (e is HeaderEntry) cur = e.label
            arr[i] = cur
        }
        arr
    }

    LaunchedEffect(revealKey, entries) {
        val key = revealKey ?: return@LaunchedEffect
        if (entries.isEmpty()) return@LaunchedEffect
        val idx = entries.indexOfFirst { it is CellEntry && it.media.key == key }
        if (idx >= 0) {
            val abs = idx + topCount
            val vis = state.layoutInfo.visibleItemsInfo
            val first = vis.firstOrNull()?.index ?: -1
            val last = vis.lastOrNull()?.index ?: -1
            if (abs < first + 1 || abs > last - 1) {
                state.scrollToItem((abs - columns * 2).coerceAtLeast(0))
            }
        }
        onRevealed()
    }

    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxSize()
                .then(if (onColumnsChange != null) Modifier.pinchColumns(columns, onColumnsChange) else Modifier),
        ) {
            top()
            items(
                entries,
                key = { e ->
                    when (e) {
                        is HeaderEntry -> e.key
                        is CellEntry -> e.media.key
                    }
                },
                span = { e -> if (e is HeaderEntry) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { e -> if (e is HeaderEntry) 1 else 2 },
            ) { e ->
                when (e) {
                    is HeaderEntry -> {
                        val allSelected = selecting && e.keys.all { it in selection }
                        DayHeader(
                            label = e.label,
                            selecting = selecting,
                            allSelected = allSelected,
                            onToggle = { onSelectKeys(e.keys, !allSelected) },
                        )
                    }
                    is CellEntry -> {
                        val m = e.media
                        MediaCell(
                            model = Thumb(m.uri),
                            isVideo = m.isVideo,
                            duration = m.duration,
                            favorite = m.key in favorites,
                            selecting = selecting,
                            selected = m.key in selection,
                            onClick = { if (selecting) onToggle(m.key) else onOpen(m) },
                            onLongClick = { onToggle(m.key) },
                            badge = badgeFor?.invoke(m),
                        )
                    }
                }
            }
        }
        FastScroller(
            state = state,
            labelAt = { idx ->
                val i = idx - topCount
                when {
                    i < 0 || i >= entries.size -> null
                    grouped -> headerLabels[i]
                    else -> (entries[i] as? CellEntry)?.let { Fmt.dayLabel(it.media.date) }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 8.dp,
                ),
        )
    }
}

@Composable
private fun DayHeader(label: String, selecting: Boolean, allSelected: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (selecting) {
            Icon(
                if (allSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = if (allSelected) "Deselect day" else "Select day",
                tint = if (allSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggle,
                    ),
            )
        }
    }
}

/** Two-finger pinch on the grid: spread = bigger photos (fewer columns), pinch = more columns. */
private fun Modifier.pinchColumns(columns: Int, onChange: (Int) -> Unit): Modifier =
    this.pointerInput(columns) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var acc = 1f
            var done = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    acc *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                    if (!done && acc > 1.25f) {
                        done = true
                        onChange(columns - 1)
                    } else if (!done && acc < 0.8f) {
                        done = true
                        onChange(columns + 1)
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }

@Composable
private fun FastScroller(
    state: LazyGridState,
    labelAt: (Int) -> String?,
    modifier: Modifier = Modifier,
) {
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    if (total < 120 || visible == 0) return

    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var show by remember { mutableStateOf(false) }
    val active = state.isScrollInProgress || dragging
    LaunchedEffect(active) {
        if (active) show = true else {
            delay(1500)
            show = false
        }
    }
    val alpha by animateFloatAsState(if (show) 1f else 0f, label = "fastScroll")
    val density = LocalDensity.current

    BoxWithConstraints(modifier) {
        val trackPx = constraints.maxHeight.toFloat()
        val thumbPx = with(density) { 46.dp.toPx() }
        val range = (trackPx - thumbPx).coerceAtLeast(1f)
        val scrollFraction =
            (state.firstVisibleItemIndex.toFloat() / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)
        val currentFraction by rememberUpdatedState(scrollFraction)
        val fraction = if (dragging) dragFraction else scrollFraction
        val y = fraction * range

        if (alpha > 0.01f) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, y.roundToInt()) }
                    .alpha(alpha),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dragging) {
                    val label = labelAt(state.firstVisibleItemIndex)
                    if (label != null) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 4.dp,
                        ) {
                            Text(
                                label,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .size(width = 30.dp, height = 46.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(15.dp))
                        .pointerInput(total, range) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragging = true
                                    dragFraction = currentFraction
                                },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { change, dy ->
                                change.consume()
                                dragFraction = (dragFraction + dy / range).coerceIn(0f, 1f)
                                val target = (dragFraction * (total - 1)).roundToInt()
                                scope.launch { state.scrollToItem(target) }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.UnfoldMore,
                        contentDescription = "Fast scroll",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

