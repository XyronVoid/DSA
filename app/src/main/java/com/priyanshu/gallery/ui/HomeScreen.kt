@file:OptIn(ExperimentalFoundationApi::class)

package com.priyanshu.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.priyanshu.gallery.Fmt
import com.priyanshu.gallery.GalleryViewModel
import com.priyanshu.gallery.Intents
import com.priyanshu.gallery.Screen
import com.priyanshu.gallery.data.Album
import com.priyanshu.gallery.data.Media
import com.priyanshu.gallery.data.Source
import com.priyanshu.gallery.data.Thumb

@Composable
fun statusBarTop(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

@Composable
fun navBarBottom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

@Composable
fun HomeScreen(vm: GalleryViewModel) {
    val selecting = vm.selection.isNotEmpty()
    BackHandler(selecting) { vm.clearSelection() }
    BackHandler(!selecting && vm.homeTab == 1) { vm.homeTab = 0 }

    Box(Modifier.fillMaxSize()) {
        if (vm.homeTab == 0) PhotosTab(vm) else AlbumsTab(vm)

        Box(Modifier.align(Alignment.BottomCenter)) {
            if (selecting) {
                val selected = remember(vm.selection, vm.all) { vm.all.filter { it.key in vm.selection } }
                GallerySelectionBar(vm, selected)
            } else {
                BottomTabs(vm.homeTab) {
                    vm.clearSelection()
                    vm.homeTab = it
                }
            }
        }
    }
}

@Composable
private fun PhotosTab(vm: GalleryViewModel) {
    val items = vm.all
    val entries = vm.timeline
    val state = vm.gridState("photos")
    val selecting = vm.selection.isNotEmpty()
    val photoCount = remember(items) { items.count { !it.isVideo } }
    val videoCount = items.size - photoCount
    val compact by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val bottomPad = navBarBottom() + 72.dp

    Box(Modifier.fillMaxSize()) {
        MediaGrid(
            entries = entries,
            columns = vm.columns,
            state = state,
            selection = vm.selection,
            favorites = vm.favorites,
            onOpen = { vm.openViewer(Source.All, it) },
            onToggle = vm::toggleSelect,
            onSelectKeys = { keys, select ->
                vm.selection = if (select) vm.selection + keys else vm.selection - keys.toSet()
            },
            contentPadding = PaddingValues(bottom = bottomPad),
            onColumnsChange = vm::changeColumns,
            revealKey = vm.revealKey,
            onRevealed = { vm.revealKey = null },
            topCount = if (vm.partialAccess) 2 else 1,
            top = {
                item(key = "title", span = { GridItemSpan(maxLineSpan) }, contentType = 0) {
                    BigTitle(
                        title = "Photos",
                        subtitle = if (items.isEmpty()) null
                        else "${Fmt.count(photoCount)} photos · ${Fmt.count(videoCount)} videos",
                        onLongPress = if (!vm.showHiddenAlbum) ({ vm.openSafe() }) else null,
                    ) {
                        IconButton(onClick = { vm.push(Screen.Settings) }) {
                            Icon(Icons.Outlined.Settings, "Settings")
                        }
                    }
                }
                if (vm.partialAccess) {
                    item(key = "partial", span = { GridItemSpan(maxLineSpan) }, contentType = 3) {
                        PartialAccessBanner(vm)
                    }
                }
            },
        )

        if (items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop() + 100.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (vm.loading) {
                    CircularProgressIndicator(Modifier.padding(top = 80.dp))
                } else {
                    EmptyState(
                        Icons.Outlined.Photo,
                        "No photos yet",
                        "Photos and videos on this phone will show up here.",
                    )
                }
            }
        }

        if (selecting) {
            SelectionTopBar(
                count = vm.selection.size,
                allSelected = vm.selection.size == items.size,
                onClose = vm::clearSelection,
                onSelectAll = {
                    vm.selection = if (vm.selection.size == items.size) emptySet() else items.map { it.key }.toSet()
                },
            )
        } else {
            AnimatedVisibility(visible = compact, enter = fadeIn(), exit = fadeOut()) {
                TopBar(title = "Photos") {
                    IconButton(onClick = { vm.push(Screen.Settings) }) {
                        Icon(Icons.Outlined.Settings, "Settings")
                    }
                }
            }
        }
    }
}

@Composable
private fun PartialAccessBanner(vm: GalleryViewModel) {
    val launcher = rememberPermissionLauncher(vm)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Only some photos are allowed. Allow all to see everything.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { launcher.launch(vm.permissionsToRequest()) }) { Text("Allow all") }
        }
    }
}

