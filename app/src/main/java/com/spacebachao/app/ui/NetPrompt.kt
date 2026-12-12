package com.spacebachao.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** Opens Android's quick panel with the Wi-Fi and mobile data switches. */
fun openInternetPanel(context: Context) {
    runCatching { context.startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } }
}

/**
 * Free plan, Compress tapped with no internet. The free plan is paid for by ads, so it needs
 * Wi-Fi or mobile data while compressing (the files themselves never leave the phone).
 * Once connected it continues by itself. Pro works offline.
 */
@Composable
fun NetPromptDialog(online: Boolean, onContinue: () -> Unit, onGetPro: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Connected while the dialog is open: show it for a moment, then start
    LaunchedEffect(online) {
        if (online) {
            delay(900)
            onContinue()
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(p.card2)
                .border(1.dp, p.border, RoundedCornerShape(28.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(p.brand)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (online) Icons.Outlined.Wifi else Icons.Outlined.WifiOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text(
                if (online) "Connected. Starting…" else "Internet connection needed",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = p.label,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "The free plan is supported by ads, so it needs Wi-Fi or mobile data while compressing. " +
                    "Turn it on and compression starts automatically.",
                style = MaterialTheme.typography.bodyMedium,
                color = p.secondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            ConnectionChip(online)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = p.tertiary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Your photos and videos never leave your phone.",
                    style = MaterialTheme.typography.labelMedium,
                    color = p.tertiary,
                )
            }
            Spacer(Modifier.height(20.dp))
            GlossyButton("Turn on internet", { openInternetPanel(context) }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Wifi)
            Spacer(Modifier.height(10.dp))
            GlassButton("Go Pro · no ads, works offline", onGetPro, Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(
                "Cancel",
                style = MaterialTheme.typography.titleSmall,
                color = p.secondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

/** Green "Connected" / orange "Not connected" pill. */
@Composable
fun ConnectionChip(online: Boolean) {
    val p = LocalPalette.current
    Row(
        Modifier
            .clip(CircleShape)
            .background((if (online) p.green else p.orange).copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (online) p.green else p.orange)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (online) "Connected" else "Not connected",
            style = MaterialTheme.typography.labelLarge,
            color = if (online) p.green else p.orange,
        )
    }
}
