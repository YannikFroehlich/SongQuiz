package com.yfroe.songquiz

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun Reveal(vm: GameViewModel) {
    // Beim Wechsel blendet dieser Bildschirm noch aus, waehrend schon der naechste Song laedt. Ohne die Pruefung
    // wuerde er mit dessen Stand rechnen: Hitster/Multiple Choice "falsch" samt Ton, am Spielende ein Platz
    // gegen die Zeitleiste des Naechsten.
    if (vm.screen != Screen.REVEAL) return
    val song = vm.song ?: return
    val color = vm.answering?.let(::playerColor) ?: Brand.Coral
    FlipCover(song, vm, color)
    Text(
        song.title,
        Modifier.enter(1),
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
    )
    Text(song.artist, Modifier.enter(2), style = MaterialTheme.typography.titleLarge, color = Brand.Muted, textAlign = TextAlign.Center)
    YearDisplay(vm, song, Modifier.enter(3))
    // Solange Deezer offen ist, pausiert die Hoerprobe; beim Aufloesen laeuft kein Countdown.
    val uri = LocalUriHandler.current
    TextButton(vm::replay, Modifier.enter(3)) {
        Text("↺ Nochmal hören", color = Brand.Muted)
    }
    TextButton({ uri.openUri("https://www.deezer.com/track/${song.id}") }, Modifier.enter(3)) {
        Text("▶ Ganzen Song in Deezer hören", color = Brand.Muted)
    }
    PaneBreak()
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (isLandscape()) Modifier.padding(top = 32.dp) else Modifier)
            .enter(4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when {
            vm.hitster -> HitsterResult(vm)
            vm.anyChoice -> ChoiceResult(vm)
            vm.duel -> DuelResult(vm)
            vm.stepped -> StepResult(vm)
            vm.higher -> HigherResult(vm)
            vm.answering != null -> ClassicScoring(vm, song, color)
            else -> {
                Text("Niemand wusste es.", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
                BigButton("Weiter", { vm.score(0) })
            }
        }
    }
    Scoreboard(vm, Modifier.enter(5))
}

// Die Schallplatte dreht sich um, wird zum Album-Cover, und dahinter gleitet eine drehende Vinyl-Scheibe aus der Huelle.
@Composable
private fun FlipCover(song: Song, vm: GameViewModel, color: Color) {
    val flip = remember(song) { Animatable(0f) }
    LaunchedEffect(song) {
        delay(150)
        flip.animateTo(180f, tween(800, easing = FastOutSlowInEasing))
    }
    val sleeveSize = if (isLandscape()) 168.dp else 216.dp
    val peek by animateFloatAsState(
        if (flip.value >= 170f && vm.playing) 0.22f else 0f,
        spring(dampingRatio = 0.6f, stiffness = 85f),
        label = "vinylPeek",
    )
    Box(contentAlignment = Alignment.Center) {
        if (peek > 0.01f) {
            Vinyl(
                spinning = vm.playing,
                labelColor = color,
                modifier = Modifier
                    .size(sleeveSize * 0.92f)
                    .graphicsLayer { translationX = sleeveSize.toPx() * peek },
                label = "♪",
            )
        }
        Box(
            Modifier
                .size(sleeveSize)
                .graphicsLayer {
                    rotationY = flip.value
                    cameraDistance = 14f * density
                    translationX = -sleeveSize.toPx() * peek * 0.28f
                },
            contentAlignment = Alignment.Center,
        ) {
            if (flip.value < 90f) {
                Vinyl(spinning = false, labelColor = color, modifier = Modifier.fillMaxSize())
            } else {
                val shape = RoundedCornerShape(22.dp)
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationY = 180f }
                        .shadow(24.dp, shape, ambientColor = color, spotColor = color)
                        .clip(shape)
                        .background(Brand.PanelHigh)
                        .clickable(onClickLabel = "Nochmal hören", onClick = vm::replay),
                    contentAlignment = Alignment.Center,
                ) {
                    val cover = vm.cover
                    if (cover != null) {
                        Image(cover, contentDescription = "Album-Cover", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Vinyl(spinning = false, labelColor = color, modifier = Modifier.fillMaxSize(0.7f), label = "♪")
                    }
                }
            }
        }
    }
}

private fun eraBadge(year: Int) = "${if (year < 2000) (year / 10 * 10) % 100 else year / 10 * 10}er"

