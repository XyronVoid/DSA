@file:OptIn(ExperimentalMaterial3Api::class)

package com.priyanshu.gallery.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.priyanshu.gallery.Fmt
import com.priyanshu.gallery.GalleryViewModel
import com.priyanshu.gallery.Intents
import com.priyanshu.gallery.data.HiddenItem
import com.priyanshu.gallery.data.Media
import com.priyanshu.gallery.data.Source
import com.priyanshu.gallery.data.Thumb
import com.priyanshu.gallery.findActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ======================================================================== shared viewer

@Composable
fun ViewerScaffold(
    count: Int,
    initialPage: Int,
    pageKey: (Int) -> Any,
    title: (Int) -> String,
    subtitle: (Int) -> String,
    onBack: () -> Unit,
    bottomActions: (Int) -> List<BarAction>,
    pageContent: @Composable (
        page: Int,
        active: Boolean,
        onTap: () -> Unit,
        onZoomChange: (Boolean) -> Unit,
        onPlayingChange: (Boolean) -> Unit,
    ) -> Unit,
    onPageSettled: (Int) -> Unit = {},
    topActions: @Composable RowScope.(Int) -> Unit = {},
) {
    if (count <= 0) {
        LaunchedEffect(Unit) { onBack() }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
        )
        return
    }
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, count - 1)) { count }
    var ui by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val current = pager.currentPage.coerceIn(0, count - 1)

    LaunchedEffect(pager.settledPage) {
        zoomed = false
        playing = false
        onPageSettled(pager.settledPage)
    }
    SystemBars(visible = ui)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pager,
            key = { pageKey(it) },
            beyondViewportPageCount = 1,
            userScrollEnabled = !zoomed,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxSize(),
        ) { p ->
            val active = p == pager.settledPage
            pageContent(
                p,
                active,
                { ui = !ui },
                { z -> if (active) zoomed = z },
                { pl -> if (active) playing = pl },
            )
        }

        AnimatedVisibility(
            visible = ui,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ViewerTopBar(title(current), subtitle(current), onBack) { topActions(current) }
        }

        AnimatedVisibility(
            visible = ui && !playing,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
            ) {
                ActionBar(
                    bottomActions(current),
                    container = Color.Transparent,
                    content = Color.White,
                    divider = false,
                )
            }
        }
    }
}

@Composable
private fun ViewerTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Row(
                Modifier
                    .statusBarsPadding()
                    .height(64.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(subtitle, color = Color.White.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1)
                    }
                }
                actions()
            }
        }
    }
}

/** Hides the status + navigation bars while the viewer UI is hidden (full screen photo). */
@Composable
fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(visible) {
        val c = WindowCompat.getInsetsController(activity.window, view)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { c.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

// ======================================================================== zoom

private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Pinch to zoom, double tap to zoom, drag to move around when zoomed. */
@Composable
fun ZoomableBox(
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    val zoomed = scale > 1.01f
    LaunchedEffect(zoomed) { onZoomChange(zoomed) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = (size.width * (s - 1f)) / 2f
        val maxY = (size.height * (s - 1f)) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        val startScale = scale
                        val startOffset = offset
                        val targetScale: Float
                        val targetOffset: Offset
                        if (scale > 1.01f) {
                            targetScale = 1f
                            targetOffset = Offset.Zero
                        } else {
                            targetScale = 2.6f
                            val c = tap - Offset(size.width / 2f, size.height / 2f)
                            targetOffset = clamp(c * (1f - targetScale), targetScale)
                        }
                        scope.launch {
                            animate(0f, 1f, animationSpec = tween(260)) { v, _ ->
                                scale = lerpF(startScale, targetScale, v)
                                offset = Offset(
                                    lerpF(startOffset.x, targetOffset.x, v),
                                    lerpF(startOffset.y, targetOffset.y, v),
                                )
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val newScale = (scale * zoom).coerceIn(1f, 8f)
                            val realZoom = newScale / scale
                            val c = if (centroid.isSpecified) {
                                centroid - Offset(size.width / 2f, size.height / 2f)
                            } else Offset.Zero
                            offset = clamp(c - (c - offset) * realZoom + pan, newScale)
                            scale = newScale
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale < 1.03f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            content = content,
        )
    }
}

@Composable
fun ZoomableImage(
    model: Any?,
    placeholderKey: String?,
    onTap: () -> Unit,
    onZoomChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val request = remember(model) {
        ImageRequest.Builder(context)
            .data(model)
            .size(4096)
            .apply { if (placeholderKey != null) placeholderMemoryCacheKey(placeholderKey) }
            .crossfade(120)
            .build()
    }
    ZoomableBox(onTap = onTap, onZoomChange = onZoomChange) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ======================================================================== video

@Composable
fun VideoPage(
    uri: Uri,
    thumb: Any?,
    active: Boolean,
    onTap: () -> Unit,
    onPlayingChange: (Boolean) -> Unit,
) {
    var playing by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active) playing = false }
    LaunchedEffect(playing) { onPlayingChange(playing) }

    if (playing && active) {
        VideoPlayer(
            uri,
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        )
    } else {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                ),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = thumb,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .size(76.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .clickable { playing = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PlayArrow, "Play", tint = Color.White, modifier = Modifier.size(46.dp))
            }
        }
    }
}

