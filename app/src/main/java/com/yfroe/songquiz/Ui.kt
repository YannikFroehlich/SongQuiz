package com.yfroe.songquiz

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Farben aus dem App-Icon (Schallplatte, Koralle, Gelb) plus Partyfarben fuer die Spieler.
object Brand {
    val Night = Color(0xFF0D0D15)
    val Panel = Color(0xFF181826)
    val PanelHigh = Color(0xFF242437)
    val Line = Color(0xFF35354E)
    val Coral = Color(0xFFFF4D6D)
    val Pink = Color(0xFFF15BB5)
    val Sun = Color(0xFFFFD166)
    val Orange = Color(0xFFFF9F1C)
    val Mint = Color(0xFF06D6A0)
    val Sky = Color(0xFF4CC9F0)
    val Violet = Color(0xFF9B5DE5)
    val Lime = Color(0xFFB5E48C)
    val Text = Color(0xFFF5F2EA)
    val Muted = Color(0xFF9C9AB3)
    val Wrong = Color(0xFFFF6B6B)

    // Einmal durch alle Partyfarben, fuer Regenbogen-Kanten, Titel und Equalizer.
    val Rainbow = listOf(Coral, Orange, Sun, Mint, Sky, Violet, Pink)
}

private val playerColors = listOf(
    Brand.Coral, Brand.Sun, Brand.Mint, Brand.Sky, Brand.Violet, Brand.Orange, Brand.Pink, Brand.Lime,
)

fun playerColor(i: Int) = playerColors[i % playerColors.size]

// Verlauf pro Playlist-Kachel; eigene Playlists rotieren durch dieselben Paare.
private val tileGradients = listOf(
    listOf(Brand.Coral, Brand.Violet),
    listOf(Brand.Pink, Brand.Violet),
    listOf(Brand.Sky, Brand.Violet),
    listOf(Brand.Sun, Brand.Orange),
    listOf(Brand.Mint, Brand.Sky),
)

fun tileGradient(i: Int) = tileGradients[i % tileGradients.size]

// Unbounded (Google Fonts, OFL, Lizenz in licenses/): breit und rund wie ein Festival-Plakat. Eine variable Datei
// fuer alle Staerken. Nur fuer Ueberschriften, Zahlen und grosse Knoepfe - als Fliesstext waere sie zu breit.
private fun unbounded(weight: Int) =
    Font(R.font.unbounded, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val Display = FontFamily(listOf(400, 500, 600, 700, 800, 900).map(::unbounded))

// Immer dunkel: Das Design lebt von der Schallplatte auf Nachtblau.
@Composable
fun SongQuizTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Brand.Coral,
            onPrimary = Color.White,
            secondary = Brand.Sun,
            onSecondary = Brand.Night,
            tertiary = Brand.Mint,
            background = Brand.Night,
            onBackground = Brand.Text,
            surface = Brand.Panel,
            onSurface = Brand.Text,
            surfaceVariant = Brand.PanelHigh,
            onSurfaceVariant = Brand.Muted,
            // Dialoge nehmen surfaceContainerHigh; sonst waeren sie Material-grau statt nachtblau.
            surfaceContainer = Brand.Panel,
            surfaceContainerHigh = Brand.PanelHigh,
            surfaceContainerHighest = Brand.PanelHigh,
            outline = Brand.Line,
            outlineVariant = Brand.Line,
            error = Brand.Wrong,
        ),
        // Unbounded ist breiter als Roboto, darum etwas kleiner und enger als die Material-Groessen.
        typography = base.copy(
            displayLarge = base.displayLarge.copy(fontFamily = Display, fontWeight = FontWeight.Black, fontSize = 50.sp, letterSpacing = (-1).sp),
            displayMedium = base.displayMedium.copy(fontFamily = Display, fontWeight = FontWeight.Black, fontSize = 40.sp, letterSpacing = (-1).sp),
            displaySmall = base.displaySmall.copy(fontFamily = Display, fontWeight = FontWeight.Black, fontSize = 32.sp, letterSpacing = (-0.5).sp),
            headlineLarge = base.headlineLarge.copy(fontFamily = Display, fontWeight = FontWeight.Black, fontSize = 28.sp, letterSpacing = (-0.5).sp),
            headlineMedium = base.headlineMedium.copy(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 24.sp),
            titleLarge = base.titleLarge.copy(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 19.sp),
            labelLarge = base.labelLarge.copy(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
        ),
    ) {
        // Ohne Surface waere die Standard-Textfarbe schwarz - auf Nachtblau unsichtbar.
        CompositionLocalProvider(LocalContentColor provides Brand.Text, content = content)
    }
}

