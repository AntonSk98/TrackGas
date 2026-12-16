package com.trackgas.app

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.trackgas.app.temperature.LocationResolver
import com.trackgas.app.temperature.MeterLocation
import com.trackgas.app.temperature.MeterLocationStore
import com.trackgas.app.temperature.NetworkMonitor
import com.trackgas.app.temperature.TemperatureCheckRequester
import com.trackgas.app.temperature.TemperatureRepository
import com.trackgas.app.temperature.TemperatureServices
import com.trackgas.app.reminders.ReminderScheduler
import com.trackgas.app.reminders.ReminderStore
import com.trackgas.app.tracking.*
import java.math.BigDecimal
import java.time.LocalDate
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TrackerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = LocalDate.parse("2026-10-26")
    private val one = Reading("one", today.minusDays(3), "100.0001".toBigDecimal())
    private val two = Reading("two", today, "112.1250".toBigDecimal())

    private fun TrackerViewModel.confirmPurgeForTest() {
        purge("confirm", state.sessionId, (state.dialog as? ReadingDialog.ConfirmingPurge)?.dialogId.orEmpty())
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun initialProjectionRunsOffMainAndIgnoresStaleSnapshots() = runTest {
        val repo = ScriptedReadingRepository()
        val projectionScheduler = TestCoroutineScheduler()
        val vm = TrackerViewModel(
            repo,
            ioDispatcher = dispatcher,
            projectionDispatcher = StandardTestDispatcher(projectionScheduler),
        ) { today }

        repo.deliver(listOf(one, two), 1)
        runCurrent()
        assertEquals(ReadingLoadState.LOADING, vm.state.loadState)
        vm.selectTab(TrackerTab.HISTORY)
        vm.selectPeriod(PeriodType.YEAR)
        assertEquals(TrackerTab.HISTORY, vm.state.tab)
        assertEquals(PeriodType.YEAR, vm.state.period.type)

        repeat(2) {
            projectionScheduler.runCurrent()
            runCurrent()
        }
        assertEquals(ReadingLoadState.READY, vm.state.loadState)
        assertEquals(TrackerTab.HISTORY, vm.state.tab)
        assertEquals(dashboard(listOf(one, two), vm.state.period), vm.state.dashboard)
        assertEquals(dailyConsumptionRates(vm.state.tracker, vm.state.period), vm.state.dailyRates)

        val latest = listOf(one, two.copy(cubicMetres = "120".toBigDecimal()))
        repo.deliver(latest, 2)
        runCurrent()
        val currentProjection = vm.state.dashboard
        repo.deliver(listOf(one), 1)
        runCurrent()
        assertEquals(latest, vm.state.tracker.readings)
        assertSame(currentProjection, vm.state.dashboard)
    }

    @Test fun chartModeChangesOnlyPresentationAndSurvivesNavigationAndRefresh() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo, ioDispatcher = dispatcher) { today }
        repo.deliver(listOf(one, two)); runCurrent()
        assertEquals(ConsumptionChartMode.ABSOLUTE, vm.state.chartMode)
        val before = vm.state
        assertEquals(dailyConsumptionRates(vm.state.tracker, vm.state.period), vm.state.dailyRates)
        vm.selectChartMode(ConsumptionChartMode.DAILY_ESTIMATE)
        assertEquals(before.copy(chartMode = ConsumptionChartMode.DAILY_ESTIMATE), vm.state)
        assertTrue(repo.saves.isEmpty())
        assertTrue(repo.deletes.isEmpty())
        assertTrue(repo.replacements.isEmpty())
        assertTrue(repo.csvConfirmations.isEmpty())
        assertEquals(0, repo.purges)

        vm.selectTab(TrackerTab.HISTORY)
        vm.selectPeriod(PeriodType.YEAR)
        vm.navigate(-1)
        assertNull(vm.state.dashboard.total.cubicMetres)
        assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        vm.selectPeriod(PeriodType.MONTH)
        val period = vm.state.period
        val changed = two.copy(cubicMetres = "120".toBigDecimal())
        repo.deliver(listOf(one, changed), 2); runCurrent()
        assertEquals(dashboard(vm.state.tracker, period), vm.state.dashboard)
        assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        assertEquals(TrackerTab.HISTORY, vm.state.tab)
        assertEquals(period, vm.state.period)
    }

    @Test fun timeOnlyEditRefreshesDailyChartWithoutChangingAbsoluteConsumption() = runTest {
        val zone = java.time.ZoneOffset.UTC
        val earlier = Reading(
            "earlier", today.minusDays(1), "1000".toBigDecimal(),
            observedAt = today.minusDays(1).atTime(8, 0).toInstant(zone), zone = zone,
        )
        val later = Reading(
            "later", today, "1013".toBigDecimal(),
            observedAt = today.atTime(23, 0).toInstant(zone), zone = zone,
        )
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo, ioDispatcher = dispatcher) { today }
        repo.deliver(listOf(earlier, later)); runCurrent()
        vm.selectPeriod(PeriodType.MONTH)
        val absolute = vm.state.dashboard
        fun rates() = vm.state.dailyRates
        assertEquals(0, "8".toBigDecimal().compareTo(rates().getValue(today)))

        vm.openEdit(later)
        vm.save(today, "1013", Locale.US, time = "08:00", zone = zone)
        runCurrent()
        assertEquals(0, "8".toBigDecimal().compareTo(rates().getValue(today)))
        val corrected = later.copy(observedAt = today.atTime(8, 0).toInstant(zone))
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(
            CommittedSnapshot(2, listOf(earlier, corrected)),
        )))
        runCurrent()
        assertEquals(0, "13".toBigDecimal().compareTo(rates().getValue(today)))
        assertEquals(absolute, vm.state.dashboard)
        assertEquals(ConsumptionChartMode.ABSOLUTE, vm.state.chartMode)
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
    }

    @Test fun addCapturesMinuteAndCurrentZoneOnceAndEditKeepsRecordedIdentity() = runTest {
        var instant = java.time.Instant.parse("2026-11-06T07:15:47Z")
        var zone = java.time.ZoneId.of("Europe/Berlin")
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo, ioDispatcher = dispatcher,
            currentInstant = { instant }, currentZone = { zone })
        repo.deliver(emptyList()); runCurrent()
        vm.openAdd()
        val captured = (vm.state.dialog as ReadingDialog.Editing).target as ReadingTarget.Add
        assertEquals(java.time.Instant.parse("2026-11-06T07:15:00Z"), captured.observedAt)
        assertEquals(zone, captured.zone)
        instant = instant.plusSeconds(3600)
        zone = java.time.ZoneId.of("Pacific/Honolulu")
        assertEquals(captured, (vm.state.dialog as ReadingDialog.Editing).target)
        vm.dismissDialog(); vm.openAdd()
        val next = (vm.state.dialog as ReadingDialog.Editing).target as ReadingTarget.Add
        assertEquals(zone, next.zone)
        assertEquals(LocalDate.parse("2026-11-05"), next.openingDate)
        vm.dismissDialog(); vm.openEdit(one)
        vm.save(one.date.plusDays(2), "100.0001", Locale.US, time = "20:15", zone = zone)
        runCurrent()
        val edit = repo.saves.single() as SaveReadingIntent.Edit
        assertEquals(one.id, edit.id)
        assertEquals("20:15", edit.time)
    }

    @Test fun exportRetainsFrozenCommittedSnapshotAndRejectsStaleRequests() = runTest {
        val repo = ScriptedReadingRepository()
        val store = ViewModelStore()
        val factory = TrackerViewModel.factory(repo, projectionDispatcher = dispatcher)
        try {
            val vm = ViewModelProvider(store, factory)[TrackerViewModel::class.java]
            assertNull(vm.requestExport())
            repo.deliver(listOf(one, two), 1); runCurrent()
            val request = requireNotNull(vm.requestExport())
            assertNull(vm.requestExport())
            repo.deliver(listOf(one.copy(cubicMetres = "101.00".toBigDecimal())), 2); runCurrent()
            assertSame(vm, ViewModelProvider(store, factory)[TrackerViewModel::class.java])
            vm.cancelExport("stale")
            assertNull(vm.beginExportWrite("stale"))
            val snapshot = requireNotNull(vm.beginExportWrite(request))
            assertEquals(listOf(one, two), snapshot.readings)
            vm.openPurge(); vm.confirmPurgeForTest(); runCurrent()
            repo.purgeOutcomes.send(Result.success(CommittedSnapshot(3, TrackerData()))); runCurrent()
            assertEquals(TrackerData(), vm.state.tracker)
            assertEquals(listOf(one, two), snapshot.readings)
            assertNull(vm.beginExportWrite(request))
            vm.finishExportWrite("stale", true)
            assertTrue(vm.state.export is ExportState.Writing)
            vm.finishExportWrite(request, true)
            vm.finishExportWrite(request, false)
            assertEquals(ExportState.Complete(request, true), vm.state.export)
            vm.acknowledgeExport("stale")
            assertEquals(ExportState.Complete(request, true), vm.state.export)
            vm.acknowledgeExport(request)
            assertEquals(ExportState.Idle, vm.state.export)
            assertNotNull(vm.requestExport())
        } finally {
            store.clear()
        }
    }

    @Test fun failedExportRetainsFeedbackUntilAcknowledgedAfterOwnerRecreation() = runTest {
        val repo = ScriptedReadingRepository()
        val store = ViewModelStore()
        val factory = TrackerViewModel.factory(repo, projectionDispatcher = dispatcher)
        try {
            val vm = ViewModelProvider(store, factory)[TrackerViewModel::class.java]
            repo.deliver(listOf(one, two)); runCurrent()
            val request = requireNotNull(vm.requestExport())
            assertNotNull(vm.beginExportWrite(request))
            vm.finishExportWrite(request, false)
            val failed = ExportState.Complete(request, false)
            assertEquals(failed, vm.state.export)
            assertSame(vm, ViewModelProvider(store, factory)[TrackerViewModel::class.java])
            assertNull(vm.requestExport())
            vm.acknowledgeExport("stale")
            vm.finishExportWrite(request, true)
            assertEquals(failed, vm.state.export)
            vm.acknowledgeExport(request)
            assertEquals(ExportState.Idle, vm.state.export)
            assertNotNull(vm.requestExport())
        } finally {
            store.clear()
        }
    }

    @Test fun cancelledExportProducesNoCompletionAndAllowsRetry() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(TrackerData()); runCurrent()
        val request = requireNotNull(vm.requestExport())
        vm.cancelExport(request)
        assertEquals(ExportState.Idle, vm.state.export)
        assertNotNull(vm.requestExport())
    }

    @Test fun csvImportSelectionPreviewAndConfirmationAreSingleSubmissionAndPublishCommit() = runTest {
        val meterId = "11111111-1111-4111-8111-111111111111"
        val base = TrackerData()
        val imported = Reading("imported", today.minusDays(1), "100.2500".toBigDecimal(), meterId)
        val preview = CsvImportPreview(
            "preview", 1, listOf(CsvImportMeterChange(meterId, 0, 1)), 0, base,
            listOf(testCsvRow(meterId, imported.date, imported.cubicMetres, 2)),
        )
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo, ioDispatcher = dispatcher) { today }
        repo.deliver(base); runCurrent()

        val request = requireNotNull(vm.requestCsvImport())
        assertNull(vm.requestCsvImport())
        repo.csvPreviewOutcomes.send(Result.success(CsvImportPreviewResult.Ready(preview)))
        vm.readCsvImport(request) {
            ByteArrayInputStream("meter_id;date;meter_value;note\n$meterId;${imported.date};100.2500;\n".toByteArray())
        }

        runCurrent()
        assertEquals(CsvImportState.Preview(request, preview), vm.state.csvImport)

        vm.confirmCsvImport()
        vm.confirmCsvImport()
        runCurrent()
        assertEquals(CsvImportState.Applying(request, preview), vm.state.csvImport)
        assertEquals(1, repo.csvConfirmations.size)
        repo.csvCommitOutcomes.send(Result.success(CsvImportCommitResult.Committed(CommittedSnapshot(2, TrackerData(
            listOf(imported), listOf(MeterInstallation(meterId)),
        )))))
        runCurrent()
        assertEquals(CsvImportState.Complete(request, 1), vm.state.csvImport)
        assertEquals(listOf(imported), vm.state.readings)
        assertEquals(TrackerTab.DASHBOARD, vm.state.tab)
        assertEquals(CsvImportState.Complete(request, 1), vm.state.csvImport)
        vm.acknowledgeCsvImport("stale")
        assertTrue(vm.state.csvImport is CsvImportState.Complete)
        vm.acknowledgeCsvImport(request)
        assertEquals(CsvImportState.Idle, vm.state.csvImport)
    }

    @Test fun committedSaveDeleteAndCsvImportRequestTemperatureChecks() = runTest {
        val meterId = "11111111-1111-4111-8111-111111111111"
        val original = TrackerData(
            listOf(one.copy(installationId = meterId)),
            listOf(MeterInstallation(meterId)),
        )
        val repo = ScriptedReadingRepository()
        val checks = CountingCheckRequester()
        val reminderStore = FakeReminderStore()
        val reminderScheduler = FakeReminderScheduler()
        val vm = TrackerViewModel(
            repository = repo,
            ioDispatcher = dispatcher,
            reminderStore = reminderStore,
            reminderScheduler = reminderScheduler,
            temperature = TemperatureServices(
                locationResolver = object : LocationResolver {
                    override fun suggest(query: String): List<MeterLocation> = emptyList()
                },
                locationStore = object : MeterLocationStore {
                    override fun read(): MeterLocation? = null
                    override fun save(location: MeterLocation) = Unit
                },
                networkMonitor = object : NetworkMonitor {
                    override fun isOnline() = false
                    override fun addOnAvailableListener(listener: () -> Unit) = AutoCloseable {}
                },
                temperatures = object : TemperatureRepository {
                    override fun observeChanges() = emptyFlow<Unit>()
                    override suspend fun storedForLaterReadings(
                        readingIds: Set<String>,
                        location: String,
                    ) = emptyList<com.trackgas.app.temperature.IntervalTemperatureEntity>()
                    override suspend fun storeIfCurrent(temperature: com.trackgas.app.temperature.IntervalTemperatureEntity) = true
                    override suspend fun storedDaily(range: DateRange, location: String) =
                        emptyList<com.trackgas.app.temperature.DailyTemperatureEntity>()
                    override suspend fun storeDailyIfCurrent(temperature: com.trackgas.app.temperature.DailyTemperatureEntity) = true
                    override suspend fun pruneObsolete() = Unit
                    override suspend fun deleteAll() = Unit
                },
                checks = checks,
            ),
            currentDate = { today },
        )
        repo.deliver(original)
        runCurrent()
        val beforeModeChange = vm.state
        val checksBeforeModeChange = checks.requests
        vm.selectChartMode(ConsumptionChartMode.DAILY_ESTIMATE)
        runCurrent()
        assertEquals(beforeModeChange.copy(chartMode = ConsumptionChartMode.DAILY_ESTIMATE), vm.state)
        assertEquals(checksBeforeModeChange, checks.requests)

        vm.openAdd()
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, original.copy(
            readings = original.readings + two.copy(installationId = meterId),
        )))))
        vm.save(today, "112.1250", Locale.US)
        runCurrent()
        assertEquals(2, checks.requests)
        assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        assertFalse(dailyConsumptionRates(vm.state.tracker, vm.state.period).isEmpty())
        assertNotNull(reminderStore.lastSubmissionMillis())
        assertEquals(1, reminderScheduler.schedules)

        val added = vm.state.readings.single { it.date == two.date }
        repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Deleted(
            CommittedSnapshot(3, original),
        )))
        vm.openDelete(added)
        vm.delete()
        runCurrent()
        assertEquals(3, checks.requests)
        assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        assertTrue(dailyConsumptionRates(vm.state.tracker, vm.state.period).isEmpty())

        val preview = CsvImportPreview(
            "temperature-check-import",
            3,
            listOf(CsvImportMeterChange(meterId, 1, 1)),
            0,
            original,
            listOf(testCsvRow(meterId, today.minusDays(2), "99".toBigDecimal(), 2)),
        )
        repo.csvCommitOutcomes.send(Result.success(CsvImportCommitResult.Committed(
            CommittedSnapshot(4, original),
        )))
        val importRequest = requireNotNull(vm.requestCsvImport())
        repo.csvPreviewOutcomes.send(Result.success(CsvImportPreviewResult.Ready(preview)))
        vm.readCsvImport(importRequest) {
            ByteArrayInputStream(
                "meter_id;date;meter_value;note\n$meterId;${today.minusDays(2)};99;\n".toByteArray(),
            )
        }
        runCurrent()
        vm.confirmCsvImport()
        runCurrent()
        assertEquals(4, checks.requests)
        assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        assertEquals(2, reminderScheduler.schedules)
    }

    @Test fun csvPickerCancellationIsNoOpAndReadErrorsUseSafeStableCode() = runTest {
        val meterId = "11111111-1111-4111-8111-111111111111"
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo, ioDispatcher = dispatcher) { today }
        repo.deliver(TrackerData()); runCurrent()
        val before = vm.state.tracker
        val cancelled = requireNotNull(vm.requestCsvImport())
        vm.cancelCsvSelection(cancelled)
        assertEquals(CsvImportState.Cancelled(cancelled), vm.state.csvImport)
        assertEquals(before, vm.state.tracker)
        vm.acknowledgeCsvImport(cancelled)
        val failed = requireNotNull(vm.requestCsvImport())
        vm.readCsvImport(failed) { throw IOException("private file path") }
        runCurrent()
        val error = (vm.state.csvImport as CsvImportState.Failed).error
        assertEquals(CsvImportErrorCode.CSV_FILE_READ_FAILED, error.code)
        assertNull(error.row)
        assertNull(error.field)
        assertEquals(before, vm.state.tracker)

        vm.acknowledgeCsvImport(failed)
        val unexpected = requireNotNull(vm.requestCsvImport())
        repo.csvPreviewOutcomes.send(Result.failure(IllegalStateException("private exception details")))
        vm.readCsvImport(unexpected) {
            ByteArrayInputStream("meter_id;date;meter_value;note\n".toByteArray())
        }
        runCurrent()
        val fallback = vm.state.csvImport as CsvImportState.Failed
        assertEquals(CsvImportErrorCode.CSV_IMPORT_FAILED, fallback.error.code)
        assertNull(fallback.error.row)
        assertNull(fallback.error.field)
    }

    @Test fun transitionIdentityRejectsStaleSessionDialogRequestAndWrongAction() {
        val request = ReadingRequest("session", "dialog", "request")
        val editing = ReadingDialog.Editing("dialog", testAddTarget(today), SavePhase.Pending("request"))
        assertEquals(ReadingDialog.Closed, editing.completeSave(request, "session", null))
        for (stale in listOf(request.copy(sessionId = "old"), request.copy(dialogId = "old"), request.copy(requestId = "old"))) {
            assertSame(editing, editing.completeSave(stale, "session", SavePhase.Invalid(ReadingErrors(value = ReadingError.INVALID_NUMBER))))
        }
        assertSame(editing, editing.completeDelete(request, "session", null))
        val deleting = ReadingDialog.ConfirmingDeletion("dialog", one, DeletePhase.Pending("request"))
        assertSame(deleting, deleting.completeSave(request, "session", null))
        assertEquals(ReadingDialog.Closed, deleting.completeDelete(request, "session", null))
        assertEquals(deleting.copy(phase = DeletePhase.Missing), deleting.completeDelete(request, "session", DeletePhase.Missing))
        val purging = ReadingDialog.ConfirmingPurge("dialog", PurgePhase.Pending("request"))
        for (stale in listOf(request.copy(sessionId = "old"), request.copy(dialogId = "old"), request.copy(requestId = "old"))) {
            assertSame(purging, purging.completePurge(stale, "session", null))
        }
        assertSame(purging, purging.completeDelete(request, "session", null))
        assertSame(editing, editing.completePurge(request, "session", null))
        assertEquals(ReadingDialog.Closed, purging.completePurge(request, "session", null))
        assertEquals(ReadingDialog.Closed, ReadingDialog.Closed.completePurge(request, "session", null))
        val failed = PurgePhase.Failed(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.PURGE))
        assertEquals(purging.copy(phase = failed), purging.completePurge(request, "session", failed))
    }

    @Test fun purgeRequiresReadyAndBlocksOtherActionsUntilCompletion() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        vm.openPurge()
        vm.confirmPurgeForTest()
        runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(0, repo.purges)
        repo.deliver(TrackerData()); runCurrent()
        vm.openPurge()
        vm.dismissDialog()
        assertEquals(0, repo.purges)
        vm.openPurge()
        vm.confirmPurgeForTest()
        val pending = vm.state.dialog
        assertTrue(pending.pending)
        vm.confirmPurgeForTest(); vm.dismissDialog(); vm.openAdd(); vm.openEdit(one); vm.openDelete(one); vm.openReplacement()
        vm.save(today, "100", Locale.US); vm.delete(); vm.replaceMeter("0", Locale.US)
        runCurrent()
        assertEquals(pending, vm.state.dialog)
        assertEquals(1, repo.purges)
        assertTrue(repo.saves.isEmpty() && repo.deletes.isEmpty() && repo.replacements.isEmpty())
        repo.purgeOutcomes.send(Result.success(CommittedSnapshot(2, TrackerData())))
        runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
    }

    @Test fun purgeSuccessAndFailurePreserveCommittedStateUntilCommit() = runTest {
        val repo = ScriptedReadingRepository()
        val reminderStore = FakeReminderStore()
        val reminderScheduler = FakeReminderScheduler()
        val vm = TrackerViewModel(
            repository = repo,
            ioDispatcher = dispatcher,
            reminderStore = reminderStore,
            reminderScheduler = reminderScheduler,
            currentDate = { today },
        )
        val original = replaced()
        repo.deliver(original, 1); runCurrent()
        vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH); vm.navigate(-1)
        val before = vm.state
        vm.openPurge(); val opened = vm.state.dialog as ReadingDialog.ConfirmingPurge
        vm.confirmPurgeForTest(); runCurrent()
        assertEquals(original, vm.state.tracker)
        assertSame(before.dashboard, vm.state.dashboard)
        repo.purgeOutcomes.send(Result.failure(ReadingStorageException(java.io.IOException("private")))); runCurrent()
        assertEquals(opened.copy(phase = PurgePhase.Failed(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.PURGE))), vm.state.dialog)
        assertEquals(original, vm.state.tracker)
        vm.confirmPurgeForTest(); runCurrent()
        repo.purgeOutcomes.send(Result.success(CommittedSnapshot(3, TrackerData()))); runCurrent()
        assertNull(reminderStore.lastSubmissionMillis())
        assertEquals(1, reminderScheduler.cancellations)
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(TrackerData(), vm.state.tracker)
        assertTrue(vm.state.readings.isEmpty())
        assertNull(vm.state.dashboard.total.cubicMetres)
        assertEquals(before.tab, vm.state.tab); assertEquals(before.period, vm.state.period)
        val projection = vm.state.dashboard
        repo.deliver(original, 2); repo.deliver(TrackerData(), 4); runCurrent()
        assertEquals(TrackerData(), vm.state.tracker)
        assertSame(projection, vm.state.dashboard)
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(2, repo.purges)
    }

    @Test fun purgeAndObservationFailuresRemainIndependent() = runTest {
        for (failureBefore in listOf(false, true)) {
            val repo = ScriptedReadingRepository()
            val reminderStore = FakeReminderStore()
            val reminderScheduler = FakeReminderScheduler()
            val vm = TrackerViewModel(
                repository = repo,
                ioDispatcher = dispatcher,
                reminderStore = reminderStore,
                reminderScheduler = reminderScheduler,
                currentDate = { today },
            )
            repo.deliver(listOf(one, two)); runCurrent()
            vm.openPurge(); vm.confirmPurgeForTest(); runCurrent()
            if (failureBefore) { repo.failObservation(); runCurrent() }
            repo.purgeOutcomes.send(Result.success(CommittedSnapshot(3, TrackerData()))); runCurrent()
            if (!failureBefore) { repo.failObservation(); runCurrent() }
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(ReadingLoadState.ERROR, vm.state.loadState)
            assertEquals(TrackerData(), vm.state.tracker)
            vm.retryLoad(); runCurrent()
            repo.deliver(TrackerData(), 4); runCurrent()
            assertEquals(ReadingLoadState.READY, vm.state.loadState)
            assertEquals(1, repo.purges)
        }
    }

    @Test fun loadRetryRetainsFailedPurgeAndRequiresExplicitRetry() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openPurge(); vm.confirmPurgeForTest(); runCurrent()
        repo.failObservation(); runCurrent()
        repo.purgeOutcomes.send(Result.failure(ReadingStorageException(java.io.IOException()))); runCurrent()
        val failed = vm.state.dialog
        assertTrue((failed as ReadingDialog.ConfirmingPurge).phase is PurgePhase.Failed)
        assertEquals(listOf(one), vm.state.readings)
        vm.confirmPurgeForTest(); runCurrent()
        assertEquals(1, repo.purges)
        vm.retryLoad(); runCurrent()
        repo.deliver(listOf(one), 2); runCurrent()
        assertEquals(failed, vm.state.dialog)
        assertEquals(1, repo.purges)
        vm.confirmPurgeForTest(); runCurrent()
        assertEquals(2, repo.purges)
    }

    @Test fun loadErrorBlocksOpeningPurge() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(TrackerData()); runCurrent()
        repo.failObservation(); runCurrent()
        vm.openPurge(); vm.confirmPurgeForTest(); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(0, repo.purges)
    }

    @Test fun loadingBlocksOpeningAndSubmissionUntilAnExplicitSnapshot() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        vm.openAdd()
        vm.openEdit(one)
        vm.openDelete(one)
        vm.save(today, "110", Locale.US)
        vm.delete()
        runCurrent()
        assertEquals(ReadingLoadState.LOADING, vm.state.loadState)
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertTrue(repo.saves.isEmpty())
        assertTrue(repo.deletes.isEmpty())
        repo.deliver(listOf(one))
        runCurrent()
        vm.openAdd()
        val target = (vm.state.dialog as ReadingDialog.Editing).target as ReadingTarget.Add
        assertEquals(target.observedAt.atZone(target.zone).toLocalDate(), target.openingDate)
    }

    @Test fun dialogsAreExclusiveErrorsBelongToTheirTargetAndOpeningResetsThem() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openEdit(one)
        val edit = vm.state.dialog as ReadingDialog.Editing
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Invalid(ReadingErrors(value = ReadingError.BELOW_PREVIOUS))))
        vm.save(today, "99", Locale.US); runCurrent()
        assertEquals(edit.copy(phase = SavePhase.Invalid(ReadingErrors(value = ReadingError.BELOW_PREVIOUS))), vm.state.dialog)
        vm.clearDialogError()
        assertEquals(edit, vm.state.dialog)
        vm.openDelete(one)
        assertTrue(vm.state.dialog is ReadingDialog.ConfirmingDeletion)
        repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Missing))
        vm.delete(); runCurrent()
        assertEquals(DeletePhase.Missing, (vm.state.dialog as ReadingDialog.ConfirmingDeletion).phase)
        vm.dismissDialog()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        vm.openAdd()
        val add = vm.state.dialog as ReadingDialog.Editing
        assertNotEquals(edit.dialogId, add.dialogId)
        assertEquals(SavePhase.Ready, add.phase)
    }

    @Test fun pendingSaveBlocksSwitchingDismissalErrorClearingAndDuplicateMutations() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH); vm.navigate(-1)
        val before = vm.state
        vm.openAdd(); vm.save(today, "112.1250", Locale.US); runCurrent()
        val pending = vm.state.dialog
        assertTrue(pending.pending)
        vm.openEdit(one); vm.openDelete(one); vm.openAdd()
        vm.dismissDialog(); vm.clearDialogError()
        vm.save(today, "999", Locale.US); vm.delete(); runCurrent()
        assertEquals(pending, vm.state.dialog)
        assertEquals(1, repo.saves.size)
        assertTrue(repo.deletes.isEmpty())
        assertSame(before.dashboard, vm.state.dashboard)
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, listOf(two, one))))); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(listOf(two, one), vm.state.readings)
        assertEquals(before.period, vm.state.period)
        assertEquals(before.tab, vm.state.tab)
        assertEquals(dashboard(vm.state.readings, before.period), vm.state.dashboard)
    }

    @Test fun pendingDeletionBlocksOverlapAndSuccessClosesWithoutAConsumableGate() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(two, one)); runCurrent()
        vm.openDelete(two); vm.delete(); runCurrent()
        val pending = vm.state.dialog
        vm.dismissDialog(); vm.openAdd(); vm.delete(); vm.save(today, "1", Locale.US); runCurrent()
        assertEquals(pending, vm.state.dialog)
        assertEquals(listOf("two"), repo.deletes)
        assertTrue(repo.saves.isEmpty())
        repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Deleted(CommittedSnapshot(2, listOf(one))))); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(listOf(one), vm.state.readings)
        assertNull(vm.state.dashboard.total.cubicMetres)
        assertTrue(vm.state.dashboard.buckets.isEmpty())
        vm.openAdd()
        assertTrue(vm.state.dialog is ReadingDialog.Editing)
    }

    @Test fun failedAddEditDeleteRetainTargetProjectionAndCanRetry() = runTest {
        for (target in listOf<ReadingTarget>(testAddTarget(today), ReadingTarget.Edit(two))) {
            val repo = ScriptedReadingRepository()
            val vm = TrackerViewModel(repo) { today }
            repo.deliver(listOf(two, one)); runCurrent()
            vm.selectPeriod(PeriodType.MONTH)
            vm.selectChartMode(ConsumptionChartMode.DAILY_ESTIMATE)
            if (target is ReadingTarget.Add) vm.openAdd() else vm.openEdit(two)
            val dialog = vm.state.dialog as ReadingDialog.Editing
            val before = vm.state
            repo.saveOutcomes.send(Result.failure(ReadingStorageException(java.io.IOException("private"))))
            vm.save(today, "115.2500", Locale.US); runCurrent()
            assertEquals(dialog.copy(phase = SavePhase.Failed(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.SAVE))), vm.state.dialog)
            assertEquals(before.readings, vm.state.readings)
            assertSame(before.dashboard, vm.state.dashboard)
            assertEquals(history24HourEstimates(before.tracker), history24HourEstimates(vm.state.tracker))
            assertEquals(dailyConsumptionRates(before.tracker, before.period), dailyConsumptionRates(vm.state.tracker, vm.state.period))
            assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
            val changed = two.copy(cubicMetres = "115.2500".toBigDecimal())
            repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, listOf(changed, one)))))
            vm.save(today, "115.2500", Locale.US); runCurrent()
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(changed.cubicMetres, vm.state.readings.first().cubicMetres)
            val estimates = history24HourEstimates(vm.state.tracker)
            assertNotEquals(history24HourEstimates(before.tracker), estimates)
            vm.openEdit(changed)
            vm.dismissDialog()
            assertEquals(estimates, history24HourEstimates(vm.state.tracker))
            assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
            vm.openDelete(changed)
            val deletion = vm.state.dialog as ReadingDialog.ConfirmingDeletion
            val projection = vm.state.dashboard
            repo.deleteOutcomes.send(Result.failure(ReadingStorageException(java.io.IOException())))
            vm.delete(); runCurrent()
            assertEquals(deletion.copy(phase = DeletePhase.Failed(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.DELETE))), vm.state.dialog)
            assertSame(projection, vm.state.dashboard)
            assertEquals(estimates, history24HourEstimates(vm.state.tracker))
            repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Deleted(CommittedSnapshot(3, listOf(one)))))
            vm.delete(); runCurrent()
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(listOf(one), vm.state.readings)
            assertTrue(history24HourEstimates(vm.state.tracker).isEmpty())
            assertTrue(dailyConsumptionRates(vm.state.tracker, vm.state.period).isEmpty())
            assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, vm.state.chartMode)
        }
    }

    @Test fun invalidAndMissingResultsLeaveCommittedDataAndProjectionUntouched() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(two, one)); runCurrent()
        val before = vm.state
        for (error in listOf(ReadingErrors(date = ReadingError.DUPLICATE_DATE), ReadingErrors(value = ReadingError.BELOW_PREVIOUS),
            ReadingErrors(value = ReadingError.ABOVE_NEXT), ReadingErrors(value = ReadingError.MISSING_READING))) {
            vm.openEdit(two)
            repo.saveOutcomes.send(Result.success(SaveReadingResult.Invalid(error)))
            vm.save(today, "99", Locale.US); runCurrent()
            assertEquals(SavePhase.Invalid(error), (vm.state.dialog as ReadingDialog.Editing).phase)
            assertEquals(before.readings, vm.state.readings)
            assertSame(before.dashboard, vm.state.dashboard)
        }
        vm.openDelete(two)
        repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Missing))
        vm.delete(); runCurrent()
        assertEquals(DeletePhase.Missing, (vm.state.dialog as ReadingDialog.ConfirmingDeletion).phase)
        assertSame(before.dashboard, vm.state.dashboard)
    }

    @Test fun loadRetryRetainsDialogAndCommittedDataAndBlocksSubmission() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openEdit(one)
        val before = vm.state
        repo.failObservation(); runCurrent()
        assertEquals(ReadingLoadState.ERROR, vm.state.loadState)
        assertEquals(before.dialog, vm.state.dialog)
        assertSame(before.dashboard, vm.state.dashboard)
        vm.save(today, "101", Locale.US); runCurrent()
        assertTrue(repo.saves.isEmpty())
        vm.retryLoad(); runCurrent()
        assertEquals(ReadingLoadState.LOADING, vm.state.loadState)
        vm.save(today, "101", Locale.US)
        repo.deliver(listOf(one)); runCurrent()
        assertEquals(ReadingLoadState.READY, vm.state.loadState)
        assertEquals(before.dialog, vm.state.dialog)
        assertEquals(2, repo.subscriptions)
    }

    @Test fun configurationAndResizeRetentionDoNotReplayPendingOrFailedMutations() = runTest {
        for (operation in listOf("save", "delete", "replace", "purge", "import")) {
            val repo = ScriptedReadingRepository()
            val owner = TrackerStoreOwner()
            val factory = object : ViewModelProvider.Factory {
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    modelClass.cast(TrackerViewModel(repo, ioDispatcher = dispatcher) { today })!!
            }
            fun retained() = ViewModelProvider(
                owner.obtain("tracker", 10, setOf(10)), factory,
            )[TrackerViewModel::class.java]
            try {
                val vm = retained()
                repo.deliver(listOf(two, one)); runCurrent()
                vm.selectPeriod(PeriodType.MONTH)
                vm.navigate(-1)
                vm.selectTab(TrackerTab.HISTORY)
                when (operation) {
                    "save" -> { vm.openEdit(two); vm.save(two.date, "113", Locale.US) }
                    "delete" -> { vm.openDelete(two); vm.delete() }
                    "replace" -> { vm.openReplacement(); vm.replaceMeter("0", Locale.US) }
                    "purge" -> { vm.openPurge(); vm.confirmPurgeForTest() }
                    "import" -> {
                        val preview = CsvImportPreview(
                            "preview", 1,
                            listOf(CsvImportMeterChange(one.installationId, 2, 1)), 0,
                            TrackerData(listOf(two, one)),
                            listOf(testCsvRow(one.installationId, one.date, one.cubicMetres, 2)),
                        )
                        val request = requireNotNull(vm.requestCsvImport())
                        repo.csvPreviewOutcomes.send(Result.success(CsvImportPreviewResult.Ready(preview)))
                        vm.readCsvImport(request) { ByteArrayInputStream("fixture".toByteArray()) }
                        runCurrent()
                        vm.confirmCsvImport()
                    }
                }
                runCurrent()
                val pending = vm.state
                assertTrue(pending.dialog.pending || pending.csvImport is CsvImportState.Applying)
                fun submissions() = repo.saves.size + repo.deletes.size + repo.replacements.size +
                    repo.purges + repo.csvConfirmations.size
                assertEquals(1, submissions())
                for (configuring in listOf(true, false, true)) {
                    owner.onDestroyed("tracker", false, configuring)
                    assertSame(vm, retained())
                    assertEquals(pending, vm.state)
                    vm.dismissDialog()
                    vm.save(two.date, "113", Locale.US)
                    vm.delete(); vm.replaceMeter("0", Locale.US); vm.confirmPurgeForTest(); vm.confirmCsvImport()
                    runCurrent()
                    assertEquals(pending, vm.state)
                    assertEquals(1, submissions())
                }
                val failure = ReadingStorageException(IOException("synthetic failure"))
                when (operation) {
                    "save" -> repo.saveOutcomes.send(Result.failure(failure))
                    "delete" -> repo.deleteOutcomes.send(Result.failure(failure))
                    "replace" -> repo.replacementOutcomes.send(Result.failure(failure))
                    "purge" -> repo.purgeOutcomes.send(Result.failure(failure))
                    "import" -> repo.csvCommitOutcomes.send(Result.failure(failure))
                }
                runCurrent()
                val failed = vm.state
                assertFalse(failed.dialog.pending)
                assertTrue(when (operation) {
                    "save" -> (failed.dialog as ReadingDialog.Editing).phase is SavePhase.Failed
                    "delete" -> (failed.dialog as ReadingDialog.ConfirmingDeletion).phase is DeletePhase.Failed
                    "replace" -> (failed.dialog as ReadingDialog.Replacing).phase is ReplacementPhase.Failed
                    "purge" -> (failed.dialog as ReadingDialog.ConfirmingPurge).phase is PurgePhase.Failed
                    else -> failed.csvImport is CsvImportState.Failed
                })
                for (configuring in listOf(false, true)) {
                    owner.onDestroyed("tracker", false, configuring)
                    assertSame(vm, retained())
                    runCurrent()
                    assertEquals(failed, vm.state)
                    assertEquals(1, submissions())
                }
                assertEquals(pending.period, failed.period)
                assertEquals(TrackerTab.HISTORY, failed.tab)
                assertEquals(listOf(two, one), failed.readings)
            } finally {
                owner.release("tracker")
            }
        }
    }

    @Test fun navigationAndFreshSessionDefaultsDoNotChangeCommittedReadings() = runTest {
        val repo = ScriptedReadingRepository()
        val store = ViewModelStore()
        val factory = TrackerViewModel.factory(repo, projectionDispatcher = dispatcher)
        try {
            val old = ViewModelProvider(store, factory)[TrackerViewModel::class.java]
            repo.deliver(listOf(two, one)); runCurrent()
            assertEquals(ConsumptionChartMode.ABSOLUTE, old.state.chartMode)
            old.selectChartMode(ConsumptionChartMode.DAILY_ESTIMATE)
            old.navigate(-12); old.selectPeriod(PeriodType.MONTH)
            assertEquals(CalendarPeriod.containing(PeriodType.MONTH, old.today()), old.state.period)
            old.navigate(-1)
            val selected = old.state
            repeat(10) {
                for (tab in listOf(TrackerTab.HISTORY, TrackerTab.HISTORY, TrackerTab.DASHBOARD)) {
                    old.selectTab(tab)
                    assertEquals(selected.period, old.state.period)
                    assertSame(selected.dashboard, old.state.dashboard)
                    assertEquals(selected.readings, old.state.readings)
                    assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, old.state.chartMode)
                }
            }
            old.selectTab(TrackerTab.HISTORY); old.openEdit(two)
            assertSame(old, ViewModelProvider(store, factory)[TrackerViewModel::class.java])
            assertEquals(ConsumptionChartMode.DAILY_ESTIMATE, old.state.chartMode)
            assertEquals(1, repo.subscriptions)
            val freshRepo = ScriptedReadingRepository()
            val fresh = TrackerViewModel(freshRepo) { today }
            freshRepo.deliver(listOf(two, one)); runCurrent()
            assertEquals(old.state.readings, fresh.state.readings)
            assertNotEquals(old.state.sessionId, fresh.state.sessionId)
            assertEquals(TrackerTab.DASHBOARD, fresh.state.tab)
            assertEquals(ConsumptionChartMode.ABSOLUTE, fresh.state.chartMode)
            assertEquals(CalendarPeriod.containing(PeriodType.WEEK, today), fresh.state.period)
            assertEquals(ReadingDialog.Closed, fresh.state.dialog)
        } finally { store.clear() }
    }

    @Test fun dateProviderIsCapturedForOpeningButReevaluatedAtSubmissionAndPeriodSelection() = runTest {
        var date = LocalDate.parse("2026-10-31")
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo,
            currentInstant = { date.atTime(12, 0).toInstant(java.time.ZoneOffset.UTC) },
            currentZone = { java.time.ZoneOffset.UTC },
            currentDate = { date })
        repo.deliver(emptyList()); runCurrent()
        vm.openAdd()
        date = date.plusDays(1)
        assertEquals(date.minusDays(1), ((vm.state.dialog as ReadingDialog.Editing).target as ReadingTarget.Add).openingDate)
        vm.selectPeriod(PeriodType.MONTH)
        assertEquals(date, vm.state.period.start)
        vm.save(date, "100.0100", Locale.GERMANY); runCurrent()
        assertEquals(date, repo.saves.single().today)
        assertEquals(ParsedMeter.Value("100.0100".toBigDecimal()), repo.saves.single().meter)
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Invalid(ReadingErrors(date = ReadingError.FUTURE_DATE))))
        runCurrent()
        assertEquals(SavePhase.Invalid(ReadingErrors(date = ReadingError.FUTURE_DATE)), (vm.state.dialog as ReadingDialog.Editing).phase)
    }

    @Test fun defaultDateTracksTimezoneChangesWithoutRecreation() = runTest {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            val repo = ScriptedReadingRepository()
            val vm = TrackerViewModel(repo)
            repo.deliver(listOf(one)); runCurrent()
            val easternToday = vm.today()
            vm.selectTab(TrackerTab.HISTORY)
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Honolulu"))
            assertEquals(easternToday.minusDays(1), vm.today())
            vm.selectPeriod(PeriodType.WEEK)
            assertEquals(CalendarPeriod.containing(PeriodType.WEEK, vm.today()), vm.state.period)
            assertEquals(TrackerTab.HISTORY, vm.state.tab)
            assertEquals(listOf(one), vm.state.readings)
        } finally { TimeZone.setDefault(original) }
    }

    @Test fun newerOtherSessionObservationWinsOverOlderSuccessfulResultAndLateObservation() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH); vm.navigate(-1)
        val period = vm.state.period
        vm.openAdd(); vm.save(today, "112.1250", Locale.US); runCurrent()
        val newest = two.copy(cubicMetres = "115.0000".toBigDecimal())
        repo.deliver(listOf(one, newest), 3); runCurrent()
        val projection = vm.state.dashboard
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, listOf(two, one))))); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(listOf(newest, one), vm.state.readings)
        assertSame(projection, vm.state.dashboard)
        repo.deliver(listOf(one), 1); runCurrent()
        assertSame(projection, vm.state.dashboard)
        assertEquals(period, vm.state.period)
        assertEquals(TrackerTab.HISTORY, vm.state.tab)
        assertEquals(1, repo.subscriptions)
        vm.openEdit(newest)
        repo.deliver(listOf(two, one), 2); runCurrent()
        assertEquals(SavePhase.Ready, (vm.state.dialog as ReadingDialog.Editing).phase)
    }

    @Test fun observationBeforeResultAndDuplicateUnorderedRowsKeepProjectionIdentityAndWatermark() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openAdd(); vm.save(today, "112.1250", Locale.US); runCurrent()
        repo.deliver(listOf(two, one), 2); runCurrent()
        val projection = vm.state.dashboard
        repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, listOf(two, one))))); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertSame(projection, vm.state.dashboard)
        repo.deliver(listOf(one, two), 5); runCurrent()
        assertSame(projection, vm.state.dashboard)
        repo.deliver(listOf(one), 4); runCurrent()
        assertSame(projection, vm.state.dashboard)
        assertEquals(listOf(two, one), vm.state.readings)
        val scaleChanged = two.copy(cubicMetres = "112.12500".toBigDecimal())
        repo.deliver(listOf(scaleChanged, one), 6); runCurrent()
        assertEquals(5, vm.state.readings.first().cubicMetres.scale())
        assertEquals(dashboard(listOf(scaleChanged, one), vm.state.period), vm.state.dashboard)
        val beforePeriodChange = vm.state.dashboard
        vm.selectPeriod(PeriodType.YEAR)
        assertNotSame(beforePeriodChange, vm.state.dashboard)
        assertEquals(1, repo.subscriptions)
    }

    @Test fun observationFailureDuringOrAfterSaveAndDeleteNeverRelabelsTheCommit() = runTest {
        for (deleting in listOf(false, true)) for (beforeResult in listOf(false, true)) {
            val repo = ScriptedReadingRepository()
            val vm = TrackerViewModel(repo) { today }
            repo.deliver(listOf(one)); runCurrent()
            if (deleting) { vm.openDelete(one); vm.delete() } else { vm.openAdd(); vm.save(today, "112.1250", Locale.US) }
            runCurrent()
            if (beforeResult) { repo.failObservation(); runCurrent() }
            val committed = if (deleting) emptyList() else listOf(two, one)
            if (deleting) repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Deleted(CommittedSnapshot(2, committed))))
            else repo.saveOutcomes.send(Result.success(SaveReadingResult.Saved(CommittedSnapshot(2, committed))))
            runCurrent()
            if (!beforeResult) { repo.failObservation(); runCurrent() }
            assertEquals(ReadingLoadState.ERROR, vm.state.loadState)
            assertEquals(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.LOAD), vm.state.loadFailure)
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(committed, vm.state.readings)
            vm.openAdd(); vm.openDelete(one); vm.save(today, "999", Locale.US); vm.delete()
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(if (deleting) 0 else 1, repo.saves.size)
            assertEquals(if (deleting) 1 else 0, repo.deletes.size)
            vm.retryLoad(); runCurrent()
            val projection = vm.state.dashboard
            repo.deliver(committed, 3); runCurrent()
            assertEquals(ReadingLoadState.READY, vm.state.loadState)
            assertNull(vm.state.loadFailure)
            assertSame(projection, vm.state.dashboard)
            assertEquals(2, repo.subscriptions)
        }
    }

    @OptIn(InternalCoroutinesApi::class)
    @Test fun retryGenerationRejectsAnOldCollectorsLateDelivery() = runTest {
        val script = ScriptedReadingRepository()
        val collectors = mutableListOf<FlowCollector<CommittedSnapshot>>()
        val events = Channel<Result<CommittedSnapshot>>(Channel.UNLIMITED)
        val repository = object : ReadingRepository by script {
            override fun observeReadings() = object : Flow<CommittedSnapshot> {
                override suspend fun collect(collector: FlowCollector<CommittedSnapshot>) {
                    collectors += collector
                    for (event in events) collector.emit(event.getOrThrow())
                }
            }

            override fun observeDashboardData(range: DateRange) = object : Flow<DashboardSnapshot> {
                override suspend fun collect(collector: FlowCollector<DashboardSnapshot>) {
                    val bridge = object : FlowCollector<CommittedSnapshot> {
                        override suspend fun emit(value: CommittedSnapshot) {
                            collector.emit(DashboardSnapshot(value.tracker, value.revision))
                        }
                    }
                    collectors += bridge
                    for (event in events) bridge.emit(event.getOrThrow())
                }
            }
        }
        val vm = TrackerViewModel(repository) { today }
        events.send(Result.success(CommittedSnapshot(1, listOf(one)))); runCurrent()
        events.send(Result.failure(ReadingStorageException(java.io.IOException()))); runCurrent()
        vm.retryLoad(); runCurrent()
        events.send(Result.success(CommittedSnapshot(2, listOf(two, one)))); runCurrent()
        val before = vm.state
        collectors.first().emit(CommittedSnapshot(99, emptyList()))
        assertEquals(before, vm.state)
        vm.retryLoad(); runCurrent()
        assertEquals(2, collectors.size)
    }

    @Test fun failedMutationAndObservationRetainIndependentSafeCategoriesWithoutDiscardingTheTarget() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openEdit(one)
        val target = (vm.state.dialog as ReadingDialog.Editing).target
        val projection = vm.state.dashboard
        vm.save(today, "private raw input", Locale.US); runCurrent()
        repo.failObservation(); runCurrent()
        repo.saveOutcomes.send(Result.failure(ReadingStorageException(
            NumberFormatException("private row and SQL"), ReadingFailureCategory.STORED_DATA,
        ))); runCurrent()
        val dialog = vm.state.dialog as ReadingDialog.Editing
        assertEquals(target, dialog.target)
        assertEquals(ReadingFailure(ReadingFailureCategory.STORED_DATA, ReadingAction.SAVE), (dialog.phase as SavePhase.Failed).failure)
        assertEquals(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.LOAD), vm.state.loadFailure)
        assertSame(projection, vm.state.dashboard)
        assertEquals(listOf(one), vm.state.readings)
        vm.retryLoad(); runCurrent()
        repo.deliver(listOf(one), 2); runCurrent()
        assertEquals(dialog, vm.state.dialog)
        assertEquals(ReadingLoadState.READY, vm.state.loadState)
    }

    @Test fun storedCollectionLoadFailureAndRepeatedRetryRetainDataProjectionAndEitherDialog() = runTest {
        for (deleting in listOf(false, true)) {
            val repo = ScriptedReadingRepository()
            val vm = TrackerViewModel(repo) { today }
            repo.deliver(listOf(two, one)); runCurrent()
            vm.selectTab(TrackerTab.HISTORY)
            vm.selectPeriod(PeriodType.MONTH)
            if (deleting) vm.openDelete(two) else vm.openEdit(two)
            val before = vm.state
            repeat(3) { attempt ->
                if (attempt > 0) {
                    vm.retryLoad(); runCurrent()
                    assertEquals(ReadingLoadState.LOADING, vm.state.loadState)
                }
                repo.failObservation(ReadingStorageException(
                    IllegalArgumentException("Invalid stored reading collection"),
                    ReadingFailureCategory.STORED_DATA,
                ))
                runCurrent()
                assertEquals(ReadingLoadState.ERROR, vm.state.loadState)
                assertEquals(ReadingFailure(ReadingFailureCategory.STORED_DATA, ReadingAction.LOAD), vm.state.loadFailure)
                assertEquals(before.readings, vm.state.readings)
                assertSame(before.dashboard, vm.state.dashboard)
                assertEquals(before.dialog, vm.state.dialog)
                assertEquals(before.tab, vm.state.tab)
                assertEquals(before.period, vm.state.period)
                vm.save(today, "130", Locale.US); vm.delete(); runCurrent()
                assertTrue(repo.saves.isEmpty())
                assertTrue(repo.deletes.isEmpty())
            }
            assertEquals(3, repo.subscriptions)
            vm.retryLoad(); runCurrent()
            repo.deliver(before.readings, 2); runCurrent()
            assertEquals(ReadingLoadState.READY, vm.state.loadState)
            assertNull(vm.state.loadFailure)
            assertEquals(before.dialog, vm.state.dialog)
            assertSame(before.dashboard, vm.state.dashboard)
        }
    }

    @Test fun clearingStoreCancelsPendingRequestsWithoutSynthesizingAFailedPhase() = runTest {
        val repo = ScriptedReadingRepository()
        val store = ViewModelStore()
        val vm = ViewModelProvider(
            store,
            TrackerViewModel.factory(repo, projectionDispatcher = dispatcher),
        )[TrackerViewModel::class.java]
        repo.deliver(listOf(one)); runCurrent()
        vm.openAdd(); vm.save(today, "110", Locale.US); runCurrent()
        val pending = vm.state.dialog
        store.clear(); runCurrent()
        assertEquals(pending, vm.state.dialog)
        assertTrue(vm.state.dialog.pending)
    }

    @Test fun replacementCompletionRequiresMatchingSessionDialogAndRequest() {
        val request = ReadingRequest("session", "dialog", "request")
        val dialog = ReadingDialog.Replacing("dialog", requireNotNull(replacementTarget(TrackerData(listOf(two)), today)), ReplacementPhase.Pending("request"))
        assertEquals(ReadingDialog.Closed, dialog.completeReplacement(request, "session", null))
        for (stale in listOf(request.copy(sessionId = "old"), request.copy(dialogId = "old"), request.copy(requestId = "old"))) {
            assertSame(dialog, dialog.completeReplacement(stale, "session", ReplacementPhase.Unavailable(ReplacementError.OBSOLETE_TARGET)))
        }
        assertSame(dialog, dialog.completeSave(request, "session", null))
        assertSame(dialog, dialog.completeDelete(request, "session", null))
        val editing = ReadingDialog.Editing("dialog", testAddTarget(today), SavePhase.Pending("request"))
        assertSame(editing, editing.completeReplacement(request, "session", null))
    }

    private fun replaced(): TrackerData {
        val tracker = TrackerData(listOf(one, two))
        return (evaluateReplacement(
            tracker,
            ReplaceMeterIntent(
                requireNotNull(replacementTarget(tracker, today)), today,
                ParsedMeter.Value("0".toBigDecimal()),
            ),
            "new",
        ) as ReplacementValidation.Accepted).tracker
    }

    @Test fun replacementUsesMinutePrecisionAcceptedByStartingReadingValidation() = runTest {
        val repo = ScriptedReadingRepository()
        val instant = java.time.Instant.parse("2026-10-26T12:34:56.789Z")
        val vm = TrackerViewModel(
            repo,
            ioDispatcher = dispatcher,
            currentInstant = { instant },
            currentZone = { java.time.ZoneOffset.UTC },
            currentDate = { today },
        )
        repo.deliver(listOf(one, two)); runCurrent()
        vm.openReplacement()

        vm.replaceMeter("100", Locale.US); runCurrent()

        val intent = repo.replacements.single()
        assertEquals(ParsedMeter.Value(BigDecimal("100")), intent.startingValue)
        assertEquals("12:34", intent.time)
        assertEquals(instant.truncatedTo(java.time.temporal.ChronoUnit.MINUTES), intent.now)
        assertTrue(evaluateReplacement(vm.state.tracker, intent, "new") is ReplacementValidation.Accepted)
    }

    @Test fun pendingReplacementLocksEveryMutationAndUsesSubmissionDateWithoutRetargeting() = runTest {
        val repo = ScriptedReadingRepository()
        var date = today
        val vm = TrackerViewModel(repo) { date }
        vm.openReplacement()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        repo.deliver(listOf(one, two)); runCurrent()
        vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH)
        val before = vm.state
        vm.openReplacement()
        val opened = vm.state.dialog as ReadingDialog.Replacing
        assertEquals(listOf(one, two).sortedBy { it.id }, opened.target.expectedReadings)
        assertEquals(ReplacementPhase.Ready, opened.phase)
        date = today.plusDays(1)
        vm.replaceMeter("0", Locale.US); runCurrent()
        val pending = vm.state.dialog
        vm.openAdd(); vm.openEdit(one); vm.openDelete(one); vm.openReplacement()
        vm.dismissDialog(); vm.clearDialogError()
        vm.replaceMeter("0", Locale.US); vm.save(date, "99", Locale.US); vm.delete(); runCurrent()
        assertEquals(pending, vm.state.dialog)
        assertEquals(1, repo.replacements.size)
        assertTrue(repo.saves.isEmpty()); assertTrue(repo.deletes.isEmpty())
        val intent = repo.replacements.single()
        assertEquals(opened.target, intent.target)
        assertEquals(today.plusDays(1), intent.today)
        assertEquals(ParsedMeter.Value(BigDecimal.ZERO), intent.startingValue)
        repo.replacementOutcomes.send(Result.success(ReplaceMeterResult.Rejected(ReplacementError.STALE_DATE))); runCurrent()
        assertEquals(opened.copy(phase = ReplacementPhase.Unavailable(ReplacementError.STALE_DATE)), vm.state.dialog)
        vm.clearDialogError()
        vm.replaceMeter("0", Locale.US); runCurrent()
        assertEquals(1, repo.replacements.size)
        assertSame(before.dashboard, vm.state.dashboard)
        assertEquals(before.period, vm.state.period); assertEquals(before.tab, vm.state.tab)
        vm.dismissDialog(); vm.openReplacement()
        assertEquals(today.plusDays(1), (vm.state.dialog as ReadingDialog.Replacing).target.date)
    }

    @Test fun replacementNeedsNoFinalReadingAndRepeatedDayIsUnavailable() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one)); runCurrent()
        vm.openReplacement()
        assertEquals(ReplacementPhase.Ready, (vm.state.dialog as ReadingDialog.Replacing).phase)
        val tracker = TrackerData(
            readings = listOf(one, Reading("new-start", today, BigDecimal("25"), "new")),
            installations = listOf(MeterInstallation(ORIGINAL_INSTALLATION_ID), MeterInstallation("new", today)),
        )
        repo.replacementOutcomes.send(Result.success(ReplaceMeterResult.Replaced(CommittedSnapshot(2, tracker))))
        vm.replaceMeter("25", Locale.US); runCurrent()
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
        assertEquals(tracker.readings.sortedByDescending { it.date }, vm.state.readings)
        assertEquals("new", vm.state.tracker.currentInstallation?.id)
        assertEquals(1, repo.replacements.size)
        repo.deliver(tracker, 3); runCurrent()
        vm.openReplacement()
        assertEquals(ReplacementPhase.Unavailable(ReplacementError.ALREADY_REPLACED), (vm.state.dialog as ReadingDialog.Replacing).phase)
    }

    @Test fun replacementObsoleteAndStorageFailuresRetainConfirmationAndCommittedProjection() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        repo.deliver(listOf(one, two)); runCurrent()
        vm.openReplacement()
        val opened = vm.state.dialog as ReadingDialog.Replacing
        val before = vm.state
        repo.replacementOutcomes.send(Result.failure(ReadingStorageException(java.io.IOException("private"))))
        vm.replaceMeter("0", Locale.US); runCurrent()
        assertEquals(opened.copy(phase = ReplacementPhase.Failed(ReadingFailure(ReadingFailureCategory.STORAGE_ACCESS, ReadingAction.REPLACE))), vm.state.dialog)
        assertSame(before.dashboard, vm.state.dashboard)
        repo.replacementOutcomes.send(Result.success(ReplaceMeterResult.Rejected(ReplacementError.OBSOLETE_TARGET)))
        vm.replaceMeter("0", Locale.US); runCurrent()
        assertEquals(opened.copy(phase = ReplacementPhase.Unavailable(ReplacementError.OBSOLETE_TARGET)), vm.state.dialog)
        assertEquals(before.tracker, vm.state.tracker)
    }

    @Test fun committedReplacementClosesDespiteIndependentObservationFailureAndRetryDoesNotResubmit() = runTest {
        for (failureBefore in listOf(false, true)) {
            val repo = ScriptedReadingRepository()
            val reminderStore = FakeReminderStore()
            val reminderScheduler = FakeReminderScheduler()
            val vm = TrackerViewModel(
                repository = repo,
                ioDispatcher = dispatcher,
                reminderStore = reminderStore,
                reminderScheduler = reminderScheduler,
                currentDate = { today },
            )
            repo.deliver(listOf(one, two)); runCurrent()
            vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH); vm.navigate(-1)
            val period = vm.state.period
            vm.openReplacement(); vm.replaceMeter("0", Locale.US); runCurrent()
            if (failureBefore) { repo.failObservation(); runCurrent() }
            val committed = replaced()
            repo.replacementOutcomes.send(Result.success(ReplaceMeterResult.Replaced(CommittedSnapshot(3, committed)))); runCurrent()
            assertNotNull(reminderStore.lastSubmissionMillis())
            assertEquals(1, reminderScheduler.schedules)
            if (!failureBefore) { repo.failObservation(); runCurrent() }
            assertEquals(ReadingDialog.Closed, vm.state.dialog)
            assertEquals(ReadingLoadState.ERROR, vm.state.loadState)
            assertEquals(committed, vm.state.tracker)
            assertEquals(period, vm.state.period); assertEquals(TrackerTab.HISTORY, vm.state.tab)
            val dashboard = vm.state.dashboard
            vm.retryLoad(); runCurrent()
            repo.deliver(committed, 4); runCurrent()
            assertEquals(ReadingLoadState.READY, vm.state.loadState)
            assertSame(dashboard, vm.state.dashboard)
            assertEquals(1, repo.replacements.size)
        }
    }

    @Test fun metadataChangesReprojectButIdenticalReorderedDataAndStaleRevisionsDoNot() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        val tracker = replaced()
        repo.deliver(tracker); runCurrent()
        vm.selectTab(TrackerTab.HISTORY); vm.selectPeriod(PeriodType.MONTH)
        val before = vm.state
        assertEquals(listOf("new-start", two.id, one.id), vm.state.readings.map { it.id })
        val metadataChange = tracker.copy(installations = tracker.installations.map {
            if (it.id == "new") it.copy(startDate = today.minusDays(1)) else it
        })
        repo.deliver(metadataChange, 2); runCurrent()
        assertNotSame(before.dashboard, vm.state.dashboard)
        assertEquals(before.dashboard, vm.state.dashboard)
        assertEquals(before.period, vm.state.period); assertEquals(before.tab, vm.state.tab)
        val projection = vm.state.dashboard
        repo.deliver(metadataChange.copy(
            readings = metadataChange.readings.reversed(), installations = metadataChange.installations.reversed(),
        ), 3); runCurrent()
        assertSame(projection, vm.state.dashboard)
        repo.deliver(tracker, 2); runCurrent()
        assertEquals(metadataChange, vm.state.tracker)
        val empty = TrackerData()
        repo.deliver(empty, 4); runCurrent()
        val originalProjection = vm.state.dashboard
        repo.deliver(empty.copy(readings = empty.readings.reversed(), installations = empty.installations.reversed()), 5); runCurrent()
        assertSame(originalProjection, vm.state.dashboard)
    }

    @Test fun readingsFromReplacedMetersRemainIndividuallyDeletable() = runTest {
        val repo = ScriptedReadingRepository()
        val vm = TrackerViewModel(repo) { today }
        val tracker = replaced()
        repo.deliver(tracker); runCurrent()
        vm.openDelete(two)
        assertEquals(DeletePhase.Ready, (vm.state.dialog as ReadingDialog.ConfirmingDeletion).phase)
        repo.deleteOutcomes.send(Result.success(DeleteReadingResult.Deleted(
            CommittedSnapshot(2, tracker.copy(readings = tracker.readings.filterNot { it.id == two.id })),
        )))
        vm.delete(); runCurrent()
        assertEquals(listOf(two.id), repo.deletes)
        assertEquals(tracker.readings.filterNot { it.id == two.id }.sortedByDescending { it.date }, vm.state.readings)
        assertEquals(ReadingDialog.Closed, vm.state.dialog)
    }
}