@Composable
fun BigTitle(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    startPadding: Dp = 18.dp,
    onLongPress: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = startPadding, end = 4.dp, top = 22.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val titleMod = if (onLongPress != null) {
                Modifier.combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onLongClick = onLongPress,
                    onClick = {},
                )
            } else Modifier
            Box(Modifier.weight(1f)) {
                Text(title, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = titleMod)
            }
            actions()
        }
        if (subtitle != null) {
            Text(
                subtitle,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BottomTabs(selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background.copy(alpha = 0.97f), modifier = Modifier.fillMaxWidth()) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Row(
                Modifier
                    .navigationBarsPadding()
                    .height(64.dp)
            ) {
                TabItem("Photos", if (selected == 0) Icons.Filled.Photo else Icons.Outlined.Photo, selected == 0) { onSelect(0) }
                TabItem("Albums", if (selected == 1) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary, selected == 1) { onSelect(1) }
            }
        }
    }
}

@Composable
private fun RowScope.TabItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = color, modifier = Modifier.size(25.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 12.sp, color = color, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
fun GallerySelectionBar(vm: GalleryViewModel, selected: List<Media>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val any = selected.isNotEmpty()
    val allFav = any && selected.all { vm.isFavorite(it) }
    ActionBar(
        listOf(
            BarAction(Icons.Outlined.Share, "Share", any) {
                Intents.share(context, selected.map { it.uri }, selected.map { it.mime })
            },
            BarAction(
                if (allFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                if (allFav) "Unfavourite" else "Favourite",
                any,
            ) { vm.toggleFavorite(selected) },
            BarAction(Icons.Outlined.Lock, "Hide", any) { vm.requestHide(selected) },
            BarAction(Icons.Outlined.Delete, "Delete", any) { vm.moveToTrash(selected) },
        ),
        modifier = modifier,
    )
}

// ---------------------------------------------------------------- Albums tab

@Composable
private fun AlbumsTab(vm: GalleryViewModel) {
    val state = vm.gridState("albums")
    val compact by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    val favCount = remember(vm.all, vm.favorites) { vm.all.count { it.key in vm.favorites } }
    val videoCount = remember(vm.all) { vm.all.count { it.isVideo } }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = state,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = navBarBottom() + 84.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                BigTitle(
                    title = "Albums",
                    subtitle = "${vm.albums.size} albums",
                    startPadding = 4.dp,
                    onLongPress = if (!vm.showHiddenAlbum) ({ vm.openSafe() }) else null,
                ) {
                    IconButton(onClick = { vm.push(Screen.Settings) }) {
                        Icon(Icons.Outlined.Settings, "Settings")
                    }
                }
            }
            item(key = "quick", span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("Favourites", Icons.Filled.Favorite, Color(0xFFFF4D67), favCount.toString()) {
                        vm.push(Screen.Collection(Source.Favorites, "Favourites"))
                    }
                    QuickTile("Videos", Icons.Filled.Videocam, Color(0xFF2F7CF6), videoCount.toString()) {
                        vm.push(Screen.Collection(Source.Videos, "Videos"))
                    }
                    if (vm.showHiddenAlbum) {
                        QuickTile("Private safe", Icons.Filled.Lock, Color(0xFF7B5CFF), null) { vm.openSafe() }
                    }
                    QuickTile("Recently deleted", Icons.Outlined.Delete, Color(0xFFFF9500), vm.trash.size.toString()) {
                        vm.push(Screen.Trash)
                    }
                }
            }
            item(key = "label", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "My albums",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 10.dp),
                )
            }
            items(vm.albums, key = { "a" + it.id }) { album ->
                AlbumCell(album) { vm.push(Screen.Collection(Source.Bucket(album.id), album.name)) }
            }
        }

        if (vm.albums.isEmpty() && !vm.loading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop() + 260.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                EmptyState(Icons.Outlined.VideoLibrary, "No albums", "Folders with photos or videos show up here.")
            }
        }

        AnimatedVisibility(visible = compact, enter = fadeIn(), exit = fadeOut()) {
            TopBar(title = "Albums") {
                IconButton(onClick = { vm.push(Screen.Settings) }) {
                    Icon(Icons.Outlined.Settings, "Settings")
                }
            }
        }
    }
}

