package com.yfroe.songquiz

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Immer dunkles Design, also immer helle Symbole in Status- und Navigationsleiste.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            SongQuizTheme {
                val inGame = vm.screen != Screen.SETUP && vm.screen != Screen.STATS
                val who = vm.answering.takeIf { inGame && vm.scores.isNotEmpty() }
                val accent = who?.let(::playerColor) ?: Brand.Coral
                AnimatedBackground(accent, beat = vm.playing) {
                    // Auflösen: das Cover gross und unscharf als Hintergrund, so hat jeder Song seine eigene Stimmung.
                    // Unschaerfe gibt es erst ab Android 12, davor bleibt der normale Hintergrund.
                    Crossfade(
                        vm.cover.takeIf { vm.screen == Screen.REVEAL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
                        animationSpec = tween(700),
                        label = "backdrop",
                    ) { cover ->
                        if (cover != null) {
                            Image(
                                cover,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.9f }.blur(60.dp),
                                contentScale = ContentScale.Crop,
                            )
                            // Unten dunkler, damit Knoepfe und Punktestand lesbar bleiben.
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Brand.Night.copy(alpha = 0.15f), Brand.Night.copy(alpha = 0.75f)))))
                        }
                    }
                    AnimatedContent(
                        targetState = vm.screen,
                        transitionSpec = {
                            (fadeIn(tween(400)) + scaleIn(tween(400), initialScale = 0.96f)) togetherWith fadeOut(tween(180))
                        },
                        label = "screen",
                    ) { screen ->
                        // Hochformat untereinander, Querformat in zwei Spalten (Trennung per PaneBreak in den Bildschirmen).
                        Panes(
                            Modifier
                                .fillMaxSize()
                                // Im Spiel bleibt das Display an, auch wenn lange niemand tippt.
                                .then(if (inGame) Modifier.keepScreenOn() else Modifier)
                                // Gescrollt wird erst unterhalb der Statusleiste; dahinter bleibt der Hintergrund sichtbar.
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .verticalScroll(rememberScrollState())
                                .safeDrawingPadding()
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                        ) {
                            when (screen) {
                                Screen.SETUP -> Setup(vm)
                                Screen.TURN -> Turn(vm)
                                Screen.REVEAL -> Reveal(vm)
                                Screen.END -> End(vm)
                                Screen.STATS -> StatsScreen(vm)
                            }
                            vm.errorText?.let { ErrorBanner(it) }
                        }
                    }
                    if (vm.screen == Screen.END) Confetti(Modifier.fillMaxSize())
                    // Kurzer Konfettiregen, wenn gerade jemand gepunktet hat - zusammen mit dem "+3" am Punktestand.
                    if (vm.screen == Screen.TURN && vm.lastGain.any { it > 0 }) {
                        key(vm.history.size) { Confetti(Modifier.fillMaxSize(), burst = true) }
                    }
                    // Laufendes Spiel jederzeit beenden: Knopf oben rechts oder Zurueck-Taste, mit Rueckfrage.
                    val running = vm.screen == Screen.TURN || vm.screen == Screen.REVEAL
                    var confirmEnd by remember { mutableStateOf(false) }
                    // Waehrend der Frage stehen Musik und Countdown, sonst verliert der Spieler Zeit.
                    LaunchedEffect(confirmEnd) { vm.hold(confirmEnd) }
                    BackHandler(enabled = running) { confirmEnd = true }
                    BackHandler(enabled = vm.screen == Screen.STATS) { vm.newGame() }
                    if (running) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .padding(12.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Brand.PanelHigh.copy(alpha = 0.9f))
                                .clickable(role = Role.Button, onClickLabel = "Spiel beenden") { confirmEnd = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✕", color = Brand.Text, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (confirmEnd) {
                        AlertDialog(
                            onDismissRequest = { confirmEnd = false },
                            title = { Text("Spiel beenden?") },
                            text = { Text("Der aktuelle Stand wird gewertet, danach kommt die Siegerehrung.") },
                            confirmButton = {
                                TextButton({
                                    confirmEnd = false
                                    vm.end()
                                }) { Text("Beenden") }
                            },
                            dismissButton = { TextButton({ confirmEnd = false }) { Text("Weiterspielen") } },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setBackground(false)
    }

    override fun onStop() {
        super.onStop()
        vm.setBackground(true)
    }
}

// Gewaehltes Party-Emoji oder automatisch der Anfangsbuchstabe (ohne Namen die Spielernummer).
internal fun initial(vm: GameViewModel, i: Int) =
    vm.avatar(i).ifEmpty { vm.names[i].trim().take(1).uppercase().ifEmpty { "${i + 1}" } }

// "+4", "−2" oder "+0" fuer Punkte-Knoepfe.
internal fun signedPoints(n: Int) = if (n < 0) "−${-n}" else "+$n"

// "1 Punkt", "3 Punkte" bzw. "1 Karte", "3 Karten"
internal fun unit(vm: GameViewModel, n: Int) = when {
    vm.hitster -> if (n == 1) "Karte" else "Karten"
    else -> if (n == 1) "Punkt" else "Punkte"
}


internal fun slotLabel(cards: List<Card>, i: Int) = when (i) {
    0 -> "vor ${cards.first().year}"
    cards.size -> "nach ${cards.last().year}"
    else -> "zwischen ${cards[i - 1].year} und ${cards[i].year}"
}

@Composable
private fun ErrorBanner(text: String) {
    val shape = RoundedCornerShape(16.dp)
    Text(
        text,
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.Wrong.copy(alpha = 0.15f))
            .border(1.dp, Brand.Wrong, shape)
            .padding(14.dp),
        color = Brand.Wrong,
    )
}
