package com.priyanshu.gallery.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.priyanshu.gallery.BuildConfig
import com.priyanshu.gallery.GalleryViewModel
import com.priyanshu.gallery.toast

@Composable
fun SettingsScreen(vm: GalleryViewModel) {
    val context = LocalContext.current
    var pinMode by remember { mutableStateOf<PinMode?>(null) }
    val canBio = remember { Bio.canBiometric(context) }

    pinMode?.let { mode ->
        SecureWindow()
        PinScreen(
            vm = vm,
            mode = mode,
            onDone = {
                pinMode = null
                context.toast("PIN saved")
            },
            onCancel = { pinMode = null },
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopBar(title = "Settings", onBack = vm::pop)
        LazyColumn(
            contentPadding = PaddingValues(bottom = navBarBottom() + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { Section("Look") }
            item {
                ChoiceRow("Theme", listOf("Auto", "Light", "Dark"), vm.theme) { vm.changeTheme(it) }
            }
            item {
                ChoiceRow("Photos per row", listOf("3", "4", "5"), vm.columns - 3) { vm.changeColumns(it + 3) }
            }
            item { Hint("Tip: pinch in or out on the photo grid to change this quickly.") }

            item { Section("Delete & hide") }
            item {
                SettingRow(
                    title = "Skip Android's extra popup",
                    subtitle = if (vm.canManageMedia) "On: delete and hide happen in one tap"
                    else "Off: Android asks \"Allow?\" every time you delete or hide",
                    checked = vm.canManageMedia,
                    onClick = { openMediaManagement(context) },
                )
            }

            item { Section("Private safe") }
            item {
                SettingRow(
                    title = if (vm.prefs.hasPin) "Change PIN" else "Set PIN",
                    subtitle = "4-digit PIN that opens Private safe",
                    onClick = { pinMode = if (vm.prefs.hasPin) PinMode.Change else PinMode.Setup },
                )
            }
            item {
                SettingRow(
                    title = "Unlock with fingerprint",
                    subtitle = if (canBio) "Open Private safe with your fingerprint"
                    else "No fingerprint set up on this phone",
                    checked = vm.fingerprint && canBio,
                    enabled = canBio,
                    onClick = { vm.changeFingerprint(!vm.fingerprint) },
                )
            }
            item {
                SettingRow(
                    title = "Show Private safe in Albums",
                    subtitle = if (vm.showHiddenAlbum) "Visible in the Albums tab"
                    else "Secret: long-press the big \"Photos\" title to open it",
                    checked = vm.showHiddenAlbum,
                    onClick = { vm.changeShowHiddenAlbum(!vm.showHiddenAlbum) },
                )
            }

            item { Section("About") }
            item {
                SettingRow(
                    title = "Gallery ${BuildConfig.VERSION_NAME}",
                    subtitle = "No internet permission. Your photos never leave this phone.",
                )
            }
            item {
                SettingRow(
                    title = "Make it your default",
                    subtitle = "When a photo opens from Files or WhatsApp, pick Gallery and tap \"Always\".",
                )
            }
        }
    }
}

private fun openMediaManagement(context: Context) {
    if (Build.VERSION.SDK_INT < 31) {
        context.toast("Needs Android 12 or newer")
        return
    }
    try {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, Uri.parse("package:" + context.packageName))
        )
    } catch (e: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
        } catch (_: Exception) {
            context.toast("Couldn't open settings")
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                color = if (enabled) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (checked != null) {
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = if (onClick != null) ({ _ -> onClick() }) else null,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun ChoiceRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(title, fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEachIndexed { i, label ->
                val sel = i == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        fontSize = 14.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
