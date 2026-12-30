package ir.rakhsh.dl.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.data.db.StatsRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar

data class StatsUiState(
    val today: StatsRow = StatsRow(),
    val week: StatsRow = StatsRow(),
    val total: StatsRow = StatsRow(),
    /** Bytes finished on each of the last seven days, oldest first. */
    val weekDays: List<Long> = emptyList(),
)

class StatsViewModel(container: AppContainer) : ViewModel() {

    private val todayStart = startOfToday()
    private val weekStart = todayStart - 6L * DAY_MS

    val state: StateFlow<StatsUiState> = combine(
        container.dao.observeCompletedSince(todayStart),
        container.dao.observeCompletedSince(weekStart),
        container.dao.observeCompletedTotal(),
        container.dao.observeCompletedPoints(weekStart),
    ) { today, week, total, points ->
        val buckets = LongArray(7)
        points.forEach { point ->
            val day = ((point.completedAt - weekStart) / DAY_MS).toInt()
            if (day in 0..6) buckets[day] += point.bytes
        }
        StatsUiState(today = today, week = week, total = total, weekDays = buckets.toList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L

        fun startOfToday(): Long {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }
}