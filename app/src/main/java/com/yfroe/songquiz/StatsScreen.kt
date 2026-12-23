package com.yfroe.songquiz

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// 1980 -> "80er", 2010 -> "2010er"
private fun decadeLabel(d: Int) = if (d < 2000) "${d % 100}er" else "${d}er"

@Composable
internal fun StatsScreen(vm: GameViewModel) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { ready = true }

    Text("Statistik", Modifier.enter(0), style = MaterialTheme.typography.headlineLarge)
    var deleting by remember { mutableStateOf<String?>(null) }
    Section("Bestenliste", Modifier.enter(1)) {
        val ranked = vm.stats.entries.sortedWith(compareByDescending<Map.Entry<String, Stats>> { it.value.wins }.thenBy { it.value.games })
        val topWins = ranked.maxOfOrNull { it.value.wins }?.coerceAtLeast(1) ?: 1
        ranked.forEachIndexed { idx, (name, s) ->
            val color = playerColor(idx)
            val totalSongs = s.decades.values.sumOf { it.total }
            val totalHits = s.decades.values.sumOf { it.hit }
            val hitRate = if (totalSongs > 0) " · ${totalHits * 100 / totalSongs}% Treffer" else ""
            val fill by animateFloatAsState(
                if (ready) (s.wins / topWins.toFloat()).coerceIn(0.04f, 1f) else 0f,
                spring(dampingRatio = 0.7f, stiffness = 110f),
                label = "winBar$idx",
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val badge = vm.avatarForName(name).ifEmpty { name.trim().take(1).uppercase().ifEmpty { "?" } }
                    Avatar(badge, color, 34.dp, ring = idx == 0 && s.wins > 0)
                    Column(Modifier.weight(1f)) {
                        Text(
                            (if (idx == 0 && s.wins > 0) "👑 " else "") + name,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${s.wins} ${if (s.wins == 1) "Sieg" else "Siege"} · ${s.games} ${if (s.games == 1) "Spiel" else "Spiele"}$hitRate",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.Muted,
                        )
                    }
                    TextButton(onClick = { deleting = name }) { Text("✕", color = Brand.Muted) }
                }
                Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Brand.PanelHigh)) {
                    Box(
                        Modifier
                            .fillMaxWidth(if (s.wins == 0) 0f else fill)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.6f), color))),
                    )
                }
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
        best.entries.forEachIndexed { idx, (decade, top) ->
            val (name, hits) = top
            val pct = hits.hit * 100 / hits.total
            val barColor = Brand.Rainbow[idx % Brand.Rainbow.size]
            val fill by animateFloatAsState(
                if (ready) (hits.hit / hits.total.toFloat()).coerceIn(0f, 1f) else 0f,
                spring(dampingRatio = 0.7f, stiffness = 110f),
                label = "decBar$decade",
            )
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(decadeLabel(decade), fontWeight = FontWeight.Black, color = barColor)
                    Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$pct % (${hits.hit}/${hits.total})", color = Brand.Muted, style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(Brand.PanelHigh)) {
                    Box(
                        Modifier
                            .fillMaxWidth(fill)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.55f), barColor))),
                    )
                }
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
