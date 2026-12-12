package com.spacebachao.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacebachao.app.ui.theme.LocalPalette
import com.spacebachao.app.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The logo: a photo card squeezed by two chevrons, on the cyan → violet tile.
 * [spread] 0 = normal; 1 = card stretched wide and chevrons apart (start of the opening animation).
 * [shine] -1 = none; 0..1 = a soft light sweeping across the tile.
 * The launcher icon (res/drawable/ic_launcher_foreground.xml) and the store icon use the same shapes.
 */
fun DrawScope.drawLogoMark(p: Palette, spread: Float = 0f, shine: Float = -1f) {
    val s = size.minDimension
    val corner = CornerRadius(s * 0.26f, s * 0.26f)
    val tile = Brush.linearGradient(p.logo, start = Offset.Zero, end = Offset(s, s))
    drawRoundRect(brush = tile, size = Size(s, s), cornerRadius = corner)

    // Photo card
    val cw = s * 0.40f * (1f + 0.32f * spread)
    val ch = s * 0.34f * (1f - 0.06f * spread)
    val left = (s - cw) / 2f
    val top = (s - ch) / 2f
    drawRoundRect(Color.White, topLeft = Offset(left, top), size = Size(cw, ch), cornerRadius = CornerRadius(s * 0.07f, s * 0.07f))
    // Sun and mountains, in the tile's colours so they read as cut-outs
    drawCircle(tile, radius = ch * 0.11f, center = Offset(left + cw * 0.28f, top + ch * 0.32f))
    val hills = Path().apply {
        moveTo(left + cw * 0.12f, top + ch * 0.86f)
        lineTo(left + cw * 0.42f, top + ch * 0.42f)
        lineTo(left + cw * 0.60f, top + ch * 0.62f)
        lineTo(left + cw * 0.72f, top + ch * 0.50f)
        lineTo(left + cw * 0.88f, top + ch * 0.86f)
        close()
    }
    drawPath(hills, tile)

    // Chevrons pressing the card from both sides
    val depth = s * 0.075f
    val half = s * 0.11f
    val gap = s * 0.06f
    val cy = s / 2f
    val lx = left - gap
    val rx = left + cw + gap
    val stroke = Stroke(width = s * 0.065f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply { moveTo(lx - depth, cy - half); lineTo(lx, cy); lineTo(lx - depth, cy + half) }, Color.White, style = stroke)
    drawPath(Path().apply { moveTo(rx + depth, cy - half); lineTo(rx, cy); lineTo(rx + depth, cy + half) }, Color.White, style = stroke)

    // Soft light on the top half
    drawRoundRect(
        brush = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.20f), 0.55f to Color.Transparent, endY = s),
        size = Size(s, s),
        cornerRadius = corner,
    )
    if (shine in 0f..1f) {
        val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, s, s, corner)) }
        clipPath(clip) {
            val x = -s * 0.7f + shine * s * 2.2f
            drawRect(
                Brush.linearGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.38f),
                    1f to Color.Transparent,
                    start = Offset(x, 0f),
                    end = Offset(x + s * 0.45f, s * 0.45f),
                ),
                size = Size(s, s),
            )
        }
    }
}

/** The app logo (static). */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(
        modifier
            .size(size)
            .shadow(size / 4, RoundedCornerShape(size * 0.26f), clip = false, ambientColor = p.gradC, spotColor = p.gradC)
    ) { drawLogoMark(p) }
}

/**
 * Opening animation (about 1.6 s): the tile fades in with the photo stretched wide, the chevrons press it into
 * shape (the "compress" move), a light sweeps across, the name slides up, then everything fades into the app.
 */
@Composable
fun LogoSplash(onDone: () -> Unit) {
    val p = LocalPalette.current
    val appear = remember { Animatable(0f) }
    val spread = remember { Animatable(1f) }
    val shine = remember { Animatable(-1f) }
    val words = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)

    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        launch { words.animateTo(1f, tween(460, delayMillis = 140, easing = LinearOutSlowInEasing)) }
        spread.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
        shine.snapTo(0f)
        shine.animateTo(1f, tween(460, easing = LinearEasing))
        shine.snapTo(-1f)
        delay(160)
        fade.animateTo(0f, tween(260))
        done()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(p.background)
            // Taps wait until the app is shown
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier
                    .graphicsLayer {
                        val sc = 0.72f + 0.28f * appear.value
                        scaleX = sc
                        scaleY = sc
                        alpha = appear.value
                    }
                    .size(112.dp)
                    .shadow(28.dp, RoundedCornerShape(29.dp), clip = false, ambientColor = p.gradC, spotColor = p.gradC)
            ) { drawLogoMark(p, spread.value, shine.value) }
            Spacer(Modifier.height(26.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = words.value
                    translationY = (1f - words.value) * 18.dp.toPx()
                },
            ) {
                Wordmark(MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(6.dp))
                Text("Free up space. Keep every memory.", style = MaterialTheme.typography.bodyMedium, color = p.secondary)
            }
        }
    }
}
