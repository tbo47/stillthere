package io.github.tbo47.stillthere.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.cuisine.Cuisine
import io.github.tbo47.stillthere.core.nsi.BrandMatch
import io.github.tbo47.stillthere.core.nsi.NsiSuggestion
import io.github.tbo47.stillthere.core.nsi.TagChange
import io.github.tbo47.stillthere.core.osm.CheckDate
import io.github.tbo47.stillthere.core.osm.FreshFor
import io.github.tbo47.stillthere.core.osm.PoiKind
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.ui.theme.NoticeBackground
import io.github.tbo47.stillthere.ui.theme.NoticeText
import java.time.LocalDate

/**
 * Editor for one POI: kind of place, name with brand suggestions, cuisine (for places that serve food),
 * opening hours, links (from a scanned QR code or pasted), position, open/closed state and, for
 * everything else, the raw tags. Nothing is stored before [onSave] or [onDelete].
 *
 * A POI that is being added ([EditorSession.isNew]) gets the same editor with what makes no
 * sense for it left out: it has no check date to show, cannot have closed down, and is
 * discarded where another one would be deleted.
 *
 * It is the upper stop of the sheet at the foot of the map, and so is drawn inside that sheet,
 * under its handle. What it lays over the whole screen is drawn by [EditorOverlays].
 *
 * @param active false while it is not the editor in use: sliding away after it was closed, or
 *   out of sight while its POI gets another position. It does not answer the system's back then.
 * @param onMove the user wants to choose another position on the map
 * @param onPasteLink "Paste link" was tapped; called with the text the clipboard holds
 * @param onAi reads name, links, phone and hours off a photo into the form; null hides the
 *   button (it is offered only when turned on in the menu)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    session: EditorSession,
    today: LocalDate,
    freshFor: FreshFor,
    webBase: String,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onPasteLink: (String) -> Unit,
    onSkipLinkCheck: () -> Unit,
    onClose: () -> Unit,
    active: Boolean = true,
    onAi: (() -> Unit)? = null,
) {
    val focusManager = LocalFocusManager.current
    // Leaves the name field first, so that the keyboard is not in the way of the camera.
    val scan = { focusManager.clearFocus(); session.startScan() }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmObsolete by remember { mutableStateOf(false) }
    var nameFocused by remember { mutableStateOf(false) }
    var tagDialog by remember { mutableStateOf<TagDialogState?>(null) }
    val tags = session.tags
    val disused = PoiKind.isDisused(tags)

    fun close() {
        if (session.isDirty) session.confirmDiscard = true else onClose()
    }
    BackHandler(enabled = active) { close() }

    // Scrolling the form past its top pulls the sheet down, which closes the editor – as long as
    // nothing would be lost by that. With changes in it, the form keeps what is left of a scroll
    // to itself: the sheet then moves only by its handle and the bar under it, on purpose.
    val keepScroll = remember(session) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (session.isDirty) available else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (session.isDirty) available else Velocity.Zero
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            // The colour of the sheet it is in.
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            (if (session.isNew) "New: " else "") + PoiLabel.type(tags),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        // Down, where the sheet goes: back to the few lines about the POI.
                        IconButton(onClick = ::close) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close the details")
                        }
                    },
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    // The two cameras beside the button everything ends with: under the thumb,
                    // and above the keyboard while the name is typed.
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            // Saving straight from the name field skips the box with these tags.
                            onClick = { if (session.obsoleteTags.isEmpty()) onSave() else confirmObsolete = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                when {
                                    session.isUnsaved -> "Add POI"
                                    session.isNew || session.isDirty -> "Save"
                                    PoiKind.isDisused(session.tags) -> "Still closed ✓"
                                    else -> "Still there ✓"
                                }
                            )
                        }
                        CameraButton(R.drawable.ic_qr_code_scanner, "QR", "Scan QR code", scan)
                        // Last, where the preview has it too.
                        if (onAi != null) {
                            CameraButton(R.drawable.ic_ai_sparkle, "AI", "Read a sign with AI") {
                                focusManager.clearFocus()
                                onAi()
                            }
                        }
                    }
                }
            },
        ) { padding ->
            Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .nestedScroll(keepScroll)
                    .verticalScroll(session.scroll)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                CheckDate.untouchedYears(session.poi, today, freshFor)?.let { UntouchedNotice(it) }
                TypePart(session, onChange = { focusManager.clearFocus(); session.choosingType = true })
                NameField(session, onFocus = { nameFocused = it })
                // Not while the list of brands for what is being typed is open: that list is
                // the quicker way to the same tags.
                if (session.suggestions.isEmpty()) session.brandMatch?.let { BrandBox(it, session) }
                // A half-typed name is always a different one: wait until the field is left.
                if (!nameFocused && session.obsoleteTags.isNotEmpty()) ObsoleteTagsBox(session)

                if (Cuisine.appliesTo(tags)) {
                    SectionTitle("Cuisine")
                    CuisineEditor(chips = session.cuisineChips, selected = session.cuisines, onToggle = session::toggleCuisine)
                }

                SectionTitle("Opening hours")
                OpeningHoursEditor(
                    rules = session.openingHours,
                    onChange = session::setOpeningHours,
                    yearDays = session.offeredYearDays(today),
                )

                SectionTitle("Website and social media")
                LinksEditor(
                    links = session.links,
                    original = session.poi.element.tags,
                    onRemove = session::removeTag,
                    onScan = scan,
                    // Leaves the name field as well: the keyboard would squeeze the dialog.
                    onPaste = { focusManager.clearFocus(); onPasteLink(it) },
                )

                SectionTitle("Position")
                PositionPart(session, onMove)

                SectionTitle("Status")
                if (session.isNew) {
                    Text(
                        "New: it is added to OpenStreetMap with your next upload.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Discard this POI…")
                    }
                } else {
                    Text(checkedText(session.poi.tags, today), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Saving marks it as checked today.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        OutlinedButton(onClick = session::toggleDisused) {
                            Text(if (disused) "It is open again" else "It has closed down")
                        }
                        TextButton(
                            onClick = { confirmDelete = true },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete permanently…")
                        }
                    }
                    if (disused) {
                        Text(
                            "Marked as closed: the premises stay on the map as disused, ready for the next tenant. " +
                                "If somebody else is in there now, use “Change…” at the top.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }

                SectionTitle("All tags")
                TagList(
                    tags = tags,
                    original = session.poi.element.tags,
                    onEdit = { key -> tagDialog = TagDialogState(key, key, tags[key].orEmpty()) },
                    onRemove = session::removeTag,
                )
                TextButton(onClick = { tagDialog = TagDialogState(null, "", "") }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.padding(start = 4.dp))
                    Text("Add tag")
                }

                val uriHandler = LocalUriHandler.current
                val element = session.poi.element
                // A new POI has no page to link to: its id is the app's own until the upload.
                if (!session.isNew) {
                    val url = "$webBase/${element.type.apiName}/${element.id}"
                    val context = LocalContext.current
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { uriHandler.openUri(url) }, modifier = Modifier.weight(1f, fill = false)) {
                            Text("${element.type.apiName} ${element.id}, version ${element.version} on openstreetmap.org")
                        }
                        // Out of the way on purpose: a nice-to-have, not part of the survey.
                        IconButton(onClick = { shareLink(context, url, PoiLabel.name(tags)) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share the link to openstreetmap.org")
                        }
                    }
                }
                session.poi.error?.let { error ->
                    Text(
                        "Last upload failed: $error",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    ScanDialogs(
        scan = session.scan,
        tags = tags,
        onAdd = session::addLink,
        onUseLinkInCode = session::useLinkInCode,
        onSkipCheck = onSkipLinkCheck,
        onScanAgain = session::startScan,
        onDismiss = session::endScan,
    )

    session.pendingSuggestion?.let { pending ->
        AlertDialog(
            onDismissRequest = session::dismissPendingSuggestion,
            title = { Text("Use “${pending.item.displayName}”?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("This replaces tags the object already has:")
                    Spacer(Modifier.height(8.dp))
                    for (r in pending.replacements) {
                        Text(
                            text = "${r.key}: ${r.before} → ${r.after ?: "(removed)"}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = session::confirmPendingSuggestion) { Text("Replace") } },
            dismissButton = { TextButton(onClick = session::dismissPendingSuggestion) { Text("Cancel") } },
        )
    }

    session.brandReplacement?.let { match ->
        BrandReplacementDialog(
            match = match,
            withSpelling = session.brandSpelling,
            onDismiss = session::dismissBrandReplacement,
            onConfirm = session::confirmBrandReplacement,
        )
    }

    if (confirmObsolete) {
        ObsoleteTagsDialog(
            session = session,
            onDismiss = { confirmObsolete = false },
            onAnswered = { confirmObsolete = false; onSave() },
        )
    }

    tagDialog?.let { state ->
        TagDialog(
            state = state,
            onDismiss = { tagDialog = null },
            onSave = { key, value ->
                session.setTag(state.originalKey, key, value)
                tagDialog = null
            },
            onDelete = {
                state.originalKey?.let(session::removeTag)
                tagDialog = null
            },
        )
    }

    if (confirmDelete && session.isNew) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            title = { Text("Discard ${PoiLabel.title(tags)}?") },
            text = { Text("It has not been uploaded, so nothing changes on OpenStreetMap. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; onDelete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    } else if (confirmDelete) {
        DeleteDialog(
            title = PoiLabel.title(session.poi.tags),
            keepsShape = !session.poi.element.canBeDeleted,
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; onDelete() },
        )
    }

    if (session.confirmDiscard) {
        AlertDialog(
            onDismissRequest = { session.confirmDiscard = false },
            title = { Text(if (session.isUnsaved) "Discard this new POI?" else "Discard changes?") },
            text = {
                Text(
                    if (session.isUnsaved) "It has not been added yet."
                    else "What you changed on this POI has not been saved."
                )
            },
            confirmButton = {
                TextButton(onClick = { session.confirmDiscard = false; onClose() }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { session.confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

/**
 * A button of the editor's bottom bar that opens a camera: the QR scanner or the AI sign reader.
 * Two letters and an icon, so that the button beside it keeps room for its label.
 *
 * @param description what a screen reader says in place of the two letters
 */