/** Scripts only: never looks up targets, validates, generates IDs, sorts, or mutates records. */
private class CountingCheckRequester : TemperatureCheckRequester {
    var requests = 0
    var locationRefreshes = 0
    override fun requestCheck() { requests++ }
}

private class FakeReminderStore : ReminderStore {
    private var lastSubmission: Long? = null
    private var declined = false

    override fun lastSubmissionMillis(): Long? = lastSubmission
    override fun setLastSubmissionMillis(timestampMillis: Long) { lastSubmission = timestampMillis }
    override fun clearLastSubmissionMillis() { lastSubmission = null }
    override fun permissionDeclined(): Boolean = declined
    override fun setPermissionDeclined(declined: Boolean) { this.declined = declined }
}

private class FakeReminderScheduler : ReminderScheduler {
    var schedules = 0
    var cancellations = 0

    override fun schedule() { schedules++ }
    override fun cancel() { cancellations++ }
}

private class ScriptedReadingRepository : ReadingRepository {
    private val observations = Channel<Result<CommittedSnapshot>>(Channel.UNLIMITED)
    val saveOutcomes = Channel<Result<SaveReadingResult>>(Channel.UNLIMITED)
    val deleteOutcomes = Channel<Result<DeleteReadingResult>>(Channel.UNLIMITED)
    val replacementOutcomes = Channel<Result<ReplaceMeterResult>>(Channel.UNLIMITED)
    val purgeOutcomes = Channel<Result<CommittedSnapshot>>(Channel.UNLIMITED)
    val csvPreviewOutcomes = Channel<Result<CsvImportPreviewResult>>(Channel.UNLIMITED)
    val csvCommitOutcomes = Channel<Result<CsvImportCommitResult>>(Channel.UNLIMITED)
    val saves = mutableListOf<SaveReadingIntent>()
    val deletes = mutableListOf<String>()
    val replacements = mutableListOf<ReplaceMeterIntent>()
    val csvConfirmations = mutableListOf<CsvImportPreview>()
    val csvInputs = mutableListOf<String>()
    var purges = 0
    var subscriptions = 0