// Musiknote im Hintergrund: x und Startversatz 0..1, laps = Durchgaenge pro Animationsrunde (ganzzahlig, damit
// es beim Neustart der Runde nicht springt).
private class FloatingNote(val x: Float, val offset: Float, val laps: Int, val glyph: String, val big: Boolean, val color: Color)

// Funkelnder Punkt im Hintergrund: Position 0..1, beats = Funkeln pro Runde (ganzzahlig, damit es nahtlos weiterlaeuft).
private class Sparkle(val x: Float, val y: Float, val beats: Int, val offset: Float, val radius: Float, val color: Color)

// Langsam wandernde Farbflecken, funkelnde Punkte und aufsteigende Noten; die Hauptfarbe folgt dem Spieler, der dran ist.
// beat: Solange Musik laeuft, pulsieren die Flecken im Takt (120 BPM) und die Noten leuchten etwas mehr.
@Composable
fun AnimatedBackground(accent: Color, beat: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val transition = rememberInfiniteTransition(label = "bg")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing)),
        label = "phase",
    )
    val rise = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(40000, easing = LinearEasing)), label = "rise")
    val pulse = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val beatLevel by animateFloatAsState(if (beat) 1f else 0f, tween(600), label = "beat")
    val tint by animateColorAsState(accent, tween(900), label = "tint")
    val measurer = rememberTextMeasurer()
    val notes = remember {
        List(14) {
            FloatingNote(
                x = Random.nextFloat(), offset = Random.nextFloat(), laps = 1 + Random.nextInt(2),
                glyph = if (Random.nextBoolean()) "♪" else "♫", big = Random.nextBoolean(), color = playerColor(Random.nextInt(8)),
            )
        }
    }
    val sparkles = remember {
        List(28) {
            Sparkle(
                x = Random.nextFloat(), y = Random.nextFloat(), beats = 4 + Random.nextInt(6), offset = Random.nextFloat() * 6.3f,
                radius = 1.5f + Random.nextFloat() * 2f, color = Brand.Rainbow.random(),
            )
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brand.Night)
            .drawBehind {
                val a = phase.value
                val beatNow = beatLevel * pulse.value
                glow(
                    tint,
                    Offset(size.width * (0.2f + 0.15f * cos(a)), size.height * (0.1f + 0.06f * sin(a))),
                    size.width * (1f + 0.08f * beatNow),
                    0.32f + 0.14f * beatNow,
                )
                glow(Brand.Violet, Offset(size.width * (0.95f + 0.08f * sin(a)), size.height * (0.55f + 0.08f * cos(a))), size.width * 0.9f, 0.32f)
                glow(Brand.Sky, Offset(size.width * (0.1f + 0.1f * sin(a + 2f)), size.height * (0.98f + 0.04f * cos(a))), size.width * 0.8f, 0.30f)
                glow(Brand.Pink, Offset(size.width * (0.05f + 0.1f * cos(a + 1f)), size.height * (0.5f + 0.1f * sin(a + 1f))), size.width * 0.7f, 0.22f)
                glow(Brand.Sun, Offset(size.width * (0.9f + 0.08f * cos(a + 3f)), size.height * (0.12f + 0.05f * sin(a + 3f))), size.width * 0.55f, 0.16f)
                sparkles.forEach { s ->
                    val twinkle = 0.5f + 0.5f * sin(a * s.beats + s.offset)
                    val c = Offset(s.x * size.width, s.y * size.height)
                    val r = s.radius.dp.toPx() * (0.6f + 0.6f * twinkle)
                    drawCircle(Brush.radialGradient(listOf(s.color.copy(alpha = 0.35f * twinkle), Color.Transparent), c, r * 4), r * 4, c)
                    drawCircle(s.color.copy(alpha = 0.25f + 0.6f * twinkle), r, c)
                }
                notes.forEach { n ->
                    // Nur 4 verschiedene Texte: Die misst der TextMeasurer einmal und holt sie danach aus seinem Cache.
                    val text = measurer.measure(n.glyph, TextStyle(fontSize = if (n.big) 34.sp else 22.sp, fontWeight = FontWeight.Bold))
                    val p = (n.offset + rise.value * n.laps) % 1f
                    val x = n.x * size.width + sin(p * 6 * PI.toFloat()) * 18.dp.toPx()
                    drawText(text, n.color, Offset(x, size.height + 60f - p * (size.height + 120f)), alpha = 0.09f + 0.04f * beatLevel)
                }
                // Dunkler Rand, damit die Mitte leuchtet.
                drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), center, size.maxDimension * 0.75f))
            },
        content = content,
    )
}

