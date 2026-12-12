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
 * The logo: two arrows pressing towards a line, on the cyan → violet tile.
 * [squeeze] 0 = normal; 1 = arrows pressed towards the line (the "compress" move in the opening animation).
 * [shine] -1 = none; 0..1 = a soft light sweeping across the tile.
 * The launcher icon (res/drawable/ic_launcher_foreground.xml) and the store icon use the same shapes.
 */
fun DrawScope.drawLogoMark(p: Palette, squeeze: Float = 0f, shine: Float = -1f) {
    val s = size.minDimension
    val corner = CornerRadius(s * 0.26f, s * 0.26f)
    drawRoundRect(brush = Brush.linearGradient(p.logo, start = Offset.Zero, end = Offset(s, s)), size = Size(s, s), cornerRadius = corner)
    drawRoundRect(
        brush = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.25f), 0.55f to Color.Transparent, endY = s),
        size = Size(s, s),
        cornerRadius = corner,
    )
    val w = s * 0.075f
    val c = Color.White
    val cx = s / 2
    val d = s * 0.07f * squeeze
    // Middle line gets a little wider while pressed
    val half = s * (0.23f + 0.04f * squeeze)
    drawLine(c, Offset(cx - half, s * 0.5f), Offset(cx + half, s * 0.5f), w, StrokeCap.Round)
    // Top arrow pointing down
    drawLine(c, Offset(cx, s * 0.17f + d), Offset(cx, s * 0.40f + d), w, StrokeCap.Round)
    drawLine(c, Offset(cx - s * 0.12f, s * 0.29f + d), Offset(cx, s * 0.41f + d), w, StrokeCap.Round)
    drawLine(c, Offset(cx + s * 0.12f, s * 0.29f + d), Offset(cx, s * 0.41f + d), w, StrokeCap.Round)
    // Bottom arrow pointing up
    drawLine(c, Offset(cx, s * 0.83f - d), Offset(cx, s * 0.60f - d), w, StrokeCap.Round)
    drawLine(c, Offset(cx - s * 0.12f, s * 0.71f - d), Offset(cx, s * 0.59f - d), w, StrokeCap.Round)
    drawLine(c, Offset(cx + s * 0.12f, s * 0.71f - d), Offset(cx, s * 0.59f - d), w, StrokeCap.Round)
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
 * Opening animation (about 1.6 s): the logo grows in, its two arrows press towards the middle line once
 * (the "compress" move) and let go while a light sweeps across, the name slides up, then it fades into the app.
 */
@Composable
fun LogoSplash(onDone: () -> Unit) {
    val p = LocalPalette.current
    val appear = remember { Animatable(0f) }
    val squeeze = remember { Animatable(0f) }
    val shine = remember { Animatable(-1f) }
    val words = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)

    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        launch { words.animateTo(1f, tween(420, easing = LinearOutSlowInEasing)) }
        squeeze.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
        launch {
            shine.snapTo(0f)
            shine.animateTo(1f, tween(460, easing = LinearEasing))
            shine.snapTo(-1f)
        }
        squeeze.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
        delay(300)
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
                        val sc = 0.6f + 0.4f * appear.value
                        scaleX = sc
                        scaleY = sc * (1f - 0.05f * squeeze.value)
                        alpha = appear.value
                    }
                    .size(104.dp)
                    .shadow(26.dp, RoundedCornerShape(27.dp), clip = false, ambientColor = p.gradC, spotColor = p.gradC)
            ) { drawLogoMark(p, squeeze.value, shine.value) }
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