@Composable
private fun YearDisplay(vm: GameViewModel, song: Song, modifier: Modifier) {
    var editing by remember(song) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (editing) {
            var text by remember { mutableStateOf(vm.year?.toString() ?: "") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundButton("−1", {
                    parseYear(text)?.let { text = (it - 1).coerceAtLeast(1900).toString() }
                }, enabled = parseYear(text) != null)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(4) },
                    modifier = Modifier.weight(1f),
                    label = { Text("Richtiges Jahr") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                RoundButton("+1", {
                    parseYear(text)?.let { text = (it + 1).coerceAtMost(2099).toString() }
                }, enabled = parseYear(text) != null)
                RoundButton("OK", { parseYear(text)?.let { vm.correctYear(it); editing = false } }, enabled = parseYear(text) != null, size = 52.dp)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RollingYear(vm.year, Modifier.clickable { editing = true })
                vm.year?.let { y ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Brand.Sun.copy(alpha = 0.16f))
                            .border(1.dp, Brand.Sun.copy(alpha = 0.5f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(eraBadge(y), color = Brand.Sun, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Text(
                when {
                    vm.year == null -> "Jahr wird gesucht…"
                    vm.yearChecked -> "Jahr antippen zum Korrigieren"
                    else -> "Jahr laut Deezer – kann abweichen. Antippen zum Korrigieren"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Brand.Muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// Das Jahr rattert wie ein Zaehlwerk auf den richtigen Wert.
@Composable
private fun RollingYear(year: Int?, modifier: Modifier) {
    val shown = remember { Animatable(1950f) }
    LaunchedEffect(year) {
        if (year != null) shown.animateTo(year.toFloat(), tween(1100, easing = FastOutSlowInEasing))
    }
    Text(
        if (year == null) "····" else shown.value.roundToInt().toString(),
        modifier,
        style = MaterialTheme.typography.displayLarge.copy(brush = Brush.linearGradient(listOf(Brand.Sun, Brand.Orange))),
    )
}

@Composable
private fun ClassicScoring(vm: GameViewModel, song: Song, color: Color) {
    var artistOk by remember(song) { mutableStateOf(false) }
    var titleOk by remember(song) { mutableStateOf(false) }
    var yearOk by remember(song) { mutableStateOf(false) }
    var yearExact by remember(song) { mutableStateOf(false) }
    // Eingetipptes Jahr selbst werten - neu, sobald das Jahr gefunden oder korrigiert ist. Abhaken geht trotzdem.
    val guess = vm.guess.toIntOrNull()
    LaunchedEffect(vm.year) {
        val y = vm.year
        if (guess != null && y != null) {
            yearOk = kotlin.math.abs(guess - y) <= 1
            yearExact = guess == y
        }
    }

    Text("Was hat ${vm.name(vm.turn)} erraten?", style = MaterialTheme.typography.titleMedium)
    if (guess != null) Text("Getippt: $guess", color = Brand.Muted)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToggleChip("Künstler", artistOk, color) { artistOk = !artistOk }
        ToggleChip("Titel", titleOk, color) { titleOk = !titleOk }
        ToggleChip("Jahr ±1", yearOk, color) {
            yearOk = !yearOk
            if (!yearOk) yearExact = false
        }
        // Bonus: exaktes Jahr zaehlt zusaetzlich zu "Jahr ±1", also max. 4 Punkte pro Song.
        ToggleChip("Jahr exakt +1", yearExact, Brand.Sun) {
            yearExact = !yearExact
            if (yearExact) yearOk = true
        }
    }
    val hits = listOf(artistOk, titleOk, yearOk, yearExact).count { it }
    val points = if (vm.hint) maxOf(hits - 1, 0) else hits
    if (vm.hint) Text("Tipp genommen: −1 Punkt", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
    if (vm.bonus) PartyPill("★", "Bonusrunde · doppelte Punkte", Brand.Sun)
    RisikoVerdict(vm, points > 0)
    val delta = if (vm.buzzer && points == 0) -1 else vm.gain(vm.answering, points)
    BigButton("Weiter  ${signedPoints(delta)}", {
        vm.sound(
            when {
                points > 0 && vm.canRisk && vm.risk -> Sfx.Sound.BONUS
                points > 0 -> Sfx.Sound.RIGHT
                else -> Sfx.Sound.WRONG
            },
        )
        vm.score(points, exact = yearExact)
    })
}

// Multiple Choice (2 bzw. 3 Punkte) und Blitz (4..1 nach Tempo, falsch -1).
@Composable
private fun ChoiceResult(vm: GameViewModel) {
    val right = vm.picked != null && vm.picked == vm.rightOption
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(if (right) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
        vm.sound(
            when {
                right && vm.canRisk && vm.risk -> Sfx.Sound.BONUS
                right -> Sfx.Sound.RIGHT
                else -> Sfx.Sound.WRONG
            },
        )
    }
    val tipped = vm.picked?.let { vm.options.getOrNull(it) }?.let { (title, artist) -> "Getippt: $title – $artist" } ?: "Nichts getippt."
    if (right) {
        val title = if (vm.blitz) "⚡ Blitzschnell! (${vm.blitzPointsLocked}P)" else "Richtig!"
        ResultBadge("✓", title, tipped, Brand.Mint, shake = false)
    } else {
        ResultBadge("✗", if (vm.picked == null) "Aufgelöst" else "Leider falsch", tipped, Brand.Wrong, shake = vm.picked != null)
    }
    val points = when {
        right && vm.blitz -> vm.blitzPointsLocked
        right -> vm.choicePoints
        vm.blitz && vm.picked != null -> BLITZ_WRONG
        else -> 0
    }
    if (vm.bonus) PartyPill("★", "Bonusrunde · doppelte Punkte", Brand.Sun)
    RisikoVerdict(vm, points > 0)
    BigButton("Weiter  ${signedPoints(vm.gain(vm.answering, points))}", { vm.score(points) })
}

// Intro und Cover: Punkte je nach Stufe, auf der aufgeloest wurde. Intro zaehlt den Titel, Cover den Kuenstler.
@Composable
private fun StepResult(vm: GameViewModel) {
    val points = vm.stepPoints(vm.step)
    val what = if (vm.snippet) "den Titel nach ${SNIPPET_SECONDS[vm.step]} s" else "den Künstler auf Stufe ${vm.step + 1}"
    Text(
        "Hat ${vm.name(vm.turn)} $what erkannt?",
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
    )
    if (vm.bonus) PartyPill("★", "Bonusrunde · doppelte Punkte", Brand.Sun)
    if (vm.canRisk && vm.risk) PartyPill("🎲", "Risiko aktiv: ×2 oder −2!", Brand.Orange)
    BigButton("✓  Erkannt  ${signedPoints(vm.gain(vm.answering, points))}", {
        vm.sound(if (vm.canRisk && vm.risk) Sfx.Sound.BONUS else Sfx.Sound.RIGHT)
        vm.score(points)
    })
    val missLabel = if (vm.canRisk && vm.risk) "✗  Nicht erkannt  ${signedPoints(RISK_PENALTY)}" else "✗  Nicht erkannt"
    SoftButton(missLabel, {
        vm.sound(Sfx.Sound.WRONG)
        vm.score(0)
    }, Modifier.fillMaxWidth())
}

// Jahres-Duell: alle Tipps sortiert nach Abstand zum echten Jahr; wer am naechsten dran war, punktet (genau = 2).
@Composable
private fun DuelResult(vm: GameViewModel) {
    val result = vm.duelResult
    val year = vm.year
    if (result == null || year == null) {
        Text("Warte auf das Jahr…", color = Brand.Muted)
    } else {
        val sorted = vm.scores.indices.sortedBy { i ->
            vm.guesses[i]?.takeIf { it.length == 4 }?.toIntOrNull()?.let { kotlin.math.abs(it - year) } ?: Int.MAX_VALUE
        }
        sorted.forEach { i ->
            val guess = vm.guesses[i]?.takeIf { it.length == 4 }?.toIntOrNull()
            val points = result[i]?.let { vm.gain(i, it, withRisk = false) }
            val exact = guess == year
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (points != null) playerColor(i).copy(alpha = 0.14f) else Brand.PanelHigh.copy(alpha = 0.5f))
                    .then(if (points != null) Modifier.border(1.dp, playerColor(i).copy(alpha = 0.6f), RoundedCornerShape(16.dp)) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(initial(vm, i), playerColor(i), 34.dp, ring = points != null)
                Text(vm.name(i), Modifier.weight(1f), fontWeight = if (points != null) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        guess == null -> "–"
                        exact -> "$guess · 🎯 Volltreffer!"
                        else -> "$guess · ±${kotlin.math.abs(guess - year)}"
                    },
                    color = if (exact) Brand.Sun else Brand.Muted,
                    fontWeight = if (exact) FontWeight.Bold else FontWeight.Normal,
                )
                if (points != null) {
                    Text("+$points", color = playerColor(i), fontWeight = FontWeight.Black)
                }
            }
        }
        if (result.isEmpty()) Text("Keiner hat geschätzt.", color = Brand.Muted)
    }
    if (vm.bonus) PartyPill("★", "Bonusrunde · doppelte Punkte", Brand.Sun)
    BigButton("Weiter", {
        vm.sound(if (result.isNullOrEmpty()) Sfx.Sound.WRONG else Sfx.Sound.RIGHT)
        vm.scoreDuel()
    }, enabled = result != null)
}

@Composable
private fun HitsterResult(vm: GameViewModel) {
    val cards = vm.timelines[vm.turn]
    if (vm.bought) {
        Text("Gekauft für 3 Token", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
    } else if (cards.isNotEmpty()) {
        Text(
            "Gelegt: " + (vm.slot?.let { slotLabel(cards, it) } ?: "kein Platz – Zeit abgelaufen"),
            style = MaterialTheme.typography.titleMedium,
            color = Brand.Muted,
        )
    }
    val right = vm.placedRight
    YearVerdict(vm, right, "Die Karte kommt in die Zeitleiste.", "Die Karte ist weg.")
    var named by remember(vm.song) { mutableStateOf(false) }
    // Gekauft heisst nicht geraten, also auch kein Token fuers Nennen.
    if (!vm.bought) ToggleChip("+1 Token: Titel & Künstler", named, playerColor(vm.turn)) { named = !named }
    val thief = vm.thief
    if (vm.challenges.isNotEmpty() && right != null) {
        Text(
            if (thief != null) "${vm.name(thief)} klaut die Karte!" else "Klauen gescheitert – der Token ist weg.",
            style = MaterialTheme.typography.titleMedium,
            color = thief?.let(::playerColor) ?: Brand.Muted,
            textAlign = TextAlign.Center,
        )
    }
    BigButton(
        if (thief != null) "Karte an ${vm.name(thief)}" else "Weiter",
        { vm.placeCard(named) },
        enabled = right != null,
    )
}

// Hoeher/Tiefer: richtig = 1 Punkt, nichts getippt = falsch.
@Composable
private fun HigherResult(vm: GameViewModel) {
    val right = vm.higherResult
    val than = vm.previous?.let { "als ${it.year} (${it.title})" }.orEmpty()
    val tipped = when (vm.newer) {
        true -> "Getippt: neuer $than"
        false -> "Getippt: älter $than"
        null -> "Nichts getippt."
    }
    YearVerdict(vm, right, tipped, tipped)
    val points = if (right == true) 1 else 0
    if (vm.bonus) PartyPill("★", "Bonusrunde · doppelte Punkte", Brand.Sun)
    if (vm.survival) {
        BigButton(if (right == false) "Serie zu Ende" else "Weiter  +1", vm::scoreSurvival, enabled = right != null)
    } else {
        if (right != null) RisikoVerdict(vm, right)
        BigButton("Weiter  ${signedPoints(vm.gain(vm.answering, points))}", { vm.score(points) }, enabled = right != null)
    }
}

@Composable
private fun RisikoVerdict(vm: GameViewModel, won: Boolean) {
    if (!vm.canRisk || !vm.risk) return
    if (won) {
        PartyPill("🎲", "Risiko gewonnen · Punkte verdoppelt!", Brand.Sun)
    } else {
        PartyPill("🎲", "Risiko verzockt · −2 Punkte", Brand.Wrong)
    }
}

// Richtig oder falsch, sobald das Jahr da ist, mit Ton und Vibration. Rechnet bei einer Jahr-Korrektur
// automatisch neu, weil right am Jahr haengt.
@Composable
private fun YearVerdict(vm: GameViewModel, right: Boolean?, rightText: String, wrongText: String) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(right) {
        if (right != null) {
            haptic.performHapticFeedback(if (right) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            vm.sound(
                when {
                    right && vm.canRisk && vm.risk -> Sfx.Sound.BONUS
                    right -> Sfx.Sound.RIGHT
                    else -> Sfx.Sound.WRONG
                },
            )
        }
    }
    AnimatedContent(
        targetState = right,
        transitionSpec = {
            (scaleIn(spring(dampingRatio = 0.45f, stiffness = 300f), initialScale = 0.3f) + fadeIn()) togetherWith fadeOut()
        },
        label = "result",
    ) { r ->
        when (r) {
            null -> Text("Warte auf das Jahr…", color = Brand.Muted)
            true -> ResultBadge("✓", "Richtig!", rightText, Brand.Mint, shake = false)
            false -> ResultBadge("✗", "Falsch!", wrongText, Brand.Wrong, shake = true)
        }
    }
}

@Composable
private fun ResultBadge(symbol: String, title: String, text: String, color: Color, shake: Boolean) {
    val offset = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (shake) {
            repeat(3) {
                offset.animateTo(12f, tween(45))
                offset.animateTo(-12f, tween(45))
            }
            offset.animateTo(0f, tween(45))
        }
    }
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = offset.value * density }
            .clip(shape)
            .background(color.copy(alpha = 0.16f))
            .border(2.dp, color, shape)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            Text(symbol, color = Brand.Night, fontWeight = FontWeight.Black, fontSize = 28.sp)
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge, color = color)
            Text(text)
        }
    }
}

// ---------- Punktestand ----------

@Composable
internal fun Scoreboard(vm: GameViewModel, modifier: Modifier = Modifier) {
    val best = vm.scores.maxOrNull() ?: 0
    val target = if (vm.survival) 0 else vm.target
    val goal = if (target > 0) target else maxOf(best, 1)
    val title = if (vm.survival) {
        "Serie ${vm.scores.sum()} · Rekord ${vm.record}"
    } else {
        listOfNotNull("Stand", "Ziel $target ${unit(vm, target)}".takeIf { target > 0 }, vm.roundText).joinToString(" · ")
    }
    Section(title, modifier) {
        vm.scores.forEachIndexed { i, score ->
            val color = playerColor(i)
            // Gleich nach dem Werten (also im naechsten Zug): Balken und Zahl starten beim alten Stand, dann steigt
            // "+3" auf und der neue Stand rollt herein. Sonst saehe man die Punkte nie dazukommen, weil mit dem
            // Werten schon der Bildschirm wechselt.
            val gain = if (vm.screen == Screen.TURN) vm.lastGain.getOrElse(i) { 0 } else 0
            val pop = remember(vm.history.size, i) { Animatable(if (gain != 0) 0f else 1f) }
            LaunchedEffect(pop) {
                if (pop.value < 1f) {
                    delay(300)
                    pop.animateTo(1f, tween(1300, easing = LinearOutSlowInEasing))
                }
            }
            val shown = if (pop.value < 0.2f) score - gain else score
            val fill by animateFloatAsState(
                (shown.coerceAtLeast(0) / goal.toFloat()).coerceIn(0f, 1f),
                spring(dampingRatio = 0.7f, stiffness = 120f),
                label = "fill",
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(initial(vm, i), color, 36.dp, ring = i == vm.answering && vm.screen != Screen.END)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        vm.name(i) + (if (vm.hitster) "  · 🪙${vm.tokens[i]}" else "") +
                            (if (vm.streaks[i] >= 2) "  🔥${vm.streaks[i]}" else "") + if (score > 0 && score == best) "  👑" else "",
                        fontWeight = if (i == vm.answering) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Brand.PanelHigh)) {
                        Box(
                            Modifier
                                .fillMaxWidth(fill)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.6f), color))),
                        )
                    }
                }
                Box(contentAlignment = Alignment.CenterStart) {
                    AnimatedContent(
                        targetState = shown,
                        transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                        label = "score",
                    ) { s ->
                        Text("$s", style = MaterialTheme.typography.titleLarge, color = color)
                    }
                    if (pop.value < 1f) {
                        Text(
                            signedPoints(gain),
                            Modifier
                                // Belegt keinen Platz: schwebt links neben der Zahl, damit die Zeile nicht springt.
                                .layout { m, c ->
                                    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                                    layout(0, 0) { p.placeRelative(-p.width - 6.dp.roundToPx(), -p.height / 2) }
                                }
                                .graphicsLayer {
                                    translationY = (if (gain > 0) -26.dp else 22.dp).toPx() * pop.value
                                    alpha = (1.4f * (1f - pop.value)).coerceAtMost(1f)
                                    scaleX = 1.3f - 0.3f * pop.value
                                    scaleY = scaleX
                                },
                            style = MaterialTheme.typography.titleLarge,
                            color = if (gain > 0) color else Brand.Wrong,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            }
        }
        vm.undo?.let { TextButton(onClick = it, modifier = Modifier.align(Alignment.End)) { Text("↶ Rückgängig") } }
    }
}
