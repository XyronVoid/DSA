package com.spacebachao.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Where each button of the screen is, so the tour can point at it. */
class TourTargets {
    val rects = mutableStateMapOf<String, Rect>()
}

val LocalTourTargets = staticCompositionLocalOf<TourTargets?> { null }

/** Marks a button or card that the quick guide can highlight. */
fun Modifier.tourTarget(id: String): Modifier = composed {
    val targets = LocalTourTargets.current
    if (targets == null) {
        Modifier
    } else {
        DisposableEffect(id) { onDispose { targets.rects.remove(id) } }
        Modifier.onGloballyPositioned { targets.rects[id] = it.boundsInWindow() }
    }
}

/** One stop of the guide: the button to highlight and what it does. */
class TourStep(val id: String, val title: String, val text: String)

/**
 * Quick guide in the style of the Teji app: the screen is dimmed, the real button is cut out and outlined,
 * and a card explains it (STEP x OF y, Back, Next, Skip). Steps whose button isn't on screen are skipped.
 * [onStep] runs before a step is shown (e.g. to scroll or to show the Compress panel).
 */
@Composable
fun TourOverlay(
    steps: List<TourStep>,
    targets: TourTargets,
    onStep: suspend (TourStep) -> Unit,
    onFinish: () -> Unit,
) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    var index by remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var cardHeight by remember { mutableIntStateOf(0) }
    val finish by rememberUpdatedState(onFinish)
    val step = steps.getOrNull(index)

    LaunchedEffect(index) {
        if (index < 0) {
            index = 0
            forward = true
            return@LaunchedEffect
        }
        val s = steps.getOrNull(index)
        if (s == null) {
            finish()
            return@LaunchedEffect
        }
        onStep(s)
        var waited = 0
        while (targets.rects[s.id] == null && waited < 900) {
            delay(50)
            waited += 50
        }
        if (targets.rects[s.id] == null) index += if (forward) 1 else -1
    }

    val raw = step?.let { targets.rects[it.id] }
    val pad = with(density) { 6.dp.toPx() }
    val hole = raw?.let { Rect(it.left - origin.x - pad, it.top - origin.y - pad, it.right - origin.x + pad, it.bottom - origin.y + pad) }
    // The cut-out glides from one button to the next (no bounce)
    val anim = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    var hadHole by remember { mutableStateOf(false) }
    LaunchedEffect(hole) {
        if (hole == null) return@LaunchedEffect
        if (!hadHole) {
            anim.snapTo(hole)
            hadHole = true
        } else {
            anim.animateTo(hole, tween(260))
        }
    }
    val shown = anim.value

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() }
            // The guide is in front: taps don't reach the screen below
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val maxH = with(density) { maxHeight.toPx() }
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(Color.Black.copy(alpha = 0.74f))
            if (hole != null) {
                val r = CornerRadius(22.dp.toPx())
                drawRoundRect(Color.Black, shown.topLeft, shown.size, r, blendMode = BlendMode.Clear)
                drawRoundRect(p.gradB, shown.topLeft, shown.size, r, style = Stroke(2.dp.toPx()))
            }
        }

        if (step != null) {
            val gap = with(density) { 14.dp.toPx() }
            val margin = with(density) { 24.dp.toPx() }
            val h = if (cardHeight > 0) cardHeight.toFloat() else with(density) { 190.dp.toPx() }
            val y = when {
                hole == null -> (maxH - h) / 2
                hole.bottom + gap + h <= maxH - margin -> hole.bottom + gap
                hole.top - gap - h >= margin -> hole.top - gap - h
                else -> (maxH - h - margin).coerceAtLeast(margin)
            }
            Column(
                Modifier
                    .offset { IntOffset(0, y.roundToInt()) }
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .onSizeChanged { cardHeight = it.height }
                    .background(p.card2, RoundedCornerShape(24.dp))
                    .border(1.dp, p.border, RoundedCornerShape(24.dp))
                    .padding(18.dp)
            ) {
                Caps("Step ${index + 1} of ${steps.size}", color = p.accentLight)
                Spacer(Modifier.height(6.dp))
                Text(step.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = p.label)
                Spacer(Modifier.height(6.dp))
                Text(step.text, style = MaterialTheme.typography.bodyMedium, color = p.secondary)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        "Skip",
                        style = MaterialTheme.typography.titleSmall,
                        color = p.secondary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { finish() }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    if (index > 0) {
                        GlassButton(
                            "Back",
                            {
                                forward = false
                                index -= 1
                            },
                            Modifier.width(92.dp),
                            height = 44.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    val last = index == steps.lastIndex
                    GlossyButton(
                        if (last) "Got it" else "Next",
                        {
                            if (last) {
                                finish()
                            } else {
                                forward = true
                                index += 1
                            }
                        },
                        Modifier.width(110.dp),
                        height = 44.dp,
                    )
                }
            }
        }
    }
}
