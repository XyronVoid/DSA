package com.spacebachao.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.spacebachao.app.data.Quality
import com.spacebachao.app.engine.Estimate
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import kotlin.math.roundToInt

/** Before → after sizes for the selection (MB or KB, whichever reads better). Layout never jumps. */
@Composable
fun EstimateRow(estimate: Estimate?, working: Boolean, fallbackBefore: Long, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.card)
            .border(1.dp, p.border, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Caps("Now")
            Text(
                (estimate?.before ?: fallbackBefore).readableSize(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = p.label,
                maxLines = 1,
            )
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = p.secondary, modifier = Modifier.size(18.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Caps(if (working) "After · updating" else "After")
            if (estimate == null) {
                Text("…", style = MaterialTheme.typography.titleMedium, color = p.secondary)
            } else {
                GradientText("~" + estimate.after.readableSize(), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
        Column(Modifier.widthIn(min = 72.dp), horizontalAlignment = Alignment.End) {
            Text(
                if (estimate != null && estimate.saved > 0) "−${estimate.percent}%" else if (estimate != null) "0%" else " ",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = p.green,
                maxLines = 1,
            )
            Text(
                if (estimate != null && estimate.saved > 0) "saves ${estimate.saved.readableSize()}" else if (estimate != null) "no saving" else " ",
                style = MaterialTheme.typography.labelSmall,
                color = p.secondary,
                maxLines = 1,
            )
        }
    }
}