@Composable
fun VideoPlayer(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val exo = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(exo, lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) exo.pause() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            exo.release()
        }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exo
                useController = true
                controllerShowTimeoutMs = 2500
                setShowNextButton(false)
                setShowPreviousButton(false)
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        modifier = modifier,
    )
}

// ======================================================================== details sheet

@Composable
fun DetailsSheet(rows: List<Pair<String, String>>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("Details", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            rows.forEach { (k, v) ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(k, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, fontSize = 15.sp)
                }
            }
        }
    }
}

private fun mediaRows(
    context: Context,
    name: String,
    date: Long,
    size: Long,
    width: Int,
    height: Int,
    duration: Long,
    isVideo: Boolean,
    path: String,
    mime: String,
): List<Pair<String, String>> = buildList {
    if (date > 0) add("Taken" to "${Fmt.fullDate(date)}, ${Fmt.time(date)}")
    add("Name" to name.ifBlank { "—" })
    if (size > 0) add("Size" to Fmt.size(context, size))
    if (width > 0 && height > 0) {
        val mp = width.toLong() * height / 1_000_000.0
        add("Resolution" to if (isVideo) "$width × $height" else "$width × $height  (%.1f MP)".format(mp))
    }
    if (isVideo && duration > 0) add("Duration" to Fmt.duration(duration))
    if (path.isNotBlank()) add("Location" to path)
    add("Type" to mime)
}

// ======================================================================== gallery viewer

@Composable
fun GalleryViewer(vm: GalleryViewModel, source: Source, startKey: String) {
    val context = LocalContext.current
    val list = remember(vm.all, vm.trash, vm.favorites, source) { vm.listFor(source) }
    val start = remember { list.indexOfFirst { it.key == startKey }.coerceAtLeast(0) }
    val isTrash = source == Source.Trash
    var details by remember { mutableStateOf<Media?>(null) }
    var menu by remember { mutableStateOf(false) }

    ViewerScaffold(
        count = list.size,
        initialPage = start,
        pageKey = { list.getOrNull(it)?.key ?: "p$it" },
        title = { list.getOrNull(it)?.let { m -> Fmt.fullDate(m.date) } ?: "" },
        subtitle = { list.getOrNull(it)?.let { m -> Fmt.time(m.date) } ?: "" },
        onBack = vm::pop,
        onPageSettled = { list.getOrNull(it)?.let { m -> vm.revealKey = m.key } },
        topActions = { page ->
            val m = list.getOrNull(page)
            IconButton(onClick = { details = m }) { Icon(Icons.Outlined.Info, "Details") }
            if (!isTrash && m != null) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!m.isVideo) {
                            DropdownMenuItem(
                                text = { Text("Set as wallpaper / contact") },
                                onClick = {
                                    menu = false
                                    Intents.setAs(context, m.uri, m.mime)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Open with…") },
                            onClick = {
                                menu = false
                                Intents.openWith(context, m.uri, m.mime)
                            },
                        )
                    }
                }
            }
        },
        bottomActions = { page ->
            val m = list.getOrNull(page)
            when {
                m == null -> emptyList()
                isTrash -> listOf(
                    BarAction(Icons.Outlined.RestoreFromTrash, "Restore") { vm.restore(listOf(m)) },
                    BarAction(Icons.Outlined.DeleteForever, "Delete") { vm.deleteForever(listOf(m)) },
                )
                else -> {
                    val fav = vm.isFavorite(m)
                    listOf(
                        BarAction(Icons.Outlined.Share, "Share") { Intents.share(context, listOf(m.uri), listOf(m.mime)) },
                        BarAction(
                            if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            "Favourite",
                            tint = if (fav) Color(0xFFFF4D67) else Color.Unspecified,
                        ) { vm.toggleFavorite(listOf(m)) },
                        BarAction(Icons.Outlined.Edit, "Edit") { Intents.edit(context, m.uri, m.mime) },
                        BarAction(Icons.Outlined.Lock, "Hide") { vm.requestHide(listOf(m)) },
                        BarAction(Icons.Outlined.Delete, "Delete") { vm.moveToTrash(listOf(m)) },
                    )
                }
            }
        },
        pageContent = { p, active, onTap, onZoom, onPlaying ->
            val m = list.getOrNull(p)
            if (m != null) {
                if (m.isVideo) {
                    VideoPage(m.uri, Thumb(m.uri), active, onTap, onPlaying)
                } else {
                    ZoomableImage(m.uri, "thumb:" + m.uri, onTap, onZoom)
                }
            }
        },
    )

    details?.let { m ->
        DetailsSheet(
            mediaRows(
                context, m.name, m.date, m.size, m.width, m.height, m.duration, m.isVideo,
                "Internal storage/" + m.relativePath, m.mime,
            )
        ) { details = null }
    }
}

