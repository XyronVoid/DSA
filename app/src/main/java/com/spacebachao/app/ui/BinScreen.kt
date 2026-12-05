package com.spacebachao.app.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.ThumbnailUtils
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spacebachao.app.AppViewModel
import com.spacebachao.app.UiState
import com.spacebachao.app.data.BinEntry
import com.spacebachao.app.data.Kind
import com.spacebachao.app.formatDuration
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

@Composable
fun BinScreen(state: UiState, vm: AppViewModel, onBack: () -> Unit) {
    val p = LocalPalette.current
    var confirmAll by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<BinEntry?>(null) }
    var preview by remember { mutableStateOf<BinEntry?>(null) }
    val keepDays = if (state.effectiveBinDays > 0) state.effectiveBinDays else 7
    val insets = WindowInsets.systemBars.asPaddingValues()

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
        item { LargeTitle("Bin", onBack = onBack) }

        if (state.binEntries.isEmpty()) {
            item {
                GlassCard {
                    Text("The Bin is empty", style = MaterialTheme.typography.titleMedium, color = p.label)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Originals appear here after you compress in Replace mode. You can preview them, " +
                            "restore them, or free up their space.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.secondary,
                    )
                }
            }
        } else {
            item {
                GlassCard(strong = true, shape = RoundedCornerShape(30.dp), padding = PaddingValues(22.dp)) {
                    Caps("Space you can free")
                    Text(state.binSize.readableSize(), style = MaterialTheme.typography.displayMedium, color = p.label)
                    Text(
                        "${state.binEntries.size} originals waiting",
                        style = MaterialTheme.typography.titleMedium,
                        color = p.secondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap a file to preview it. Deleted automatically after $keepDays days.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = p.secondary,
                    )
                    Spacer(Modifier.height(16.dp))
                    GlossyButton(
                        "Free up ${state.binSize.readableSize()}",
                        { confirmAll = true },
                        Modifier.fillMaxWidth(),
                        icon = Icons.Outlined.CleaningServices,
                    )
                }
            }
            items(state.binEntries, key = { it.id }) { entry ->
                BinRow(
                    entry,
                    keepDays,
                    onOpen = { preview = entry },
                    onRestore = { vm.restore(entry) },
                    onDelete = { confirmOne = entry },
                )
            }
        }
    }

    if (confirmAll) {
        ConfirmDialog(
            title = "Free up ${state.binSize.readableSize()}?",
            text = "The ${state.binEntries.size} originals in the Bin will be deleted forever. " +
                "Your compressed files stay in your gallery.",
            confirmLabel = "Free up",
            onConfirm = { vm.emptyBin() },
            onDismiss = { confirmAll = false },
        )
    }
    confirmOne?.let { e ->
        ConfirmDialog(
            title = "Delete this original?",
            text = "The original of ${e.name} will be deleted forever. The compressed file stays in your gallery.",
            confirmLabel = "Delete",
            onConfirm = { vm.deleteFromBin(e) },
            onDismiss = { confirmOne = null },
        )
    }
    preview?.let { e ->
        BinPreview(
            entry = e,
            onClose = { preview = null },
            onRestore = {
                preview = null
                vm.restore(e)
            },
            onDelete = {
                preview = null
                confirmOne = e
            },
        )
    }
}

@Composable
private fun BinRow(entry: BinEntry, keepDays: Int, onOpen: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    val p = LocalPalette.current
    val ageDays = ((System.currentTimeMillis() - entry.createdAt) / (24L * 60 * 60 * 1000)).toInt()
    val left = (keepDays - ageDays).coerceAtLeast(0)
    Row(
        Modifier
            .fillMaxWidth()
            .glass(p, RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(p.track),
            contentAlignment = Alignment.Center,
        ) {
            BinThumb(entry, Modifier.fillMaxSize())
            if (entry.kind == Kind.VIDEO) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(2.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                color = p.label,
            )
            Text(
                "${entry.originalSize.readableSize()} → ${entry.compressedSize.readableSize()} · $left days left",
                style = MaterialTheme.typography.bodySmall,
                color = p.secondary,
            )
        }
        Icon(
            Icons.Filled.Restore,
            contentDescription = "Restore",
            tint = p.accent,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onRestore)
                .padding(8.dp)
                .size(22.dp),
        )
        Icon(
            Icons.Filled.DeleteForever,
            contentDescription = "Delete",
            tint = p.red,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onDelete)
                .padding(8.dp)
                .size(22.dp),
        )
    }
}

