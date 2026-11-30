package com.yfroe.songquiz

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// Rangliste und Songliste als Text zum Teilen, z.B. in die WhatsApp-Gruppe.
private fun resultText(vm: GameViewModel): String {
    val ranking = vm.scores.indices.sortedByDescending { vm.scores[it] }
        .mapIndexed { k, i -> "${k + 1}. ${vm.name(i)}: ${vm.scores[i]} ${unit(vm, vm.scores[i])}" }
    val highlights = vm.game.highlights(vm::name).map { (label, text) -> "$label: $text" }
    val songs = vm.history.map { (if (it.year > 0) "${it.year}  " else "") + "${it.title} – ${it.artist}" }
    return (listOf("🏆 YFSongQuiz") + ranking +
        (if (highlights.isEmpty()) emptyList() else listOf("") + highlights) +
        if (songs.isEmpty()) emptyList() else listOf("", "Gespielte Songs:") + songs)
        .joinToString("\n")
}

// ---------- Ende ----------

@Composable
internal fun End(vm: GameViewModel) {
    val order = vm.scores.indices.sortedByDescending { vm.scores[it] }

    // Pokal wippt und strahlt.
    val bounce = rememberInfiniteTransition(label = "trophy")
        .animateFloat(1f, 1.08f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "trophy")
    Text(
        "🏆",
        Modifier
            .enter(0)
            .drawBehind {
                val r = size.maxDimension
                drawCircle(Brush.radialGradient(listOf(Brand.Sun.copy(alpha = 0.35f), Color.Transparent), center, r), r)
            }
            .graphicsLayer {
                scaleX = bounce.value
                scaleY = bounce.value
            },
        fontSize = 72.sp,
    )
    Text(
        vm.winnerText,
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
    // Gleiche Spieler und Einstellungen, ohne Umweg ueber das Startmenue.
    BigButton(if (vm.busy) "Lädt…" else "Nochmal spielen", vm::start, Modifier.enter(8), enabled = !vm.busy)
    SoftButton("Startmenü", vm::newGame, Modifier.fillMaxWidth().enter(8))
    val context = LocalContext.current
    SoftButton("Ergebnis teilen", {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, resultText(vm))
        context.startActivity(Intent.createChooser(send, null))
    }, Modifier.fillMaxWidth().enter(8))
    // Letzter Zug hat das Spiel beendet, war aber falsch abgehakt.
    vm.undo?.let { TextButton(onClick = it) { Text("↶ Rückgängig") } }
    val highlights = vm.game.highlights(vm::name)
    if (highlights.isNotEmpty()) {
        Section("Highlights", Modifier.enter(9)) {
            highlights.forEach { (label, text) ->
                Column {
                    Text(label, style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
                    Text(text, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    val uri = LocalUriHandler.current
    val open = { card: Card -> uri.openUri("https://www.deezer.com/track/${card.id}") }
    // Hitster: jede fertige Zeitleiste, darunter nur noch die Songs, die keiner bekommen hat.
    if (vm.hitster) {
        order.forEach { i ->
            Section("Zeitleiste von ${vm.name(i)}", Modifier.enter(9)) {
                vm.timelines[i].forEach { card -> TimelineCard(card, playerColor(i)) { open(card) } }
            }
        }
    }
    val placed = if (vm.hitster) vm.timelines.flatten().toSet() else emptySet()
    val rest = vm.history.filter { it !in placed }
    if (rest.isNotEmpty()) {
        Section(if (vm.hitster) "Daneben gelegt" else "Gespielte Songs · antippen zum Anhören", Modifier.enter(9)) {
            rest.forEach { card -> TimelineCard(card, Brand.Sun) { open(card) } }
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
                        .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.3f))))
                        .background(Gloss),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text("$place", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineMedium, color = Brand.Night)
                }
            }
        }
    }
}
