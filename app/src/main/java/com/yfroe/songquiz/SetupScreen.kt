package com.yfroe.songquiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Setup(vm: GameViewModel) {
    Row(
        Modifier.fillMaxWidth().enter(0),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Vinyl(spinning = true, labelColor = Brand.Sun, modifier = Modifier.size(76.dp))
        Column {
            WavyTitle("YFSongQuiz", MaterialTheme.typography.displaySmall)
            Text("Das Musik-Partyspiel", color = Brand.Muted)
        }
    }

    // Teams brauchen nichts Eigenes: Teamnamen statt Spielernamen eintragen.
    var pickingAvatar by remember { mutableStateOf<Int?>(null) }
    Section("Spieler oder Teams", Modifier.enter(1)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${vm.names.size} Spieler", style = MaterialTheme.typography.titleMedium)
                Text("Avatar antippen für ein Party-Symbol", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
            }
            RoundButton("−", vm::removeLastSetupPlayer, enabled = vm.names.size > 1)
            RoundButton("+", { vm.names += "" }, enabled = vm.names.size < 8)
        }
        vm.names.forEachIndexed { i, name ->
            OutlinedTextField(
                value = name,
                onValueChange = { vm.names[i] = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Spieler ${i + 1}") },
                leadingIcon = { Avatar(initial(vm, i), playerColor(i), 34.dp) { pickingAvatar = i } },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = playerColor(i), unfocusedBorderColor = Brand.Line),
            )
            if (vm.mode == Mode.MIXED) Choices(PLAYER_MODES, vm.playerMode(i)) { vm.setPlayerMode(i, it) }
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
    pickingAvatar?.let { idx ->
        if (idx in vm.names.indices) {
            AvatarPickerDialog(vm, idx) { pickingAvatar = null }
        } else {
            pickingAvatar = null
        }
    }

    Section("Modus", Modifier.enter(2)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(vm, Mode.CLASSIC, "Klassisch", "Künstler, Titel und Jahr raten", Brand.Sun, Modifier.weight(1f)) {
                Vinyl(spinning = vm.mode == Mode.CLASSIC, labelColor = Brand.Sun, modifier = Modifier.size(40.dp))
            }
            ModeCard(vm, Mode.HITSTER, "Hitster", "Songs in die eigene Zeitleiste legen", Brand.Sky, Modifier.weight(1f)) {
                TimelineGlyph()
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(vm, Mode.BUZZER, "Buzzer", "Alle raten gleichzeitig – wer zuerst drückt, antwortet", Brand.Coral, Modifier.weight(1f)) {
                Avatar("!", Brand.Coral, 40.dp)
            }
            ModeCard(vm, Mode.MIXED, "Gemischt", "Jeder seinen Modus – Kinder Multiple Choice, Profis Intro", Brand.Pink, Modifier.weight(1f)) {
                Avatar("⇄", Brand.Pink, 40.dp)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(vm, Mode.CHOICE, "Multiple Choice", "4 Antworten, eine ist richtig – auch für Nicht-Experten", Brand.Lime, Modifier.weight(1f)) {
                Avatar("?", Brand.Lime, 40.dp)
            }
            ModeCard(vm, Mode.BLITZ, "Blitz", "4 Antworten gegen den Punktebalken – schnell = bis 4 Punkte!", Brand.Sun, Modifier.weight(1f)) {
                Avatar("⚡", Brand.Sun, 40.dp)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(vm, Mode.DUEL, "Jahres-Duell", "Alle schätzen das Jahr, wer am nächsten dran ist, punktet", Brand.Orange, Modifier.weight(1f)) {
                Avatar("±", Brand.Orange, 40.dp)
            }
            ModeCard(vm, Mode.SNIPPET, "Intro", "Erst 1 Sekunde, dann immer mehr – je früher erkannt, desto mehr Punkte", Brand.Mint, Modifier.weight(1f)) {
                Avatar("1s", Brand.Mint, 40.dp)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ModeCard(vm, Mode.PIXEL, "Cover", "Verpixeltes Album-Cover, wird immer schärfer – wer ist das?", Brand.Violet, Modifier.weight(1f)) {
                Avatar("▦", Brand.Violet, 40.dp)
            }
            ModeCard(vm, Mode.HIGHER, "Höher/Tiefer", "Ist der Song älter oder neuer als der vorherige?", Brand.Sky, Modifier.weight(1f)) {
                Avatar("⇅", Brand.Sky, 40.dp)
            }
        }
        val survivalSub = "Höher/Tiefer ohne Netz – ein Fehler beendet die Serie" +
            if (vm.record > 0) " · Rekord: ${vm.record}" else ""
        ModeCard(vm, Mode.SURVIVAL, "Survival", survivalSub, Brand.Wrong, Modifier.fillMaxWidth()) {
            Avatar("♥", Brand.Wrong, 40.dp)
        }
    }

    PaneBreak()
    Section("Playlist", Modifier.enter(3)) {
        Text(
            "Mehrere antippen, um sie zu mischen. Eine bleibt immer ausgewählt. „Alles gemischt“ enthält schon alle Jahrzehnte.",
            style = MaterialTheme.typography.bodySmall,
            color = Brand.Muted,
        )
        vm.playlists.indices.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { i ->
                    val (label, _) = vm.playlists[i]
                    PlaylistTile(
                        label = label,
                        custom = i >= PLAYLISTS.size,
                        selected = i in vm.chosen,
                        colors = tileGradient(i),
                        modifier = Modifier.weight(1f),
                        onSelect = { vm.togglePlaylist(i) },
                        onRemove = { vm.removePlaylist(i) },
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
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
                placeholder = { Text("Playlist, Künstler oder Deezer-Link") },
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
                        p.info,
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
        Text("Songs (Hits = bekanntere Hälfte jeder Playlist)", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("Alle" to false, "Nur Hits" to true), vm.hitsOnly) { vm.hitsOnly = it }
        // Im Intro bestimmen die Stufen, wie lange die Hoerprobe laeuft. Im Cover-Modus laeuft Musik erst beim Aufloesen.
        // Nach vm.mode, nicht vm.pixel usw.: Die richten sich bei Gemischt nach dem Spieler am Zug.
        if (vm.mode != Mode.SNIPPET && vm.mode != Mode.PIXEL) {
            Text("Hörprobe (kurz = zufällige Stelle im Song)", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("Ganz" to 0, "10 s" to 10, "5 s" to 5), vm.clip) { vm.clip = it }
        }
        // Die Hoerproben sind meist der Refrain, in dem der Titel gesungen wird. Als Chips, weil die Namen lang sind.
        if (vm.mode != Mode.PIXEL) {
            Text("Effekt (Titel schwerer zu hören, beim Auflösen im Original)", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Effect.NONE to "Keiner",
                    Effect.NO_VOCALS to "🎤 Ohne Gesang",
                    Effect.REVERSE to "⏪ Rückwärts",
                    Effect.MUFFLED to "🧱 Durch die Wand",
                    Effect.CHIPMUNK to "🐿️ Mickey Maus",
                    Effect.SLOW to "🐢 Zeitlupe",
                    Effect.STUTTER to "⚡ Zerhackt",
                    Effect.CHAOS to "🌀 Zufalls-Chaos",
                )
                    .forEach { (effect, label) -> ToggleChip(label, vm.effect == effect, Brand.Coral) { vm.effect = effect } }
            }
        }
        if (!vm.hitster && vm.mode != Mode.SURVIVAL) {
            Text("Bonusrunde (jeder 5. Song zählt doppelt)", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("An" to true, "Aus" to false), vm.bonusRounds) { vm.bonusRounds = it }
        }
        if (!vm.hitster && vm.mode != Mode.SURVIVAL && vm.mode != Mode.BUZZER && vm.mode != Mode.DUEL) {
            Text("Risiko-Einsatz (Spieler am Zug darf Doppelt oder −2 setzen)", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("An" to true, "Aus" to false), vm.riskAllowed) { vm.riskAllowed = it }
        }
        // Survival endet nur mit dem ersten Fehler.
        if (vm.mode != Mode.SURVIVAL) {
            Text(if (vm.hitster) "Karten zum Sieg" else "Punkte zum Sieg", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("5" to 5, "10" to 10, "15" to 15, "20" to 20, "Endlos" to 0), vm.target) { vm.target = it }
            // Nach vm.mode wie oben. Buzzer und Jahres-Duell haben keine Zugfolge, dort zaehlt jeder Song als Runde.
            Text(if (vm.mode == Mode.BUZZER || vm.mode == Mode.DUEL) "Songs (oder Ziel, was zuerst kommt)" else "Runden (oder Ziel, was zuerst kommt)", style = MaterialTheme.typography.titleSmall)
            Choices(listOf("Aus" to 0, "5" to 5, "10" to 10, "15" to 15, "20" to 20), vm.maxRounds) { vm.maxRounds = it }
        }
        Text("Soundeffekte", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("An" to true, "Aus" to false), vm.sounds) {
            vm.sounds = it
            vm.sound(Sfx.Sound.RIGHT) // Hoerprobe beim Einschalten
        }
        Text("Ansagen (wer dran ist, wer gewinnt)", style = MaterialTheme.typography.titleSmall)
        Choices(listOf("An" to true, "Aus" to false), vm.speech) {
            vm.speech = it
            vm.say("Ansagen sind an")
        }
    }

    BigButton(if (vm.busy) "Lädt…" else "Spiel starten", vm::start, Modifier.enter(5), enabled = !vm.busy)
    if (vm.stats.isNotEmpty()) SoftButton("Statistik", vm::showStats, Modifier.fillMaxWidth().enter(5))
    // Zum Pruefen, ob die neue APK wirklich drauf ist.
    Text("Version ${BuildConfig.VERSION_NAME}", Modifier.enter(5), style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
}

// Spielregeln hinter dem "ⓘ" jeder Modus-Karte, fuer Gaeste, die das Spiel noch nicht kennen.
private val RULES = mapOf(
    Mode.CLASSIC to "Der Spieler am Zug rät Künstler, Titel und Jahr. Nach „Auflösen“ wird abgehakt, was stimmte: " +
        "je 1 Punkt, Jahr exakt +1. Wer das Jahr vorher eintippt, bekommt es von der App gewertet. " +
        "Der Tipp zeigt die Anfangsbuchstaben und kostet 1 Punkt.",
    Mode.HITSTER to "Jeder baut eine Zeitleiste und legt den Song an die passende Stelle. Start mit einer Karte und " +
        "2 Tokens. Titel und Künstler genannt: +1 Token (höchstens 5). Vor dem Auflösen darf jeder andere für 1 Token " +
        "klauen: Namen tippen, dann einen anderen Platz. Liegt der Spieler am Zug falsch und der Klauer richtig, " +
        "bekommt der Klauer die Karte. Für 3 Tokens gibt es die Karte ohne Raten. Punkte = Karten.",
    Mode.BUZZER to "Alle hören gleichzeitig. Wer den Song erkennt, drückt auf seinen Namen – die Musik stoppt, und er " +
        "sagt Künstler, Titel und Jahr. Weiß er es doch nicht, kostet das 1 Punkt, er ist für diesen Song raus und die " +
        "anderen dürfen wieder. Falsch geantwortet kostet ebenfalls 1 Punkt.",
    Mode.CHOICE to "Der Spieler am Zug tippt eine von 4 Antworten an. Richtig: 2 Punkte. Die falschen Antworten sind " +
        "andere Songs aus derselben Playlist.",
    Mode.BLITZ to "4 Antworten auf Tempo: In den ersten 3 Sekunden bringt die richtige Antwort 4 Punkte, bis 6 s 3 Punkte, " +
        "bis 9 s 2 Punkte und danach noch 1 Punkt. Aber Vorsicht: Eine falsche Antwort kostet 1 Punkt! „Weiß nicht“ löst ohne Abzug auf.",
    Mode.DUEL to "Alle tippen gleichzeitig ein Jahr ein, verdeckt. Wer am nächsten dran ist, bekommt 1 Punkt, genau " +
        "getroffen 2. Sind mehrere gleich nah, punkten alle.",
    Mode.SNIPPET to "Der Spieler am Zug hört erst 1 Sekunde vom Anfang der Hörprobe. Erkennt er den Titel, gibt es " +
        "4 Punkte. Sonst „Länger hören“: 3, 8 und 15 Sekunden für 3, 2 und 1 Punkt. Es zählt nur der Titel. " +
        "Der Countdown beginnt bei jeder Stufe neu.",
    Mode.PIXEL to "Der Spieler am Zug sieht das Album-Cover des Songs, grob verpixelt, und rät den Künstler. Erkannt: " +
        "4 Punkte. Sonst „Schärfer“: mehr Details für 3, 2 und 1 Punkt. Die Musik läuft erst beim Auflösen. " +
        "Der Countdown beginnt bei jeder Stufe neu.",
    Mode.MIXED to "Jeder wählt unter seinem Namen seinen Modus: Klassisch, Multiple Choice, Blitz, Intro oder Cover – Kinder " +
        "zum Beispiel Multiple Choice, Musikprofis Intro oder Blitz. Reihum spielt jeder nach den Regeln seines Modus. Damit es " +
        "fair bleibt, bringt Multiple Choice hier 3 Punkte statt 2, die anderen Modi gehen bis 4.",
    Mode.HIGHER to "Der Spieler am Zug sieht den vorherigen Song mit Jahr und tippt: Ist der neue Song älter oder neuer? " +
        "Richtig: 1 Punkt, gleiches Jahr zählt immer. Der erste Song wird mit einer offenen Startkarte verglichen. " +
        "Lange Serien lohnen sich wegen des Serien-Bonus.",
    Mode.SURVIVAL to "Wie Höher/Tiefer, aber ihr spielt zusammen, reihum oder allein. Jeder richtige Tipp verlängert die " +
        "Serie, der erste Fehler beendet sie. Abgelaufene Zeit zählt als Fehler. Die längste Serie bleibt als Rekord.",
)

// Gemischt: diese Modi kann jeder Spieler fuer sich waehlen, mit kurzem Namen fuer die Auswahl.
internal val PLAYER_MODES = listOf(
    "Klassisch" to Mode.CLASSIC,
    "Choice" to Mode.CHOICE,
    "Blitz" to Mode.BLITZ,
    "Intro" to Mode.SNIPPET,
    "Cover" to Mode.PIXEL,
)

@Composable
private fun AvatarPickerDialog(vm: GameViewModel, player: Int, onClose: () -> Unit) {
    val color = playerColor(player)
    val current = vm.avatar(player)
    val autoLetter = vm.names[player].trim().take(1).uppercase().ifEmpty { "${player + 1}" }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Avatar für ${vm.name(player)}") },
        text = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(autoLetter, color, 50.dp, ring = current.isEmpty()) {
                    vm.setAvatar(player, "")
                    onClose()
                }
                PARTY_AVATARS.forEach { emoji ->
                    Avatar(emoji, color, 50.dp, ring = current == emoji) {
                        vm.setAvatar(player, emoji)
                        onClose()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Schließen") } },
    )
}

@Composable
private fun ModeCard(
    vm: GameViewModel,
    mode: Mode,
    title: String,
    subtitle: String,
    color: Color,
    modifier: Modifier,
    icon: @Composable () -> Unit,
) {
    val selected = vm.mode == mode
    var showRules by remember { mutableStateOf(false) }
    if (showRules) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text(title) },
            text = { Text(RULES.getValue(mode)) },
            confirmButton = { TextButton({ showRules = false }) { Text("OK") } },
        )
    }
    val shape = RoundedCornerShape(22.dp)
    // Jede Karte leuchtet von oben in ihrer Farbe, ausgewaehlt kraeftiger und mit Rand in Farbe und Weiss.
    // Kein Schatten: Der schiene durch den halbdurchsichtigen Hintergrund als dunkles Rechteck.
    val glow by animateFloatAsState(if (selected) 1f else 0f, label = "modeGlow")
    val border = if (selected) Brush.linearGradient(listOf(color, Color.White.copy(alpha = 0.85f), color)) else SolidColor(color.copy(alpha = 0.3f))
    // Symbol huepft beim Auswaehlen und wippt danach sanft.
    val bounce = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            bounce.snapTo(0.6f)
            bounce.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 300f))
        }
    }
    // Nur die ausgewaehlte Karte bekommt eine Endlos-Animation, die anderen kosten keine Frames.
    val wiggle = if (selected) {
        rememberInfiniteTransition(label = "wiggle")
            .animateFloat(-7f, 7f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "wiggle")
    } else {
        null
    }
    Column(
        modifier
            .fillMaxHeight()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.16f + 0.18f * glow), Brand.PanelHigh.copy(alpha = 0.9f))))
            .border(2.dp, border, shape)
            .selectable(selected, role = Role.RadioButton, onClick = { vm.mode = mode })
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                    rotationZ = wiggle?.value ?: 0f
                },
            ) { icon() }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Regeln") { showRules = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("ⓘ", color = Brand.Muted, fontSize = 20.sp)
            }
        }
        // Roboto statt Unbounded: In der halben Kartenbreite braeche "Jahres-Duell" sonst mitten im Wort um.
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
            .then(if (selected) Modifier.shadow(14.dp, shape, ambientColor = colors.first(), spotColor = colors.last()) else Modifier)
            .clip(shape)
            .background(Brush.linearGradient(colors))
            .background(Gloss)
            .then(if (selected) Modifier.border(3.dp, Color.White, shape) else Modifier)
            .toggleable(selected, role = Role.Checkbox, onValueChange = { onSelect() })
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
