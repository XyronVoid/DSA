package com.spacebachao.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** What "Compare" shows: the original and the compressed version of one photo. */
data class CompareItem(val name: String, val beforeRef: String, val afterRef: String, val beforeSize: Long, val afterSize: Long)

/** Reads a photo for the compare view: a content uri or a file path (Bin copy), at most [maxSide] pixels. */
private fun loadPreview(context: Context, ref: String, maxSide: Int): ImageBitmap? = runCatching {
    val source = if (ref.startsWith("content://") || ref.startsWith("file://")) {
        ImageDecoder.createSource(context.contentResolver, Uri.parse(ref))
    } else {
        ImageDecoder.createSource(File(ref))
    }
    val bmp: Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        val scale = maxSide.toFloat() / maxOf(w, h)
        if (scale < 1f) decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    bmp.asImageBitmap()
}.getOrNull()

/**
 * Before / after: both versions on top of each other, the compressed one shown right of a divider that can be
 * dragged. Pinch or double-tap to zoom in (both move together), so the detail can be checked closely.
 */
@Composable
fun CompareDialog(item: CompareItem, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    var after by remember { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(item) {
        val (b, a) = withContext(Dispatchers.IO) {
            loadPreview(context, item.beforeRef, 2048) to loadPreview(context, item.afterRef, 2048)
        }
        before = b
        after = a
        failed = b == null || a == null
    }
    var split by remember { mutableFloatStateOf(0.5f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding(),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val pct = if (item.beforeSize > 0) ((1.0 - item.afterSize.toDouble() / item.beforeSize) * 100).roundToInt() else 0
                    Text(
                        "${item.beforeSize.readableSize()} → ${item.afterSize.readableSize()} · $pct% smaller",
                        style = MaterialTheme.typography.bodySmall,
                        color = p.green,
                    )
                }
                GlassIconButton(Icons.Filled.Close, "Close", onDismiss)
            }
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
            ) {
                val widthPx = constraints.maxWidth.toFloat()
                val b = before
                val a = after
                when {
                    failed -> Text(
                        "This photo can't be shown here.",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    b == null || a == null -> CircularProgressIndicator(color = p.accent, modifier = Modifier.align(Alignment.Center))
                    else -> {
                        // Both photos, zoomed and moved together
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTransformGestures { _, gesturePan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 6f)
                                        pan = if (scale <= 1f) Offset.Zero else pan + gesturePan
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures(onDoubleTap = {
                                        if (scale > 1f) {
                                            scale = 1f
                                            pan = Offset.Zero
                                        } else {
                                            scale = 2.5f
                                        }
                                    })
                                },
                        ) {
                            val layer = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = pan.x
                                    translationY = pan.y
                                }
                            Image(b, contentDescription = "Original", contentScale = ContentScale.Fit, modifier = layer)
                            Image(
                                a,
                                contentDescription = "Compressed",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    // Only the part right of the divider (in screen space) shows the compressed photo
                                    .drawWithContent {
                                        clipRect(left = split * size.width) { this@drawWithContent.drawContent() }
                                    }
                                    .then(layer),
                            )
                        }
                        // Divider with a handle; drag it left and right
                        val density = LocalDensity.current
                        val handleWidth = 56.dp
                        val x = split * widthPx
                        Box(
                            Modifier
                                .offset { IntOffset((x - with(density) { handleWidth.toPx() } / 2).roundToInt(), 0) }
                                .width(handleWidth)
                                .fillMaxHeight()
                                .pointerInput(widthPx) {
                                    detectHorizontalDragGestures { change, dx ->
                                        change.consume()
                                        split = (split + dx / widthPx).coerceIn(0.02f, 0.98f)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .background(Color.White.copy(alpha = 0.9f))
                            )
                            Row(
                                Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .border(2.dp, p.gradB, CircleShape),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, tint = Color(0xFF1B1E3A), modifier = Modifier.size(18.dp))
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0xFF1B1E3A), modifier = Modifier.size(18.dp))
                            }
                        }
                        Label("Before", Modifier.align(Alignment.TopStart).padding(12.dp))
                        Label("After", Modifier.align(Alignment.TopEnd).padding(12.dp))
                    }
                }
            }
            Text(
                "Drag the line to compare · pinch or double-tap to zoom",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
