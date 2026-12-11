package com.spacebachao.app.ui

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FilterNone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spacebachao.app.AppViewModel
import com.spacebachao.app.data.DupFile
import com.spacebachao.app.data.DupGroup
import com.spacebachao.app.data.Duplicates
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette

/**
 * Duplicate photos and videos. The oldest copy of each set is kept; the extra copies (all pre-selected, tap to
 * change) go to the gallery's trash in one go, where they stay for 30 days and can be restored.
 */
@Composable
fun DuplicatesScreen(vm: AppViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val insets = WindowInsets.systemBars.asPaddingValues()

    var groups by remember { mutableStateOf<List<DupGroup>?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var remove by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var scanRun by remember { mutableIntStateOf(0) }
    var pending by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(scanRun) {
        groups = null
        progress = 0f
        val found = Duplicates.find(context) { progress = it }
        groups = found
        remove = found.flatMap { g -> g.files.drop(1).map { it.id } }.toSet()
    }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val gone = pending
            groups = groups?.mapNotNull { g ->
                val left = g.files.filter { it.id !in gone }
                if (left.size >= 2) DupGroup(left) else null
            }
            remove = remove - gone
            vm.refresh()
        }
        pending = emptySet()
    }

    val list = groups
    val selectedFiles = list.orEmpty().flatMap { it.files }.filter { it.id in remove }
    val selectedBytes = selectedFiles.sumOf { it.size }
    val canTrash = Build.VERSION.SDK_INT >= 30

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = insets.calculateTopPadding() + 4.dp,
            bottom = insets.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { LargeTitle("Duplicates", onBack = onBack) }

        when {
            list == null -> item {
                GlassCard {
                    Text("Looking for copies…", style = MaterialTheme.typography.titleMedium, color = p.label)
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = p.gradB,
                        trackColor = p.track,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Files are compared on your phone. Nothing is changed until you say so.",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.secondary,
                    )
                }
            }
            list.isEmpty() -> item {
                GlassCard {
                    Text("No duplicates found", style = MaterialTheme.typography.titleMedium, color = p.label)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "There are no exact copies of your photos or videos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.secondary,
                    )
                }
            }
            else -> {
                item {
                    GlassCard(strong = true, shape = RoundedCornerShape(30.dp), padding = PaddingValues(22.dp)) {
                        Caps("Space you can free")
                        Text(selectedBytes.readableSize(), style = MaterialTheme.typography.displayMedium, color = p.label)
                        Text(
                            "${selectedFiles.size} extra copies in ${list.size} sets",
                            style = MaterialTheme.typography.titleMedium,
                            color = p.secondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "The oldest copy of each set is kept. Tap a picture to keep or remove it. " +
                                "Removed copies go to your gallery's trash for 30 days.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.secondary,
                        )
                        Spacer(Modifier.height(16.dp))
                        if (canTrash) {
                            GlossyButton(
                                "Remove ${selectedFiles.size} copies",
                                {
                                    if (Build.VERSION.SDK_INT >= 30 && selectedFiles.isNotEmpty()) {
                                        runCatching {
                                            val pi = MediaStore.createTrashRequest(context.contentResolver, selectedFiles.map { it.uri }, true)
                                            pending = selectedFiles.map { it.id }.toSet()
                                            trashLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                                        }
                                    }
                                },
                                Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                "Removing copies from here needs Android 11 or newer. You can delete them in your gallery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = p.orange,
                            )
                        }
                    }
                }
                items(list, key = { g -> g.files.first().id }) { g ->
                    GroupCard(g, remove) { f ->
                        remove = when {
                            f.id in remove -> remove - f.id
                            // keep at least one copy of every set
                            g.files.count { it.id !in remove } > 1 -> remove + f.id
                            else -> remove
                        }
                    }
                }
                item {
                    Text(
                        "Scan again",
                        style = MaterialTheme.typography.titleSmall,
                        color = p.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { scanRun++ }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupCard(g: DupGroup, remove: Set<Long>, onToggle: (DupFile) -> Unit) {
    val p = LocalPalette.current
    val first = g.files.first()
    Column(
        Modifier
            .fillMaxWidth()
            .glass(p, RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.FilterNone, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "${g.files.size} copies · ${first.size.readableSize()} each",
                style = MaterialTheme.typography.titleSmall,
                color = p.label,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(g.files, key = { it.id }) { f ->
                val removing = f.id in remove
                Column(Modifier.width(96.dp)) {
                    Box(
                        Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.track)
                            .border(2.dp, if (removing) p.red else p.green, RoundedCornerShape(16.dp))
                            .clickable { onToggle(f) },
                    ) {
                        Thumbnail(f.uri, Modifier.fillMaxSize())
                        Row(
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(if (removing) p.red else p.green)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (removing) Icons.Filled.Close else Icons.Filled.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (removing) "Remove" else "Keep",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        (f.folder ?: "").trimEnd('/').substringAfterLast('/').ifEmpty { f.name },
                        style = MaterialTheme.typography.labelSmall,
                        color = p.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
