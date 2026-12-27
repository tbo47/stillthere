package io.github.tbo47.stillthere.ui

import android.text.format.DateFormat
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import io.github.tbo47.stillthere.core.hours.DateOfYear
import io.github.tbo47.stillthere.core.hours.DateRule
import io.github.tbo47.stillthere.core.hours.HolidayDays
import io.github.tbo47.stillthere.core.hours.NthWeekday
import io.github.tbo47.stillthere.core.hours.OhRule
import io.github.tbo47.stillthere.core.hours.OpeningHours
import io.github.tbo47.stillthere.core.hours.RawRule
import io.github.tbo47.stillthere.core.hours.TimeSpan
import io.github.tbo47.stillthere.core.hours.TimedRule
import io.github.tbo47.stillthere.core.hours.WeekdayRule
import io.github.tbo47.stillthere.core.hours.YearDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Which dialog of the editing flow is open. Drafts are copies: cancelling changes nothing. */
private sealed interface OhDialog {
    /** Choosing the days of rule [index], or of a new rule when [index] is -1. */
    data class Days(val index: Int, val draft: WeekdayRule) : OhDialog

    /**
     * Picking one time of range [spanIndex] of rule [index] (-1: the new rule [draft], for some
     * weekdays or for a day of the year).
     * When [creating], the range does not exist yet: the opening time is asked first, kept in
     * [pickedStart], and the closing time second.
     */
    data class Time(
        val index: Int,
        val draft: TimedRule,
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
 * The first dialog also offers [yearDays], the days of the year a notice on the door may be about
 * (25 December); picking one leads to the same two time dialogs, for a rule about that day.
 *
 * Rules the form cannot express are listed as plain text and kept untouched.
 */
@Composable
fun OpeningHoursEditor(
    rules: List<OhRule>,
    onChange: (List<OhRule>) -> Unit,
    modifier: Modifier = Modifier,
    yearDays: List<YearDay> = emptyList(),
) {
    var dialog by remember { mutableStateOf<OhDialog?>(null) }

    fun replace(index: Int, rule: OhRule) = onChange(rules.toMutableList().also { it[index] = rule })
    fun remove(index: Int) = onChange(rules.toMutableList().also { it.removeAt(index) })

    Column(modifier.fillMaxWidth()) {
        rules.forEachIndexed { index, rule ->
            when (rule) {
                is TimedRule -> TimedRuleRow(
                    rule = rule,
                    // Weekdays can be changed; a day of the year is deleted and entered again.
                    onEditDays = (rule as? WeekdayRule)?.let { { dialog = OhDialog.Days(index, it) } },
                    onEditTime = { span, isStart -> dialog = OhDialog.Time(index, rule, span, isStart, creating = false) },
                    onAddSpan = { dialog = OhDialog.Time(index, rule, rule.spans.size, isStart = true, creating = true) },
                    onDeleteSpan = { span ->
                        if (rule.spans.size <= 1) remove(index)
                        else replace(index, rule.withTimes(rule.spans.filterIndexed { i, _ -> i != span }))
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
            yearDays = if (d.index < 0) yearDays else emptyList(),
            onYearDay = { day -> dialog = OhDialog.Time(-1, DateRule(day), spanIndex = 0, isStart = true, creating = true) },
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
            val locale = Locale.getDefault()
            TimeDialog(
                title = if (d.isStart) "Opening at" else "Closing at",
                // What is entered for a date is not about this year only: say so before it is.
                subtitle = (d.draft as? DateRule)?.let { "${yearDayLabel(it.day, locale)}, every year" },
                initialMinutes = when {
                    existing != null -> if (d.isStart) existing.start else existing.end
                    d.isStart -> OpeningHours.DEFAULT_OPEN
                    else -> OpeningHours.DEFAULT_CLOSE
                },
                confirmLabel = if (d.isStart && d.creating) "Next" else "Save",
                // A whole new rule can also say "closed on these days" instead of giving times.
                extraLabel = if (d.index < 0 && d.isStart) "Closed" else null,
                onExtra = {
                    onChange(rules + d.draft.withTimes(emptyList(), closed = true))
                    dialog = null
                },
                onDismiss = { dialog = null },
                onConfirm = { minutes ->
                    when {
                        d.creating && d.isStart -> dialog = d.copy(isStart = false, pickedStart = minutes)
                        d.creating -> {
                            val span = TimeSpan(d.pickedStart, OpeningHours.closingTime(minutes))
                            val rule = d.draft.withTimes(d.draft.spans + span)
                            if (d.index < 0) onChange(rules + rule) else replace(d.index, rule)
                            dialog = null
                        }
                        else -> {
                            val spans = d.draft.spans.toMutableList()
                            spans[d.spanIndex] =
                                if (d.isStart) spans[d.spanIndex].copy(start = minutes)
                                else spans[d.spanIndex].copy(end = OpeningHours.closingTime(minutes))
                            replace(d.index, d.draft.withTimes(spans))
                            dialog = null
                        }
                    }
                },
            )
        }
    }
}

/** [onEditDays] is null for a rule whose days cannot be changed: a day of the year. */
@Composable
private fun TimedRuleRow(
    rule: TimedRule,
    onEditDays: (() -> Unit)?,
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
        // As the tag has them: "Mo-Fr", "Dec 25".
        val days = when (rule) {
            is WeekdayRule -> OpeningHours.formatDays(rule, separator = ", ")
            is DateRule -> OpeningHours.formatYearDay(rule.day)
        }
        if (onEditDays != null) {
            TappableText(text = days, onClick = onEditDays, modifier = Modifier.width(96.dp).padding(top = 12.dp))
        } else {
            Text(days, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(96.dp).padding(top = 16.dp))
        }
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
 *
 * Under the weekdays, [yearDays] as chips: a tap on one leaves the weekdays as they were and
 * goes on with a rule for that day alone ([onYearDay]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaysDialog(
    initial: WeekdayRule,
    confirmLabel: String,
    yearDays: List<YearDay>,
    onYearDay: (YearDay) -> Unit,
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
                if (yearDays.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(top = 8.dp, bottom = 12.dp))
                    Text(
                        "Or one day, every year:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (day in yearDays) {
                            AssistChip(onClick = { onYearDay(day) }, label = { Text(yearDayLabel(day, locale)) })
                        }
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

/** "25 December" or "December 25", as the device's language puts it; Thanksgiving by its name. */
private fun yearDayLabel(day: YearDay, locale: Locale): String = when (day) {
    HolidayDays.THANKSGIVING -> "Thanksgiving"
    is DateOfYear -> {
        val pattern = DateFormat.getBestDateTimePattern(locale, "MMMMd")
        // 2000 was a leap year: 29 February has a date in it.
        LocalDate.of(2000, day.month, day.day).format(DateTimeFormatter.ofPattern(pattern, locale))
    }
    is NthWeekday -> OpeningHours.formatYearDay(day)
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
    subtitle: String?,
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
        title = {
            Column {
                Text(title)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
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
