package com.trackgas.app.tracking

import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

data class HistoryMonthState(
    val data: HistoryMonth? = null,
    val loading: Boolean = false,
    val error: Boolean = false,
)

data class HistoryState(
    val months: List<YearMonth> = emptyList(),
    val monthStates: Map<YearMonth, HistoryMonthState> = emptyMap(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val loaded: Boolean = false,
)

/** Loads the month index separately from the contents of expanded sections. */
internal class HistoryMonthController(
    private val scope: CoroutineScope,
    private val loadMonths: suspend () -> List<YearMonth>,
    private val loadMonth: suspend (YearMonth) -> HistoryMonth,
    private val onStateChanged: (HistoryState) -> Unit,
) {
    var state = HistoryState()
        private set
    private var generation = 0L

    fun ensureLoaded() {
        if (state.loaded || state.loading || state.error) return
        val requestGeneration = generation
        update(state.copy(loading = true))
        scope.launch {
            try {
                val months = loadMonths()
                if (requestGeneration == generation) {
                    update(state.copy(months = months, loading = false, loaded = true))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ReadingStorageException) {
                if (requestGeneration == generation) update(state.copy(loading = false, error = true))
            }
        }
    }

    fun ensureMonthLoaded(month: YearMonth) {
        if (!state.loaded || month !in state.months) return
        val current = state.monthStates[month]
        if (current != null && (current.data != null || current.loading || current.error)) return
        val requestGeneration = generation
        updateMonth(month, HistoryMonthState(loading = true))
        scope.launch {
            try {
                val data = loadMonth(month)
                if (requestGeneration == generation) updateMonth(month, HistoryMonthState(data = data))
            } catch (error: CancellationException) {
                throw error
            } catch (error: ReadingStorageException) {
                if (requestGeneration == generation) updateMonth(month, HistoryMonthState(error = true))
            }
        }
    }

    fun retry() {
        if (!state.error) return
        update(state.copy(error = false))
        ensureLoaded()
    }

    fun retryMonth(month: YearMonth) {
        if (state.monthStates[month]?.error != true) return
        updateMonth(month, HistoryMonthState())
        ensureMonthLoaded(month)
    }

    fun refreshAfterMutation(historySelected: Boolean) {
        if (!state.loaded && !state.loading && !state.error) return
        generation++
        update(HistoryState())
        if (historySelected) ensureLoaded()
    }

    private fun updateMonth(month: YearMonth, next: HistoryMonthState) {
        update(state.copy(monthStates = state.monthStates + (month to next)))
    }

    private fun update(next: HistoryState) {
        state = next
        onStateChanged(next)
    }
}
