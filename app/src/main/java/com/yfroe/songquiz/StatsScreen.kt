package com.yfroe.songquiz

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// 1980 -> "80er", 2010 -> "2010er"
private fun decadeLabel(d: Int) = if (d < 2000) "${d % 100}er" else "${d}er"

@Composable
internal fun StatsScreen(vm: GameViewModel) {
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