private fun DrawScope.glow(color: Color, center: Offset, radius: Float, alpha: Float) =
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius), radius, center)

// Knoepfe geben beim Druecken leicht nach und federn zurueck. Gehoert vor clip/background, damit alles mitschrumpft.
@Composable
internal fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// Glanz von oben, fuer Knoepfe, Kacheln und Avatare.
val Gloss = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent))

// Dezente Knoepfe und Panels: oben etwas heller, mit Lichtkante.
private val SoftFill = Brush.verticalGradient(listOf(Color(0xFF2E2E46), Brand.PanelHigh))
private val SoftEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.04f)))

// Schallplatte wie im App-Icon. Dreht sich, solange Musik laeuft; mit reaktivem Radial-Spektrum, Countdown-Ring und Tonarm.
@Composable
fun Vinyl(
    spinning: Boolean,
    labelColor: Color,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    warn: Boolean = false,
    hot: Boolean = false,
    visualizer: Boolean = false,
    label: String = "?",
    tonearm: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        while (spinning) {
            angle.snapTo(angle.value % 360f)
            angle.animateTo(angle.value + 360f, tween(2400, easing = LinearEasing))
        }
    }
    val infinite = rememberInfiniteTransition(label = "vinyl")
    val pulse = infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.045f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "pulse",
    )
    // Laufende Phase fuer das 36-Balken-Spektrum rund um die Platte und aufsteigende Tonarm-Noten.
    val wave = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "wave",
    )
    val noteFlow = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing)),
        label = "noteFlow",
    )
    val ring by animateFloatAsState(progress ?: 0f, tween(950, easing = LinearEasing), label = "ring")
    // Leuchten und Spektrum fahren weich hoch, sobald Musik laeuft.
    val halo by animateFloatAsState(if (spinning) 1f else 0f, tween(500), label = "halo")
    val measurer = rememberTextMeasurer()
    val interaction = remember { MutableInteractionSource() }
    // Platz um die Platte: fuer den Countdown-Ring oder das 36-Balken-Spektrum, damit nichts aus der Box ragt.
    val inset = when {
        progress != null -> 24.dp
        visualizer -> 18.dp
        else -> 0.dp
    }
    Box(
        modifier
            .aspectRatio(1f)
            .then(if (onClick != null) Modifier.pressScale(interaction) else Modifier)
            .graphicsLayer {
                if (warn || hot) {
                    val s = if (warn) pulse.value else 1f + (pulse.value - 1f) * 0.6f
                    scaleX = s
                    scaleY = s
                }
            }
            .drawBehind {
                if (halo > 0f) {
                    val glowColor = when {
                        warn -> Brand.Wrong
                        hot -> Brand.Sun
                        else -> labelColor
                    }
                    val r = size.minDimension * 0.66f
                    val alpha = halo * (0.30f + 4f * (pulse.value - 1f))
                    drawCircle(Brush.radialGradient(listOf(glowColor.copy(alpha = alpha), Color.Transparent), center, r), r)

                    // 36-Balken-Club-Spektrum exakt zwischen Plattenrand und Countdown-Ring (nur auf dem Haupt-Plattenspieler).
                    if (visualizer) {
                        val bars = 36
                        val discR = (size.minDimension - 2 * inset.toPx()) / 2f
                        val outerLimit = size.minDimension / 2f - (if (progress != null) 11.dp.toPx() else 2.dp.toPx())
                        val innerR = discR + 3.dp.toPx()
                        val maxBar = (outerLimit - innerR).coerceAtLeast(4.dp.toPx())
                        val barStroke = (size.minDimension * 0.015f).coerceAtLeast(2.5f)
                        for (i in 0 until bars) {
                            val theta = (i.toFloat() / bars) * (2 * PI).toFloat()
                            val w1 = 0.5f + 0.5f * sin(wave.value * 3f + i * 0.52f)
                            val w2 = 0.5f + 0.5f * sin(wave.value * 5f - i * 0.85f)
                            val w3 = 0.5f + 0.5f * cos(wave.value * 2f + i * 1.15f)
                            val energy = (0.22f + 0.78f * (w1 * 0.45f + w2 * 0.35f + w3 * 0.20f)) * halo
                            val len = maxBar * energy
                            val dir = Offset(cos(theta), sin(theta))
                            val c = when {
                                warn -> Brand.Wrong
                                hot -> if (i % 2 == 0) Brand.Sun else Brand.Coral
                                else -> Brand.Rainbow[i % Brand.Rainbow.size]
                            }
                            drawLine(
                                color = c.copy(alpha = (0.45f + 0.5f * energy) * halo),
                                start = center + dir * innerR,
                                end = center + dir * (innerR + len),
                                strokeWidth = barStroke,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }
            .then(
                if (onClick != null) {
                    Modifier.clip(CircleShape).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (progress != null) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                val topLeft = Offset(stroke / 2, stroke / 2)
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(Color.White.copy(alpha = 0.08f), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(
                    brush = when {
                        warn -> SolidColor(Brand.Wrong)
                        hot -> Brush.sweepGradient(listOf(Brand.Sun, Brand.Orange, Brand.Coral, Brand.Sun))
                        else -> Brush.sweepGradient(listOf(Brand.Sun, Brand.Coral, Brand.Pink, Brand.Sun))
                    },
                    startAngle = -90f,
                    sweepAngle = 360f * ring,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        val disc = Modifier
            .fillMaxSize()
            .padding(inset)
        Canvas(disc.graphicsLayer { rotationZ = angle.value }) {
            drawRecord(if (hot) Brand.Sun else labelColor)
            val r = size.minDimension / 2
            val text = measurer.measure(label, TextStyle(fontSize = (r * 0.42f).toSp(), fontWeight = FontWeight.Black, color = Brand.Night))
            drawText(text, topLeft = Offset(center.x - text.size.width / 2, center.y - text.size.height / 2))
        }
        // Lichtreflex + dezenter Regenbogen-Schimmer drehen nicht mit, so sieht die Drehung echt aus.
        Canvas(disc) {
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.11f),
                        Brand.Sky.copy(alpha = 0.05f * halo),
                        Color.Transparent,
                        Color.Transparent,
                        Color.White.copy(alpha = 0.07f),
                        Brand.Pink.copy(alpha = 0.05f * halo),
                        Color.Transparent,
                    ),
                ),
                size.minDimension / 2,
            )
        }
        if (tonearm) {
            // Wie beim Plattenspieler: Der Arm liegt neben der Platte und schwenkt auf die Rillen, solange Musik laeuft.
            val arm by animateFloatAsState(if (spinning) 20f else -10f, spring(dampingRatio = 0.6f, stiffness = 60f), label = "arm")
            Canvas(Modifier.fillMaxSize()) {
                drawTonearm(arm)
                // Kleine leuchtende Noten steigen von der Nadelspitze auf, solange die Platte spielt.
                if (halo > 0.05f) {
                    val needle = Offset(size.width * 0.70f, size.height * 0.66f)
                    for (k in 0..2) {
                        val p = (noteFlow.value + k / 3f) % 1f
                        val note = measurer.measure(
                            if (k % 2 == 0) "♪" else "♫",
                            TextStyle(fontSize = (13 + k * 3).sp, fontWeight = FontWeight.Bold),
                        )
                        val nx = needle.x + sin(p * 5f + k) * 14.dp.toPx() + p * 10.dp.toPx()
                        val ny = needle.y - p * 54.dp.toPx()
                        val a = halo * sin(p * PI.toFloat()).coerceIn(0f, 1f) * 0.85f
                        drawText(note, Brand.Rainbow[(k * 2) % Brand.Rainbow.size], Offset(nx, ny), alpha = a)
                    }
                }
            }
        }
    }
}

// Tonarm mit Drehpunkt oben rechts; angle 0 = senkrecht nach unten, positiv = im Uhrzeigersinn zur Plattenmitte.
private fun DrawScope.drawTonearm(angle: Float) {
    val w = size.minDimension
    val pivot = Offset(size.width * 0.92f, size.height * 0.10f)
    val metal = Brush.linearGradient(listOf(Color(0xFFF2F2F8), Color(0xFF8C8CA3)))
    val shade = Offset(w * 0.012f, w * 0.012f)
    rotate(angle, pivot) {
        val end = pivot + Offset(0f, w * 0.62f)
        drawLine(Color.Black.copy(alpha = 0.35f), pivot + shade, end + shade, w * 0.024f, StrokeCap.Round)
        drawLine(metal, pivot, end, w * 0.022f, StrokeCap.Round)
        // Gegengewicht hinter dem Drehpunkt, Tonkopf am Ende
        drawRoundRect(Color(0xFF3A3A4E), pivot + Offset(-w * 0.035f, -w * 0.10f), Size(w * 0.07f, w * 0.065f), CornerRadius(w * 0.015f))
        drawRoundRect(metal, end + Offset(-w * 0.032f, -w * 0.02f), Size(w * 0.064f, w * 0.09f), CornerRadius(w * 0.012f))
    }
    drawCircle(metal, w * 0.055f, pivot)
    drawCircle(Color(0xFF2A2A34), w * 0.025f, pivot)
}

private fun DrawScope.drawRecord(labelColor: Color) {
    val r = size.minDimension / 2
    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2A34), Color(0xFF08080C)), center, r), r)
    for (i in 0 until 16) {
        drawCircle(
            Color.White.copy(alpha = if (i % 3 == 0) 0.07f else 0.035f),
            r * (0.40f + i * 0.036f),
            style = Stroke(1.dp.toPx()),
        )
    }
    drawCircle(labelColor, r * 0.33f)
    drawCircle(Color.White.copy(alpha = 0.3f), r * 0.27f, style = Stroke(1.dp.toPx()))
}