    suspend fun deliver(readings: List<Reading>, revision: Long = 1) = observations.send(Result.success(CommittedSnapshot(revision, readings)))
    suspend fun deliver(tracker: TrackerData, revision: Long = 1) = observations.send(Result.success(CommittedSnapshot(revision, tracker)))
    suspend fun failObservation(error: ReadingStorageException = ReadingStorageException(java.io.IOException())) =
        observations.send(Result.failure(error))

    override fun observeReadings(): Flow<CommittedSnapshot> = flow {
        subscriptions++
        for (event in observations) emit(event.getOrThrow())
    }

    override suspend fun save(intent: SaveReadingIntent): SaveReadingResult {
        saves += intent
        return saveOutcomes.receive().getOrThrow()
    }

    override suspend fun delete(id: String): DeleteReadingResult {
        deletes += id
        return deleteOutcomes.receive().getOrThrow()
    }

    override suspend fun replaceMeter(intent: ReplaceMeterIntent): ReplaceMeterResult {
        replacements += intent
        return replacementOutcomes.receive().getOrThrow()
    }

    override suspend fun purge(): CommittedSnapshot {
        purges++
        return purgeOutcomes.receive().getOrThrow()
    }

    override suspend fun previewCsvImport(text: String): CsvImportPreviewResult {
        csvInputs += text
        return csvPreviewOutcomes.receive().getOrThrow()
    }

    override suspend fun confirmCsvImport(preview: CsvImportPreview): CsvImportCommitResult {
        csvConfirmations += preview
        return csvCommitOutcomes.receive().getOrThrow()
    }
}
