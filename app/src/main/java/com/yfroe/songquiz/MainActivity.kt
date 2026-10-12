package com.yfroe.songquiz

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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
                AnimatedBackground(accent) {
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

// Anfangsbuchstabe fuer den Avatar; ohne Namen die Spielernummer.
private fun initial(vm: GameViewModel, i: Int) = vm.names[i].trim().take(1).uppercase().ifEmpty { "${i + 1}" }

// "1 Punkt", "3 Punkte" bzw. "1 Karte", "3 Karten"
private fun unit(vm: GameViewModel, n: Int) = when {
    vm.hitster -> if (n == 1) "Karte" else "Karten"
    else -> if (n == 1) "Punkt" else "Punkte"
}

// Rangliste und Songliste als Text zum Teilen, z.B. in die WhatsApp-Gruppe.
private fun resultText(vm: GameViewModel): String {
    val ranking = vm.scores.indices.sortedByDescending { vm.scores[it] }
        .mapIndexed { k, i -> "${k + 1}. ${vm.name(i)}: ${vm.scores[i]} ${unit(vm, vm.scores[i])}" }
    val songs = vm.history.map { (if (it.year > 0) "${it.year}  " else "") + "${it.title} – ${it.artist}" }
    return (listOf("🏆 Song-Quiz") + ranking + if (songs.isEmpty()) emptyList() else listOf("", "Gespielte Songs:") + songs)
        .joinToString("\n")
}

private fun slotLabel(cards: List<Card>, i: Int) = when (i) {
    0 -> "vor ${cards.first().year}"
    cards.size -> "nach ${cards.last().year}"
    else -> "zwischen ${cards[i - 1].year} und ${cards[i].year}"
}

// ---------- Start ----------

@Composable
private fun Setup(vm: GameViewModel) {
    Row(
        Modifier.fillMaxWidth().enter(0),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Vinyl(spinning = true, labelColor = Brand.Sun, modifier = Modifier.size(76.dp))
        Column {
            Text(
                "Song-Quiz",
                style = MaterialTheme.typography.displaySmall.copy(brush = Brush.linearGradient(listOf(Brand.Coral, Brand.Sun))),
            )
            Text("Das Musik-Partyspiel", color = Brand.Muted)
        }
    }

    // Teams brauchen nichts Eigenes: Teamnamen statt Spielernamen eintragen.
    Section("Spieler oder Teams", Modifier.enter(1)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${vm.names.size} Spieler", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            RoundButton("−", { vm.names.removeAt(vm.names.lastIndex) }, enabled = vm.names.size > 1)
            RoundButton("+", { vm.names += "" }, enabled = vm.names.size < 8)
        }
        vm.names.forEachIndexed { i, name ->
            OutlinedTextField(
                value = name,
                onValueChange = { vm.names[i] = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Spieler ${i + 1}") },
                leadingIcon = { Avatar(initial(vm, i), playerColor(i), 32.dp) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = playerColor(i), unfocusedBorderColor = Brand.Line),
            )
        }
        // Namen aus der Statistik zum Antippen, die oft Dabeigewesenen zuerst.
        val entered = vm.names.map { it.trim().lowercase() }
        val known = vm.stats.entries.sortedByDescending { it.value.games }.map { it.key }.filter { it.lowercase() !in entered }
        if (known.isNotEmpty()) {
            Text("Schon mal dabei:", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                known.forEach { name -> ToggleChip("+ $name", false, Brand.Coral) { vm.addKnown(name) } }
            }
        }
    }

    Section("Modus", Modifier.enter(2)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val classic = vm.mode == Mode.CLASSIC
            ModeCard("Klassisch", "Künstler, Titel und Jahr raten", classic, Modifier.weight(1f), { vm.mode = Mode.CLASSIC }) {
                Vinyl(spinning = classic, labelColor = Brand.Sun, modifier = Modifier.size(40.dp))
            }
            ModeCard("Hitster", "Songs in die eigene Zeitleiste legen", vm.hitster, Modifier.weight(1f), { vm.mode = Mode.HITSTER }) {
                TimelineGlyph()
            }
        }
        ModeCard("Buzzer", "Alle raten gleichzeitig – wer zuerst drückt, antwortet", vm.buzzer, Modifier, { vm.mode = Mode.BUZZER }) {
            Avatar("!", Brand.Coral, 40.dp)
        }
    }

    PaneBreak()
    Section("Playlist", Modifier.enter(3)) {
        FlowRow(
            maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.playlists.forEachIndexed { i, (label, _) ->
                PlaylistTile(
                    label = label,
                    custom = i >= PLAYLISTS.size,
                    selected = vm.playlist == i,
                    colors = tileGradient(i),
                    modifier = Modifier.weight(1f),
                    onSelect = { vm.playlist = i },
                    onRemove = { vm.removePlaylist(i) },
                )
            }
        }
        // Feld leert sich, sobald die Playlist dazukam; bei einem Fehler bleibt der Text zum Korrigieren stehen.
        var query by remember(vm.playlists.size) { mutableStateOf("") }
        val keyboard = LocalSoftwareKeyboardController.current
        val search = {
            keyboard?.hide()
            vm.findPlaylist(query)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Playlist suchen oder Deezer-Link") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Brand.Line),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank() && !vm.busy) search() }),
            )
            RoundButton("🔍", search, enabled = query.isNotBlank() && !vm.busy, size = 56.dp)
        }
        vm.found.forEach { p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { vm.addFound(p) }
                    .background(Brand.PanelHigh)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${p.tracks} Songs · ${p.owner}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Brand.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("+", color = Brand.Coral, style = MaterialTheme.typography.titleLarge)
            }
        }
    }

    Section("Regeln", Modifier.enter(4)) {
        Text("Countdown zum Raten", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("Aus" to 0, "15 s" to 15, "30 s" to 30, "45 s" to 45, "60 s" to 60), vm.countdown) { vm.countdown = it }
        Text("Hörprobe (kurz = zufällige Stelle im Song)", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("Ganz" to 0, "10 s" to 10, "5 s" to 5), vm.clip) { vm.clip = it }
        // Die Hoerproben sind meist der Refrain, in dem der Titel gesungen wird. Als Chips, weil die Namen lang sind.
        Text("Effekt (Titel schwerer zu hören, beim Auflösen im Original)", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Effect.NONE to "Keiner", Effect.NO_VOCALS to "Ohne Gesang", Effect.REVERSE to "Rückwärts", Effect.MUFFLED to "Durch die Wand")
                .forEach { (effect, label) -> ToggleChip(label, vm.effect == effect, Brand.Coral) { vm.effect = effect } }
        }
        if (!vm.hitster) {
            Text("Bonusrunde (jeder 5. Song zählt doppelt)", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("An" to true, "Aus" to false), vm.bonusRounds) { vm.bonusRounds = it }
        }
        Text(if (vm.hitster) "Karten zum Sieg" else "Punkte zum Sieg", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("5" to 5, "10" to 10, "15" to 15, "20" to 20, "Endlos" to 0), vm.target) { vm.target = it }
        Text("Soundeffekte", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("An" to true, "Aus" to false), vm.sounds) {
            vm.sounds = it
            vm.sound(Sfx.Sound.RIGHT) // Hoerprobe beim Einschalten
        }
    }

    BigButton(if (vm.busy) "Lädt…" else "Spiel starten", vm::start, Modifier.enter(5), enabled = !vm.busy)
    if (vm.stats.isNotEmpty()) SoftButton("Statistik", vm::showStats, Modifier.fillMaxWidth().enter(5))
}

