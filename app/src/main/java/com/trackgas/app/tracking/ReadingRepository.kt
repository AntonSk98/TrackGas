package com.trackgas.app.tracking

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

enum class ReadingFailureCategory { STORAGE_ACCESS, STORED_DATA }
enum class ReadingAction { LOAD, SAVE, DELETE, REPLACE, PURGE }
data class ReadingFailure(val category: ReadingFailureCategory, val action: ReadingAction)

class ReadingStorageException(
    cause: Throwable,
    val category: ReadingFailureCategory = ReadingFailureCategory.STORAGE_ACCESS,
) : Exception("Reading storage failed", cause)

sealed interface SaveReadingResult {
    data class Saved(val snapshot: CommittedSnapshot) : SaveReadingResult
    data class Invalid(val errors: ReadingErrors) : SaveReadingResult
}

sealed interface DeleteReadingResult {
    data class Deleted(val snapshot: CommittedSnapshot) : DeleteReadingResult
    data object Missing : DeleteReadingResult
}

sealed interface ReplaceMeterResult {
    data class Replaced(val snapshot: CommittedSnapshot) : ReplaceMeterResult
    data class Rejected(val error: ReplacementError) : ReplaceMeterResult
}

/**
 * Full committed tracker with independent installation-local chronology.
 *
 * [revision] orders captures and commits within one repository instance, not across processes or
 * instances. It is not a database version or a reading count. Row order is unspecified; exact
 * decimal scale remains significant. Implementations must keep [readings] stable after delivery,
 * and consumers must not mutate it.
 */
data class CommittedSnapshot(val revision: Long, val tracker: TrackerData) {
    constructor(revision: Long, readings: List<Reading>) : this(revision, TrackerData(readings))
    val readings: List<Reading> get() = tracker.readings
}

data class HistoryMonth(
    val readings: List<Reading>,
    val context: TrackerData,
    val startingReadingIds: Set<String>,
)

internal fun historyMonthFromTracker(tracker: TrackerData, month: YearMonth): HistoryMonth {
    val readings = tracker.readings.filter { YearMonth.from(it.date) == month }
        .sortedWith(historyOrder(tracker.installations))
    val installationIds = readings.map { it.installationId }.toSet()
    val predecessors = tracker.readings.filter {
        it.installationId in installationIds && it.date < month.atDay(1)
    }.groupBy { it.installationId }.values.mapNotNull { it.maxByOrNull(Reading::date) }
    return HistoryMonth(
        readings,
        TrackerData((readings + predecessors).distinctBy { it.id }, tracker.installations),
        meterStartingReadingIds(tracker).intersect(readings.map { it.id }.toSet()),
    )
}

data class DashboardSnapshot(val tracker: TrackerData, val revision: Long? = null)

internal fun dashboardDataForPeriod(tracker: TrackerData, range: DateRange): TrackerData {
    val readings = tracker.readings.groupBy { it.installationId }.values.flatMap { installation ->
        val ordered = installation.sortedBy { it.date }
        ordered.filter { it.date in range.start..range.endInclusive } +
            listOfNotNull(
                ordered.lastOrNull { it.date < range.start },
                ordered.firstOrNull { it.date > range.endInclusive },
            )
    }
    return TrackerData(readings.distinctBy { it.id }, tracker.installations)
}

internal fun historyOrder(installations: List<MeterInstallation>): Comparator<Reading> {
    val installationOrder = installations
        .sortedWith(compareBy<MeterInstallation> { it.startDate != null }.thenBy { it.startDate }.thenBy { it.id })
        .mapIndexed { index, installation -> installation.id to index }
        .toMap()
    return compareByDescending<Reading> { it.date }
        .thenByDescending { installationOrder.getValue(it.installationId) }
        .thenBy { it.id }
}

data class CsvImportMeterChange(
    val installationId: String,
    val beforeReadingCount: Int,
    val afterReadingCount: Int,
)

/** An immutable, validated replacement staged against one committed tracker snapshot. */
data class CsvImportPreview internal constructor(
    val previewId: String,
    val baseRevision: Long,
    val changes: List<CsvImportMeterChange>,
    internal val baseMutationRevision: Long,
    internal val baseTracker: TrackerData,
    internal val rows: List<CsvReadingRow>,
)

sealed interface CsvImportPreviewResult {
    data class Ready(val preview: CsvImportPreview) : CsvImportPreviewResult
    data class Rejected(val error: CsvImportError) : CsvImportPreviewResult
}

