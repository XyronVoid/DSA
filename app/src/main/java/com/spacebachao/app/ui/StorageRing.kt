package com.spacebachao.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacebachao.app.data.StorageBreakdown
import com.spacebachao.app.data.StorageInfo
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import kotlin.math.PI

/** One slice of the storage ring. */
private class Slice(val key: String, val label: String, val bytes: Long, val color: Color)

private fun slices(s: StorageBreakdown, colors: RingColors): List<Slice> = buildList {
    add(Slice("photos", "Photos", s.photos, colors.photos))
    add(Slice("videos", "Videos", s.videos, colors.videos))
    if (s.apps != null) add(Slice("apps", "Apps", s.apps, colors.apps))
    if (s.files != null) add(Slice("files", "Docs & audio", s.files, colors.files))
    add(Slice("system", "System", s.system, colors.system))
    add(Slice("other", if (s.hasUsageAccess) "Other" else "Apps & other", s.other, colors.other))
}

private class RingColors(val photos: Color, val videos: Color, val apps: Color, val files: Color, val system: Color, val other: Color)

/**
 * Android 16 style storage ring: rounded segments with small gaps, the phone's used space in the middle,
 * a legend next to it. Tapping a row explains what is in it (and what can be freed).
 */
@Composable
fun StorageRingCard(storage: StorageBreakdown, onFreeUpBin: (() -> Unit)?, binSize: Long, totalSaved: Long) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val colors = RingColors(
        photos = p.gradA,
        videos = p.gradC,
        apps = p.gradB,
        files = p.green,
        system = p.orange,
        other = p.tertiary,
    )
    val parts = slices(storage, colors)
    var open by remember { mutableStateOf<String?>(null) }
    val allowUsage = usageAccessOpener()

    GlassCard(shape = RoundedCornerShape(28.dp), padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ring(storage, parts, 148.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                parts.forEach { s -> LegendRow(s.label, s.bytes, s.color) { open = s.key } }
                LegendRow("Free", storage.free, p.tertiary.copy(alpha = 0.35f)) { open = "free" }
            }
        }
        if (!storage.hasUsageAccess) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.gradB.copy(alpha = 0.12f))
                    .clickable(onClick = allowUsage)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("See how much your apps take", style = MaterialTheme.typography.titleSmall, color = p.label)
                    Text(
                        "Turn on Usage access for Storage Compressor. Only sizes are read, on your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.secondary,
                    )
                }
                Text("Allow", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = p.accent)
            }
        }
        Spacer(Modifier.height(14.dp))
        Hairline()
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Caps("Saved so far")
                Text(totalSaved.readableSize(), style = MaterialTheme.typography.titleLarge, color = p.green)
            }
            Column(horizontalAlignment = Alignment.End) {
                Caps("In Bin")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(binSize.readableSize(), style = MaterialTheme.typography.titleLarge, color = p.orange)
                    if (onFreeUpBin != null && binSize > 0) {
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
        Spacer(Modifier.height(12.dp))
        SecureLine()
    }

    open?.let { key -> RingDetails(key, storage, parts, allowUsage) { open = null } }
}

