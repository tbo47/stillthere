package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.links.LinkChoice
import io.github.tbo47.stillthere.core.links.LinkProposal
import io.github.tbo47.stillthere.core.links.Links
import io.github.tbo47.stillthere.core.links.StoredLink
import io.github.tbo47.stillthere.core.osm.TagDiff
import kotlinx.coroutines.launch

/**
 * The links a POI has - website, menu, social networks - and the two buttons that add one: by
 * scanning a QR code, or with a link copied in another app. A row opens its link in the
 * browser, to check that it still works; the cross takes the link off the POI. Typing a link by
 * hand is done under "All tags".
 *
 * @param original the tags as downloaded: a link that differs from them is shown in bold
 * @param onPaste "Paste link" was tapped; called with the text in the clipboard, empty when it
 *   holds none. The clipboard is read at that tap only
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinksEditor(
    links: List<StoredLink>,
    original: Map<String, String>,
    onRemove: (key: String) -> Unit,
    onScan: () -> Unit,
    onPaste: (String) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    if (links.isNotEmpty()) {
        OutlinedCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            links.forEachIndexed { index, link ->
                if (index > 0) HorizontalDivider()
                val url = Links.openUrl(link.kind, link.value)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = url != null, onClickLabel = "Open in the browser") { url?.let(uriHandler::open) }
                        .padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        link.kind.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(92.dp),
                    )
                    Text(
                        Links.display(link.value),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (original[link.key] != link.value) FontWeight.Bold else null,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { onRemove(link.key) }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove this link", modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
    // Side by side, and one under the other where large type leaves no room for both.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onScan) {
            Icon(painterResource(R.drawable.ic_qr_code_scanner), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Scan QR code")
        }
        OutlinedButton(
            onClick = {
                scope.launch {
                    // A clipboard the system does not hand out is one without a link in it.
                    val copied = runCatching {
                        clipboard.getClipEntry()?.clipData
                            ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    }.getOrNull()
                    onPaste(copied.orEmpty())
                }
            },
        ) {
            Icon(painterResource(R.drawable.ic_content_paste), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Paste link")
        }
    }
}

/**
 * The dialogs that follow a scan or a tap on "Paste link": checking the link, choosing how to
 * store it, or nothing found.
 */
@Composable
fun ScanDialogs(
    scan: ScanState?,
    tags: Map<String, String>,
    onAdd: (LinkChoice) -> Unit,
    onUseLinkInCode: () -> Unit,
    onSkipCheck: () -> Unit,
    onScanAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (scan) {
        null, ScanState.Camera -> Unit

        is ScanState.Checking -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Checking the link") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text("Finding out where ${Links.display(scan.url)} leads…")
                }
            },
            confirmButton = { TextButton(onClick = onSkipCheck) { Text("Skip") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )

        is ScanState.Found -> LinkDialog(scan.proposal, scan.source, tags, onAdd, onUseLinkInCode, onDismiss)

        ScanState.NothingToPaste -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(painterResource(R.drawable.ic_content_paste), contentDescription = null) },
            title = { Text("No link to paste") },
            text = {
                Text(
                    "The clipboard holds no web address. Copy the link to the place's website, menu or " +
                        "social-media page first, then tap “Paste link” again."
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        )

        is ScanState.NoLink -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("No link in this QR code") },
            text = {
                if (scan.text == null) {
                    Text("It is for joining a Wi-Fi network. There is nothing in it for the map.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("It holds:")
                        Text(
                            scan.text.take(SHOWN_TEXT_LENGTH),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = onScanAgain) { Text("Scan again") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        )
    }
}

private const val SHOWN_TEXT_LENGTH = 300

/**
 * Shows the scanned or pasted link and asks how to store it. For a social-network profile there
 * is one way; an ordinary link can be the website or, at a place that has one, the menu. Nothing
 * is stored until the POI is saved.
 */
@Composable
private fun LinkDialog(
    proposal: LinkProposal,
    source: LinkSource,
    tags: Map<String, String>,
    onAdd: (LinkChoice) -> Unit,
    onUseLinkInCode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pasted = source == LinkSource.CLIPBOARD
    val uriHandler = LocalUriHandler.current
    var selected by remember(proposal) { mutableIntStateOf(proposal.suggested) }
    val choice = proposal.choices[selected]
    val key = Links.keyFor(choice.kind, tags)
    val existing = tags[key]
    val alreadyThere = existing == choice.value
    val fits = Links.fits(choice.value)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painterResource(if (pasted) R.drawable.ic_content_paste else R.drawable.ic_qr_code_scanner),
                contentDescription = null,
            )
        },
        title = { Text("Add this link?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(choice.value, style = MaterialTheme.typography.bodyLarge, fontFamily = FontFamily.Monospace)
                TextButton(onClick = { uriHandler.open(Links.openUrl(choice.kind, choice.value) ?: proposal.url) }) {
                    Text("Open in the browser")
                }

                proposal.shortLink?.let { short ->
                    Text(
                        (if (pasted) "You pasted" else "The QR code holds") +
                            " ${Links.display(short)}, which only forwards to this address.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onUseLinkInCode) {
                        Text(if (pasted) "Use the pasted link instead" else "Use the link in the code instead")
                    }
                }

                if (proposal.choices.size > 1) {
                    Text("Add it as", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                    proposal.choices.forEachIndexed { index, option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = index == selected, role = Role.RadioButton) { selected = index },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = index == selected, onClick = null, modifier = Modifier.padding(12.dp))
                            Text(option.kind.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            KeyText(Links.keyFor(option.kind, tags))
                        }
                    }
                } else {
                    // One under the other: "contact:instagram" leaves no room beside the words.
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text("Added as ${choice.kind.label}", style = MaterialTheme.typography.bodyLarge)
                        KeyText(key)
                    }
                }

                val note = when {
                    !fits -> "This link is too long for OpenStreetMap: a tag holds ${TagDiff.MAX_LENGTH} characters at most."
                    alreadyThere -> "The POI already has this link."
                    existing != null -> "This replaces ${Links.display(existing)}."
                    else -> null
                }
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (fits) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(choice) }, enabled = fits && !alreadyThere) {
                Text(if (existing != null && !alreadyThere) "Replace" else "Add")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun KeyText(key: String) {
    Text(
        key,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Opens an address in the browser; a device without one, or an address it refuses, is no crash. */
private fun UriHandler.open(url: String) {
    runCatching { openUri(url) }
}