@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val border by animateColorAsState(if (selected) Brand.Coral else Brand.Line, label = "modeBorder")
    val bg by animateColorAsState(if (selected) Brand.Coral.copy(alpha = 0.16f) else Brand.PanelHigh, label = "modeBg")
    Column(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(bg)
            .border(2.dp, border, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon()
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
    }
}

// Mini-Zeitleiste als Symbol fuer den Hitster-Modus.
@Composable
private fun TimelineGlyph() {
    Canvas(Modifier.size(40.dp)) {
        val base = size.height * 0.88f
        val w = size.width / 4.4f
        drawLine(Brand.Muted, Offset(0f, base), Offset(size.width, base), 2.dp.toPx(), StrokeCap.Round)
        listOf(Brand.Sky, Brand.Sun, Brand.Coral).forEachIndexed { i, c ->
            val h = size.height * (0.4f + 0.18f * i)
            drawRoundRect(c, Offset(i * w * 1.6f, base - h - 3.dp.toPx()), Size(w, h), CornerRadius(4.dp.toPx()))
        }
    }
}

@Composable
private fun PlaylistTile(
    label: String,
    custom: Boolean,
    selected: Boolean,
    colors: List<Color>,
    modifier: Modifier,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val scale by animateFloatAsState(if (selected) 1f else 0.95f, spring(dampingRatio = 0.6f), label = "tile")
    Box(
        modifier
            .height(80.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (selected) 1f else 0.8f
            }
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .then(if (selected) Modifier.border(3.dp, Color.White, shape) else Modifier)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(14.dp),
    ) {
        Text(
            label,
            Modifier.align(Alignment.BottomStart),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (custom) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.3f))
                    .clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color.White, fontSize = 14.sp)
            }
        }
    }
}

