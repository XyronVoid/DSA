package com.spacebachao.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spacebachao.app.ui.theme.LocalPalette
import com.spacebachao.app.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Android 16 style (Material 3 Expressive): big rounded shapes that morph when pressed, springy motion,
// wavy progress. Surfaces have a matte finish (fine grain) with a light gloss on top.

/** Bouncy spring used for presses and shape changes. */
private fun <T> bouncy(stiffness: Float = 500f) = spring<T>(dampingRatio = 0.55f, stiffness = stiffness)

/** Fine film grain: drawn over surfaces so they look matte instead of plastic. */
private val Grain: ShaderBrush by lazy {
    val n = 128
    val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
    val rnd = java.util.Random(7)
    val px = IntArray(n * n) {
        val v = rnd.nextInt(256)
        android.graphics.Color.argb(14 + rnd.nextInt(26), v, v, v)
    }
    bmp.setPixels(px, 0, n, 0, 0, n, n)
    ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** Matte grain over whatever is behind (use after a background). */
fun Modifier.matte(strength: Float = 0.5f): Modifier = this.background(Grain, alpha = strength)

/** Soft light on the top half: the "glossy" part. */
private val Gloss = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 0.45f to Color.Transparent)

/** Android 16 "cookie" shape (scalloped circle), used for success badges. */
val CookieShape: Shape = GenericShape { size, _ ->
    val bumps = 9
    val cx = size.width / 2
    val cy = size.height / 2
    val r = min(size.width, size.height) / 2
    val amp = r * 0.075f
    val steps = 180
    for (i in 0..steps) {
        val a = 2 * PI * i / steps
        val rr = r - amp + amp * cos(bumps * a)
        val x = cx + (rr * cos(a)).toFloat()
        val y = cy + (rr * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Card: frosted matte surface with a soft top gloss and a thin light rim. */
fun Modifier.glass(
    p: Palette,
    shape: Shape = RoundedCornerShape(28.dp),
    strong: Boolean = false,
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 0.dp,
): Modifier = this
    .clip(shape)
    .background(
        Brush.verticalGradient(
            if (strong) listOf(p.card2.copy(alpha = 0.96f), p.card.copy(alpha = 0.94f))
            else listOf(p.card2.copy(alpha = 0.78f), p.card.copy(alpha = 0.72f))
        )
    )
    .matte(0.55f)
    .background(Gloss)
    .border(
        1.dp,
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f), p.gradC.copy(alpha = 0.14f))),
        shape,
    )

/** Navy background with a teal glow at the top and a purple glow at the bottom, matte grain on top. */
@Composable
fun AppBackground(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(p.background)
            .drawBehind {
                val w = size.width
                val h = size.height
                fun glow(color: Color, cx: Float, cy: Float, radius: Float) {
                    val c = Offset(cx, cy)
                    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center = c, radius = radius), radius, c)
                }
                glow(p.glowTeal, w * 0.15f, h * 0.10f, w * 0.95f)
                glow(p.glowPurple, w * 0.95f, h * 0.88f, w * 1.05f)
            }
            .matte(0.35f)
    ) { content() }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    shape: Shape = RoundedCornerShape(28.dp),
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxWidth()
            .glass(p, shape, strong)
            .padding(padding),
        content = content,
    )
}

/** Small caps label. */
@Composable
fun Caps(text: String, color: Color? = null, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = color ?: p.secondary, modifier = modifier)
}

/** Text painted with the brand gradient. */
@OptIn(ExperimentalTextApi::class)
@Composable
fun GradientText(text: String, style: TextStyle, modifier: Modifier = Modifier, colors: List<Color>? = null) {
    val p = LocalPalette.current
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(brush = Brush.linearGradient(colors ?: p.brand))) { append(text) }
        },
        style = style,
        modifier = modifier,
        maxLines = 1,
    )
}

/** "Storage Compressor" with "Compressor" in the brand gradient, like the logo. */
@OptIn(ExperimentalTextApi::class)
@Composable
fun Wordmark(style: TextStyle, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = p.label)) { append("Storage ") }
            withStyle(SpanStyle(brush = Brush.linearGradient(p.brand))) { append("Compressor") }
        },
        style = style,
        modifier = modifier,
        maxLines = 1,
    )
}

