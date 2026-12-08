package com.spacebachao.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacebachao.app.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Opening animation (about 1.5 s): the logo grows in, its two arrows press towards the middle line once
 * (the "compress" move) and let go, the name slides up, then everything fades into the app. No bounce.
 */
@Composable
fun LogoSplash(onDone: () -> Unit) {
    val p = LocalPalette.current
    val appear = remember { Animatable(0f) }
    val squeeze = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    val done by rememberUpdatedState(onDone)

    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        launch { words.animateTo(1f, tween(420, easing = LinearOutSlowInEasing)) }
        squeeze.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
        squeeze.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
        delay(260)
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
            AnimatedLogo(
                104.dp,
                squeeze.value,
                Modifier.graphicsLayer {
                    val s = 0.6f + 0.4f * appear.value
                    scaleX = s
                    scaleY = s * (1f - 0.05f * squeeze.value)
                    alpha = appear.value
                },
            )
            Spacer(Modifier.height(26.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = words.value
                    translationY = (1f - words.value) * 18.dp.toPx()
                },
            ) {
                Row {
                    Text("Storage ", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = p.label)
                    GradientText("Compressor", MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
                }
                Spacer(Modifier.height(6.dp))
                Text("Free up space · 100% on your phone", style = MaterialTheme.typography.bodyMedium, color = p.secondary)
            }
        }
    }
}

/** The app logo, with the arrows moved towards the middle by [squeeze] (0 = normal, 1 = pressed). */
@Composable
private fun AnimatedLogo(size: Dp, squeeze: Float, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Canvas(
        modifier
            .size(size)
            .shadow(size / 4, RoundedCornerShape(size * 0.26f), clip = false, ambientColor = p.gradC, spotColor = p.gradC)
    ) {
        val s = this.size.minDimension
        val r = CornerRadius(s * 0.26f, s * 0.26f)
        drawRoundRect(brush = Brush.linearGradient(p.logo, start = Offset.Zero, end = Offset(s, s)), cornerRadius = r)
        drawRoundRect(
            brush = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.25f), 0.55f to Color.Transparent),
            cornerRadius = r,
        )
        val w = s * 0.075f
        val c = Color.White
        val cx = s / 2
        val d = s * 0.07f * squeeze
        // middle line gets a little wider while pressed
        val half = s * (0.23f + 0.04f * squeeze)
        drawLine(c, Offset(cx - half, s * 0.5f), Offset(cx + half, s * 0.5f), w, StrokeCap.Round)
        // top arrow pointing down
        drawLine(c, Offset(cx, s * 0.17f + d), Offset(cx, s * 0.40f + d), w, StrokeCap.Round)
        drawLine(c, Offset(cx - s * 0.12f, s * 0.29f + d), Offset(cx, s * 0.41f + d), w, StrokeCap.Round)
        drawLine(c, Offset(cx + s * 0.12f, s * 0.29f + d), Offset(cx, s * 0.41f + d), w, StrokeCap.Round)
        // bottom arrow pointing up
        drawLine(c, Offset(cx, s * 0.83f - d), Offset(cx, s * 0.60f - d), w, StrokeCap.Round)
        drawLine(c, Offset(cx - s * 0.12f, s * 0.71f - d), Offset(cx, s * 0.59f - d), w, StrokeCap.Round)
        drawLine(c, Offset(cx + s * 0.12f, s * 0.71f - d), Offset(cx, s * 0.59f - d), w, StrokeCap.Round)
    }
}
