package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.core.osm.PoiLabel

private fun title(session: EditorSession): String = when (session.obsoleteReason) {
    ObsoleteReason.OTHER_TYPE -> "New kind of place, new business?"
    ObsoleteReason.SAME_BUSINESS -> "Left over from before?"
    else -> "New name, new business?"
}

private fun explanation(session: EditorSession): String {
    val before = session.poi.tags
    val types = "“${PoiLabel.type(before)}” became “${PoiLabel.type(session.tags)}”. "
    return when (session.obsoleteReason) {
        ObsoleteReason.OTHER_TYPE -> types +
            "If another business has moved in, these tags are about the old one. " +
            "If it is the same business, keep them. Remove:"
        ObsoleteReason.SAME_BUSINESS -> types + "These tags probably no longer fit. Remove:"
        else -> "“${before["name"].orEmpty()}” became “${session.name}”. " +
            "These tags are from before and probably no longer true. Remove:"
    }
}

/**
 * The name has become a completely different one, or the POI another kind of place: offers to
 * remove what the object says about the business that was there before. See
 * [EditorSession.obsoleteTags].
 */
@Composable
fun ObsoleteTagsBox(session: EditorSession) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Text(title(session), style = MaterialTheme.typography.titleSmall)
            Text(
                explanation(session),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            ObsoleteTagRows(session)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = session::keepObsolete) { Text("Keep all") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = session::removeObsolete, enabled = tickedCount(session) > 0) {
                    Text(removeLabel(session))
                }
            }
        }
    }
}

/**
 * The same question for a user who saves without having answered it, for instance straight from
 * the name field. Either answer goes on to save.
 *
 * @param onAnswered the tags are as the user wants them and can be saved
 */
@Composable
fun ObsoleteTagsDialog(session: EditorSession, onDismiss: () -> Unit, onAnswered: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title(session)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(explanation(session), modifier = Modifier.padding(bottom = 8.dp))
                ObsoleteTagRows(session)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { session.removeObsolete(); onAnswered() },
                enabled = tickedCount(session) > 0,
            ) { Text(removeLabel(session)) }
        },
        dismissButton = {
            TextButton(onClick = { session.keepObsolete(); onAnswered() }) { Text("Keep all") }
        },
    )
}

private fun tickedCount(session: EditorSession): Int = session.obsoleteTags.keys.count { it !in session.keptTags }

private fun removeLabel(session: EditorSession): String =
    tickedCount(session).let { if (it == 1) "Remove 1 tag" else "Remove $it tags" }

/** One row per tag; ticked means it goes. */
@Composable
private fun ObsoleteTagRows(session: EditorSession) {
    for ((key, value) in session.obsoleteTags) {
        val ticked = key !in session.keptTags
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = ticked, role = Role.Checkbox, onValueChange = { session.toggleKept(key) })
                .padding(vertical = 8.dp),
        ) {
            Checkbox(checked = ticked, onCheckedChange = null)
            Spacer(Modifier.width(12.dp))
            Text(
                "$key=$value",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