// Kleine springende Balken neben "laeuft gerade".
@Composable
fun Equalizer(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "eq")
    val bars = List(5) { i ->
        transition.animateFloat(
            initialValue = 0.18f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(230 + (i * 97) % 240, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "bar$i",
        )
    }
    val palette = listOf(color, Brand.Sun, Brand.Mint, Brand.Sky, Brand.Pink)
    Canvas(modifier.size(32.dp, 24.dp)) {
        val w = size.width / (bars.size * 1.85f - 0.85f)
        bars.forEachIndexed { i, bar ->
            val h = size.height * (if (active) bar.value else 0.2f)
            val c = palette[i % palette.size]
            val x = i * 1.85f * w
            drawRoundRect(c, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

// Grosser Verlaufsknopf: leuchtet in seinen Farben, glaenzt, alle paar Sekunden wandert ein Lichtstreifen darueber,
// und beim Druecken gibt er leicht nach.
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: List<Color> = listOf(Brand.Coral, Brand.Pink, Brand.Orange),
) {
    val interaction = remember { MutableInteractionSource() }
    val transition = rememberInfiniteTransition(label = "shine")
    val shine = transition.animateFloat(-0.5f, 2.5f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "shine")
    // Die Farben fliessen endlos von rechts nach links (Repeated, mit der ersten Farbe am Ende, damit es nahtlos ist).
    val flow = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "flow")
    Box(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .pressScale(interaction)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .then(if (enabled) Modifier.shadow(18.dp, CircleShape, ambientColor = colors.first(), spotColor = colors.last()) else Modifier)
            .clip(CircleShape)
            .drawWithContent {
                val period = size.width * 1.5f
                val x = -flow.value * period
                drawRect(Brush.linearGradient(colors + colors.first(), Offset(x, 0f), Offset(x + period, 0f), TileMode.Repeated))
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = size.height * 0.6f))
                if (enabled) {
                    val x = shine.value * size.width
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.30f), Color.Transparent),
                            start = Offset(x - size.height * 1.5f, 0f),
                            end = Offset(x, size.height),
                        ),
                    )
                }
                drawContent()
            }
            .clickable(interaction, ripple(color = Color.White), enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 18.dp),
            color = Color.White,
            style = MaterialTheme.typography.titleLarge.copy(shadow = Shadow(Color.Black.copy(alpha = 0.25f), Offset(0f, 3f), 8f)),
            fontWeight = FontWeight.Black,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(interaction)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .height(52.dp)
            .clip(CircleShape)
            .background(SoftFill)
            .border(1.dp, SoftEdge, CircleShape)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Brand.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun RoundButton(text: String, onClick: () -> Unit, enabled: Boolean = true, size: Dp = 44.dp) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressScale(interaction)
            .graphicsLayer { alpha = if (enabled) 1f else 0.35f }
            .size(size)
            .clip(CircleShape)
            .background(SoftFill)
            .border(1.dp, SoftEdge, CircleShape)
            .clickable(interaction, ripple(), enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Brand.Text, style = MaterialTheme.typography.titleLarge)
    }
}