// ---------- Raten ----------

@Composable
private fun Turn(vm: GameViewModel) {
    val who = vm.answering
    val color = who?.let(::playerColor) ?: Brand.Coral
    val cards = if (vm.hitster) vm.timelines[vm.turn] else emptyList()
    // Erst nach dem 3-2-1 laeuft der Song und es darf geraten werden.
    val live = vm.song != null && vm.intro == 0
    val timed = vm.countdown > 0 && live
    val warn = timed && vm.remaining <= 5

    if (who != null) {
        PlayerHeader(initial(vm, who), vm.name(who), color, Modifier.enter(0), if (vm.buzzer) "ANTWORTET" else "AM ZUG")
    } else {
        Text("Wer weiß es?", Modifier.enter(0), style = MaterialTheme.typography.headlineLarge, color = color)
    }
    if (vm.bonus) Text("★ Bonusrunde: doppelte Punkte", Modifier.enter(0), color = Brand.Sun, fontWeight = FontWeight.Bold)

    // Im Querformat kleiner, damit Platte und Countdown ohne Scrollen auf den Bildschirm passen.
    val vinylSize = if (isLandscape()) Modifier.widthIn(max = 220.dp) else Modifier
    Box(Modifier.fillMaxWidth(0.8f).then(vinylSize).enter(1), contentAlignment = Alignment.Center) {
        Vinyl(
            spinning = vm.playing,
            labelColor = color,
            modifier = Modifier.fillMaxWidth(),
            progress = if (timed) vm.remaining / vm.countdown.toFloat() else null,
            warn = warn,
        )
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
        Modifier.enter(2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Equalizer(vm.playing, color)
        Text(
            when {
                vm.song == null -> "Song wird geladen…"
                vm.intro > 0 && vm.bonus -> "Bonusrunde – doppelte Punkte!"
                vm.intro > 0 -> "Gleich geht's los…"
                vm.buzzer && who == null -> "Erkannt? Schnell auf deinen Namen drücken!"
                vm.buzzer -> "Künstler, Titel und Jahr sagen!"
                !vm.hitster -> "Künstler, Titel und Jahr raten!"
                cards.isEmpty() -> "Erste Karte – sie kommt sicher in deine Zeitleiste."
                else -> "Wo gehört der Song in deine Zeitleiste?"
            },
            style = MaterialTheme.typography.titleMedium,
        )
    }

    if (vm.buzzer && who == null) {
        val haptic = LocalHapticFeedback.current
        FlowRow(
            Modifier.enter(3),
            maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            vm.scores.indices.forEach { i ->
                // Wer es bei diesem Song schon nicht wusste, ist ausgegraut.
                val out = i in vm.out
                Box(
                    Modifier
                        .weight(1f)
                        .height(72.dp)
                        .graphicsLayer { alpha = if (out) 0.25f else 1f }
                        .clip(RoundedCornerShape(20.dp))
                        .background(playerColor(i))
                        .clickable(enabled = live && !out, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.buzz(i)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        vm.name(i),
                        color = Brand.Night,
                        fontWeight = FontWeight.Black,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    // Klassisch: Jahr vorher eintippen, dann wertet die App das Jahr beim Aufloesen selbst.
    if (vm.mode == Mode.CLASSIC && live) {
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
    BigButton(
        "Auflösen",
        vm::reveal,
        Modifier.enter(3),
        enabled = live && (cards.isEmpty() || vm.slot != null),
    )
    Row(Modifier.enter(4), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (vm.buzzed) {
            SoftButton("✗  Weiß es nicht", vm::pass, Modifier.weight(1f))
        } else {
            SoftButton("↺  Nochmal hören", vm::replay, Modifier.weight(1f), enabled = live)
        }
        SoftButton("Anderer Song  ›", vm::skip, Modifier.weight(1f))
    }
    if (vm.hitster && cards.isNotEmpty() && vm.tokens[vm.turn] >= 3) {
        SoftButton("Karte kaufen · 3 Token", vm::buyCard, Modifier.fillMaxWidth().enter(4), enabled = live && vm.year != null)
    }
    val song = vm.song
    if (vm.mode == Mode.CLASSIC && song != null && live) {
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

    if (cards.isNotEmpty()) {
        // Klauen wie im Original: nachdem der Spieler am Zug gelegt hat, Namen tippen und dann einen anderen Platz.
        var challenger by remember(vm.song) { mutableStateOf<Int?>(null) }
        val candidates = vm.scores.indices.filter { it != vm.turn && vm.tokens[it] > 0 }
        if (vm.slot != null && candidates.isNotEmpty()) {
            Section("Klauen · 1 Token", Modifier.enter(5)) {
                Text(
                    challenger?.let { "${vm.name(it)}: Platz in der Zeitleiste antippen" }
                        ?: "Gehört der Song woanders hin? Namen tippen, dann den Platz. Kostet auch bei falschem Platz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.Muted,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    candidates.forEach { i ->
                        ToggleChip(vm.name(i), challenger == i || i in vm.challenges, playerColor(i)) {
                            when {
                                challenger == i -> challenger = null
                                i in vm.challenges -> vm.challenges.remove(i)
                                else -> challenger = i
                            }
                        }
                    }
                }
            }
        }
        Section("Zeitleiste von ${vm.name(vm.turn)}", Modifier.enter(5)) {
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
    Scoreboard(vm, Modifier.enter(6))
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
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (selected) "▼  Hier einordnen · $label" else "+  $label",
            color = if (selected) Brand.Night else Brand.Muted,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun TimelineCard(card: Card, color: Color, onClick: (() -> Unit)? = null) {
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

// ---------- Aufloesen ----------

@Composable
private fun Reveal(vm: GameViewModel) {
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
    PaneBreak()
    Column(
        Modifier.fillMaxWidth().enter(4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when {
            vm.hitster -> HitsterResult(vm)
            vm.answering != null -> ClassicScoring(vm, song, color)
            else -> {
                Text("Niemand wusste es.", style = MaterialTheme.typography.titleMedium, color = Brand.Muted)
                BigButton("Weiter", { vm.score(0) })
            }
        }
    }
    Scoreboard(vm, Modifier.enter(5))
}

// Die Schallplatte dreht sich um und wird zum Album-Cover.
@Composable
private fun FlipCover(song: Song, vm: GameViewModel, color: Color) {
    val flip = remember(song) { Animatable(0f) }
    LaunchedEffect(song) {
        delay(150)
        flip.animateTo(180f, tween(800, easing = FastOutSlowInEasing))
    }
    Box(
        Modifier
            .size(if (isLandscape()) 180.dp else 240.dp)
            .graphicsLayer {
                rotationY = flip.value
                cameraDistance = 14f * density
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
                    .shadow(28.dp, shape, ambientColor = color, spotColor = color)
                    .clip(shape)
                    .background(Brand.PanelHigh),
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

@Composable
private fun YearDisplay(vm: GameViewModel, song: Song, modifier: Modifier) {
    var editing by remember(song) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (editing) {
            var text by remember { mutableStateOf(vm.year?.toString() ?: "") }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter(Char::isDigit).take(4) },
                    modifier = Modifier.weight(1f),
                    label = { Text("Richtiges Jahr") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                RoundButton("OK", { parseYear(text)?.let { vm.correctYear(it); editing = false } }, enabled = parseYear(text) != null, size = 56.dp)
            }
        } else {
            RollingYear(vm.year, Modifier.clickable { editing = true })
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
    if (vm.bonus) Text("★ Bonusrunde: doppelte Punkte", color = Brand.Sun, fontWeight = FontWeight.Bold)
    BigButton("Weiter  +${if (vm.bonus) 2 * points else points}", {
        vm.sound(if (points > 0) Sfx.Sound.RIGHT else Sfx.Sound.WRONG)
        vm.score(points)
    })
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
    // Rechnet bei einer Jahr-Korrektur automatisch neu, weil placedRight am Jahr haengt.
    val right = vm.placedRight
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(right) {
        if (right != null) {
            haptic.performHapticFeedback(if (right) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            vm.sound(if (right) Sfx.Sound.RIGHT else Sfx.Sound.WRONG)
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
            true -> ResultBadge("✓", "Richtig!", "Die Karte kommt in die Zeitleiste.", Brand.Mint, shake = false)
            false -> ResultBadge("✗", "Falsch!", "Die Karte ist weg.", Brand.Wrong, shake = true)
        }
    }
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
private fun Scoreboard(vm: GameViewModel, modifier: Modifier = Modifier) {
    val best = vm.scores.maxOrNull() ?: 0
    val goal = if (vm.target > 0) vm.target else maxOf(best, 1)
    Section(if (vm.target > 0) "Stand · Ziel ${vm.target} ${unit(vm, vm.target)}" else "Stand", modifier) {
        vm.scores.forEachIndexed { i, score ->
            val color = playerColor(i)
            val fill by animateFloatAsState(
                (score / goal.toFloat()).coerceIn(0f, 1f),
                spring(dampingRatio = 0.7f, stiffness = 120f),
                label = "fill",
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(initial(vm, i), color, 36.dp, ring = i == vm.answering && vm.screen != Screen.END)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        vm.name(i) + (if (vm.hitster) "  · ${vm.tokens[i]} Token" else "") + if (score > 0 && score == best) "  👑" else "",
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
                AnimatedContent(
                    targetState = score,
                    transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                    label = "score",
                ) { s ->
                    Text("$s", style = MaterialTheme.typography.titleLarge, color = color)
                }
            }
        }
        vm.undo?.let { TextButton(onClick = it, modifier = Modifier.align(Alignment.End)) { Text("↶ Rückgängig") } }
    }
}

// ---------- Ende ----------

@Composable
private fun End(vm: GameViewModel) {
    val order = vm.scores.indices.sortedByDescending { vm.scores[it] }
    val best = vm.scores.maxOrNull() ?: 0
    val winners = order.filter { vm.scores[it] == best }

    Text("🏆", Modifier.enter(0), fontSize = 72.sp)
    Text(
        winners.joinToString(" & ") { vm.name(it) } + if (winners.size > 1) " gewinnen!" else " gewinnt!",
        Modifier.enter(1),
        style = MaterialTheme.typography.headlineLarge.copy(brush = Brush.linearGradient(listOf(Brand.Sun, Brand.Coral))),
        textAlign = TextAlign.Center,
    )
    Podium(order.take(3), vm)
    PaneBreak()
    order.drop(3).forEachIndexed { k, i ->
        Row(
            Modifier
                .fillMaxWidth()
                .enter(4 + k)
                .clip(RoundedCornerShape(16.dp))
                .background(Brand.Panel)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("${k + 4}.", color = Brand.Muted, fontWeight = FontWeight.Bold)
            Avatar(initial(vm, i), playerColor(i), 32.dp)
            Text(vm.name(i), Modifier.weight(1f))
            Text("${vm.scores[i]} ${unit(vm, vm.scores[i])}", color = Brand.Muted)
        }
    }
    BigButton("Neues Spiel", vm::newGame, Modifier.enter(8))
    val context = LocalContext.current
    SoftButton("Ergebnis teilen", {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, resultText(vm))
        context.startActivity(Intent.createChooser(send, null))
    }, Modifier.fillMaxWidth().enter(8))
    // Letzter Zug hat das Spiel beendet, war aber falsch abgehakt.
    vm.undo?.let { TextButton(onClick = it) { Text("↶ Rückgängig") } }
    if (vm.history.isNotEmpty()) {
        val uri = LocalUriHandler.current
        Section("Gespielte Songs · antippen zum Anhören", Modifier.enter(9)) {
            vm.history.forEach { card ->
                TimelineCard(card, Brand.Sun) { uri.openUri("https://www.deezer.com/track/${card.id}") }
            }
        }
    }
}

// Siegertreppchen: 2. links, 1. in der Mitte, 3. rechts; die Saeulen wachsen nacheinander.
@Composable
private fun Podium(top: List<Int>, vm: GameViewModel) {
    val slots = listOfNotNull(
        top.getOrNull(1)?.let { it to 2 },
        top.getOrNull(0)?.let { it to 1 },
        top.getOrNull(2)?.let { it to 3 },
    )
    Row(
        Modifier.fillMaxWidth().height(290.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        slots.forEach { (player, place) ->
            val color = playerColor(player)
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(250L * (3 - place) + 200)
                grow.animateTo(
                    when (place) {
                        1 -> 1f
                        2 -> 0.7f
                        else -> 0.48f
                    },
                    spring(dampingRatio = 0.55f, stiffness = 90f),
                )
            }
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Avatar(initial(vm, player), color, if (place == 1) 60.dp else 46.dp, ring = place == 1)
                Text(vm.name(player), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${vm.scores[player]} ${unit(vm, vm.scores[player])}", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp * grow.value)
                        .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                        .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.3f)))),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text("$place", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineMedium, color = Brand.Night)
                }
            }
        }
    }
}

// ---------- Statistik ----------

// 1980 -> "80er", 2010 -> "2010er"
private fun decadeLabel(d: Int) = if (d < 2000) "${d % 100}er" else "${d}er"

@Composable
private fun StatsScreen(vm: GameViewModel) {
    Text("Statistik", Modifier.enter(0), style = MaterialTheme.typography.headlineLarge)
    var deleting by remember { mutableStateOf<String?>(null) }
    Section("Bestenliste", Modifier.enter(1)) {
        vm.stats.entries.sortedWith(compareByDescending<Map.Entry<String, Stats>> { it.value.wins }.thenBy { it.value.games })
            .forEach { (name, s) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${s.wins} ${if (s.wins == 1) "Sieg" else "Siege"} · ${s.games} ${if (s.games == 1) "Spiel" else "Spiele"}",
                        color = Brand.Muted,
                    )
                    TextButton(onClick = { deleting = name }) { Text("✕", color = Brand.Muted) }
                }
            }
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("$name löschen?") },
            text = { Text("Siege, Spiele und Jahrzehnte von $name werden aus der Statistik entfernt.") },
            confirmButton = {
                TextButton({
                    vm.deleteStats(name)
                    deleting = null
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton({ deleting = null }) { Text("Abbrechen") } },
        )
    }
    PaneBreak()
    val best = bestByDecade(vm.stats)
    Section("Wer kennt welches Jahrzehnt?", Modifier.enter(2)) {
        if (best.isEmpty()) {
            Text("Noch zu wenige Songs – ab 3 pro Jahrzehnt und Spieler geht's los.", color = Brand.Muted)
        }
        best.forEach { (decade, top) ->
            val (name, hits) = top
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(decadeLabel(decade), fontWeight = FontWeight.Black, color = Brand.Sun)
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${hits.hit * 100 / hits.total} % (${hits.hit}/${hits.total})", color = Brand.Muted)
            }
        }
        Text(
            "Treffer = mindestens ein Punkt für den Song, im Hitster richtig gelegt. Gezählt wird nur, wer einen Namen eingetragen hat.",
            style = MaterialTheme.typography.bodySmall,
            color = Brand.Muted,
        )
    }
    BigButton("Zurück", vm::newGame, Modifier.enter(3))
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
