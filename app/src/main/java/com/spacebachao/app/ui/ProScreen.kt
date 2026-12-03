package com.spacebachao.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.spacebachao.app.AppViewModel
import com.spacebachao.app.Paywall
import com.spacebachao.app.UiState
import com.spacebachao.app.data.FREE_LIMIT_BYTES
import com.spacebachao.app.data.GB
import com.spacebachao.app.data.GB_PACKS
import com.spacebachao.app.data.RUPEES_PER_GB
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import com.spacebachao.app.wholeGb
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

const val PRIVACY_URL = "https://github.com/XyronVoid/DSA/blob/space-bachao/PRIVACY.md"

fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Smallest pack that covers this many bytes (the biggest pack if none does). */
private fun packIndexFor(bytes: Long): Int {
    val gbNeeded = ((bytes + GB - 1) / GB).toInt()
    val i = GB_PACKS.indexOfFirst { it >= gbNeeded }
    return if (i >= 0) i else GB_PACKS.lastIndex
}

/** "Buy space" screen: pick how many GB with a slider, pay only for that. ₹7 per GB, no subscription. */
@Composable
fun ProScreen(state: UiState, paywall: Paywall, vm: AppViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val activity = context as? Activity
    val haptics = LocalHapticFeedback.current
    var couponOpen by remember { mutableStateOf(false) }

    // Space for the whole gallery that the free / bought space doesn't cover yet
    val galleryNeed = ((state.photosBytes + state.videosBytes) - (state.quotaLeft ?: 0L)).coerceAtLeast(0)
    var index by remember(paywall.needBytes) {
        mutableIntStateOf(
            when {
                paywall.needBytes > 0 -> packIndexFor(paywall.needBytes)
                else -> GB_PACKS.indexOf(20).coerceAtLeast(0)
            }
        )
    }
    val gb = GB_PACKS[index]
    val price = priceText(state, gb)

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AppLogo(34.dp)
            Spacer(Modifier.width(12.dp))
            Text("Buy space", style = MaterialTheme.typography.headlineMedium, color = p.label, modifier = Modifier.weight(1f))
            GlassIconButton(Icons.Filled.Close, "Close", { vm.dismissPaywall() })
        }
        Spacer(Modifier.height(10.dp))
        Text(
            paywall.reason ?: "Pay only for what you compress. No subscription.",
            style = MaterialTheme.typography.bodyLarge,
            color = if (paywall.reason != null) p.label else p.secondary,
        )
        Spacer(Modifier.height(16.dp))

        // ----- What's left -----
        GlassCard {
            Caps("Space left to compress")
            Spacer(Modifier.height(6.dp))
            GradientText(state.quotaLeft?.readableSize() ?: "No limit", MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    state.unlimited && state.devBuild -> "Developer build"
                    state.unlimited -> "Coupon active"
                    else -> "Free: ${state.freeLeft.readableSize()} of ${FREE_LIMIT_BYTES.wholeGb()}" +
                        if (state.credits > 0) " · Bought: ${state.credits.readableSize()}" else ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = p.secondary,
            )
        }
        Spacer(Modifier.height(12.dp))

        // ----- Picker -----
        GlassCard(strong = true) {
            Caps("How much do you need?")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                GradientText("$gb GB", MaterialTheme.typography.displayMedium, Modifier.weight(1f))
                Text(price, style = MaterialTheme.typography.headlineLarge, color = p.label, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                "₹$RUPEES_PER_GB per GB",
                style = MaterialTheme.typography.bodySmall,
                color = p.secondary,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Slider(
                value = index.toFloat(),
                onValueChange = {
                    val i = it.roundToInt().coerceIn(0, GB_PACKS.lastIndex)
                    if (i != index) {
                        index = i
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
                valueRange = 0f..GB_PACKS.lastIndex.toFloat(),
                steps = GB_PACKS.size - 2,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = p.gradB,
                    inactiveTrackColor = p.track,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
            Row(Modifier.fillMaxWidth()) {
                Text("${GB_PACKS.first()} GB", style = MaterialTheme.typography.labelMedium, color = p.tertiary)
                Spacer(Modifier.weight(1f))
                Text("${GB_PACKS.last()} GB", style = MaterialTheme.typography.labelMedium, color = p.tertiary)
            }

            // Quick picks
            val picks = buildList {
                if (paywall.needBytes > 0) add("For your selection" to packIndexFor(paywall.needBytes))
                if (galleryNeed > 0) add("Whole gallery" to packIndexFor(galleryNeed))
            }.distinctBy { it.second }
            if (picks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    picks.forEach { (label, i) ->
                        Chip("$label · ${GB_PACKS[i]} GB", selected = i == index) { index = i }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        GlossyButton(
            "Buy $gb GB · $price",
            { activity?.let { vm.buy(it, gb) } },
            Modifier.fillMaxWidth(),
        )

        if (paywall.freeItems.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            GlassButton(
                "Compress ${paywall.freeItems.size} files that fit now",
                { vm.continueFree() },
                Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(16.dp))
        Point("Pay once through Google Play. No subscription, nothing renews.")
        Point("Bought space never expires. Use it whenever you like.")
        Point("Only files that actually get smaller use your space.")
        Point("Your files never leave your phone.")

        state.coupon?.let { c ->
            Spacer(Modifier.height(10.dp))
            Text(
                "Coupon active · no limit " +
                    if (c.until == Long.MAX_VALUE) "with no end date" else "until ${AppViewModel.dateText(c.until)}",
                style = MaterialTheme.typography.bodyMedium,
                color = p.green,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkText("Check payments", Modifier.weight(1f)) { vm.restorePurchase() }
            LinkText("Have a coupon code?", Modifier.weight(1f)) { couponOpen = true }
            LinkText("Privacy policy", Modifier.weight(1f)) { openUrl(context, PRIVACY_URL) }
        }

        if (state.devBuild) {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Preview as", style = MaterialTheme.typography.bodyMedium, color = p.secondary)
                Spacer(Modifier.width(12.dp))
                IOSSegmented(
                    options = listOf("No limit", "Normal user"),
                    selected = if (state.unlimited) 0 else 1,
                    onSelect = { vm.setPreviewUnlimited(it == 0) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (couponOpen) CouponDialog(vm) { couponOpen = false }
}

// ---------- Prices ----------

private fun money(micros: Long, currency: String): String {
    val f = NumberFormat.getCurrencyInstance(Locale.getDefault())
    runCatching { f.currency = Currency.getInstance(currency) }
    f.maximumFractionDigits = 0
    f.minimumFractionDigits = 0
    return f.format((micros / 1_000_000.0).roundToInt())
}

/** Google Play price of a pack, or ₹7 × GB when Play isn't available. */
private fun priceText(state: UiState, gb: Int): String {
    val pack = state.packFor(gb)
    return if (pack != null) money(pack.priceMicros, pack.currency) else money(gb * RUPEES_PER_GB * 1_000_000L, "INR")
}

// ---------- Small parts ----------

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val alpha by animateFloatAsState(if (selected) 1f else 0f, label = "chip")
    Box(
        Modifier
            .clip(CircleShape)
            .background(p.card)
            .background(Brush.horizontalGradient(p.brand.map { it.copy(alpha = 0.28f * alpha) }))
            .border(1.dp, if (selected) p.gradB else p.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = p.label, maxLines = 1)
    }
}

@Composable
private fun Point(text: String) {
    val p = LocalPalette.current
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = p.green, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.label)
    }
}

@Composable
private fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.Underline),
        color = p.label,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    )
}

// ---------- Coupon ----------

@Composable
fun CouponDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val apply = {
        if (!checking && code.isNotBlank()) {
            checking = true
            vm.redeemCoupon(code) { err ->
                checking = false
                if (err == null) onDismiss() else error = err
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.card2,
        title = { Text("Have a coupon code?", color = p.label) },
        text = {
            Column {
                Text("Enter the code you received.", style = MaterialTheme.typography.bodyMedium, color = p.secondary)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.uppercase().take(24)
                        error = null
                    },
                    singleLine = true,
                    placeholder = { Text("SC-XXXX-XXXX-XXXX", color = p.tertiary) },
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Done,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = p.label,
                        unfocusedTextColor = p.label,
                        focusedBorderColor = p.gradB,
                        unfocusedBorderColor = p.border,
                        cursorColor = p.accent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = p.red)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { apply() }, enabled = !checking && code.isNotBlank()) {
                Text(if (checking) "Checking…" else "Apply", color = p.accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = p.secondary) }
        },
    )
}