private val EdgeColors = Brand.Rainbow.map { it.copy(alpha = 0.6f) }

// Glas-Panel mit bunter Kante, deren Regenbogen langsam ums Panel kreist; vor dem Titel ein kleiner Farbstreifen.
@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val spin = rememberInfiniteTransition(label = "edge")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "edge")
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Brand.PanelHigh.copy(alpha = 0.80f), Brand.Panel.copy(alpha = 0.92f))))
            .drawWithContent {
                drawContent()
                // Verlauf, dessen Richtung sich dreht; die Haelfte des Strichs ausserhalb schneidet clip ab.
                val r = size.maxDimension / 2
                val dir = Offset(cos(spin.value) * r, sin(spin.value) * r)
                drawRoundRect(
                    Brush.linearGradient(EdgeColors, center - dir, center + dir),
                    cornerRadius = CornerRadius(28.dp.toPx()),
                    style = Stroke(3.dp.toPx()),
                )
            }
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(18.dp, 4.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(Brand.Coral, Brand.Sun))))
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelLarge,
                color = Brand.Muted,
                letterSpacing = 2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        content()
    }
}

@Composable
fun Avatar(letter: String, color: Color, size: Dp, ring: Boolean = false, onClick: (() -> Unit)? = null) {
    // ring: Wer dran ist oder gewonnen hat, bekommt einen kreisenden Regenbogenring.
    val spin = if (ring) {
        rememberInfiniteTransition(label = "ring").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2500, easing = LinearEasing)), label = "ring")
    } else {
        null
    }
    val emoji = letter.any { it.code > 255 }
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(size)
            .then(if (onClick != null) Modifier.pressScale(interaction) else Modifier)
            .then(
                if (spin != null) {
                    Modifier
                        .drawBehind {
                            val r = size.toPx() / 2
                            val dir = Offset(cos(spin.value) * r, sin(spin.value) * r)
                            drawCircle(Brush.linearGradient(Brand.Rainbow, center - dir, center + dir), r - 1.25.dp.toPx(), style = Stroke(2.5.dp.toPx()))
                        }
                        .padding(4.dp)
                } else {
                    Modifier
                },
            )
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.7f))))
            .background(Gloss)
            .then(if (onClick != null) Modifier.clickable(interaction, ripple(), role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            letter,
            color = if (emoji) Color.Unspecified else Brand.Night,
            fontFamily = if (emoji) null else Display,
            fontWeight = FontWeight.Black,
            fontSize = (size.value * (if (emoji) 0.48f else 0.38f)).sp,
        )
    }
}

