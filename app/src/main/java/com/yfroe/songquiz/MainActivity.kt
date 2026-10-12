package com.yfroe.songquiz

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = when {
                Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(this)
                Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .safeDrawingPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (vm.screen) {
                            Screen.SETUP -> Setup(vm)
                            Screen.TURN -> Turn(vm)
                            Screen.REVEAL -> Reveal(vm)
                            Screen.END -> End(vm)
                        }
                        vm.errorText?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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

@Composable
private fun Setup(vm: GameViewModel) {
    Text("Song-Quiz", style = MaterialTheme.typography.displaySmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Spieler", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { vm.names.removeAt(vm.names.lastIndex) }, enabled = vm.names.size > 1) { Text("−") }
        Text("${vm.names.size}", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
        OutlinedButton(onClick = { vm.names += "" }, enabled = vm.names.size < 8) { Text("+") }
    }
    vm.names.forEachIndexed { i, name ->
        OutlinedTextField(
            value = name,
            onValueChange = { vm.names[i] = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Spieler ${i + 1}") },
            singleLine = true,
        )
    }
    Text("Playlist", style = MaterialTheme.typography.titleMedium)
    vm.playlists.forEachIndexed { i, (label, _) ->
        Row(
            Modifier
                .fillMaxWidth()
                .selectable(selected = vm.playlist == i, onClick = { vm.playlist = i }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = vm.playlist == i, onClick = null)
            Text(label, Modifier.weight(1f).padding(start = 8.dp))
            if (i >= PLAYLISTS.size) TextButton(onClick = { vm.removePlaylist(i) }) { Text("✕") }
        }
    }
    // Feld leert sich, sobald die Playlist dazukam; bei einem Fehler bleibt der Link zum Korrigieren stehen.
    var link by remember(vm.playlists.size) { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            modifier = Modifier.weight(1f),
            label = { Text("Eigene Deezer-Playlist (Link)") },
            singleLine = true,
        )
        OutlinedButton(onClick = { vm.addPlaylist(link) }, enabled = link.isNotBlank() && !vm.busy) { Text("+") }
    }
    Text("Modus", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !vm.hitster, onClick = { vm.hitster = false }, label = { Text("Klassisch") })
        FilterChip(selected = vm.hitster, onClick = { vm.hitster = true }, label = { Text("Hitster (Zeitleiste)") })
    }
    Text("Countdown zum Raten", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0, 15, 30, 45, 60).forEach { s ->
            FilterChip(selected = vm.countdown == s, onClick = { vm.countdown = s }, label = { Text(if (s == 0) "Aus" else "$s s") })
        }
    }
    Text(if (vm.hitster) "Karten zum Sieg" else "Punkteziel", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(5, 10, 15, 20, 0).forEach { t ->
            FilterChip(selected = vm.target == t, onClick = { vm.target = t }, label = { Text(if (t == 0) "Ohne" else "$t") })
        }
    }
    Button(onClick = vm::start, modifier = Modifier.fillMaxWidth(), enabled = !vm.busy) {
        Text(if (vm.busy) "Lädt…" else "Spiel starten")
    }
}

@Composable
private fun Turn(vm: GameViewModel) {
    val cards = if (vm.hitster) vm.timelines[vm.turn] else emptyList()
    Text("${vm.name(vm.turn)} ist dran", style = MaterialTheme.typography.headlineLarge)
    if (vm.song == null && vm.errorText == null) CircularProgressIndicator()
    else Text(
        when {
            !vm.hitster -> "♪ Künstler, Titel und Jahr raten!"
            cards.isEmpty() -> "♪ Erste Karte – sie kommt auf jeden Fall in deine Zeitleiste."
            else -> "♪ Wo gehört der Song in deine Zeitleiste? Platz wählen, dann auflösen."
        },
        style = MaterialTheme.typography.titleMedium,
    )
    if (vm.countdown > 0 && vm.song != null) {
        Text(
            "⏱ ${vm.remaining} s",
            style = MaterialTheme.typography.headlineMedium,
            color = if (vm.remaining <= 5) MaterialTheme.colorScheme.error else Color.Unspecified,
        )
        LinearProgressIndicator(progress = { vm.remaining / vm.countdown.toFloat() }, modifier = Modifier.fillMaxWidth())
    }
    val canReveal = vm.song != null && (cards.isEmpty() || vm.slot != null)
    Button(onClick = vm::reveal, modifier = Modifier.fillMaxWidth().height(64.dp), enabled = canReveal) {
        Text("Auflösen", style = MaterialTheme.typography.titleLarge)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = vm::replay, modifier = Modifier.weight(1f), enabled = vm.song != null) {
            Text("Nochmal hören")
        }
        OutlinedButton(onClick = vm::skip, modifier = Modifier.weight(1f)) { Text("Anderer Song") }
    }
    if (cards.isNotEmpty()) {
        Text("Zeitleiste von ${vm.name(vm.turn)}", style = MaterialTheme.typography.titleMedium)
        for (i in 0..cards.size) {
            val label = slotLabel(cards, i)
            if (vm.slot == i) {
                Button(onClick = { vm.slot = i }, modifier = Modifier.fillMaxWidth()) { Text(label) }
            } else {
                OutlinedButton(onClick = { vm.slot = i }, modifier = Modifier.fillMaxWidth()) { Text(label) }
            }
            if (i < cards.size) CardRow(cards[i])
        }
    }
    Scores(vm)
}

