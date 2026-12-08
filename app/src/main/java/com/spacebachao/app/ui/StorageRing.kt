package com.spacebachao.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacebachao.app.UiState
import com.spacebachao.app.data.StorageBreakdown
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette

/** One part of the storage circle. */
private class Slice(val key: String, val label: String, val bytes: Long, val color: Color)

/**
 * Storage card. Page 1 is the simple view (used, free, bar). Swipe left for page 2: a circle with what fills
 * the phone; tapping a row there explains it. "Saved so far" and "In Bin" stay under both pages.
 */
@Composable
fun StorageCard(state: UiState, onFreeUpBin: (() -> Unit)?) {
    val p = LocalPalette.current
    val pager = rememberPagerState(pageCount = { 2 })
    var open by remember { mutableStateOf<String?>(null) }

    val storage = state.storage
    val total = (storage?.total ?: state.storageTotal).coerceAtLeast(1L)
    val free = (storage?.free ?: state.storageFree).coerceIn(0L, total)
    val used = total - free
    val photos = state.photosBytes.coerceIn(0L, used)
    val videos = state.videosBytes.coerceIn(0L, used - photos)
    val parts = buildList {
        add(Slice("photos", "Photos", photos, p.gradA))
        add(Slice("videos", "Videos", videos, p.gradC))
        if (storage != null) {
            add(Slice("system", "System", storage.system, p.orange))
            add(Slice("other", "Apps & other", storage.other, p.tertiary))
        } else {
            add(Slice("other", "Apps & other", (used - photos - videos).coerceAtLeast(0), p.tertiary))
        }
    }

    GlassCard(shape = RoundedCornerShape(26.dp), padding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 18.dp)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp),
        ) { page ->
            if (page == 0) {
                SimplePage(used, free, total, parts)
            } else {
                CirclePage(used, free, total, parts) { open = it }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            repeat(2) { i ->
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = if (pager.currentPage == i) 18.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (pager.currentPage == i) p.gradB else p.track)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (pager.currentPage == 0) "Swipe for details" else "Tap a row to learn more",
                style = MaterialTheme.typography.labelSmall,
                color = p.tertiary,
            )
        }
        Spacer(Modifier.height(14.dp))
        Hairline()
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Caps("Saved so far")
                Text(state.totalSaved.readableSize(), style = MaterialTheme.typography.titleLarge, color = p.green)
            }
            Column(horizontalAlignment = Alignment.End) {
                Caps("In Bin")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.binSize.readableSize(), style = MaterialTheme.typography.titleLarge, color = p.orange)
                    if (onFreeUpBin != null && state.binSize > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Free up",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = p.label,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.orange.copy(alpha = 0.22f))
                                .clickable(onClick = onFreeUpBin)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        SecureLine()
    }

    open?.let { key -> Details(key, free, parts, storage) { open = null } }
}