@Composable
private fun CameraButton(icon: Int, label: String, description: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = description
            role = Role.Button
            onClick(label = null) { onClick(); true }
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, Modifier.padding(start = 4.dp), maxLines = 1, softWrap = false)
    }
}

/**
 * What the editor lays over the whole screen: "What is it?" for another kind of place, and the
 * camera for a QR code. Drawn by the app's root, above the sheet the editor itself is in.
 */
@Composable
fun EditorOverlays(session: EditorSession, onScanned: (String) -> Unit) {
    AnimatedVisibility(visible = session.choosingType, enter = fadeIn(), exit = fadeOut()) {
        TypeChooser(
            nsi = session.nsi,
            onPick = { session.choosingType = false; session.changeType(it) },
            onBack = { session.choosingType = false },
            onPickBrand = { session.choosingType = false; session.changeType(it) },
            backDescription = "Back without changing it",
        )
    }

    // Over everything, and only while scanning: the camera is not kept running otherwise.
    if (session.scan == ScanState.Camera) {
        QrScannerScreen(onResult = onScanned, onClose = session::endScan)
    }
}

/**
 * Asks before a POI is removed for good, and says what the alternative is.
 *
 * @param keepsShape the object cannot be deleted (an area, or part of another object): its
 *                   outline stays and only its tags will say that it is gone
 */
