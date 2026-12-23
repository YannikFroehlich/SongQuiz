package com.yfroe.songquiz

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Punkte statt Ziffern, aber kein Passwort-Feld: Das wuerde der Passwort-Manager speichern wollen.
private val Hidden = VisualTransformation { TransformedText(AnnotatedString("•".repeat(it.length)), OffsetMapping.Identity) }

@Composable
internal fun Turn(vm: GameViewModel) {
    val who = vm.answering
    val color = who?.let(::playerColor) ?: Brand.Coral
    val cards = if (vm.hitster) vm.timelines[vm.turn] else emptyList()
    // Erst nach dem 3-2-1 laeuft der Song und es darf geraten werden.
    val live = vm.song != null && vm.intro == 0
    val timed = vm.countdown > 0 && live
    val warn = timed && vm.remaining <= 5

    val landscape = isLandscape()
    // Platz oben rechts fuer den runden "✕"-Beenden-Knopf lassen (Hochformat links oben, Querformat rechte Spalte).
    val topHeaderClearance = if (landscape) Modifier else Modifier.padding(end = 48.dp)
    if (who != null) {
        // Gemischt: dazu der Modus des Spielers, damit klar ist, wie gespielt wird.
        val label = when {
            vm.buzzer -> "ANTWORTET"
            vm.mode == Mode.MIXED -> "AM ZUG · " + PLAYER_MODES.first { it.second == vm.playMode }.first.uppercase()
            else -> "AM ZUG"
        }
        PlayerHeader(initial(vm, who), vm.name(who), color, topHeaderClearance.enter(0), label)
    } else {
        Text(
            if (vm.duel) "Alle schätzen!" else "Wer weiß es?",
            Modifier.fillMaxWidth().then(topHeaderClearance).enter(0),
            style = MaterialTheme.typography.headlineLarge,
            color = color,
        )
    }
    val streak = who?.let { vm.streaks[it] } ?: 0
    if (vm.bonus || vm.tiebreak || streak % 3 == 2 || (live && vm.activeEffect != Effect.NONE)) {
        FlowRow(
            Modifier.enter(0),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.bonus) PartyPill("★", "Bonusrunde · ×2", Brand.Sun)
            if (vm.tiebreak) PartyPill("⚔", "Stechen", Brand.Coral)
            if (streak % 3 == 2) PartyPill("🔥", "$streak in Folge · jetzt +1!", Brand.Orange)
            if (live && vm.activeEffect != Effect.NONE) PartyPill("🌀", effectLabel(vm.activeEffect), Brand.Violet)
        }
    }

    // Im Querformat kleiner, damit Platte und Countdown ohne Scrollen auf den Bildschirm passen.
    val vinylSize = if (isLandscape()) Modifier.widthIn(max = 220.dp) else Modifier
    Box(Modifier.fillMaxWidth(0.82f).then(vinylSize).enter(1), contentAlignment = Alignment.Center) {
        val cover = vm.cover
        if (vm.pixel && live && cover != null) {
            PixelCover(cover, COVER_PIXELS[vm.step], color, Modifier.fillMaxWidth())
        } else {
            Vinyl(
                spinning = vm.playing,
                labelColor = color,
                modifier = Modifier.fillMaxWidth(),
                progress = if (timed) vm.remaining / vm.countdown.toFloat() else null,
                warn = warn,
                hot = vm.bonus || vm.risk,
                visualizer = true,
                tonearm = true,
                onClick = if (live && !vm.buzzer && !vm.pixel) vm::replay else null,
            )
        }
        // Jede Zahl springt gross heraus und schrumpft, waehrend die naechste kommt.
        AnimatedContent(
            targetState = vm.intro,
            transitionSpec = {
                // clip = false, sonst wird die grosse Zahl beim Hereinspringen eckig abgeschnitten.
                (scaleIn(spring(dampingRatio = 0.4f, stiffness = 260f), initialScale = 2.2f) + fadeIn()) togetherWith
                    (scaleOut(tween(300), targetScale = 0.4f) + fadeOut(tween(300))) using SizeTransform(clip = false)
            },
            label = "intro",
        ) { n ->
            if (n > 0) {
                Box(
                    Modifier
                        .size(150.dp)
                        .shadow(30.dp, CircleShape, ambientColor = color, spotColor = color)
                        .clip(CircleShape)
                        .background(Brand.Night.copy(alpha = 0.85f))
                        .border(4.dp, color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$n", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black, color = color)
                }
            }
        }
    }

    if (timed) {
        AnimatedContent(
            targetState = vm.remaining,
            transitionSpec = { (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut()) },
            label = "seconds",
        ) { s ->
            Text(
                "$s s",
                style = MaterialTheme.typography.displaySmall,
                color = if (s <= 5) Brand.Wrong else Brand.Text,
            )
        }
    }

    PaneBreak()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (landscape) Modifier.padding(end = 48.dp) else Modifier)
            .enter(2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Equalizer(vm.playing, color)
        Text(
            when {
                vm.song == null && vm.errorText != null -> "Laden fehlgeschlagen – tippe auf „Anderer Song“"
                vm.song == null -> "Song wird geladen…"
                vm.intro > 0 && vm.bonus -> "Bonusrunde – doppelte Punkte!"
                vm.intro > 0 -> "Gleich geht's los…"
                vm.buzzer && who == null -> "Erkannt? Schnell deinen Buzzer drücken!"
                vm.buzzer -> "Künstler, Titel und Jahr sagen!"
                vm.blitz -> "Schnell tippen – je früher, desto mehr Punkte!"
                vm.choice -> "Welcher Song ist das?"
                vm.duel -> "Aus welchem Jahr? Wer am nächsten dran ist, punktet."
                vm.snippet -> "Welcher Titel? Je früher erkannt, desto mehr Punkte."
                vm.pixel -> "Wer ist das? Je früher erkannt, desto mehr Punkte."
                vm.higher -> "Älter oder neuer als der vorherige Song?"
                !vm.hitster ->"Künstler, Titel und Jahr raten!"
                cards.isEmpty() -> "Erste Karte – sie kommt sicher in deine Zeitleiste."
                else -> "Wo gehört der Song in deine Zeitleiste?"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }

    if (vm.canRisk) {
        RisikoBanner(vm.risk, enabled = live, onToggle = { vm.risk = !vm.risk }, modifier = Modifier.enter(2))
    }

    if (vm.buzzer && who == null) {
        val haptic = LocalHapticFeedback.current
        Column(Modifier.fillMaxWidth().enter(3), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Immer 2 pro Reihe; ein einzelner letzter Buzzer sitzt mittig mit exakt derselben Breite, damit es fair bleibt.
            vm.scores.indices.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (pair.size == 1) Spacer(Modifier.weight(0.5f))
                    pair.forEach { i ->
                        val isOut = i in vm.out
                        val pColor = playerColor(i)
                        val interaction = remember { MutableInteractionSource() }
                        val shape = RoundedCornerShape(24.dp)
                        Row(
                            Modifier
                                .weight(1f)
                                .height(82.dp)
                                .pressScale(interaction)
                                .graphicsLayer { alpha = if (isOut) 0.25f else 1f }
                                .then(if (!isOut && live) Modifier.shadow(14.dp, shape, ambientColor = pColor, spotColor = pColor) else Modifier)
                                .clip(shape)
                                .background(Brush.verticalGradient(listOf(pColor, pColor.copy(alpha = 0.72f))))
                                .background(Gloss)
                                .border(2.dp, Color.White.copy(alpha = if (isOut) 0.1f else 0.45f), shape)
                                .clickable(interaction, ripple(color = Color.White), enabled = live && !isOut, role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    vm.buzz(i)
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(Brand.Night.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                val av = initial(vm, i)
                                val emoji = av.any { it.code > 255 }
                                Text(
                                    if (isOut) "✗" else av,
                                    color = if (!isOut && emoji) Color.Unspecified else Brand.Night,
                                    fontWeight = FontWeight.Black,
                                    fontSize = if (emoji) 20.sp else 17.sp,
                                )
                            }
                            Text(
                                vm.name(i),
                                Modifier.weight(1f),
                                color = Brand.Night,
                                fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(0.5f))
                }
            }
        }
    }

    // Multiple Choice & Blitz: Antippen loest gleich auf. Im Blitz laeuft oben der Live-Punktebalken mit.
    if (vm.anyChoice && live) {
        if (vm.blitz) BlitzMeter(vm, Modifier.enter(3))
        val letters = listOf("A", "B", "C", "D")
        val badgeColors = listOf(Brand.Coral, Brand.Sun, Brand.Mint, Brand.Sky)
        Column(Modifier.fillMaxWidth().enter(3), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            vm.options.forEachIndexed { i, (title, artist) ->
                val interaction = remember { MutableInteractionSource() }
                val accent = badgeColors[i % badgeColors.size]
                val shape = RoundedCornerShape(20.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressScale(interaction)
                        .clip(shape)
                        .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.14f), Brand.PanelHigh)))
                        .border(1.5.dp, accent.copy(alpha = 0.55f), shape)
                        .clickable(interaction, ripple(color = accent), role = Role.Button) { vm.choose(i) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape).background(accent).background(Gloss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(letters.getOrElse(i) { "${i + 1}" }, color = Brand.Night, fontFamily = Display, fontWeight = FontWeight.Black)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(artist, style = MaterialTheme.typography.bodySmall, color = Brand.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // Hoeher/Tiefer: der vorherige Song zum Vergleich; Antippen loest gleich auf.
    val previous = vm.previous
    if (vm.higher && previous != null) {
        Section("Vorheriger Song", Modifier.enter(3)) { TimelineCard(previous, color) }
        Row(Modifier.enter(3), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigButton("▼  Älter", { vm.pickNewer(false) }, Modifier.weight(1f), enabled = live, colors = listOf(Brand.Sky, Brand.Violet))
            BigButton("▲  Neuer", { vm.pickNewer(true) }, Modifier.weight(1f), enabled = live)
        }
    }

    // Jahres-Duell: jeder tippt sein Jahr in sein Feld, verdeckt, damit beim Herumreichen keiner abschreibt.
    if (vm.duel && live) {
        val readyCount = vm.scores.indices.count { vm.guesses[it]?.length == 4 }
        PartyPill("🎯", "$readyCount von ${vm.scores.size} bereit", if (readyCount == vm.scores.size) Brand.Mint else Brand.Orange, Modifier.enter(3))
        vm.scores.indices.forEach { i ->
            val done = vm.guesses[i]?.length == 4
            OutlinedTextField(
                value = vm.guesses[i].orEmpty(),
                onValueChange = { vm.guesses += i to it.filter(Char::isDigit).take(4) },
                modifier = Modifier.fillMaxWidth().enter(3),
                label = { Text("Jahr von ${vm.name(i)}") },
                leadingIcon = { Avatar(initial(vm, i), playerColor(i), 32.dp) },
                trailingIcon = if (done) {
                    {
                        Text(
                            "✓ Bereit",
                            Modifier.padding(end = 10.dp),
                            color = Brand.Mint,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                visualTransformation = Hidden,
                // "Weiter" springt ins naechste Feld.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = playerColor(i),
                    unfocusedBorderColor = if (done) Brand.Mint.copy(alpha = 0.7f) else Brand.Line,
                ),
            )
        }
    }

    // Klassisch: Jahr vorher eintippen, dann wertet die App das Jahr beim Aufloesen selbst.
    if (vm.playMode == Mode.CLASSIC && live) {
        val keyboard = LocalSoftwareKeyboardController.current
        OutlinedTextField(
            value = vm.guess,
            onValueChange = { vm.guess = it.filter(Char::isDigit).take(4) },
            modifier = Modifier.fillMaxWidth().enter(3),
            label = { Text("Jahr eintippen (optional)") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = color, unfocusedBorderColor = Brand.Line),
        )
    }
    // Intro und Cover: 4-Stufen-Leiste und "Laenger hoeren / Schaerfer" direkt vor dem Aufloesen-Knopf.
    if (vm.stepped) {
        StageTrack(vm, color, Modifier.enter(3))
        if (vm.step < vm.stages.lastIndex) {
            val next = points(vm.stepPoints(vm.step + 1))
            SoftButton(
                if (vm.snippet) "▶▶  Länger hören: ${SNIPPET_SECONDS[vm.step + 1]} s für $next" else "▦  Schärfer für $next",
                vm::nextStep,
                Modifier.fillMaxWidth().enter(3),
                enabled = live,
            )
        }
    }

    // Hitster: Zeitleiste und Klauen direkt vor dem Aufloesen-Knopf, damit man nach dem Einordnen nicht hochscrollen muss.
    if (cards.isNotEmpty()) {
        var challenger by remember(vm.song) { mutableStateOf<Int?>(null) }
        Section("Zeitleiste von ${vm.name(vm.turn)} · 🪙 ${vm.tokens[vm.turn]}", Modifier.enter(3)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val x = 22.dp.toPx()
                        drawLine(
                            Brush.verticalGradient(listOf(color.copy(alpha = 0.15f), color.copy(alpha = 0.7f), color.copy(alpha = 0.15f))),
                            Offset(x, 16.dp.toPx()),
                            Offset(x, size.height - 16.dp.toPx()),
                            strokeWidth = 3.dp.toPx(),
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (i in 0..cards.size) {
                    val stealers = vm.challenges.filterValues { it == i }.keys.joinToString("") { "  · Klau: ${vm.name(it)}" }
                    SlotButton(slotLabel(cards, i) + stealers, vm.slot == i, color) {
                        val c = challenger
                        if (c != null) {
                            vm.challenge(c, i)
                            challenger = null
                        } else {
                            vm.slot = i
                        }
                    }
                    if (i < cards.size) TimelineCard(cards[i], color)
                }
            }
        }
        val candidates = vm.scores.indices.filter { it != vm.turn && vm.tokens[it] > 0 }
        if (vm.slot != null && candidates.isNotEmpty()) {
            Section("Klauen · 1 Token", Modifier.enter(3)) {
                Text(
                    challenger?.let { "${vm.name(it)}: Platz in der Zeitleiste oben antippen" }
                        ?: "Gehört der Song woanders hin? Namen tippen, dann oben den Platz. Kostet auch bei falschem Platz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    candidates.forEach { i ->
                        ToggleChip(vm.name(i), challenger == i || i in vm.challenges, playerColor(i)) {
                            when {
                                challenger == i -> challenger = null
                                i in vm.challenges -> vm.challenges -= i
                                else -> challenger = i
                            }
                        }
                    }
                }
            }
        }
    }

    // Hoeher/Tiefer: Die beiden Tipp-Knoepfe loesen auf.
    if (!vm.higher) {
        BigButton(
            if (vm.anyChoice) "Weiß nicht – auflösen" else "Auflösen",
            vm::reveal,
            Modifier.enter(3),
            enabled = live && (cards.isEmpty() || vm.slot != null),
        )
    }
    Row(Modifier.enter(4), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (vm.buzzed) {
            SoftButton("✗  Weiß nicht · −1", vm::pass, Modifier.weight(1f))
        } else if (!vm.pixel) { // Cover-Modus: Musik erst beim Aufloesen
            SoftButton("↺  Nochmal hören", vm::replay, Modifier.weight(1f), enabled = live)
        }
        SoftButton(vm.skipsLeft?.let { "Anderer Song · $it" } ?: "Anderer Song  ›", vm::skip, Modifier.weight(1f), enabled = vm.skipsLeft != 0)
    }
    if (vm.hitster && cards.isNotEmpty() && vm.tokens[vm.turn] >= 3) {
        SoftButton("Karte kaufen · 3 Token", vm::buyCard, Modifier.fillMaxWidth().enter(4), enabled = live && vm.year != null)
    }
    val song = vm.song
    if (vm.playMode == Mode.CLASSIC && song != null && live) {
        if (vm.hint) {
            Text(
                hintFor(song.artist) + "\n" + hintFor(song.title),
                Modifier.enter(4),
                color = Brand.Sun,
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        } else {
            SoftButton("💡  Tipp: Anfangsbuchstaben (−1 Punkt)", { vm.hint = true }, Modifier.fillMaxWidth().enter(4))
        }
    }
    Scoreboard(vm, Modifier.enter(6))
    // Nur beim Raten: Geht der Antwortende, kommt sowieso ein neuer Song. Solange der Dialog offen ist, steht alles.
    var editPlayers by remember { mutableStateOf(false) }
    LaunchedEffect(editPlayers) { vm.hold(editPlayers) }
    SoftButton("Spieler dazu oder raus", { editPlayers = true }, Modifier.fillMaxWidth().enter(6))
    if (editPlayers) PlayersDialog(vm) { editPlayers = false }
}

@Composable
private fun PlayersDialog(vm: GameViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    // "Raus" braucht einen zweiten Tipp, Punkte und Karten sind danach weg.
    var removing by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Spieler") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                vm.names.indices.forEach { i ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Avatar(initial(vm, i), playerColor(i), 32.dp)
                            Text(vm.name(i), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (vm.names.size > 1) {
                                TextButton({
                                    if (removing == i) {
                                        removing = null
                                        vm.removePlayer(i)
                                    } else {
                                        removing = i
                                    }
                                }) { Text(if (removing == i) "Sicher?" else "Raus", color = if (removing == i) Brand.Wrong else Brand.Muted) }
                            }
                        }
                        if (vm.mode == Mode.MIXED) {
                            Choices(PLAYER_MODES, vm.playerMode(i)) { vm.setPlayerMode(i, it) }
                        }
                    }
                }
                if (vm.names.size < 8) {
                    val add = {
                        if (!vm.addingPlayer) {
                            vm.addPlayer(name)
                            name = ""
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("Neuer Spieler") },
                        singleLine = true,
                        enabled = !vm.addingPlayer,
                        shape = RoundedCornerShape(18.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                        trailingIcon = {
                            TextButton(add, enabled = !vm.addingPlayer) {
                                Text(if (vm.addingPlayer) "…" else "Dazu")
                            }
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Fertig") } },
    )
}

private fun points(n: Int) = if (n == 1) "1 Punkt" else "$n Punkte"

// Cover-Modus: auf pixels x pixels verkleinert und ohne Glaetten gross gezogen, mit weichem Uebergang zur naechsten Stufe.
@Composable
private fun PixelCover(cover: ImageBitmap, pixels: Int, color: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.aspectRatio(1f).shadow(28.dp, shape, ambientColor = color, spotColor = color).clip(shape)) {
        Crossfade(targetState = pixels, animationSpec = tween(350), label = "pixelStep") { px ->
            val small = remember(cover, px) {
                var b = cover.asAndroidBitmap()
                while (b.width / 2 >= px) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
                Bitmap.createScaledBitmap(b, px, px, true).asImageBitmap()
            }
            Image(
                small,
                contentDescription = "Verpixeltes Album-Cover",
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.None,
            )
        }
    }
}

// Visuelle 4-Stufen-Anzeige fuer Intro (1 s -> 15 s) und Cover (6 px -> 48 px).
@Composable
private fun StageTrack(vm: GameViewModel, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        vm.stages.forEachIndexed { i, value ->
            val active = i == vm.step
            val passed = i < vm.step
            val pts = vm.stepPoints(i)
            val label = if (vm.snippet) "${value}s" else "St.${i + 1}"
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        when {
                            active -> color.copy(alpha = 0.25f)
                            passed -> Brand.Panel
                            else -> Brand.PanelHigh
                        },
                    )
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = when {
                            active -> color
                            passed -> Brand.Line.copy(alpha = 0.4f)
                            else -> Brand.Line
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    fontWeight = FontWeight.Black,
                    color = when {
                        active -> color
                        passed -> Brand.Muted.copy(alpha = 0.5f)
                        else -> Brand.Text
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "${pts}P",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) Brand.Sun else Brand.Muted,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

// Blitz-Modus: schrumpfender Energiebalken fuer die 4 Geschwindigkeits-Stufen (4 -> 3 -> 2 -> 1 Punkt).
@Composable
private fun BlitzMeter(vm: GameViewModel, modifier: Modifier = Modifier) {
    val fraction = (1f - vm.blitzElapsedMs / BLITZ_WINDOW_MS.toFloat()).coerceIn(0.06f, 1f)
    val smooth by animateFloatAsState(fraction, tween(90), label = "blitzBar")
    val tier = vm.blitzLivePoints
    val tierColor = when (tier) {
        4 -> Brand.Mint
        3 -> Brand.Sun
        2 -> Brand.Orange
        else -> Brand.Coral
    }
    val winGain = signedPoints(vm.gain(vm.answering, tier))
    val wrongLoss = signedPoints(if (vm.canRisk && vm.risk) RISK_PENALTY else BLITZ_WRONG)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("⚡ Jetzt richtig: $winGain", color = tierColor, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            Text("Falsch: $wrongLoss", color = Brand.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(CircleShape)
                .background(Brand.PanelHigh)
                .border(1.dp, Brand.Line, CircleShape),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(smooth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(tierColor, Brand.Sun)))
                    .background(Gloss),
            )
        }
    }
}

@Composable
private fun PlayerHeader(letter: String, name: String, color: Color, modifier: Modifier, label: String) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(letter, color, 56.dp, ring = true)
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge, color = Brand.Muted, letterSpacing = 2.sp)
            Text(name, style = MaterialTheme.typography.headlineLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Ablageplatz zwischen zwei Karten: gestrichelt, ausgewaehlt in Spielerfarbe.
@Composable
private fun SlotButton(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) color else Color.Transparent, label = "slot")
    val height by animateDpAsState(if (selected) 54.dp else 42.dp, label = "slotHeight")
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .drawBehind {
                if (!selected) {
                    drawRoundRect(
                        Brand.Line,
                        cornerRadius = CornerRadius(14.dp.toPx()),
                        style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                    )
                }
            }
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (selected) "▼  Hier einordnen · $label" else "+  $label",
            color = if (selected) Brand.Night else Brand.Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TimelineCard(card: Card, color: Color, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .background(Brand.PanelHigh)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(color)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                if (card.year > 0) "${card.year}" else "?",
                color = Brand.Night,
                fontWeight = FontWeight.Black,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(card.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.artist, style = MaterialTheme.typography.bodySmall, color = Brand.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