@Composable
private fun Ring(storage: StorageBreakdown, parts: List<Slice>, size: Dp) {
    val p = LocalPalette.current
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900)) }
    val total = storage.total.coerceAtLeast(1L)
    val usedPct = (storage.used * 100 / total).toInt()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = 16.dp.toPx()
            val r = (this.size.minDimension - sw) / 2
            val topLeft = Offset(center.x - r, center.y - r)
            val arc = Size(r * 2, r * 2)
            drawCircle(p.track, r, center, style = Stroke(sw))
            // Gap between segments (degrees) plus room for the round caps
            val cap = (sw / 2) / r * (180f / PI.toFloat())
            val gap = 3f
            var start = -90f
            val visible = parts.filter { it.bytes > 0 }
            for (s in visible) {
                val sweep = 360f * s.bytes / total * grow.value
                val inner = sweep - gap - cap * 2
                if (inner > 0.5f) {
                    drawArc(
                        s.color, start + gap / 2 + cap, inner, false, topLeft, arc,
                        style = Stroke(sw, cap = StrokeCap.Round),
                    )
                } else if (sweep > 0.4f) {
                    // Too small for an arc: a dot
                    val mid = Math.toRadians((start + sweep / 2).toDouble())
                    drawCircle(
                        s.color, sw / 2.6f,
                        Offset(center.x + r * kotlin.math.cos(mid).toFloat(), center.y + r * kotlin.math.sin(mid).toFloat()),
                    )
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(storage.used.readableSize(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = p.label)
            Text("of ${storage.total.readableSize()}", style = MaterialTheme.typography.labelMedium, color = p.secondary)
            Text("$usedPct% full", style = MaterialTheme.typography.labelSmall, color = p.tertiary)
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
            .padding(vertical = 3.dp, horizontal = 4.dp),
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

/** Explains one part of the ring, in plain words, and what (if anything) can be freed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RingDetails(key: String, s: StorageBreakdown, parts: List<Slice>, onAllow: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val slice = parts.firstOrNull { it.key == key }
    val title = slice?.label ?: "Free space"
    val bytes = slice?.bytes ?: s.free
    val lines: List<Pair<String, String?>> = when (key) {
        "photos" -> listOf(
            "Every photo in your gallery, including WhatsApp and screenshots." to null,
            "Compress them on the Photos tab: same look, a fraction of the size." to null,
        )
        "videos" -> listOf(
            "Every video in your gallery. Videos are usually the biggest files on a phone." to null,
            "Compress them on the Videos tab: same resolution, much smaller." to null,
        )
        "apps" -> listOf(
            "Apps you installed and the data they keep: chats, offline maps and songs, downloads inside apps." to null,
            "Cache" to s.appCache?.readableSize(),
            "Cache is temporary. You can clear it per app in Settings › Apps › (app) › Storage." to null,
        )
        "files" -> listOf(
            "Music, voice notes, documents, downloads and other files that aren't photos or videos." to null,
            "Big PDFs can be compressed on the PDFs tab." to null,
        )
        "system" -> listOf(
            "Android itself and the apps that came with your phone." to null,
            "It is needed to run the phone and can't be freed. Most phones use 10–25 GB for this." to null,
        )
        "other" -> if (s.hasUsageAccess) {
            listOf(
                "Space Android doesn't put in any group above." to null,
                "Gallery trash" to s.trash.readableSize(),
                "Deleted photos and videos wait in the gallery's trash for up to 30 days, then go for good." to null,
                "Temporary and hidden files, app updates waiting to install, and space Android keeps free so it can update itself." to null,
            )
        } else {
            listOf(
                "Your apps and their data, music, documents, downloads, temporary files and the gallery's trash." to null,
                "Gallery trash" to s.trash.readableSize(),
                "Turn on Usage access to see apps separately." to null,
            )
        }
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
            if ((key == "other" || key == "apps") && !s.hasUsageAccess) {
                Spacer(Modifier.height(12.dp))
                GlossyButton("Allow Usage access", onAllow, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(4.dp))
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

/**
 * Returns what to do when the user taps "Allow" for app sizes. Apps installed from a file (not Google Play) on
 * Android 13+ first need "Allow restricted settings" in their App info page, so a short how-to is shown.
 */
@Composable
fun usageAccessOpener(): () -> Unit {
    val p = LocalPalette.current
    val context = LocalContext.current
    var help by remember { mutableStateOf(false) }
    if (help) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { help = false },
            containerColor = p.card2,
            title = { Text("Allow app sizes", color = p.label) },
            text = {
                Column {
                    Text(
                        "Android blocks this switch for apps installed from a file instead of Google Play. Two quick steps:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.secondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    HelpStep("1", "Tap Open app info. Tap ⋮ (top right), then Allow restricted settings, and confirm.")
                    Spacer(Modifier.height(8.dp))
                    HelpStep("2", "Come back, tap Open Usage access and turn on Storage Compressor.")
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "When the app comes from Google Play, this extra step isn't needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.tertiary,
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { StorageInfo.openUsageAccess(context) }) {
                    Text("Open Usage access", color = p.accent)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { StorageInfo.openAppInfo(context) }) {
                    Text("Open app info", color = p.accent)
                }
            },
        )
    }
    return {
        if (StorageInfo.needsRestrictedStep(context)) {
            help = true
        } else {
            StorageInfo.openUsageAccess(context)
        }
    }
}

@Composable
private fun HelpStep(n: String, text: String) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(p.gradB.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(n, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = p.label)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.label)
    }
}