@Composable
private fun DeleteDialog(title: String, keepsShape: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
        title = { Text("Delete $title?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (keepsShape) {
                        "It is drawn as an area or belongs to another object, so its shape stays on the map. " +
                            "With your next upload it is marked as gone and stops being a POI."
                    } else {
                        "It will be deleted from OpenStreetMap with your next upload. Until then you can undo this."
                    }
                )
                Text(
                    "Do this only when nothing is left of it. If the business has closed and the premises are " +
                        "still there, use “It has closed down” instead: name and address then stay for " +
                        "whoever maps the next tenant.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Where the POI is: a way to choose another position on the map, and what became of the last
 * choice. An object that cannot be moved says why.
 */
@Composable
private fun PositionPart(session: EditorSession, onMove: () -> Unit) {
    if (!session.canMove) {
        Text(
            "It is drawn as an area or belongs to another object, so it cannot be moved here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val moved = session.movedMeters
    if (moved != null) {
        Text(
            "Moved ${formatDistance(moved)} from where it is on the map now.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onMove) {
            Icon(painterResource(R.drawable.ic_place_pin), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (moved != null) "Move again…" else "Move…")
        }
        if (moved != null) {
            TextButton(onClick = session::putBack) { Text("Put back") }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}

/** The name input, with matching name-suggestion-index entries listed right under it. */
@Composable
private fun NameField(session: EditorSession, onFocus: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = session.name,
        onValueChange = session::setName,
        label = { Text("Name") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        // "Done" on the keyboard: the user keeps what they typed. Leaving the field closes the
        // list of brands, and if the name is a brand's after all, the box below offers its tags.
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged {
                onFocus(it.isFocused)
                if (!it.isFocused) session.dismissSuggestions()
            },
    )
    if (session.suggestions.isNotEmpty()) {
        OutlinedCard(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            session.suggestions.forEachIndexed { index, suggestion ->
                if (index > 0) HorizontalDivider()
                SuggestionRow(suggestion, onClick = { session.pick(suggestion) })
            }
        }
    }
}

@Composable
private fun SuggestionRow(suggestion: NsiSuggestion, onClick: () -> Unit) {
    val item = suggestion.item
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(item.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The type, then the tags that tell similar entries apart (cuisine, operator...).
        val details = item.tags.entries
            .filter { (k, _) -> k != item.key && !k.startsWith("name") && !k.startsWith("brand") && "wiki" !in k }
            .joinToString(", ") { (k, v) -> "$k=$v" }
        Text(
            text = PoiLabel.typeOf(item.key, item.value) + if (details.isEmpty()) "" else " · $details",
            style = MaterialTheme.typography.bodySmall,
            color = if (suggestion.sameType) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The POI goes by the name of a brand and its tags do not say so: offers to complete them, and
 * – as a separate choice – to write the name the way the index does.
 */
@Composable
private fun BrandBox(match: BrandMatch, session: EditorSession) {
    val item = match.item
    val what = if (item.idKey?.startsWith("operator") == true) "operator" else "brand"
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp)) {
            Text("Looks like ${item.displayName}", style = MaterialTheme.typography.titleSmall)
            Text(
                text = when {
                    match.replacedId == null -> "A known $what, but the tags do not say so. Missing:"
                    match.replacedName != null ->
                        "A known $what, but the tags name another one: ${match.replacedName} (${match.replacedId}). Would change:"
                    else ->
                        "A known $what, but the tags carry another id: ${match.replacedId}, which is not in the list of brands here. Would change:"
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            for (change in match.changes) {
                Text(changeLine(change), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            match.spelling?.let { spelling ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { session.brandSpelling = !session.brandSpelling },
                ) {
                    Checkbox(checked = session.brandSpelling, onCheckedChange = { session.brandSpelling = it })
                    Text("Also write the name as “$spelling”", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = session::rejectBrand) { Text("It is another business") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = session::acceptBrand) {
                    // The dots: replacing what somebody tagged takes one more "yes".
                    Text(if (match.replacedId == null) "Add tags" else "Replace $what…")
                }
            }
            Text(
                "“It is another business” is noted on the map as not:${item.idKey}=${item.id}, " +
                    "so that no editor suggests it again.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** `brand=A.P.C.` for a new tag, `brand: apc → A.P.C.` for a corrected one. */
private fun changeLine(change: TagChange): String = when {
    change.before == null -> "${change.key}=${change.after}"
    else -> "${change.key}: ${change.before} → ${change.after ?: "(removed)"}"
}

/** The second "yes" before a brand the object names is replaced by the one its name suggests. */
@Composable
private fun BrandReplacementDialog(match: BrandMatch, withSpelling: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val item = match.item
    val what = if (item.idKey?.startsWith("operator") == true) "operator" else "brand"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace the $what?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (match.replacedName != null) {
                        "The map says this is ${match.replacedName} (${item.idKey}=${match.replacedId}). " +
                            "Going by the name it is ${item.displayName}."
                    } else {
                        "The map has ${item.idKey}=${match.replacedId}, which is not in the list of brands here. " +
                            "The list knows ${item.displayName} as ${item.id}."
                    }
                )
                Spacer(Modifier.height(8.dp))
                Text("Replace only if the tags are wrong and not the name. This changes:")
                Spacer(Modifier.height(8.dp))
                val lines = match.changes.map(::changeLine) +
                    listOfNotNull(match.spelling?.takeIf { withSpelling }?.let { "name → $it" })
                for (line in lines) {
                    Text(line, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Replace") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** What kind of place it is, with the tag that says so, and the way to another one. */
@Composable
private fun TypePart(session: EditorSession, onChange: () -> Unit) {
    val tags = session.tags
    val tag = mainTag(tags).orEmpty()
    // A new POI was nothing else before.
    val before = mainTag(session.poi.element.tags)?.takeIf { it != tag }
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                PoiLabel.type(tags) + if (PoiKind.isDisused(tags)) " (closed)" else "",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (before == null) tag else "$before → $tag",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = onChange) { Text("Change…") }
    }
}

/** The main tag as it is on the object: `disused:shop=books` for a closed bookshop. */
private fun mainTag(tags: Map<String, String>): String? = PoiKind.mainKey(tags)?.let { "$it=${tags.getValue(it)}" }

/** Says in words what the yellow border of the marker meant. */
@Composable
private fun UntouchedNotice(years: Int) {
    Surface(
        color = NoticeBackground,
        contentColor = NoticeText,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(untouchedText(years), style = MaterialTheme.typography.titleSmall)
            Text(
                "Nobody has confirmed it since. Check the name and the details with extra care.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun checkedText(tags: Map<String, String>, today: LocalDate): String {
    val date = CheckDate.parse(tags[CheckDate.KEY]) ?: return "Never checked on the ground."
    val days = CheckDate.ageDays(tags, today)
    val ago = when {
        days <= 0L -> "today"
        days == 1L -> "yesterday"
        else -> "$days days ago"
    }
    return "Last checked on ${CheckDate.format(date)} ($ago)."
}

/** Every tag as a row: tapping it edits the tag, the cross at its end removes it. */
@Composable
private fun TagList(
    tags: Map<String, String>,
    original: Map<String, String>,
    onEdit: (key: String) -> Unit,
    onRemove: (key: String) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        if (tags.isEmpty()) {
            Text("No tags.", modifier = Modifier.padding(12.dp))
        }
        tags.entries.forEachIndexed { index, (key, value) ->
            if (index > 0) HorizontalDivider()
            val changed = original[key] != value
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Edit this tag") { onEdit(key) }.padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    key,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.42f).padding(vertical = 8.dp),
                )
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (changed) FontWeight.Bold else null,
                    modifier = Modifier.weight(0.58f).padding(vertical = 8.dp),
                )
                IconButton(onClick = { onRemove(key) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove tag $key", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private class TagDialogState(val originalKey: String?, val key: String, val value: String)

@Composable
private fun TagDialog(
    state: TagDialogState,
    onDismiss: () -> Unit,
    onSave: (key: String, value: String) -> Unit,
    onDelete: () -> Unit,
) {
    var key by remember { mutableStateOf(state.key) }
    var value by remember { mutableStateOf(state.value) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.originalKey == null) "Add tag" else "Edit tag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Key") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text("Value") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key, value) }, enabled = key.isNotBlank() && value.isNotBlank()) {
                Text("OK")
            }
        },
        dismissButton = {
            Row {
                if (state.originalKey != null) {
                    IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete tag") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Opens the system share sheet with [url], titled with the POI's [name] when it has one. */
private fun shareLink(context: Context, url: String, name: String?) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, url)
        .apply { if (name != null) putExtra(Intent.EXTRA_SUBJECT, name) }
    context.startActivity(Intent.createChooser(send, null))
}