@Composable
private fun RowScope.QuickTile(label: String, icon: ImageVector, tint: Color, count: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(tint.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            Text(count, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AlbumCell(album: Album, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = Thumb(album.cover.uri),
                contentDescription = album.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            album.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp),
        )
        Text(
            Fmt.count(album.count),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

// ---------------------------------------------------------------- Album / Favourites / Videos

@Composable
fun CollectionScreen(vm: GalleryViewModel, source: Source, title: String) {
    val list = remember(vm.all, vm.favorites, source) { vm.listFor(source) }
    val entries = remember(list) { buildEntries(list, grouped = false) }
    val state = vm.gridState("col:$source")
    val selecting = vm.selection.isNotEmpty()
    BackHandler(selecting) { vm.clearSelection() }

    Box(Modifier.fillMaxSize()) {
        MediaGrid(
            entries = entries,
            columns = vm.columns,
            state = state,
            selection = vm.selection,
            favorites = vm.favorites,
            onOpen = { vm.openViewer(source, it) },
            onToggle = vm::toggleSelect,
            onSelectKeys = { keys, select ->
                vm.selection = if (select) vm.selection + keys else vm.selection - keys.toSet()
            },
            contentPadding = PaddingValues(
                top = statusBarTop() + 62.dp,
                bottom = navBarBottom() + if (selecting) 72.dp else 8.dp,
            ),
            onColumnsChange = vm::changeColumns,
            revealKey = vm.revealKey,
            onRevealed = { vm.revealKey = null },
        )

        if (list.isEmpty() && !vm.loading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop() + 120.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                when (source) {
                    Source.Favorites -> EmptyState(
                        Icons.Outlined.FavoriteBorder, "No favourites",
                        "Tap the heart on a photo to keep it here."
                    )
                    Source.Videos -> EmptyState(Icons.Outlined.VideoLibrary, "No videos", "Videos you record will show up here.")
                    else -> EmptyState(Icons.Outlined.Photo, "Empty album", "Nothing in this album right now.")
                }
            }
        }

        if (selecting) {
            SelectionTopBar(
                count = vm.selection.size,
                allSelected = vm.selection.size == list.size,
                onClose = vm::clearSelection,
                onSelectAll = {
                    vm.selection = if (vm.selection.size == list.size) emptySet() else list.map { it.key }.toSet()
                },
            )
            val selected = remember(vm.selection, list) { list.filter { it.key in vm.selection } }
            GallerySelectionBar(vm, selected, Modifier.align(Alignment.BottomCenter))
        } else {
            TopBar(
                title = title,
                subtitle = "${Fmt.count(list.size)} items",
                onBack = vm::pop,
                container = MaterialTheme.colorScheme.background.copy(alpha = 0.97f),
            )
        }
    }
}

// ---------------------------------------------------------------- Recently deleted

@Composable
fun TrashScreen(vm: GalleryViewModel) {
    val list = vm.trash
    val entries = remember(list) { buildEntries(list, grouped = false) }
    val state = vm.gridState("trash")
    val selecting = vm.selection.isNotEmpty()
    BackHandler(selecting) { vm.clearSelection() }
    val now = remember(list) { System.currentTimeMillis() }

    Box(Modifier.fillMaxSize()) {
        MediaGrid(
            entries = entries,
            columns = vm.columns,
            state = state,
            selection = vm.selection,
            favorites = emptySet(),
            onOpen = { vm.openViewer(Source.Trash, it) },
            onToggle = vm::toggleSelect,
            onSelectKeys = { keys, select ->
                vm.selection = if (select) vm.selection + keys else vm.selection - keys.toSet()
            },
            contentPadding = PaddingValues(
                top = statusBarTop() + 62.dp + 36.dp,
                bottom = navBarBottom() + 72.dp,
            ),
            onColumnsChange = vm::changeColumns,
            badgeFor = { m ->
                if (m.expiresAt > 0) {
                    val days = ((m.expiresAt - now) / 86_400_000L).coerceAtLeast(0) + 1
                    " ${days}d"
                } else null
            },
            revealKey = vm.revealKey,
            onRevealed = { vm.revealKey = null },
        )

        if (list.isEmpty() && !vm.loading) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop() + 140.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                EmptyState(
                    Icons.Outlined.Delete,
                    "Nothing here",
                    "Photos and videos you delete stay here for 30 days, then they're gone for good.",
                )
            }
        }

        Column {
            if (selecting) {
                SelectionTopBar(
                    count = vm.selection.size,
                    allSelected = vm.selection.size == list.size,
                    onClose = vm::clearSelection,
                    onSelectAll = {
                        vm.selection = if (vm.selection.size == list.size) emptySet() else list.map { it.key }.toSet()
                    },
                )
            } else {
                TopBar(
                    title = "Recently deleted",
                    subtitle = "${Fmt.count(list.size)} items",
                    onBack = vm::pop,
                )
            }
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Items are deleted permanently after the days shown.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }

        if (list.isNotEmpty()) {
            val selected = remember(vm.selection, list) { list.filter { it.key in vm.selection } }
            val target = if (selecting) selected else list
            ActionBar(
                listOf(
                    BarAction(Icons.Outlined.RestoreFromTrash, if (selecting) "Restore" else "Restore all", target.isNotEmpty()) {
                        vm.restore(target)
                    },
                    BarAction(
                        Icons.Outlined.DeleteForever,
                        if (selecting) "Delete" else "Delete all",
                        target.isNotEmpty(),
                        tint = MaterialTheme.colorScheme.error,
                    ) { vm.deleteForever(target) },
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
