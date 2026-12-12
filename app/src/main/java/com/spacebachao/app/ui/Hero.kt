package com.spacebachao.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.PlayCircle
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
import com.spacebachao.app.AppViewModel
import com.spacebachao.app.UiState
import com.spacebachao.app.ads.Ads
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import java.text.NumberFormat

/** Shown only when there is something worth doing (at least this much can be freed). */
internal const val HERO_MIN_BYTES = 50_000_000L

/**
 * Home's first card: about how much space the remaining photos and videos could give back, and one button
 * that selects the files that free the most.
 */
@Composable
fun SavingsHero(state: UiState, onBiggest: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val pot = state.potential
    if (pot.bytes < HERO_MIN_BYTES) return
    val nf = NumberFormat.getIntegerInstance()
    val parts = buildList {
        if (pot.photos > 0) add("${nf.format(pot.photos)} ${if (pot.photos == 1) "photo" else "photos"}")
        if (pot.videos > 0) add("${nf.format(pot.videos)} ${if (pot.videos == 1) "video" else "videos"}")
    }
    GlassCard(modifier, strong = true, shape = RoundedCornerShape(26.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(p.brand)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Caps("You can free up about")
                GradientText(pot.bytes.readableSize(), MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${parts.joinToString(" and ")} can shrink, same quality",
                    style = MaterialTheme.typography.bodySmall,
                    color = p.secondary,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        GlossyButton("Select the biggest wins", onBiggest, Modifier.fillMaxWidth(), icon = Icons.Filled.Bolt, height = 48.dp)
    }
}

/**
 * Free plan: "Watch a short ad, get 1 GB free" (the user chooses to watch it; a couple of times a day).
 * Shows nothing on Pro or once today's ads are used.
 */
@Composable
fun EarnSpaceButton(state: UiState, vm: AppViewModel, modifier: Modifier = Modifier) {
    if (!state.canEarnBonus) return
    val p = LocalPalette.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { Ads.preloadRewarded(context) }
    val left = AppViewModel.MAX_REWARDS_PER_DAY - state.rewardsToday
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GlassButton(
            if (state.online) "Watch a short ad · get 1 GB free" else "Turn on the internet to earn 1 GB free",
            {
                val activity = context.findActivity()
                when {
                    !state.online -> openInternetPanel(context)
                    activity == null || !Ads.showRewarded(activity) { vm.onRewardEarned() } -> vm.onRewardUnavailable()
                }
            },
            Modifier.fillMaxWidth(),
            textColor = p.accentLight,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.PlayCircle, contentDescription = null, tint = p.tertiary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                "$left left today · ads keep the free plan free",
                style = MaterialTheme.typography.labelSmall,
                color = p.tertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}