/** The app logo: gradient rounded square with two arrows pressing towards a line. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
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
        drawLine(c, Offset(s * 0.27f, s * 0.5f), Offset(s * 0.73f, s * 0.5f), w, StrokeCap.Round)
        drawLine(c, Offset(cx, s * 0.17f), Offset(cx, s * 0.40f), w, StrokeCap.Round)
        drawLine(c, Offset(cx - s * 0.12f, s * 0.29f), Offset(cx, s * 0.41f), w, StrokeCap.Round)
        drawLine(c, Offset(cx + s * 0.12f, s * 0.29f), Offset(cx, s * 0.41f), w, StrokeCap.Round)
        drawLine(c, Offset(cx, s * 0.83f), Offset(cx, s * 0.60f), w, StrokeCap.Round)
        drawLine(c, Offset(cx - s * 0.12f, s * 0.71f), Offset(cx, s * 0.59f), w, StrokeCap.Round)
        drawLine(c, Offset(cx + s * 0.12f, s * 0.71f), Offset(cx, s * 0.59f), w, StrokeCap.Round)
    }
}

/**
 * Android 16 connected button group: separate pills with small gaps. The selected one becomes fully round,
 * grows a little and shows a check; others have tighter inner corners. Everything springs.
 */
@Composable
fun IOSSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { i, label ->
            val isSel = i == selected
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val outer = 24.dp
            val inner by animateDpAsState(
                when {
                    isSel -> 24.dp
                    pressed -> 16.dp
                    else -> 8.dp
                },
                bouncy(),
                label = "inner",
            )
            val shape = RoundedCornerShape(
                topStart = if (i == 0) outer else inner,
                bottomStart = if (i == 0) outer else inner,
                topEnd = if (i == options.lastIndex) outer else inner,
                bottomEnd = if (i == options.lastIndex) outer else inner,
            )
            val scale by animateFloatAsState(if (pressed) 0.95f else 1f, bouncy(600f), label = "press")
            val weight by animateFloatAsState(if (isSel) 1.15f else 1f, bouncy(400f), label = "grow")
            Box(
                Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(shape)
                    .background(if (isSel) Brush.horizontalGradient(p.brand) else SolidColor(p.card2))
                    .matte(if (isSel) 0.45f else 0.5f)
                    .background(Gloss)
                    .border(1.dp, if (isSel) Color.White.copy(alpha = 0.22f) else p.border, shape)
                    .clickable(interactionSource = interaction, indication = null) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSel) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) Color.White else p.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Main button: matte gradient pill with a light gloss; squishes and squares its corners when pressed. */
@Composable
fun GlossyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    colors: List<Color>? = null,
    textColor: Color? = null,
    height: Dp = 56.dp,
) {
    val p = LocalPalette.current
    val c = colors ?: p.brand
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, bouncy(), label = "press")
    val corner by animateDpAsState(if (pressed) 18.dp else height / 2, bouncy(), label = "corner")
    val shape = RoundedCornerShape(corner)
    val fg = textColor ?: Color.White
    Box(
        modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(16.dp, shape, clip = false, ambientColor = c.last(), spotColor = c.last())
            .clip(shape)
            .background(Brush.horizontalGradient(c))
            .matte(0.5f)
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.Transparent))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.04f))), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                color = fg,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Secondary button: matte tonal pill with a gradient rim; same press morph. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textColor: Color? = null,
    height: Dp = 52.dp,
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, bouncy(), label = "press")
    val corner by animateDpAsState(if (pressed) 16.dp else height / 2, bouncy(), label = "corner")
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(p.card2)
            .matte(0.5f)
            .background(Gloss)
            .border(1.dp, Brush.horizontalGradient(p.brand.map { it.copy(alpha = 0.55f) }), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = textColor ?: p.label,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Icon button for the top bar: round, squares off a little when pressed. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color? = null,
    badge: String? = null,
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) 14.dp else 22.dp, bouncy(), label = "corner")
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, bouncy(), label = "press")
    val shape = RoundedCornerShape(corner)
    Box {
        Box(
            Modifier
                .size(44.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .background(p.card2)
                .matte(0.5f)
                .background(Gloss)
                .border(1.dp, p.border, shape)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = contentDescription, tint = tint ?: p.label, modifier = Modifier.size(20.dp))
        }
        if (badge != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-2).dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(p.brand))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(badge, color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Large bold title with optional back button and trailing actions. brand = logo + gradient wordmark. */
@Composable
fun LargeTitle(
    title: String,
    onBack: (() -> Unit)? = null,
    brand: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onBack != null) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
            }
            if (brand) AppLogo(40.dp)
            Spacer(Modifier.weight(1f))
            actions()
        }
        if (brand) {
            Wordmark(MaterialTheme.typography.headlineMedium, Modifier.padding(top = 12.dp, bottom = 16.dp))
        } else {
            Text(
                title,
                style = MaterialTheme.typography.displaySmall,
                color = p.label,
                modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
            )
        }
    }
}