// ======================================================================== private safe viewer

@Composable
fun SafeViewer(vm: GalleryViewModel, startId: String) {
    val context = LocalContext.current
    val list = vm.hidden
    val start = remember { list.indexOfFirst { it.id == startId }.coerceAtLeast(0) }
    var details by remember { mutableStateOf<HiddenItem?>(null) }
    var confirmDelete by remember { mutableStateOf<HiddenItem?>(null) }

    ViewerScaffold(
        count = list.size,
        initialPage = start,
        pageKey = { list.getOrNull(it)?.id ?: "p$it" },
        title = { list.getOrNull(it)?.let { h -> if (h.date > 0) Fmt.fullDate(h.date) else h.name } ?: "" },
        subtitle = { list.getOrNull(it)?.let { h -> if (h.date > 0) Fmt.time(h.date) else "" } ?: "" },
        onBack = vm::pop,
        topActions = { page ->
            IconButton(onClick = { details = list.getOrNull(page) }) { Icon(Icons.Outlined.Info, "Details") }
        },
        bottomActions = { page ->
            val h = list.getOrNull(page)
            if (h == null) emptyList() else listOf(
                BarAction(Icons.Outlined.Share, "Share") {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", vm.vault.file(h))
                    Intents.share(context, listOf(uri), listOf(h.mime))
                },
                BarAction(Icons.Outlined.LockOpen, "Unhide") { vm.unhide(listOf(h)) },
                BarAction(Icons.Outlined.Delete, "Delete") { confirmDelete = h },
            )
        },
        pageContent = { p, active, onTap, onZoom, onPlaying ->
            val h = list.getOrNull(p)
            if (h != null) {
                val file = vm.vault.file(h)
                if (h.isVideo) {
                    val thumb = vm.vault.thumb(h).takeIf { it.exists() } ?: file
                    VideoPage(Uri.fromFile(file), thumb, active, onTap, onPlaying)
                } else {
                    ZoomableImage(file, null, onTap, onZoom)
                }
            }
        },
    )

    details?.let { h ->
        DetailsSheet(
            mediaRows(
                context, h.name, h.date, h.size, h.width, h.height, h.duration, h.isVideo,
                "Private safe (was in ${h.relativePath.ifBlank { "Gallery" }})", h.mime,
            )
        ) { details = null }
    }
    confirmDelete?.let { h ->
        ConfirmDialog(
            title = "Delete permanently?",
            text = "This photo will be gone for good. It can't be recovered.",
            confirm = "Delete",
            destructive = true,
            onConfirm = { vm.deleteHidden(listOf(h)) },
            onDismiss = { confirmDelete = null },
        )
    }
}

// ======================================================================== opened from another app

@Composable
fun ExternalViewer(uri: Uri, mime: String?) {
    val context = LocalContext.current
    val type = remember(uri, mime) {
        mime?.takeIf { it.contains('/') && !it.endsWith("/*") }
            ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: mime ?: "image/*"
    }
    val isVideo = type.startsWith("video/")
    val name by produceState<String?>(null, uri) {
        value = withContext(Dispatchers.IO) { displayName(context, uri) }
    }

    ViewerScaffold(
        count = 1,
        initialPage = 0,
        pageKey = { "external" },
        title = { name ?: if (isVideo) "Video" else "Photo" },
        subtitle = { "" },
        onBack = { context.findActivity()?.finish() },
        bottomActions = {
            buildList<BarAction> {
                add(BarAction(Icons.Outlined.Share, "Share") { Intents.share(context, listOf(uri), listOf(type)) })
                if (!isVideo) add(BarAction(Icons.Outlined.Edit, "Edit") { Intents.edit(context, uri, type) })
            }
        },
        pageContent = { _, active, onTap, onZoom, onPlaying ->
            if (isVideo) {
                VideoPage(uri, uri, active, onTap, onPlaying)
            } else {
                ZoomableImage(uri, null, onTap, onZoom)
            }
        },
    )
}

private fun displayName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment
} catch (e: Exception) {
    uri.lastPathSegment
}
