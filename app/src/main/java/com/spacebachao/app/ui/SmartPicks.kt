package com.spacebachao.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spacebachao.app.UiState
import com.spacebachao.app.data.Kind
import com.spacebachao.app.data.MediaFile
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette

/** A ready-made group of files that usually frees a lot of space. */
class SmartPick(val id: String, val title: String, val icon: ImageVector, val files: List<MediaFile>, val tab: Kind) {
    val bytes: Long = files.sumOf { it.size }
}

private const val BIG_VIDEO_BYTES = 50_000_000L
private const val YEAR_MS = 365L * 24 * 60 * 60 * 1000

/** Groups built from files that aren't compressed yet. Empty groups are left out. */
fun smartPicks(state: UiState, nowMs: Long = System.currentTimeMillis()): List<SmartPick> {
    fun MediaFile.inFolder(word: String) = (relativePath ?: "").contains(word, ignoreCase = true)
    val picks = listOf(
        SmartPick(
            "big", "Big videos", Icons.Outlined.VideoLibrary,
            state.videos.filter { it.size >= BIG_VIDEO_BYTES }.sortedByDescending { it.size }, Kind.VIDEO,
        ),
        SmartPick(
            "shots", "Screenshots", Icons.Outlined.Screenshot,
            state.images.filter { it.inFolder("screenshot") || it.name.startsWith("Screenshot", ignoreCase = true) },
            Kind.IMAGE,
        ),
        SmartPick(
            "whatsapp", "WhatsApp media", Icons.Outlined.Chat,
            (state.images + state.videos).filter { it.inFolder("whatsapp") }, Kind.IMAGE,
        ),
        SmartPick(
            "old", "Photos over a year old", Icons.Outlined.History,
            state.images.filter { it.dateTakenMs in 1 until nowMs - YEAR_MS }, Kind.IMAGE,
        ),
    )
    return picks.filter { it.files.isNotEmpty() }
}

/** Home row: Duplicates + smart picks. Tapping a pick selects its files (biggest first, up to the batch limit). */
@Composable
fun SmartPicksRow(state: UiState, onPick: (SmartPick) -> Unit, onDuplicates: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val picks = remember(state.images, state.videos) { smartPicks(state) }
    Column(modifier) {
        Text("Smart picks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = p.label)
        Text("One tap to select what frees the most space", style = MaterialTheme.typography.bodySmall, color = p.secondary)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 4.dp)) {
            item(key = "dups") {
                PickCard(Icons.Outlined.FilterNone, "Duplicates", "Find exact copies", null, onDuplicates)
            }
            items(picks, key = { it.id }) { pick ->
                PickCard(
                    pick.icon,
                    pick.title,
                    "${pick.files.size} files",
                    pick.bytes.readableSize(),
                ) { onPick(pick) }
            }
        }
    }
}

@Composable
private fun PickCard(icon: ImageVector, title: String, sub: String, size: String?, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .width(142.dp)
            .glass(p, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(p.brand)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = p.label, maxLines = 1)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = p.secondary, maxLines = 1)
        Text(
            size ?: "Scan",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (size != null) p.label else p.accent,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
