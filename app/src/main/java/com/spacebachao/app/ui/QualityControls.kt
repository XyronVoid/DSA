package com.spacebachao.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spacebachao.app.data.Quality
import com.spacebachao.app.engine.Estimate
import com.spacebachao.app.readableSize
import com.spacebachao.app.ui.theme.LocalPalette
import kotlin.math.roundToInt

/** "How much quality to keep": 10% to 95% in steps of 5, with the level's name. */
@Composable
fun QualitySlider(quality: Quality, onChange: (Int) -> Unit, modifier: Modifier = Modifier, showDescription: Boolean = false) {
    val p = LocalPalette.current
    var value by remember { mutableFloatStateOf(quality.level.toFloat()) }
    LaunchedEffect(quality.level) { value = quality.level.toFloat() }
    val shown = Quality.of(value.roundToInt())
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Quality", style = MaterialTheme.typography.titleSmall, color = p.label, modifier = Modifier.weight(1f))
            Text(
                "${shown.level}%",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = p.label,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                shown.label,
                style = MaterialTheme.typography.labelMedium,
                color = p.accentLight,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.gradB.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Slider(
            value = value,
            onValueChange = {
                value = it
                onChange(it.roundToInt())
            },
            valueRange = Quality.MIN.toFloat()..Quality.MAX.toFloat(),
            steps = (Quality.MAX - Quality.MIN) / Quality.STEP - 1,
            colors = SliderDefaults.colors(
                thumbColor = p.gradB,
                activeTrackColor = p.gradB,
                inactiveTrackColor = p.track,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.height(36.dp),
        )
        Row {
            Text("Smaller file", style = MaterialTheme.typography.labelSmall, color = p.tertiary, modifier = Modifier.weight(1f))
            Text("Better quality", style = MaterialTheme.typography.labelSmall, color = p.tertiary)
        }
        if (showDescription) {
            Spacer(Modifier.height(6.dp))
            Text(shown.description, style = MaterialTheme.typography.bodySmall, color = p.secondary)
        }
    }
}

/** Before → after sizes for the selection (MB or KB, whichever reads better). */
@Composable
fun EstimateRow(estimate: Estimate?, working: Boolean, fallbackBefore: Long, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val fade by animateFloatAsState(if (working) 0.55f else 1f, label = "estimate")
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.card)
            .matte(0.4f)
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
            )
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = p.secondary, modifier = Modifier.size(18.dp))
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp)
                .alpha(fade)
        ) {
            Caps("After")
            if (estimate == null) {
                Text("Working…", style = MaterialTheme.typography.titleMedium, color = p.secondary)
            } else {
                GradientText("~" + estimate.after.readableSize(), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            }
        }
        Box(Modifier.alpha(fade), contentAlignment = Alignment.CenterEnd) {
            if (estimate != null && estimate.saved > 0) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "−${estimate.percent}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.green,
                    )
                    Text(
                        "saves ${estimate.saved.readableSize()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = p.secondary,
                    )
                }
            } else if (estimate != null) {
                Text("No saving", style = MaterialTheme.typography.labelMedium, color = p.secondary)
            }
        }
    }
}
