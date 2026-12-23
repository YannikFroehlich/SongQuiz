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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// Rangliste (mit echtem Gleichstands-Platz), Auszeichnungen und Songliste als Text zum Teilen.
private fun resultText(vm: GameViewModel): String {
    val ranks = ranksOf(vm.scores)
    val ranking = vm.scores.indices.sortedByDescending { vm.scores[it] }
        .map { i -> "${ranks[i]}. ${vm.name(i)}: ${vm.scores[i]} ${unit(vm, vm.scores[i])}" }
    val awards = vm.game.awards(vm::name).map { "${it.emoji} ${it.title}: ${it.winner} (${it.detail})" }
    val highlights = vm.game.highlights(vm::name).map { (label, text) -> "$label: $text" }
    val songs = vm.history.map { (if (it.year > 0) "${it.year}  " else "") + "${it.title} – ${it.artist}" }
    return (listOf("🏆 YFSongQuiz") + ranking +
        (if (awards.isEmpty()) emptyList() else listOf("", "Auszeichnungen:") + awards) +
        (if (highlights.isEmpty()) emptyList() else listOf("") + highlights) +
        if (songs.isEmpty()) emptyList() else listOf("", "Gespielte Songs:") + songs)
        .joinToString("\n")
}

// ---------- Ende ----------

@Composable
internal fun End(vm: GameViewModel) {
    val order = vm.scores.indices.sortedByDescending { vm.scores[it] }
    val ranks = ranksOf(vm.scores)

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
    Podium(order.take(3), ranks, vm)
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
            Text("${ranks[i]}.", color = Brand.Muted, fontWeight = FontWeight.Bold)
            Avatar(initial(vm, i), playerColor(i), 32.dp)
            Text(vm.name(i), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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

    if (!vm.survival && vm.game.scoreLog.size >= 2) {
        Section("Punkteverlauf", Modifier.enter(9)) {
            ScoreRaceChart(vm)
        }
    }

    val awards = vm.game.awards(vm::name)
    if (awards.isNotEmpty()) {
        Section("Auszeichnungen", Modifier.enter(9)) {
            awards.forEach { a -> AwardRow(a) }
        }
    }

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

// Siegertreppchen: 2. links, 1. in der Mitte (mit schwebender Krone), 3. rechts; bei Gleichstand teilen sich Spieler Rang & Medaille.
@Composable
private fun Podium(top: List<Int>, ranks: List<Int>, vm: GameViewModel) {
    val slots = listOfNotNull(
        top.getOrNull(1)?.let { it to 2 },
        top.getOrNull(0)?.let { it to 1 },
        top.getOrNull(2)?.let { it to 3 },
    )
    val draw = isDraw(vm.scores)
    val crownBob = rememberInfiniteTransition(label = "crown")
        .animateFloat(-4f, 4f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "crown")
    val medals = mapOf(1 to "🥇", 2 to "🥈", 3 to "🥉")
    Row(
        Modifier.fillMaxWidth().height(310.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Bottom,
    ) {
        slots.forEach { (player, slotOrder) ->
            val rank = ranks[player]
            val isFirst = rank == 1 && !draw
            val color = playerColor(player)
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                delay(250L * (3 - slotOrder) + 200)
                grow.animateTo(
                    when (rank) {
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
                if (isFirst) {
                    Text(
                        "👑",
                        Modifier.graphicsLayer { translationY = crownBob.value * density },
                        fontSize = 24.sp,
                    )
                }
                Avatar(initial(vm, player), color, if (rank == 1) 62.dp else 46.dp, ring = isFirst)
                Text(vm.name(player), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${vm.scores[player]} ${unit(vm, vm.scores[player])}", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(140.dp * grow.value)
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        .background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.3f))))
                        .background(Gloss),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        medals[rank] ?: "$rank",
                        Modifier.padding(top = 8.dp),
                        fontSize = 26.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AwardRow(award: Award) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(Brand.Sun.copy(alpha = 0.14f), Brand.PanelHigh)))
            .border(1.dp, Brand.Sun.copy(alpha = 0.4f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Brand.Sun.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(award.emoji, fontSize = 22.sp)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(award.title, fontWeight = FontWeight.Black, color = Brand.Sun)
                Text("·  ${award.winner}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(award.detail, style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
        }
    }
}

// Animierter Neon-Liniengraph: zeigt fuer jeden Spieler, wie die Punkte Song fuer Song gewachsen sind.
@Composable
private fun ScoreRaceChart(vm: GameViewModel) {
    val startScores = List(vm.scores.size) { if (vm.hitster) 1 else 0 }
    val steps = remember(vm.game.scoreLog) { listOf(startScores) + vm.game.scoreLog }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(250)
        reveal.animateTo(1f, tween(1200, easing = FastOutSlowInEasing))
    }
    val allValues = steps.flatten()
    val minVal = minOf(0, allValues.minOrNull() ?: 0)
    val maxVal = maxOf(minVal + 1, allValues.maxOrNull() ?: 1)
    val span = (maxVal - minVal).toFloat()
    val measurer = rememberTextMeasurer()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val padLeft = 12.dp.toPx()
            val padRight = 34.dp.toPx()
            val padY = 14.dp.toPx()
            val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
            val h = (size.height - 2 * padY).coerceAtLeast(1f)
            fun xOf(step: Int) = padLeft + w * (step / (steps.lastIndex).toFloat().coerceAtLeast(1f))
            fun yOf(score: Int) = padY + h * (1f - (score - minVal) / span)

            // Dezente Hilfslinien (unten, Mitte, oben + Nulllinie falls jemand ins Minus gerutscht ist) + Achsenwerte rechts
            listOf(0f, 0.5f, 1f).forEach { f ->
                val y = padY + h * f
                drawLine(Brand.Line.copy(alpha = 0.45f), Offset(padLeft, y), Offset(padLeft + w, y), 1.dp.toPx())
            }
            if (minVal < 0) {
                val zeroY = yOf(0)
                drawLine(Color.White.copy(alpha = 0.25f), Offset(padLeft, zeroY), Offset(padLeft + w, zeroY), 1.5.dp.toPx())
            }
            val labelStyle = TextStyle(fontSize = 11.sp, color = Brand.Muted)
            val topLabel = measurer.measure("$maxVal", labelStyle)
            val bottomLabel = measurer.measure("$minVal", labelStyle)
            drawText(topLabel, topLeft = Offset(padLeft + w + 8.dp.toPx(), padY - topLabel.size.height / 2f))
            drawText(bottomLabel, topLeft = Offset(padLeft + w + 8.dp.toPx(), padY + h - bottomLabel.size.height / 2f))

            clipRect(right = padLeft + w * reveal.value + 6.dp.toPx()) {
                vm.scores.indices.forEach { p ->
                    val color = playerColor(p)
                    val path = Path()
                    steps.forEachIndexed { s, row ->
                        val pt = Offset(xOf(s), yOf(row.getOrElse(p) { 0 }))
                        if (s == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    // Weiches Leuchten unter der scharfen Linie
                    drawPath(
                        path,
                        color.copy(alpha = 0.28f),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path,
                        color,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    val lastPt = Offset(xOf(steps.lastIndex), yOf(steps.last().getOrElse(p) { 0 }))
                    drawCircle(color, 5.dp.toPx(), lastPt)
                    drawCircle(Brand.Night, 2.dp.toPx(), lastPt)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.scores.indices.forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(playerColor(i)))
                    Text("${vm.name(i)} (${vm.scores[i]})", style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
                }
            }
        }
    }
}