// Leuchtendes Status-Banner fuer Bonusrunde, Stechen, Serien oder Zufalls-Effekt.
@Composable
fun PartyPill(icon: String, text: String, color: Color, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "pillPulse")
        .animateFloat(0.65f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pillPulse")
    val shape = CircleShape
    Row(
        modifier
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.22f), Brand.PanelHigh.copy(alpha = 0.9f))))
            .border(1.5.dp, color.copy(alpha = pulse.value), shape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(icon, fontSize = 15.sp)
        Text(text, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}

// Interaktiver Risiko-Schalter: Doppelt punkten oder 2 Punkte verlieren.
@Composable
fun RisikoBanner(active: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(if (active) 1.03f else 1f, spring(dampingRatio = 0.45f), label = "riskScale")
    val spin = if (active) {
        rememberInfiniteTransition(label = "riskSpin")
            .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "riskSpin")
    } else {
        null
    }
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.4f
            }
            .then(if (active) Modifier.shadow(16.dp, shape, ambientColor = Brand.Sun, spotColor = Brand.Coral) else Modifier)
            .clip(shape)
            .background(
                if (active) {
                    Brush.horizontalGradient(listOf(Brand.Orange.copy(alpha = 0.30f), Brand.Coral.copy(alpha = 0.28f), Brand.PanelHigh))
                } else {
                    Brush.horizontalGradient(listOf(Brand.PanelHigh, Brand.Panel))
                },
            )
            .drawWithContent {
                drawContent()
                if (spin != null) {
                    val r = size.maxDimension / 2
                    val dir = Offset(cos(spin.value) * r, sin(spin.value) * r)
                    drawRoundRect(
                        Brush.linearGradient(listOf(Brand.Sun, Brand.Coral, Brand.Orange, Brand.Sun), center - dir, center + dir),
                        cornerRadius = CornerRadius(20.dp.toPx()),
                        style = Stroke(2.5.dp.toPx()),
                    )
                } else {
                    drawRoundRect(
                        Brand.Line,
                        cornerRadius = CornerRadius(20.dp.toPx()),
                        style = Stroke(1.dp.toPx()),
                    )
                }
            }
            .toggleable(active, interactionSource = interaction, indication = ripple(), enabled = enabled, role = Role.Switch) { onToggle() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("🎲", fontSize = 24.sp)
        Column(Modifier.weight(1f)) {
            Text(
                if (active) "RISIKO AKTIV · Punkte ×2!" else "Risiko wagen?",
                color = if (active) Brand.Sun else Brand.Text,
                fontWeight = FontWeight.Black,
            )
            Text(
                if (active) "Bei 0 Punkten gibt es −2 Abzug" else "Doppelte Punkte – oder −2 ohne Treffer",
                style = MaterialTheme.typography.bodySmall,
                color = if (active) Brand.Text else Brand.Muted,
            )
        }
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (active) Brand.Sun else Brand.PanelHigh)
                .border(1.dp, if (active) Brand.Sun else Brand.Line, CircleShape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                if (active) "×2 AN" else "×2",
                color = if (active) Brand.Night else Brand.Sun,
                fontWeight = FontWeight.Black,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

// Einzelauswahl als Segmentleiste, z.B. Countdown oder Punkteziel. Die leuchtende Pille gleitet zur Auswahl.
@Composable
fun <T> Choices(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    val index = options.indexOfFirst { it.second == selected }
    val pos by animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.7f, stiffness = 380f), label = "pill")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Brand.PanelHigh)
            .padding(4.dp)
            .drawBehind {
                if (index < 0) return@drawBehind
                val w = size.width / options.size
                val left = pos * w
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Brand.Coral, Brand.Pink), startX = left, endX = left + w),
                    Offset(left, 0f),
                    Size(w, size.height),
                    CornerRadius(size.height / 2),
                )
                // Glanz in derselben Pillenform, nur nach unten ausgeblendet - eine halb so hohe Pille stuende an den Ecken ueber.
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = size.height / 2),
                    Offset(left, 0f),
                    Size(w, size.height),
                    CornerRadius(size.height / 2),
                )
            },
    ) {
        options.forEachIndexed { i, (label, value) ->
            val on = i == index
            val color by animateColorAsState(if (on) Color.White else Brand.Text, label = "choice")
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .selectable(on, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 3.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = color,
                    fontSize = if (options.size >= 5) 12.5.sp else 14.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// An/Aus-Pille fuer "Was wurde erraten?", huepft beim Einschalten und leuchtet dann in ihrer Farbe.
@Composable
fun ToggleChip(label: String, on: Boolean, color: Color, onToggle: () -> Unit) {
    val bg by animateColorAsState(if (on) color else Brand.PanelHigh, label = "toggle")
    val scale by animateFloatAsState(if (on) 1.06f else 1f, spring(dampingRatio = 0.4f), label = "toggleScale")
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (on) Modifier.shadow(10.dp, CircleShape, ambientColor = color, spotColor = color) else Modifier)
            .clip(CircleShape)
            .background(bg)
            .background(if (on) Gloss else SoftEdge)
            .toggleable(on, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text((if (on) "✓ " else "") + label, color = if (on) Brand.Night else Brand.Text, fontWeight = FontWeight.Bold)
    }
}

// Schiesst etwas ueber das Ziel hinaus und federt zurueck.
private val Overshoot = CubicBezierEasing(0.34f, 1.45f, 0.64f, 1f)

// Einblenden von unten, gestaffelt nach index - fuer die Elemente eines Bildschirms. Waechst dabei leicht und federt nach.
@Composable
fun Modifier.enter(index: Int): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(
        if (shown) 1f else 0f,
        tween(600, delayMillis = 70 * index, easing = Overshoot),
        label = "enter",
    )
    return graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        translationY = (1 - p) * 48.dp.toPx()
        scaleX = 0.9f + 0.1f * p
        scaleY = scaleX
    }
}