/**
 * Android 16 wavy progress bar: the filled part is a gentle moving wave, then a gap, the flat track and a
 * small stop dot. Goes flat when full.
 */
@Composable
fun CapsuleBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 7.dp, colors: List<Color>? = null) {
    val p = LocalPalette.current
    val anim by animateFloatAsState(fraction.coerceIn(0f, 1f), spring(dampingRatio = 0.8f, stiffness = 120f), label = "bar")
    val wave = rememberInfiniteTransition(label = "wave")
    val phase by wave.animateFloat(
        0f,
        (2 * PI).toFloat(),
        infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "phase",
    )
    val thick = height.coerceIn(3.dp, 6.dp)
    val cols = colors ?: p.brand
    Canvas(
        modifier
            .fillMaxWidth()
            .height(thick + 7.dp)
    ) {
        val w = size.width
        val cy = size.height / 2
        val t = thick.toPx()
        val amp = if (anim >= 0.999f) 0f else 2.2.dp.toPx()
        val wavelength = 22.dp.toPx()
        val end = (w * anim).coerceAtMost(w - t / 2)
        if (anim > 0f) {
            val path = Path()
            var x = t / 2
            path.moveTo(x, cy)
            val step = 2f
            while (x <= end) {
                // wave grows in over the first wavelength so the start is flat
                val ramp = min(1f, (x - t / 2) / wavelength)
                val y = cy + amp * ramp * sin(2 * PI * x / wavelength + phase).toFloat()
                path.lineTo(x, y)
                x += step
            }
            drawPath(path, Brush.horizontalGradient(cols, 0f, max(w, 1f)), style = Stroke(t, cap = StrokeCap.Round))
        }
        val gap = 5.dp.toPx()
        val trackStart = if (anim > 0f) end + gap + t else t / 2
        if (trackStart < w - t / 2) {
            drawLine(p.track, Offset(trackStart, cy), Offset(w - t / 2, cy), t, StrokeCap.Round)
            drawCircle(cols.last(), radius = t * 0.32f, center = Offset(w - t / 2, cy))
        }
    }
}

/** Storage bar split into coloured parts (fractions of the whole). */
@Composable
fun SegmentBar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val p = LocalPalette.current
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(p.track, cornerRadius = r)
        val clip = Path().apply {
            addRoundRect(RoundRect(0f, 0f, size.width, size.height, size.height / 2, size.height / 2))
        }
        clipPath(clip) {
            var x = 0f
            val gap = 3.dp.toPx()
            parts.forEach { (fraction, color) ->
                val w = (fraction.coerceIn(0f, 1f) * size.width)
                if (w > 0.5f) {
                    drawRoundRect(
                        color,
                        topLeft = Offset(x, 0f),
                        size = Size((w - gap).coerceAtLeast(1f), size.height),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                    x += w
                }
            }
        }
    }
}

/**
 * Android 16 wavy circular progress. progress = null spins (unknown progress). The wave moves while
 * working and goes flat when done.
 */
@Composable
fun GradientRing(progress: Float?, size: Dp, stroke: Dp, colors: List<Color>) {
    val p = LocalPalette.current
    val motion = rememberInfiniteTransition(label = "ring")
    val rotation by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "rotation")
    val phase by motion.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "phase")
    val animated by animateFloatAsState(progress ?: 0f, spring(dampingRatio = 0.85f, stiffness = 90f), label = "ring")
    Canvas(Modifier.size(size)) {
        val sw = stroke.toPx()
        val done = progress != null && animated >= 0.999f
        val amp = if (done) 0f else sw * 0.32f
        val r = (this.size.minDimension - sw) / 2 - amp
        val c = center
        drawCircle(p.track, r, c, style = Stroke(sw * 0.55f))
        val sweep = if (progress == null) 110f else 360f * animated.coerceIn(0.002f, 1f)
        val start = if (progress == null) rotation - 90f else -90f
        val bumps = 14
        val steps = max(12, (sweep / 1.5f).toInt())
        val path = Path()
        for (i in 0..steps) {
            val deg = start + sweep * i / steps
            val a = deg * PI / 180.0
            val rr = r + amp * sin(bumps * a + phase).toFloat()
            val x = c.x + (rr * cos(a)).toFloat()
            val y = c.y + (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Brush.sweepGradient(colors, c), style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** Thin separator line used inside grouped lists. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(p.separator)
    )
}
