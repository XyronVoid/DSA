package com.priyanshu.gallery

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.priyanshu.gallery.data.Album
import com.priyanshu.gallery.data.HiddenItem
import com.priyanshu.gallery.data.Media
import com.priyanshu.gallery.data.MediaRepo
import com.priyanshu.gallery.data.Prefs
import com.priyanshu.gallery.data.Source
import com.priyanshu.gallery.data.Vault
import com.priyanshu.gallery.ui.GridEntry
import com.priyanshu.gallery.ui.buildEntries
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data class Collection(val source: Source, val title: String) : Screen
    data object Trash : Screen
    data object Safe : Screen
    data object SafePicker : Screen
    data object Settings : Screen
    data class Viewer(val source: Source, val startKey: String) : Screen
    data class SafeViewer(val startId: String) : Screen
    data class External(val uri: Uri, val mime: String?) : Screen
}

private class Loaded(
    val media: List<Media>,
    val trash: List<Media>,
    val albums: List<Album>,
    val timeline: List<GridEntry>,
)

data class Progress(val label: String, val done: Int, val total: Int)

class SystemRequest(val sender: IntentSender, val onResult: (Boolean) -> Unit) {
    var launched = false
}

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Application get() = getApplication()
    val prefs = Prefs(app)
    val vault = Vault(app)

    var hasPermission by mutableStateOf(false); private set
    var partialAccess by mutableStateOf(false); private set
    var loading by mutableStateOf(true); private set
    var all by mutableStateOf<List<Media>>(emptyList()); private set
    /** Photos tab rows (date headers + photos), built off the main thread. */
    var timeline by mutableStateOf<List<GridEntry>>(emptyList()); private set
    var albums by mutableStateOf<List<Album>>(emptyList()); private set
    var trash by mutableStateOf<List<Media>>(emptyList()); private set
    var hidden by mutableStateOf<List<HiddenItem>>(emptyList()); private set
    var favorites by mutableStateOf(prefs.favorites); private set

    val stack = mutableStateListOf<Screen>(Screen.Home)

    var homeTab by mutableIntStateOf(0)
    var selection by mutableStateOf<Set<String>>(emptySet())
    var safeSelection by mutableStateOf<Set<String>>(emptySet())
    var safeUnlocked by mutableStateOf(false)

    var columns by mutableIntStateOf(prefs.columns); private set
    var theme by mutableIntStateOf(prefs.theme); private set
    var showHiddenAlbum by mutableStateOf(prefs.showHiddenAlbum); private set
    var fingerprint by mutableStateOf(prefs.fingerprint); private set
    var canManageMedia by mutableStateOf(false); private set

    var progress by mutableStateOf<Progress?>(null); private set
    var systemRequest by mutableStateOf<SystemRequest?>(null); private set
    /** Items waiting for the one-time "how hiding works" explanation. */
    var hideTipFor by mutableStateOf<List<Media>?>(null); private set
    private var hideTipAfter: (() -> Unit)? = null

    /** Grid scrolls to this item when coming back from the viewer. */
    var revealKey: String? = null

    private val gridStates = HashMap<String, LazyGridState>()
    fun gridState(key: String): LazyGridState = gridStates.getOrPut(key) { LazyGridState() }

    private var loadJob: Job? = null
    private var loadedOnce = false
    private var reloadJob: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = scheduleReload()
        override fun onChange(selfChange: Boolean, uri: Uri?) = scheduleReload()
    }

    init {
        ctx.contentResolver.registerContentObserver(MediaStore.AUTHORITY_URI, true, observer)
        viewModelScope.launch { hidden = withContext(Dispatchers.IO) { vault.load() } }
        refreshPermission()
    }

    override fun onCleared() {
        ctx.contentResolver.unregisterContentObserver(observer)
    }

    // ---------------- navigation ----------------

    val screen: Screen get() = stack.last()

    fun push(s: Screen) {
        selection = emptySet()
        stack.add(s)
    }

    fun pop() {
        if (stack.size <= 1) return
        val top = stack.removeAt(stack.lastIndex)
        selection = emptySet()
        if (top is Screen.Safe) safeSelection = emptySet()
    }

    fun openViewer(source: Source, m: Media) {
        revealKey = m.key
        stack.add(Screen.Viewer(source, m.key))
    }

    fun openSafe() = push(Screen.Safe)

    fun openExternal(uri: Uri, mime: String?) {
        stack.clear()
        stack.add(Screen.External(uri, mime))
    }

    fun listFor(source: Source): List<Media> = when (source) {
        Source.All -> all
        is Source.Bucket -> all.filter { it.bucketId == source.id }
        Source.Favorites -> all.filter { it.key in favorites }
        Source.Videos -> all.filter { it.isVideo }
        Source.Trash -> trash
    }

    // ---------------- permission + loading ----------------

    fun permissionsToRequest(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun refreshPermission() {
        val full = if (Build.VERSION.SDK_INT >= 33) {
            granted(Manifest.permission.READ_MEDIA_IMAGES) || granted(Manifest.permission.READ_MEDIA_VIDEO)
        } else granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        val partial = Build.VERSION.SDK_INT >= 34 && !full &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        val changed = (full || partial) != hasPermission || partial != partialAccess
        hasPermission = full || partial
        partialAccess = partial
        if (hasPermission) {
            // New photos while the app is open arrive through the observer, so only reload when needed.
            if (changed || !loadedOnce || partial) load()
        } else {
            loading = false
        }
    }

    fun onResume() {
        refreshPermission()
        canManageMedia = Build.VERSION.SDK_INT >= 31 && MediaStore.canManageMedia(ctx)
    }

    fun onAppStopped() {
        // Lock the safe whenever the app goes to the background
        // (but not while Android's own confirm popup is showing).
        if (systemRequest == null) safeUnlocked = false
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            delay(700)
            load()
        }
    }

    fun load() {
        if (!hasPermission) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val m = runCatching { MediaRepo.query(ctx) }.getOrDefault(emptyList())
                val t = runCatching { MediaRepo.query(ctx, trashed = true) }.getOrDefault(emptyList())
                Loaded(m, t, MediaRepo.albums(m), buildEntries(m, grouped = true))
            }
            val media = loaded.media
            val trashed = loaded.trash
            val al = loaded.albums
            all = media
            timeline = loaded.timeline
            trash = trashed
            albums = al
            loading = false
            loadedOnce = true
            if (selection.isNotEmpty()) {
                val keys = HashSet<String>(media.size + trashed.size)
                media.forEach { keys += it.key }
                trashed.forEach { keys += it.key }
                selection = selection.filterTo(HashSet()) { it in keys }
            }
        }
    }

    // ---------------- selection ----------------

    fun toggleSelect(key: String) {
        selection = if (key in selection) selection - key else selection + key
    }

    fun clearSelection() {
        selection = emptySet()
    }

    // ---------------- actions on gallery items ----------------

    fun isFavorite(m: Media) = m.key in favorites

    fun toggleFavorite(items: List<Media>) {
        if (items.isEmpty()) return
        val keys = items.map { it.key }.toSet()
        val allFav = keys.all { it in favorites }
        favorites = if (allFav) favorites - keys else favorites + keys
        prefs.favorites = favorites
        if (items.size > 1) ctx.toast(if (allFav) "Removed from Favourites" else "Added to Favourites")
    }

    private fun ask(pi: PendingIntent, onResult: (Boolean) -> Unit) {
        systemRequest = SystemRequest(pi.intentSender, onResult)
    }

    fun onSystemResult(ok: Boolean) {
        val r = systemRequest
        systemRequest = null
        r?.onResult?.invoke(ok)
    }

    fun moveToTrash(items: List<Media>) {
        if (items.isEmpty()) return
        val pi = try {
            MediaStore.createTrashRequest(ctx.contentResolver, items.map { it.uri }, true)
        } catch (e: Exception) {
            ctx.toast("Couldn't delete"); return
        }
        ask(pi) { ok ->
            if (ok) {
                selection = emptySet()
                ctx.toast(if (items.size == 1) "Moved to Recently deleted" else "${items.size} items moved to Recently deleted")
                load()
            }
        }
    }

    fun restore(items: List<Media>) {
        if (items.isEmpty()) return
        val pi = try {
            MediaStore.createTrashRequest(ctx.contentResolver, items.map { it.uri }, false)
        } catch (e: Exception) {
            ctx.toast("Couldn't restore"); return
        }
        ask(pi) { ok ->
            if (ok) {
                selection = emptySet()
                ctx.toast(if (items.size == 1) "Restored" else "${items.size} items restored")
                load()
            }
        }
    }

    fun deleteForever(items: List<Media>) {
        if (items.isEmpty()) return
        val pi = try {
            MediaStore.createDeleteRequest(ctx.contentResolver, items.map { it.uri })
        } catch (e: Exception) {
            ctx.toast("Couldn't delete"); return
        }
        ask(pi) { ok ->
            if (ok) {
                selection = emptySet()
                ctx.toast("Deleted permanently")
                load()
            }
        }
    }

    // ---------------- private safe ----------------

    fun requestHide(items: List<Media>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        if (!prefs.hideTipShown && !canManageMedia) {
            hideTipFor = items
            hideTipAfter = after
            return
        }
        hide(items, after)
    }

    fun answerHideTip(go: Boolean) {
        val items = hideTipFor
        val after = hideTipAfter
        hideTipFor = null
        hideTipAfter = null
        if (go && items != null) {
            prefs.hideTipShown = true
            hide(items, after ?: {})
        }
    }

    private fun hide(items: List<Media>, after: () -> Unit) {
        val need = items.sumOf { it.size }
        if (vault.freeBytes() < need + 64L * 1024 * 1024) {
            ctx.toast("Not enough free space to hide these")
            return
        }
        viewModelScope.launch {
            val label = "Moving to Private safe"
            progress = Progress(label, 0, items.size)
            val staged = ArrayList<Pair<Media, HiddenItem>>()
            for ((i, m) in items.withIndex()) {
                val h = withContext(Dispatchers.IO) { vault.stage(m) }
                if (h != null) staged += m to h
                progress = Progress(label, i + 1, items.size)
            }
            progress = null
            if (staged.isEmpty()) {
                ctx.toast("Couldn't hide"); return@launch
            }
            val ids = staged.map { it.second.id }
            val pi = try {
                MediaStore.createDeleteRequest(ctx.contentResolver, staged.map { it.first.uri })
            } catch (e: Exception) {
                hidden = withContext(Dispatchers.IO) { vault.discard(ids) }
                ctx.toast("Couldn't hide"); return@launch
            }
            ask(pi) { ok ->
                viewModelScope.launch {
                    hidden = withContext(Dispatchers.IO) { if (ok) vault.commit(ids) else vault.discard(ids) }
                    if (ok) {
                        selection = emptySet()
                        val failed = items.size - ids.size
                        ctx.toast(
                            if (failed == 0) "${ids.size} moved to Private safe"
                            else "${ids.size} hidden, $failed couldn't be hidden"
                        )
                        load()
                        after()
                    } else {
                        ctx.toast("Hide cancelled")
                    }
                }
            }
        }
    }

    fun unhide(items: List<HiddenItem>, after: () -> Unit = {}) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val label = "Restoring to gallery"
            progress = Progress(label, 0, items.size)
            var ok = 0
            for ((i, h) in items.withIndex()) {
                if (withContext(Dispatchers.IO) { vault.unhide(h) }) ok++
                progress = Progress(label, i + 1, items.size)
            }
            progress = null
            hidden = withContext(Dispatchers.IO) { vault.load() }
            safeSelection = emptySet()
            ctx.toast(if (ok == items.size) "$ok restored to gallery" else "$ok of ${items.size} restored")
            load()
            after()
        }
    }

    fun deleteHidden(items: List<HiddenItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            hidden = withContext(Dispatchers.IO) { vault.deleteForever(items) }
            safeSelection = emptySet()
            ctx.toast("Deleted permanently")
        }
    }

    fun toggleSafeSelect(id: String) {
        safeSelection = if (id in safeSelection) safeSelection - id else safeSelection + id
    }

    // ---------------- settings ----------------

    fun changeColumns(n: Int) {
        val v = n.coerceIn(2, 6)
        if (v == columns) return
        columns = v
        prefs.columns = v
    }

    fun changeTheme(t: Int) {
        theme = t
        prefs.theme = t
    }

    fun changeShowHiddenAlbum(v: Boolean) {
        showHiddenAlbum = v
        prefs.showHiddenAlbum = v
    }

    fun changeFingerprint(v: Boolean) {
        fingerprint = v
        prefs.fingerprint = v
    }
}