// Ueberschrift, deren Buchstaben in Regenbogenfarben als Welle auf und ab huepfen.
@Composable
fun WavyTitle(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val wave = rememberInfiniteTransition(label = "wave")
        .animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "wave")
    Row(modifier) {
        text.forEachIndexed { i, letter ->
            Text(
                letter.toString(),
                Modifier.graphicsLayer { translationY = sin(wave.value - i * 0.55f) * 5.dp.toPx() },
                style = style,
                color = Brand.Rainbow[i % Brand.Rainbow.size],
            )
        }
    }
}

private class Piece(
    val x: Float, val offset: Float, val speed: Float, val wobble: Float,
    val spin: Float, val color: Color, val w: Float, val h: Float,
)

// Endlos fallendes Konfetti fuer den Siegerbildschirm. burst = kurzer Regen, jedes Teil faellt einmal durch (Punkte).
@Composable
fun Confetti(modifier: Modifier = Modifier, burst: Boolean = false) {
    val pieces = remember {
        List(140) {
            Piece(
                x = Random.nextFloat(), offset = Random.nextFloat(), speed = 0.6f + Random.nextFloat() * 0.8f,
                wobble = 1f + Random.nextFloat() * 2f, spin = Random.nextFloat() * 4f - 2f,
                color = playerColor(Random.nextInt(8)), w = 6f + Random.nextFloat() * 6f, h = 10f + Random.nextFloat() * 8f,
            )
        }
    }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        // Burst: Nach 5 s ist auch das langsamste, spaeteste Teil unten durch (1,5 * 1,8 / 0,6 = 4,5 s).
        while (!burst || seconds < 5f) withFrameNanos { seconds = (it - start) / 1e9f }
    }
    Canvas(modifier) {
        pieces.forEach { p ->
            val progress = if (burst) seconds * p.speed / 1.8f - p.offset * 0.5f else (seconds * p.speed / 4f + p.offset) % 1f
            if (progress !in 0f..1f) return@forEach
            val y = -40f + progress * (size.height + 80f)
            val x = p.x * size.width + sin(progress * 2 * PI.toFloat() * p.wobble) * 24.dp.toPx()
            rotate(progress * 360f * p.spin * 3, Offset(x, y)) {
                drawRect(p.color, Offset(x - p.w.dp.toPx() / 2, y - p.h.dp.toPx() / 2), Size(p.w.dp.toPx(), p.h.dp.toPx()))
            }
        }
    }
}

