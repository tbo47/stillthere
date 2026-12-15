package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.core.osm.Poi
import io.github.tbo47.stillthere.core.osm.PoiLabel

/**
 * The user and somebody else have changed the same tags of [poi]: shows both values of each and
 * asks for one answer for all of them. Closing it without an answer leaves the edit waiting.
 *
 * @param onChoose true for the user's own version, false for the one on the server
 */
@Composable
fun ConflictDialog(poi: Poi, onChoose: (keepMine: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Which version of ${PoiLabel.title(poi.tags)} is right?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val day = poi.element.timestamp?.take(10)
                Text(
                    "Someone else changed the same thing on OpenStreetMap after you had downloaded it" +
                        if (day != null) " (last edit there: $day)." else "."
                )
                for (conflict in poi.conflicts) {
                    Column {
                        Text(conflict.key, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
                        Text("Yours: ${conflict.mine ?: NOT_THERE}")
                        Text("Theirs: ${conflict.theirs ?: NOT_THERE}")
                    }
                }
                Text(
                    "Anything else you changed on this POI is kept either way.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onChoose(true) }) { Text("Keep mine") } },
        dismissButton = { TextButton(onClick = { onChoose(false) }) { Text("Take theirs") } },
    )
}

private const val NOT_THERE = "(not there)"