/** Page 1: the familiar view, used and free with one bar. */
@Composable
private fun SimplePage(used: Long, free: Long, total: Long, parts: List<Slice>) {
    val p = LocalPalette.current
    val usedPct = (used * 100 / total).toInt()
    Column(Modifier.fillMaxSize()) {
        Row {
            Column(Modifier.weight(1f)) {
                Caps("Used")
                Text(used.readableSize(), style = MaterialTheme.typography.headlineLarge, color = p.label)
                Text("$usedPct% full", style = MaterialTheme.typography.bodySmall, color = p.secondary)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Caps("Free")
                GradientText(free.readableSize(), MaterialTheme.typography.headlineLarge)
                Text("of ${total.readableSize()}", style = MaterialTheme.typography.bodySmall, color = p.secondary)
            }
        }
        Spacer(Modifier.height(16.dp))
        SegmentBar(parts.map { it.bytes.toFloat() / total to it.color })
        Spacer(Modifier.height(12.dp))
        Row {
            parts.take(3).forEach { s -> MiniLegend(s.label, s.bytes, s.color, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun MiniLegend(label: String, bytes: Long, color: Color, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = p.secondary, maxLines = 1)
        }
        Text(
            bytes.readableSize(),
            style = MaterialTheme.typography.labelLarge,
            color = p.label,
            maxLines = 1,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

/** Page 2: a donut of what fills the phone, with a list next to it. */
@Composable
private fun CirclePage(used: Long, free: Long, total: Long, parts: List<Slice>, onOpen: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Donut(used, total, parts, 132.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            parts.forEach { s -> LegendRow(s.label, s.bytes, s.color) { onOpen(s.key) } }
            LegendRow("Free", free, p.track) { onOpen("free") }
        }
    }
}

/** Plain donut: flat ends and thin gaps, so even small parts read as slices (no dots). */
@Composable
private fun Donut(used: Long, total: Long, parts: List<Slice>, size: Dp) {
    val p = LocalPalette.current
    val usedPct = (used * 100 / total).toInt()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = 16.dp.toPx()
            val r = (this.size.minDimension - sw) / 2
            val topLeft = Offset(center.x - r, center.y - r)
            val arc = Size(r * 2, r * 2)
            drawCircle(p.track, r, center, style = Stroke(sw))
            var start = -90f
            for (s in parts) {
                if (s.bytes <= 0) continue
                val sweep = (360f * s.bytes / total).coerceAtLeast(2.5f)
                drawArc(
                    s.color, start, (sweep - 1.2f).coerceAtLeast(1.3f), false, topLeft, arc,
                    style = Stroke(sw, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(used.readableSize(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = p.label)
            Text("$usedPct% full", style = MaterialTheme.typography.labelSmall, color = p.secondary)
        }
    }
}

@Composable
private fun LegendRow(label: String, bytes: Long, color: Color, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = p.secondary, maxLines = 1, modifier = Modifier.weight(1f))
        Text(bytes.readableSize(), style = MaterialTheme.typography.labelLarge, color = p.label, maxLines = 1)
    }
}

/** Explains one part of the circle, in plain words, and what (if anything) can be freed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Details(key: String, free: Long, parts: List<Slice>, s: StorageBreakdown?, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val slice = parts.firstOrNull { it.key == key }
    val title = slice?.label ?: "Free space"
    val bytes = slice?.bytes ?: free
    val lines: List<Pair<String, String?>> = when (key) {
        "photos" -> listOf(
            "Every photo in your gallery, including WhatsApp and screenshots." to null,
            "Compress them on the Photos tab: same look, a fraction of the size." to null,
        )
        "videos" -> listOf(
            "Every video in your gallery. Videos are usually the biggest files on a phone." to null,
            "Compress them on the Videos tab: same resolution, much smaller." to null,
        )
        "system" -> listOf(
            "Android itself and the apps that came with your phone." to null,
            "It is needed to run the phone and can't be freed. Most phones use 10–25 GB for this." to null,
        )
        "other" -> listOf(
            "Your apps and their data (chats, offline songs and maps), music, documents, downloads and temporary files." to null,
            "Gallery trash" to (s?.trash ?: 0L).readableSize(),
            "Deleted photos and videos wait in the gallery's trash for up to 30 days, then go for good." to null,
            "Big PDFs can be compressed on the PDFs tab. App caches can be cleared in Settings › Apps." to null,
        )
        else -> listOf(
            "Space you can still use for new photos, videos and apps." to null,
            "Keeping at least 10% free keeps the phone fast." to null,
        )
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = p.card2) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(slice?.color ?: p.track)
                )
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, color = p.label, modifier = Modifier.weight(1f))
                Text(bytes.readableSize(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = p.label)
            }
            Spacer(Modifier.height(14.dp))
            lines.forEach { (text, value) ->
                if (value != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.card)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.label, modifier = Modifier.weight(1f))
                        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = p.label)
                    }
                } else {
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = p.secondary, modifier = Modifier.padding(vertical = 4.dp))
                }
            }
            Text(
                "Sizes are read on your phone and never leave it.",
                style = MaterialTheme.typography.labelSmall,
                color = p.tertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
        }
    }
}