// ---------- Pictures of Bin files ----------

private object BinThumbs {
    val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
}

/** Decodes a Bin file (photo, video frame or first PDF page) to fit within maxSide pixels. */
private fun decodeBinFile(entry: BinEntry, maxSide: Int): Bitmap? = runCatching {
    val file = File(entry.binPath)
    when (entry.kind) {
        Kind.IMAGE -> ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
            val long = max(info.size.width, info.size.height)
            if (long > maxSide) {
                val s = maxSide.toFloat() / long
                decoder.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        Kind.VIDEO -> ThumbnailUtils.createVideoThumbnail(file, Size(maxSide, maxSide), null)
        Kind.PDF -> ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                r.openPage(0).use { page ->
                    val s = maxSide.toFloat() / max(page.width, page.height)
                    val bmp = Bitmap.createBitmap(
                        (page.width * s).toInt().coerceAtLeast(1),
                        (page.height * s).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                    bmp.eraseColor(AndroidColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }
}.getOrNull()

@Composable
private fun BinThumb(entry: BinEntry, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = BinThumbs.cache.get(entry.id), entry.id) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { decodeBinFile(entry, 200)?.also { BinThumbs.cache.put(entry.id, it) } }
        }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    } else {
        Icon(kindIcon(entry.kind), contentDescription = null, tint = LocalPalette.current.accent)
    }
}

// ---------- Full-screen preview ----------

@Composable
private fun BinPreview(entry: BinEntry, onClose: () -> Unit, onRestore: () -> Unit, onDelete: () -> Unit) {
    val p = LocalPalette.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            when (entry.kind) {
                Kind.VIDEO -> VideoPlayer(entry.binPath, Modifier.fillMaxSize())
                else -> ZoomImage(entry, Modifier.fillMaxSize())
            }
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(Icons.Filled.Close, "Close", onClose)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "Original ${entry.originalSize.readableSize()} · now ${entry.compressedSize.readableSize()} in your gallery",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassButton("Delete", onDelete, Modifier.weight(1f), textColor = p.red)
                    GlossyButton("Restore original", onRestore, Modifier.weight(1.4f), height = 52.dp)
                }
            }
        }
    }
}

/** Photo (or first PDF page) with pinch to zoom and double-tap to reset. */
@Composable
private fun ZoomImage(entry: BinEntry, modifier: Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, entry.id) {
        value = withContext(Dispatchers.IO) { decodeBinFile(entry, 2400) }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp == null) {
            CircularProgressIndicator(color = Color.White)
        } else {
            Image(
                bmp.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        }
    }
}

/** Plays the original video from the Bin: tap to play or pause, slider to jump. */
@Composable
private fun VideoPlayer(path: String, modifier: Modifier) {
    val p = LocalPalette.current
    var view by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var duration by remember { mutableIntStateOf(0) }

    LaunchedEffect(view) {
        while (true) {
            view?.let { v ->
                position = v.currentPosition
                if (v.duration > 0) duration = v.duration
                playing = v.isPlaying
            }
            delay(250)
        }
    }
    DisposableEffect(Unit) {
        onDispose { view?.stopPlayback() }
    }

    Box(
        modifier.clickable {
            view?.let { v -> if (v.isPlaying) v.pause() else v.start() }
        },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoPath(path)
                    setOnPreparedListener { mp ->
                        duration = mp.duration
                        start()
                    }
                    setOnCompletionListener { playing = false }
                    view = this
                }
            },
            modifier = Modifier.align(Alignment.Center),
        )
        if (!playing) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Play",
                tint = Color.White,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(12.dp),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 84.dp)
        ) {
            Slider(
                value = if (duration > 0) position.toFloat() / duration else 0f,
                onValueChange = { f -> view?.seekTo((f * duration).toInt()) },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = p.gradB,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                ),
            )
            Row {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "${formatDuration(position.toLong())} / ${formatDuration(duration.toLong())}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
