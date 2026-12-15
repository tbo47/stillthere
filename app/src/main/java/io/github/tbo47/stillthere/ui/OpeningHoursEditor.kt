package io.github.tbo47.stillthere.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.tbo47.stillthere.R
import io.github.tbo47.stillthere.core.hours.OhRule
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.hours.RawRule
import io.github.tbo47.stillthere.core.hours.TimeSpan
import io.github.tbo47.stillthere.core.hours.WeekdayRule
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Which dialog of the editing flow is open. Drafts are copies: cancelling changes nothing. */
private sealed interface OhDialog {
    /** Choosing the days of rule [index], or of a new rule when [index] is -1. */
    data class Days(val index: Int, val draft: WeekdayRule) : OhDialog

    /**
     * Picking one time of range [spanIndex] of rule [index] (-1: the new rule [draft]).
     * When [creating], the range does not exist yet: the opening time is asked first, kept in
     * [pickedStart], and the closing time second.
     */
    data class Time(
        val index: Int,
        val draft: WeekdayRule,
        val spanIndex: Int,
        val isStart: Boolean,
        val creating: Boolean,
        val pickedStart: Int = OpeningHours.DEFAULT_OPEN,
    ) : OhDialog
}

/**
 * Opening hours as a list of rules: each rule shows
 * its days and its time ranges, every one of which can be tapped to change it; a new rule is
 * entered through three dialogs in a row (working days, opening at, closing at).
 *
 * Rules the form cannot express are listed as plain text and kept untouched.
 */