// Querformat, z.B. wenn das Handy auf den Fernseher gespiegelt wird.
@Composable
fun isLandscape() = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

private const val PANE_BREAK = "paneBreak"

// Trennstelle fuer Panes: im Querformat beginnt hier die rechte Spalte.
@Composable
fun PaneBreak() = Spacer(Modifier.layoutId(PANE_BREAK))

// Hochformat: alles untereinander, mittig, mit Abstand - wie eine Column. Querformat: alles vor PaneBreak() in die
// linke Spalte, alles danach in die rechte, damit der breite Bildschirm genutzt wird. Gescrollt wird das Ganze.
@Composable
fun Panes(modifier: Modifier = Modifier, gap: Dp = 18.dp, content: @Composable () -> Unit) {
    val landscape = isLandscape()
    Layout(content, modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        val split = measurables.indexOfFirst { it.layoutId == PANE_BREAK }
        val twoColumns = landscape && split >= 0
        val width = if (twoColumns) (constraints.maxWidth - 2 * space) / 2 else constraints.maxWidth
        val items = measurables.mapIndexedNotNull { i, m ->
            if (i == split) null else (if (twoColumns && i > split) 1 else 0) to m.measure(Constraints(maxWidth = width))
        }
        val columns = (0..1).map { c -> items.filter { it.first == c }.map { it.second } }
        val height = columns.maxOf { col -> col.sumOf { it.height } + space * (col.size - 1).coerceAtLeast(0) }
        layout(constraints.maxWidth, maxOf(height, constraints.minHeight)) {
            columns.forEachIndexed { c, col ->
                var y = 0
                col.forEach {
                    it.placeRelative(c * (width + 2 * space) + (width - it.width) / 2, y)
                    y += it.height + space
                }
            }
        }
    }
}
