package io.github.tbo47.stillthere.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.core.nsi.NsiApply
import io.github.tbo47.stillthere.core.nsi.NsiIndex
import io.github.tbo47.stillthere.core.nsi.NsiItem
import io.github.tbo47.stillthere.core.osm.PoiLabel
import io.github.tbo47.stillthere.core.types.PoiType
import io.github.tbo47.stillthere.core.types.PoiTypes

/** How many brands are offered beside the types that match a search. */
private const val BRAND_LIMIT = 8

/**
 * "What is it?" for a POI that is being added or has become another kind of place: a few common
 * kinds to tap, every other kind by search, and brands by name. [onPick] gets the tags of the
 * kind of place.
 *
 * @param nsi the brand names valid where the POI is; null while they load, and then a search
 *            finds types only
 * @param onPickBrand gets a brand that was tapped; by default the tags it gives a new POI go to
 *                    [onPick]
 * @param backDescription where the back arrow leads, for screen readers
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeChooser(
    nsi: NsiIndex?,
    onPick: (Map<String, String>) -> Unit,
    onBack: () -> Unit,
    onPickBrand: (NsiItem) -> Unit = { onPick(NsiApply.apply(emptyMap(), null, it)) },
    backDescription: String = "Back to the map",
) {
    var query by remember { mutableStateOf("") }
    BackHandler(onBack = onBack)

    val searching = query.isNotBlank()
    val types = remember(query) { if (searching) PoiTypes.search(query) else emptyList() }
    val brands = remember(query, nsi) {
        if (searching) nsi?.suggest(query, emptyMap(), BRAND_LIMIT).orEmpty().map { it.item } else emptyList()
    }
    // A tag typed in full, for what the list does not have.
    val typed = remember(query) { PoiTypes.custom(query)?.takeIf { custom -> types.none { it.id == custom.id } } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("What is it?") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backDescription)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Bakery, bank, a brand…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Clear, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.fillMaxSize()) {
                if (!searching) {
                    item(key = "h-common") { Header("Common") }
                    items(PoiTypes.COMMON, key = { "c-" + it.id }) { type -> TypeRow(type) { onPick(type.tags) } }
                    item(key = "h-all") { Header("Everything else, most used first") }
                    items(PoiTypes.ALL, key = { "a-" + it.id }) { type -> TypeRow(type) { onPick(type.tags) } }
                } else {
                    typed?.let { type ->
                        item(key = "typed") { TypeRow(type) { onPick(type.tags) } }
                    }
                    items(types, key = { "t-" + it.id }) { type -> TypeRow(type) { onPick(type.tags) } }
                    if (brands.isNotEmpty()) {
                        item(key = "h-brands") { Header("Brands") }
                        items(brands) { brand ->
                            BrandRow(brand) { onPickBrand(brand) }
                        }
                    }
                    if (types.isEmpty() && brands.isEmpty() && typed == null) {
                        item(key = "none") {
                            Text(
                                "Nothing found. Try another word, or type the tag itself, for example shop=bakery.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun TypeRow(type: PoiType, onClick: () -> Unit) {
    // Where another type has the same main tag, only all of the tags tell them apart.
    val sharesTag = PoiTypes.find(type.tag).let { it != null && it !== type }
    Row2(title = type.label, detail = if (sharesTag) type.id else type.tag, detailLines = if (sharesTag) 3 else 1, onClick = onClick)
}

@Composable
private fun BrandRow(item: NsiItem, onClick: () -> Unit) {
    Row2(
        title = item.displayName,
        detail = PoiLabel.typeOf(item.key, item.value) + " · ${item.key}=${item.value}",
        onClick = onClick,
    )
}

/** A title with the tag under it: the tag tells "Tailor" the craft from "Tailor shop". */
@Composable
private fun Row2(title: String, detail: String, detailLines: Int = 1, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = detailLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
    HorizontalDivider()
}