private fun slotLabel(cards: List<Card>, i: Int) = when (i) {
    0 -> "vor ${cards.first().year}"
    cards.size -> "nach ${cards.last().year}"
    else -> "zwischen ${cards[i - 1].year} und ${cards[i].year}"
}

@Composable
private fun CardRow(card: Card) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${card.year}", Modifier.padding(end = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Column {
            Text(card.title, style = MaterialTheme.typography.bodyLarge)
            Text(card.artist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Reveal(vm: GameViewModel) {
    val song = vm.song ?: return
    var artistOk by remember(song) { mutableStateOf(false) }
    var titleOk by remember(song) { mutableStateOf(false) }
    var yearOk by remember(song) { mutableStateOf(false) }
    var yearExact by remember(song) { mutableStateOf(false) }

    vm.cover?.let {
        Image(it, contentDescription = "Album-Cover", modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)))
    }
    Text(song.title, style = MaterialTheme.typography.headlineMedium)
    Text(song.artist, style = MaterialTheme.typography.titleLarge)
    var editing by remember(song) { mutableStateOf(false) }
    if (editing) {
        var text by remember { mutableStateOf(vm.year?.toString() ?: "") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(4) },
                modifier = Modifier.weight(1f),
                label = { Text("Richtiges Jahr") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Button(onClick = { parseYear(text)?.let { vm.correctYear(it); editing = false } }, enabled = parseYear(text) != null) {
                Text("OK")
            }
        }
    } else {
        Text(
            vm.year?.toString() ?: "Jahr wird gesucht…",
            Modifier.clickable { editing = true },
            style = MaterialTheme.typography.displaySmall,
        )
        if (vm.year != null) {
            Text(
                if (vm.yearChecked) "Jahr antippen zum Korrigieren" else "Jahr laut Deezer – kann abweichen. Antippen zum Korrigieren",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (vm.hitster) {
        val cards = vm.timelines[vm.turn]
        if (cards.isNotEmpty()) {
            Text(
                "Gelegt: " + (vm.slot?.let { slotLabel(cards, it) } ?: "kein Platz – Zeit abgelaufen"),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        // Rechnet bei einer Jahr-Korrektur automatisch neu, weil placedRight am Jahr haengt.
        val right = vm.placedRight
        Text(
            when (right) {
                null -> "Warte auf das Jahr…"
                true -> "✓ Richtig! Die Karte kommt in die Zeitleiste."
                false -> "✗ Falsch – die Karte ist weg."
            },
            style = MaterialTheme.typography.titleLarge,
            color = when (right) {
                true -> MaterialTheme.colorScheme.primary
                false -> MaterialTheme.colorScheme.error
                null -> Color.Unspecified
            },
        )
        Button(onClick = vm::placeCard, modifier = Modifier.fillMaxWidth().height(64.dp), enabled = right != null) {
            Text("Weiter", style = MaterialTheme.typography.titleLarge)
        }
    } else {
        Text("Was hat ${vm.name(vm.turn)} erraten?", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = artistOk, onClick = { artistOk = !artistOk }, label = { Text("Künstler") })
            FilterChip(selected = titleOk, onClick = { titleOk = !titleOk }, label = { Text("Titel") })
            FilterChip(
                selected = yearOk,
                onClick = { yearOk = !yearOk; if (!yearOk) yearExact = false },
                label = { Text("Jahr ±1") },
            )
            // Bonus: exaktes Jahr zaehlt zusaetzlich zu "Jahr ±1", also max. 4 Punkte pro Song.
            FilterChip(
                selected = yearExact,
                onClick = { yearExact = !yearExact; if (yearExact) yearOk = true },
                label = { Text("Jahr exakt +1") },
            )
        }
        val points = listOf(artistOk, titleOk, yearOk, yearExact).count { it }
        Button(onClick = { vm.score(points) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("Weiter (+$points)", style = MaterialTheme.typography.titleLarge)
        }
    }
    Scores(vm)
}

@Composable
private fun Scores(vm: GameViewModel) {
    HorizontalDivider()
    if (vm.target > 0) Text("Ziel: ${vm.target} ${unit(vm)}", style = MaterialTheme.typography.bodySmall)
    vm.scores.forEachIndexed { i, score ->
        Row(Modifier.fillMaxWidth()) {
            Text(vm.name(i), Modifier.weight(1f), fontWeight = if (i == vm.turn) FontWeight.Bold else null)
            Text("$score", fontWeight = if (i == vm.turn) FontWeight.Bold else null)
        }
    }
    TextButton(onClick = vm::end) { Text("Spiel beenden") }
}

@Composable
private fun End(vm: GameViewModel) {
    Text("Ergebnis", style = MaterialTheme.typography.displaySmall)
    val best = vm.scores.maxOrNull() ?: 0
    val winners = vm.scores.indices.filter { vm.scores[it] == best }
    Text(
        winners.joinToString(" & ") { vm.name(it) } + if (winners.size > 1) " gewinnen!" else " gewinnt!",
        style = MaterialTheme.typography.headlineMedium,
    )
    vm.scores.indices.sortedByDescending { vm.scores[it] }.forEachIndexed { place, i ->
        Text("${place + 1}. ${vm.name(i)} – ${vm.scores[i]} ${unit(vm)}", style = MaterialTheme.typography.titleLarge)
    }
    Button(onClick = vm::newGame, modifier = Modifier.fillMaxWidth()) { Text("Neues Spiel") }
}

private fun unit(vm: GameViewModel) = if (vm.hitster) "Karten" else "Punkte"
