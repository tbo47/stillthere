package io.github.tbo47.stillthere.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.tbo47.stillthere.core.cuisine.Cuisine
import io.github.tbo47.stillthere.core.cuisine.CuisineGroup

/**
 * The cuisine of a place that serves food, as a row of chips: one tap sets "Burger", another
 * tap takes it back, and several can be on at once. The row shows what the place already has
 * and the usual choices for its kind; "More…" opens the full, searchable list.
 *
 * @param chips    the values to show, in order
 * @param selected the values the object currently has
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CuisineEditor(chips: List<String>, selected: List<String>, onToggle: (String) -> Unit) {
    var showAll by remember { mutableStateOf(false) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (value in chips) {
            val isOn = value in selected
            FilterChip(
                selected = isOn,
                onClick = { onToggle(value) },
                label = { Text(Cuisine.label(value)) },
                leadingIcon = if (isOn) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else null,
            )
        }
        AssistChip(
            onClick = { showAll = true },
            label = { Text("More…") },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
            },
        )
    }

    if (showAll) {
        CuisinePicker(selected = selected, onToggle = onToggle, onDismiss = { showAll = false })
    }
}

/**
 * Every cuisine in one list with a search field on top. Ticking a row changes the object at
 * once; "Done" only closes. Something that is not in the list can be typed and added as it is.
 */
@Composable
private fun CuisinePicker(selected: List<String>, onToggle: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val searching = query.isNotBlank()
    val matches = remember(query) { Cuisine.search(query) }
    // What was typed, as a tag value, when the list has nothing like it. Not offered next to
    // matches: half a word ("chi") would too easily end up as a value.
    val typed = if (searching && matches.isEmpty()) Cuisine.normalize(query) else null

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.imePadding().fillMaxWidth(0.92f).fillMaxHeight(0.88f),
        ) {
            Column(Modifier.padding(top = 24.dp, bottom = 8.dp)) {
                Text(
                    "Cuisine",
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search, e.g. burger or thai") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") } }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                )
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f)) {
                    if (!searching) {
                        if (selected.isNotEmpty()) {
                            item { GroupTitle("Selected") }
                            items(selected) { value -> CuisineRow(value, checked = true) { onToggle(value) } }
                        }
                        for (group in CuisineGroup.entries) {
                            item { GroupTitle(group.title) }
                            items(Cuisine.OPTIONS.filter { it.group == group }) { option ->
                                CuisineRow(option.value, checked = option.value in selected) { onToggle(option.value) }
                            }
                        }
                    } else {
                        items(matches) { option ->
                            CuisineRow(option.value, checked = option.value in selected) { onToggle(option.value) }
                        }
                        if (typed != null) {
                            item {
                                if (typed in selected) {
                                    CuisineRow(typed, checked = true) { onToggle(typed) }
                                } else {
                                    AddRow(typed) { onToggle(typed); query = "" }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** A tick box, the readable name, and the tag value it stands for. */
@Composable
private fun CuisineRow(value: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(start = 12.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Text(Cuisine.label(value), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Offers what was typed as a new value. */
@Composable
private fun AddRow(value: String, onAdd: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onAdd)
            .padding(start = 12.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(12.dp))
        Text("Add “$value”", style = MaterialTheme.typography.bodyLarge)
    }
}
