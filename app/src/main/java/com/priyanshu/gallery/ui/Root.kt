package com.priyanshu.gallery.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.view.WindowCompat
import com.priyanshu.gallery.GalleryViewModel
import com.priyanshu.gallery.Screen
import com.priyanshu.gallery.findActivity

@Composable
fun rememberPermissionLauncher(vm: GalleryViewModel): ManagedActivityResultLauncher<Array<String>, Map<String, Boolean>> =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.prefs.askedPermission = true
        vm.refreshPermission()
    }

@Composable
fun GalleryRoot(vm: GalleryViewModel) {
    val dark = when (vm.theme) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    GalleryTheme(dark) {
        val screen = vm.stack.lastOrNull() ?: Screen.Home
        val view = LocalView.current
        val context = LocalContext.current
        val viewerLike = screen is Screen.Viewer || screen is Screen.SafeViewer || screen is Screen.External

        SideEffect {
            context.findActivity()?.window?.let { w ->
                val c = WindowCompat.getInsetsController(w, view)
                c.isAppearanceLightStatusBars = !dark && !viewerLike
                c.isAppearanceLightNavigationBars = !dark && !viewerLike
            }
        }

        // Android's own "Allow Gallery to delete / move to trash?" popup
        val systemLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { r: ActivityResult -> vm.onSystemResult(r.resultCode == Activity.RESULT_OK) }
        val request = vm.systemRequest
        LaunchedEffect(request) {
            if (request != null && !request.launched) {
                request.launched = true
                try {
                    systemLauncher.launch(IntentSenderRequest.Builder(request.sender).build())
                } catch (e: Exception) {
                    vm.onSystemResult(false)
                }
            }
        }

        BackHandler(enabled = vm.stack.size > 1) { vm.pop() }

        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            when {
                screen is Screen.External -> ExternalViewer(screen.uri, screen.mime)
                !vm.hasPermission -> PermissionScreen(vm)
                else -> when (screen) {
                    Screen.Home -> HomeScreen(vm)
                    is Screen.Collection -> CollectionScreen(vm, screen.source, screen.title)
                    Screen.Trash -> TrashScreen(vm)
                    Screen.Safe -> {
                        SecureWindow()
                        SafeScreen(vm)
                    }
                    Screen.SafePicker -> SafePicker(vm)
                    Screen.Settings -> SettingsScreen(vm)
                    is Screen.Viewer -> GalleryViewer(vm, screen.source, screen.startKey)
                    is Screen.SafeViewer -> {
                        SecureWindow()
                        if (vm.safeUnlocked) SafeViewer(vm, screen.startId) else SafeScreen(vm)
                    }
                    is Screen.External -> Unit
                }
            }
        }

        vm.progress?.let { ProgressDialog(it) }

        vm.hideTipFor?.let { items ->
            val n = items.size
            ConfirmDialog(
                title = "Hide $n item${if (n == 1) "" else "s"}?",
                text = "They'll move into Private safe (locked with your PIN) and disappear from the gallery, " +
                    "file manager and other apps.\n\nNext, Android will ask to allow \"deleting\" them. " +
                    "That only removes the visible copy, the safe copy is already saved. Tap Allow.",
                confirm = "Hide",
                onConfirm = { vm.answerHideTip(true) },
                onDismiss = { vm.answerHideTip(false) },
            )
        }
    }
}

@Composable
private fun PermissionScreen(vm: GalleryViewModel) {
    val context = LocalContext.current
    val activity = context.findActivity()
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.prefs.askedPermission = true
        vm.refreshPermission()
        if (!vm.hasPermission) denied = true
    }
    val blocked = denied && activity != null &&
        vm.permissionsToRequest().none { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(96.dp)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFFFFB547), Color(0xFFFF5C7C), Color(0xFF6E5BFF))),
                        RoundedCornerShape(28.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PhotoLibrary, null, tint = Color.White, modifier = Modifier.size(48.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text("Your photos, right here", fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                if (blocked) "Access was turned off. Open settings, tap Permissions → Photos and videos → Allow all."
                else "Allow access to your photos and videos to see them here. Nothing is uploaded: this app has no internet permission.",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = {
                    if (blocked) {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                            )
                        } catch (_: Exception) {
                        }
                    } else {
                        launcher.launch(vm.permissionsToRequest())
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(if (blocked) "Open settings" else "Allow access", fontSize = 16.sp)
            }
        }
    }
}
