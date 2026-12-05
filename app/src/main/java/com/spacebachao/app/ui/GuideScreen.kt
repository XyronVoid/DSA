package com.spacebachao.app.ui

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.launch

private class GuidePage(
    val icon: ImageVector?,
    val step: String,
    val title: String,
    val body: String,
    val points: List<String>,
)

private val PAGES = listOf(
    GuidePage(
        icon = null,
        step = "WELCOME",
        title = "Free up space without losing a single memory",
        body = "Storage Compressor makes your photos, videos and PDFs smaller while they look the same. " +
            "Everything happens on your phone.",
        points = listOf(
            "No internet permission: files never leave your phone",
            "Dates, locations and camera details are kept",
            "Every feature is free; plans only add more space",
        ),
    ),
    GuidePage(
        icon = Icons.Outlined.DataUsage,
        step = "STEP 1",
        title = "See what fills your phone",
        body = "The ring on the home screen shows photos, videos, apps, system and other space.",
        points = listOf(
            "Tap any row to see what it holds and what can be freed",
            "Allow Usage access once to see how much apps take",
        ),
    ),
    GuidePage(
        icon = Icons.Outlined.Tune,
        step = "STEP 2",
        title = "Pick files and set the quality",
        body = "Choose a tab, tap files, or hold and slide to select many. Then move the quality slider.",
        points = listOf(
            "The app shows the size now and after, before anything changes",
            "75% (Balanced) looks the same as the original",
            "Below 50%, photos also get a smaller resolution",
        ),
    ),
    GuidePage(
        icon = Icons.Outlined.SwapHoriz,
        step = "STEP 3",
        title = "Replace, or keep both",
        body = "Replace puts the smaller file in place of the original and frees the space. " +
            "Keep both saves a smaller copy and leaves the original alone.",
        points = listOf(
            "Gallery order stays the same",
            "Motion and portrait photos are skipped so nothing breaks",
        ),
    ),
    GuidePage(
        icon = Icons.Outlined.Delete,
        step = "STEP 4",
        title = "The Bin keeps you safe",
        body = "After Replace, originals wait in the Bin. Open any of them to preview the photo or play the video.",
        points = listOf(
            "Not happy? Restore the original in one tap",
            "Happy? Tap Free up to delete the originals and get the space",
            "Originals are removed automatically after the days you choose",
        ),
    ),
)

/** Quick guide: shown on first launch, and from Settings. */
@Composable
fun GuideScreen(onDone: () -> Unit) {
    val p = LocalPalette.current
    val pager = rememberPagerState(pageCount = { PAGES.size })
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == PAGES.lastIndex

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Quick guide", style = MaterialTheme.typography.titleMedium, color = p.secondary, modifier = Modifier.weight(1f))
            if (!last) {
                Text(
                    "Skip",
                    style = MaterialTheme.typography.titleSmall,
                    color = p.secondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onDone)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
            Page(PAGES[index])
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            PAGES.indices.forEach { i ->
                val w by animateDpAsState(if (i == pager.currentPage) 22.dp else 8.dp, label = "dot")
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .height(8.dp)
                        .width(w)
                        .clip(CircleShape)
                        .background(if (i == pager.currentPage) p.gradB else p.track)
                )
            }
        }
        GlossyButton(
            if (last) "Get started" else "Next",
            {
                if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            },
            Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Page(page: GuidePage) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(0.4f))
        Box(
            Modifier
                .size(132.dp)
                .clip(CookieShape)
                .background(Brush.linearGradient(p.brand))
                .matte(0.45f)
                .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.18f), 0.5f to Color.Transparent)),
            contentAlignment = Alignment.Center,
        ) {
            if (page.icon != null) {
                Icon(page.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(58.dp))
            } else {
                AppLogo(72.dp)
            }
        }
        Spacer(Modifier.height(28.dp))
        Caps(page.step, color = p.accentLight)
        Spacer(Modifier.height(8.dp))
        Text(
            page.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = p.label,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            page.body,
            style = MaterialTheme.typography.bodyLarge,
            color = p.secondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .glass(p, RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            page.points.forEach { point ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(p.green.copy(alpha = 0.18f))
                            .border(1.dp, p.green.copy(alpha = 0.5f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = p.green, modifier = Modifier.size(12.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(point, style = MaterialTheme.typography.bodyMedium, color = p.label)
                }
            }
        }
        Spacer(Modifier.weight(0.6f))
        if (page.step == "WELCOME") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = p.tertiary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Works offline", style = MaterialTheme.typography.labelMedium, color = p.tertiary)
            }
        }
    }
}