@Composable
fun OpeningHoursEditor(
    rules: List<OhRule>,
    onChange: (List<OhRule>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialog by remember { mutableStateOf<OhDialog?>(null) }

    fun replace(index: Int, rule: OhRule) = onChange(rules.toMutableList().also { it[index] = rule })
    fun remove(index: Int) = onChange(rules.toMutableList().also { it.removeAt(index) })

    Column(modifier.fillMaxWidth()) {
        rules.forEachIndexed { index, rule ->
            when (rule) {
                is WeekdayRule -> WeekdayRuleRow(
                    rule = rule,
                    onEditDays = { dialog = OhDialog.Days(index, rule) },
                    onEditTime = { span, isStart -> dialog = OhDialog.Time(index, rule, span, isStart, creating = false) },
                    onAddSpan = { dialog = OhDialog.Time(index, rule, rule.spans.size, isStart = true, creating = true) },
                    onDeleteSpan = { span ->
                        if (rule.spans.size <= 1) remove(index)
                        else replace(index, rule.copy(spans = rule.spans.filterIndexed { i, _ -> i != span }))
                    },
                    onDelete = { remove(index) },
                )
                is RawRule -> RawRuleRow(rule, onDelete = { remove(index) })
            }
            HorizontalDivider()
        }
        OutlinedButton(
            onClick = { dialog = OhDialog.Days(-1, WeekdayRule(OpeningHours.suggestedDays(rules))) },
            modifier = Modifier.padding(top = 8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_schedule), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add opening hours")
        }
    }

    when (val d = dialog) {
        null -> Unit
        is OhDialog.Days -> DaysDialog(
            initial = d.draft,
            confirmLabel = if (d.index < 0) "Next" else "Save",
            onDismiss = { dialog = null },
            onAlwaysOpen = {
                if (d.index < 0) onChange(rules + OpeningHours.ALWAYS_OPEN) else replace(d.index, OpeningHours.ALWAYS_OPEN)
                dialog = null
            },
            onConfirm = { days ->
                val updated = d.draft.copy(days = days)
                if (d.index < 0) {
                    dialog = OhDialog.Time(-1, updated, spanIndex = 0, isStart = true, creating = true)
                } else {
                    replace(d.index, updated)
                    dialog = null
                }
            },
        )
        is OhDialog.Time -> key(d) {
            val existing = d.draft.spans.getOrNull(d.spanIndex)
            TimeDialog(
                title = if (d.isStart) "Opening at" else "Closing at",
                initialMinutes = when {
                    existing != null -> if (d.isStart) existing.start else existing.end
                    d.isStart -> OpeningHours.DEFAULT_OPEN
                    else -> OpeningHours.DEFAULT_CLOSE
                },
                confirmLabel = if (d.isStart && d.creating) "Next" else "Save",
                // A whole new rule can also say "closed on these days" instead of giving times.
                extraLabel = if (d.index < 0 && d.isStart) "Closed" else null,
                onExtra = {
                    onChange(rules + d.draft.copy(spans = emptyList(), closed = true))
                    dialog = null
                },
                onDismiss = { dialog = null },
                onConfirm = { minutes ->
                    when {
                        d.creating && d.isStart -> dialog = d.copy(isStart = false, pickedStart = minutes)
                        d.creating -> {
                            val span = TimeSpan(d.pickedStart, OpeningHours.closingTime(minutes))
                            val rule = d.draft.copy(spans = d.draft.spans + span, closed = false)
                            if (d.index < 0) onChange(rules + rule) else replace(d.index, rule)
                            dialog = null
                        }
                        else -> {
                            val spans = d.draft.spans.toMutableList()
                            spans[d.spanIndex] =
                                if (d.isStart) spans[d.spanIndex].copy(start = minutes)
                                else spans[d.spanIndex].copy(end = OpeningHours.closingTime(minutes))
                            replace(d.index, d.draft.copy(spans = spans))
                            dialog = null
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun WeekdayRuleRow(
    rule: WeekdayRule,
    onEditDays: () -> Unit,
    onEditTime: (span: Int, isStart: Boolean) -> Unit,
    onAddSpan: () -> Unit,
    onDeleteSpan: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(
            painterResource(R.drawable.ic_schedule),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, end = 12.dp).size(20.dp),
        )
        TappableText(
            text = OpeningHours.formatDays(rule, separator = ", "),
            onClick = onEditDays,
            modifier = Modifier.width(96.dp).padding(top = 12.dp),
        )
        Column(Modifier.weight(1f)) {
            if (rule.closed) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Closed", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    DeleteButton("Delete rule", onDelete)
                }
            }
            rule.spans.forEachIndexed { index, span ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TappableText(OpeningHours.formatTime(span.start), onClick = { onEditTime(index, true) })
                    Text(" — ", style = MaterialTheme.typography.bodyLarge)
                    TappableText(OpeningHours.formatTime(span.end), onClick = { onEditTime(index, false) })
                    Spacer(Modifier.weight(1f))
                    DeleteButton("Delete time span", onClick = { onDeleteSpan(index) })
                }
            }
            TextButton(onClick = onAddSpan) { Text("Add time span") }
        }
    }
}

@Composable
private fun RawRuleRow(rule: RawRule, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(R.drawable.ic_schedule),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp).size(20.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(rule.text, style = MaterialTheme.typography.bodyLarge)
            Text(
                "Kept as written. Edit it under “All tags”.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DeleteButton("Delete rule", onDelete)
    }
}

@Composable
private fun TappableText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}

@Composable
private fun DeleteButton(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Close, contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * "Working days": a checkbox per weekday, starting with the locale's first day, and a shortcut
 * to "Open 24/7". Public holidays are not offered; a rule that already has `PH` keeps it.
 */
@Composable
private fun DaysDialog(
    initial: WeekdayRule,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onAlwaysOpen: () -> Unit,
    onConfirm: (days: Set<Int>) -> Unit,
) {
    var days by remember { mutableStateOf(initial.days) }
    val locale = Locale.getDefault()
    val firstDay = remember(locale) { WeekFields.of(locale).firstDayOfWeek.value - 1 } // 0 = Monday

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Working days") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (offset in 0 until 7) {
                    val day = (firstDay + offset) % 7
                    val label = DayOfWeek.of(day + 1).getDisplayName(TextStyle.FULL, locale)
                        .replaceFirstChar { it.titlecase(locale) }
                    CheckRow(label, checked = day in days) { checked ->
                        days = if (checked) days + day else days - day
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(days) }, enabled = days.isNotEmpty() || initial.publicHolidays) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onAlwaysOpen) { Text("Open 24/7") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    title: String,
    initialMinutes: Int,
    confirmLabel: String,
    extraLabel: String?,
    onExtra: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (minutes: Int) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = (initialMinutes / 60) % 24,
        initialMinute = initialMinutes % 60,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text(confirmLabel) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (extraLabel != null) TextButton(onClick = onExtra) { Text(extraLabel) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
