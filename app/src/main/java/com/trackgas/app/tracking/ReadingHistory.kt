package com.trackgas.app.tracking

import android.text.format.DateFormat
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.trackgas.app.R
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun meterStartingReadingIds(tracker: TrackerData): Set<String> =
    tracker.installations.mapNotNull { installation ->
        val startDate = installation.startDate ?: return@mapNotNull null
        tracker.readings.firstOrNull {
            it.installationId == installation.id && it.date == startDate
        }?.id
    }.toSet()

/**
 * Builds expandable calendar months and their loaded readings.
 *
 * History has no dependency on the selected dashboard period. Callbacks ask the screen
 * coordinator to open the shared editor or deletion confirmation, never mutate data.
 * Raw meter precision is retained in both the display and editor.
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.historyItems(
    history: HistoryState,
    locale: Locale,
    onEdit: (Reading) -> Unit,
    onDelete: (Reading) -> Unit,
    onRetry: () -> Unit = {},
    onRetryMonth: (YearMonth) -> Unit = {},
    expandedMonths: Set<YearMonth>,
    onToggleMonth: (YearMonth) -> Unit,
) {
    if (!history.loaded) {
        item(key = "history-initial-load-state") {
            ReadingLoadContent(
                if (history.error) ReadingLoadState.ERROR else ReadingLoadState.LOADING,
                onRetry,
                modifier = Modifier.fillParentMaxSize(),
            )
        }
        return
    }

    item(key = "history-heading") {
        Text(
            stringResource(R.string.reading_history),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
    }
    if (history.months.isEmpty()) {
        item(key = "empty-history") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.large,
            ) {
                Text(
                    stringResource(R.string.no_readings),
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
    history.months.forEach { month ->
        item(key = "history-month-$month") {
            val expanded = month in expandedMonths
            val state = stringResource(if (expanded) R.string.history_expanded else R.string.history_collapsed)
            val pattern = DateFormat.getBestDateTimePattern(locale, stringResource(R.string.month_date_skeleton))
            val title = month.atDay(1).format(DateTimeFormatter.ofPattern(pattern, locale))
            Surface(
                onClick = { onToggleMonth(month) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { heading(); stateDescription = state },
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(
                        painterResource(R.drawable.ic_next),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp).rotate(if (expanded) 90f else 0f),
                    )
                }
            }
        }
        if (month in expandedMonths) {
            val monthState = history.monthStates[month]
            val data = monthState?.data
            if (data == null) {
                item(key = "history-month-state-$month") {
                    ReadingLoadContent(
                        if (monthState?.error == true) ReadingLoadState.ERROR else ReadingLoadState.LOADING,
                        { onRetryMonth(month) },
                    )
                }
            } else {
                val tracker = data.context
                val readingInstallationIds = tracker.readings.map { it.installationId }.toSet()
                val estimateTracker = TrackerData(
                    tracker.readings,
                    tracker.installations.filter { it.id in readingInstallationIds },
                )
                val estimates = history24HourEstimates(estimateTracker)
                val installations = tracker.installations.sortedWith(compareBy<MeterInstallation> { it.startDate != null }.thenBy { it.startDate })
                val meterNumbers = installations.mapIndexed { index, installation -> installation.id to index + 1 }.toMap()
                items(data.readings, key = { it.id }) { reading ->
                    val date = readingDateTimeText(reading, locale)
                    val meter = stringResource(R.string.meter_number, meterNumbers.getValue(reading.installationId))
                    val value = stringResource(R.string.volume, numberText(reading.cubicMetres, locale, raw = true))
                    val identity = stringResource(
                        R.string.reading_identity, date, value, meter,
                    )
                    val editLabel = if (installations.size == 1) stringResource(R.string.edit_description, date)
                        else stringResource(R.string.edit_meter_description, identity)
                    val deleteLabel = if (installations.size == 1) stringResource(R.string.delete_description, date)
                        else stringResource(R.string.delete_meter_description, identity)
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .combinedClickable(
                                onClickLabel = editLabel,
                                onLongClickLabel = deleteLabel,
                                onClick = { onEdit(reading) },
                                onLongClick = { onDelete(reading) },
                            )
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(date, style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(value, style = MaterialTheme.typography.headlineSmall)
                            if (reading.id in data.startingReadingIds) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Text(
                                        stringResource(R.string.history_starting_value),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            if (installations.size > 1) {
                                Text(meter, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            estimates[reading.id]?.let { estimate ->
                                val amount = numberText(estimate, locale)
                                val description = stringResource(R.string.history_24h_estimate_description, amount)
                                Text(
                                    stringResource(R.string.history_24h_estimate, amount),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = description },
                                )
                            }
                        }
                        reading.note?.takeUnless { it.isBlank() }?.let { note ->
                            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
