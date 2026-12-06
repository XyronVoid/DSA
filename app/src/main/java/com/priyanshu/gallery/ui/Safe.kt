package com.priyanshu.gallery.ui

import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import com.priyanshu.gallery.Fmt
import com.priyanshu.gallery.GalleryViewModel
import com.priyanshu.gallery.Intents
import com.priyanshu.gallery.Screen
import com.priyanshu.gallery.findActivity
import com.priyanshu.gallery.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ======================================================================== helpers

/** Blocks screenshots / screen recording and blanks the app in Recents while the safe is open. */
@Composable
fun SecureWindow() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(Unit) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

object Bio {
    private const val WEAK = BiometricManager.Authenticators.BIOMETRIC_WEAK
    private const val CRED = BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canBiometric(c: Context) =
        BiometricManager.from(c).canAuthenticate(WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    fun canDeviceCredential(c: Context) =
        BiometricManager.from(c).canAuthenticate(WEAK or CRED) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        deviceCredential: Boolean,
        onSuccess: () -> Unit,
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            },
        )
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
        if (deviceCredential) {
            builder.setAllowedAuthenticators(WEAK or CRED)
        } else {
            builder.setAllowedAuthenticators(WEAK)
            builder.setNegativeButtonText("Use PIN")
        }
        try {
            prompt.authenticate(builder.build())
        } catch (_: Exception) {
        }
    }
}

// ======================================================================== PIN screen

enum class PinMode { Setup, Unlock, Change }
private enum class PinStep { Enter, Old, New, Confirm }