sealed interface CsvImportCommitResult {
    data class Committed(val snapshot: CommittedSnapshot) : CsvImportCommitResult
    data class Rejected(val error: CsvImportError) : CsvImportCommitResult
    data object StalePreview : CsvImportCommitResult
}

/**
 * Transactional reading storage with one process-local revision domain shared by all consumers.
 *
 * Observations and successful mutations allocate strictly increasing revisions in capture/commit
 * order. A capture preceding a commit cannot receive a later revision than that commit, even if
 * delivery is delayed. Resubscribing does not reset revisions; replacing this repository beneath
 * a live consumer's revision watermark is unsupported.
 *
 * Expected storage-access or invalid persisted-data failures throw [ReadingStorageException] with
 * the corresponding [ReadingFailureCategory]. Cancellation and unrelated programming/invariant
 * failures propagate unchanged. Retry never repairs, deletes, or resets invalid stored records.
 * Cancellation before a mutation commits rolls back; cancellation after commit does not undo the
 * write, even if its result is not delivered. Observation or reload can recover committed state.
 */
interface ReadingRepository {
    /**
     * Captures current committed, validated readings on subscription and subsequent invalidation.
     *
     * May repeat identical readings or skip intermediate states, but converges to current committed
     * data while collection remains active and healthy. A buffered old payload must not be stamped
     * with a revision newer than a later captured commit. Delivery may lag capture; consumers can
     * reject stale revisions across this stream and mutation results.
     */
    fun observeReadings(): Flow<CommittedSnapshot>

    /** True when dashboard observations return only period-scoped readings. */
    val usesPeriodScopedDashboardData: Boolean get() = false

    /** Emits consistent dashboard inputs when readings change. */
    fun observeDashboardData(range: DateRange): Flow<DashboardSnapshot> = flow {
        var latestRevision = Long.MIN_VALUE
        observeReadings().collect { snapshot ->
            if (snapshot.revision >= latestRevision) {
                latestRevision = snapshot.revision
                emit(DashboardSnapshot(snapshot.tracker, snapshot.revision))
            }
        }
    }

    /** Lists months containing readings without requiring their details. */
    suspend fun historyMonths(): List<YearMonth> =
        observeReadings().first().tracker.readings.map { YearMonth.from(it.date) }.distinct().sortedDescending()

    /** Loads a month and its predecessor readings for consumption estimates. */
    suspend fun historyMonth(month: YearMonth): HistoryMonth =
        historyMonthFromTracker(observeReadings().first().tracker, month)

    /** Loads a complete committed tracker only for operations that require full history. */
    suspend fun completeTracker(): TrackerData = observeReadings().first().tracker

    /**
     * Validates against the latest persisted rows and writes atomically, retaining Edit identity/date.
     *
     * Only a committed write returns [SaveReadingResult.Saved], with its full committed snapshot.
     * Invalid input writes nothing and returns field errors. Invalid/missing/failed operations do
     * not issue successful mutation snapshots. Add identity generation belongs to this boundary.
     */
    suspend fun save(intent: SaveReadingIntent): SaveReadingResult

    /**
     * Validates persisted rows, resolves [id], and deletes atomically.
     *
     * Only a committed deletion returns [DeleteReadingResult.Deleted] and a full committed snapshot.
     * An absent target returns [DeleteReadingResult.Missing] without a successful mutation snapshot.
     */
    suspend fun delete(id: String): DeleteReadingResult

    /*    * Atomically revalidates the current installation and creates a new meter with its starting reading. */
    suspend fun replaceMeter(intent: ReplaceMeterIntent): ReplaceMeterResult

    /** Parses and validates an entire CSV against a consistent committed tracker snapshot. */
    suspend fun previewCsvImport(text: String): CsvImportPreviewResult = CsvImportPreviewResult.Rejected(
        CsvImportError(CsvImportErrorCode.CSV_IMPORT_FAILED),
    )

    /** Revalidates a preview against current data and atomically replaces its included histories. */
    suspend fun confirmCsvImport(preview: CsvImportPreview): CsvImportCommitResult = CsvImportCommitResult.Rejected(
        CsvImportError(CsvImportErrorCode.CSV_IMPORT_FAILED),
    )

    /** Removes all tracking history atomically and returns a tracker with no meters. */
    suspend fun purge(): CommittedSnapshot
}