@Composable
fun PinScreen(
    vm: GalleryViewModel,
    mode: PinMode,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context.findActivity() as? FragmentActivity
    val prefs = vm.prefs
    var step by remember {
        mutableStateOf(
            when (mode) {
                PinMode.Unlock -> PinStep.Enter
                PinMode.Setup -> PinStep.New
                PinMode.Change -> PinStep.Old
            }
        )
    }
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var lockLeft by remember { mutableLongStateOf(0L) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val canBio = remember { Bio.canBiometric(context) }
    val bioAllowed = canBio && vm.fingerprint && step == PinStep.Enter && activity != null

    BackHandler { onCancel() }

    LaunchedEffect(Unit) {
        while (true) {
            lockLeft = (prefs.pinLockUntil - System.currentTimeMillis()).coerceAtLeast(0L)
            delay(500)
        }
    }

    fun shakeIt() {
        scope.launch {
            for (v in listOf(-24f, 24f, -16f, 16f, -8f, 0f)) shake.animateTo(v, tween(45))
        }
    }

    fun bioUnlock() {
        val a = activity ?: return
        Bio.prompt(a, "Unlock Private safe", "Use your fingerprint", deviceCredential = false) {
            prefs.pinFails = 0
            onDone()
        }
    }

    fun forgotPin() {
        val a = activity
        if (a == null || !Bio.canDeviceCredential(context)) {
            context.toast("Set a screen lock on your phone first, then you can reset the PIN")
            return
        }
        Bio.prompt(a, "Reset Private safe PIN", "Confirm it's you with your phone's screen lock", deviceCredential = true) {
            step = PinStep.New
            pin = ""
            first = ""
            error = null
        }
    }

    LaunchedEffect(Unit) {
        if (mode == PinMode.Unlock && canBio && vm.fingerprint) bioUnlock()
    }

    fun submit(value: String) {
        when (step) {
            PinStep.Enter, PinStep.Old -> {
                if (prefs.checkPin(value)) {
                    prefs.pinFails = 0
                    if (step == PinStep.Enter) onDone() else {
                        step = PinStep.New
                        error = null
                    }
                } else {
                    val fails = prefs.pinFails + 1
                    if (fails >= 5) {
                        prefs.pinFails = 0
                        prefs.pinLockUntil = System.currentTimeMillis() + 30_000L
                        lockLeft = 30_000L
                        error = "Too many wrong tries"
                    } else {
                        prefs.pinFails = fails
                        error = "Wrong PIN · ${5 - fails} tries left"
                    }
                    shakeIt()
                }
            }
            PinStep.New -> {
                first = value
                step = PinStep.Confirm
                error = null
            }
            PinStep.Confirm -> {
                if (value == first) {
                    prefs.setPin(value)
                    onDone()
                } else {
                    error = "PINs didn't match. Try again."
                    first = ""
                    step = PinStep.New
                    shakeIt()
                }
            }
        }
        pin = ""
    }

    fun onDigit(d: Char) {
        if (pin.length >= 4 || lockLeft > 0) return
        pin += d
        error = null
        if (pin.length == 4) {
            val v = pin
            scope.launch {
                delay(130)
                submit(v)
            }
        }
    }

    val title = when (step) {
        PinStep.Enter -> "Enter PIN"
        PinStep.Old -> "Enter current PIN"
        PinStep.New -> if (mode == PinMode.Setup) "Set a 4-digit PIN" else "Enter new PIN"
        PinStep.Confirm -> "Confirm PIN"
    }
    val subtitle = when (step) {
        PinStep.Enter -> "Private safe is locked"
        PinStep.Old -> "To change your PIN"
        PinStep.New -> "You'll use it to open Private safe"
        PinStep.Confirm -> "Type the same PIN again"
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(4.dp)) {
                IconButton(onClick = onCancel) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Row(
                Modifier.offset { IntOffset(shake.value.roundToInt(), 0) },
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                repeat(4) { i ->
                    val filled = i < pin.length
                    Box(
                        Modifier
                            .size(15.dp)
                            .background(
                                if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            )
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            val msg = if (lockLeft > 0) "Try again in ${(lockLeft + 999) / 1000}s" else error
            Text(
                msg ?: " ",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))

            val rows = listOf("123", "456", "789")
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    row.forEach { d -> PinKey(d.toString()) { onDigit(d) } }
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    if (bioAllowed) {
                        IconButton(onClick = { bioUnlock() }, modifier = Modifier.size(64.dp)) {
                            Icon(
                                Icons.Filled.Fingerprint,
                                "Fingerprint",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                    }
                }
                PinKey("0") { onDigit('0') }
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
                        modifier = Modifier.size(64.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete digit", modifier = Modifier.size(26.dp))
                    }
                }
            }
            Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) {
                if (step == PinStep.Enter || step == PinStep.Old) {
                    TextButton(onClick = { forgotPin() }) { Text("Forgot PIN?") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PinKey(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(76.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 28.sp, fontWeight = FontWeight.Normal)
    }
}

// ======================================================================== safe screen

@Composable
fun SafeScreen(vm: GalleryViewModel) {
    if (!vm.safeUnlocked) {
        PinScreen(
            vm = vm,
            mode = if (vm.prefs.hasPin) PinMode.Unlock else PinMode.Setup,
            onDone = { vm.safeUnlocked = true },
            onCancel = vm::pop,
        )
        return
    }
    SafeContent(vm)
}

@Composable
private fun SafeContent(vm: GalleryViewModel) {
    val context = LocalContext.current
    val list = vm.hidden
    val selecting = vm.safeSelection.isNotEmpty()
    val state = vm.gridState("safe")
    var showNote by remember { mutableStateOf(!vm.prefs.safeNoteDismissed) }
    var confirmDelete by remember { mutableStateOf(false) }
    var changePin by remember { mutableStateOf(false) }
    BackHandler(selecting) { vm.safeSelection = emptySet() }

    if (changePin) {
        PinScreen(
            vm = vm,
            mode = PinMode.Change,
            onDone = {
                changePin = false
                context.toast("PIN changed")
            },
            onCancel = { changePin = false },
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(vm.columns),
            state = state,
            contentPadding = PaddingValues(
                top = statusBarTop() + 62.dp,
                bottom = navBarBottom() + 80.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (showNote && list.isNotEmpty()) {
                item(key = "note", span = { GridItemSpan(maxLineSpan) }) {
                    SafeNote {
                        showNote = false
                        vm.prefs.safeNoteDismissed = true
                    }
                }
            }
            items(list, key = { it.id }) { h ->
                val model = remember(h.id) { vm.vault.thumb(h).takeIf { it.exists() } ?: vm.vault.file(h) }
                MediaCell(
                    model = model,
                    isVideo = h.isVideo,
                    duration = h.duration,
                    favorite = false,
                    selecting = selecting,
                    selected = h.id in vm.safeSelection,
                    onClick = {
                        if (selecting) vm.toggleSafeSelect(h.id) else vm.push(Screen.SafeViewer(h.id))
                    },
                    onLongClick = { vm.toggleSafeSelect(h.id) },
                )
            }
        }

        if (list.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(top = statusBarTop() + 100.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                EmptyState(
                    Icons.Filled.Lock,
                    "Private safe is empty",
                    "Photos and videos you hide are kept here behind your PIN. They won't show in the gallery, file manager or any other app.",
                ) {
                    Button(onClick = { vm.push(Screen.SafePicker) }) { Text("Add photos") }
                }
            }
        }

        if (selecting) {
            SelectionTopBar(
                count = vm.safeSelection.size,
                allSelected = vm.safeSelection.size == list.size,
                onClose = { vm.safeSelection = emptySet() },
                onSelectAll = {
                    vm.safeSelection = if (vm.safeSelection.size == list.size) emptySet() else list.map { it.id }.toSet()
                },
            )
            val selected = remember(vm.safeSelection, list) { list.filter { it.id in vm.safeSelection } }
            ActionBar(
                listOf(
                    BarAction(Icons.Outlined.Share, "Share") {
                        val uris = selected.map {
                            FileProvider.getUriForFile(context, context.packageName + ".files", vm.vault.file(it))
                        }
                        Intents.share(context, uris, selected.map { it.mime })
                    },
                    BarAction(Icons.Outlined.LockOpen, "Unhide") { vm.unhide(selected) },
                    BarAction(Icons.Outlined.Delete, "Delete") { confirmDelete = true },
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        } else {
            TopBar(
                title = "Private safe",
                subtitle = "${Fmt.count(list.size)} items",
                onBack = vm::pop,
            ) {
                IconButton(onClick = { vm.push(Screen.SafePicker) }) { Icon(Icons.Outlined.Add, "Add") }
                TextButton(onClick = { changePin = true }) { Text("Change PIN") }
            }
        }
    }

    if (confirmDelete) {
        val n = vm.safeSelection.size
        ConfirmDialog(
            title = "Delete $n item${if (n == 1) "" else "s"} permanently?",
            text = "They'll be gone for good and can't be recovered.",
            confirm = "Delete",
            destructive = true,
            onConfirm = { vm.deleteHidden(list.filter { it.id in vm.safeSelection }) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun SafeNote(onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Keep in mind", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                "Hidden items live only inside this app. Uninstalling Gallery or clearing its storage deletes them, so unhide them first if you ever remove the app.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Got it") }
            }
        }
    }
}

// ======================================================================== choose photos to hide

@Composable
fun SafePicker(vm: GalleryViewModel) {
    val state = vm.gridState("picker")
    val selected = remember(vm.selection, vm.all) { vm.all.filter { it.key in vm.selection } }

    Box(Modifier.fillMaxSize()) {
        MediaGrid(
            entries = vm.timeline,
            columns = vm.columns,
            state = state,
            selection = vm.selection,
            favorites = vm.favorites,
            onOpen = { vm.toggleSelect(it.key) },
            onToggle = vm::toggleSelect,
            onSelectKeys = { keys, select ->
                vm.selection = if (select) vm.selection + keys else vm.selection - keys.toSet()
            },
            contentPadding = PaddingValues(
                top = statusBarTop() + 62.dp,
                bottom = navBarBottom() + 88.dp,
            ),
            onColumnsChange = vm::changeColumns,
        )
        TopBar(
            title = "Choose to hide",
            subtitle = if (selected.isEmpty()) "Tap photos or videos" else "${selected.size} selected",
            onBack = vm::pop,
        )
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Box(
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = { vm.requestHide(selected) { vm.pop() } },
                    enabled = selected.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(Icons.Filled.Lock, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (selected.isEmpty()) "Hide" else "Hide ${selected.size} item${if (selected.size == 1) "" else "s"}",
                        fontSize = 16.sp,
                    )
                }
            }
        }
    }
}
