package com.gideon.buecherwelt.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.analysis.DeepReadingAnalytics
import com.gideon.buecherwelt.domain.analysis.ReadingDnaSummary
import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.SeriesProgress
import com.gideon.buecherwelt.domain.analysis.SmartLibraryEngine
import com.gideon.buecherwelt.domain.analysis.StatsTimeScope
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.repository.BookRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

enum class TrendMetric(val label: String) {
    BOOKS("Bücher"),
    PAGES("Seiten")
}

data class DataQuality(
    val total: Int = 0,
    val missingCover: Int = 0,
    val missingPages: Int = 0,
    val missingRating: Int = 0,
    val missingGenre: Int = 0,
    val missingDescription: Int = 0
) {
    val completenessPct: Int
        get() {
            if (total <= 0) return 100
            val totalFields = total * 5
            val missing = missingCover + missingPages + missingRating + missingGenre + missingDescription
            return (((totalFields - missing) * 100.0) / totalFields).toInt().coerceIn(0, 100)
        }
}

data class ReadingChronicle(
    val readPerYear: List<Pair<Int, Int>> = emptyList(),
    val avgDaysPerBook: Double? = null,
    val pagesReadTotal: Int = 0,
    val currentlyReading: Int = 0,
    val avgProgressReadingPct: Int? = null
)

data class StatsExtras(
    val statusCounts: Map<ReadingStatus, Int> = emptyMap(),
    val yearDecades: List<Pair<String, Int>> = emptyList(),
    val languages: List<Pair<String, Int>> = emptyList(),
    val addedPerMonth: List<Pair<String, Int>> = emptyList(),
    val ratingHistogram: List<Pair<Int, Int>> = emptyList(),
    val avgSpicePerGenre: List<Triple<String, Double, Int>> = emptyList(),
    val avgPagesPerGenre: List<Pair<String, Int>> = emptyList(),
    val topMoods: List<Pair<String, Int>> = emptyList(),
    val pacingDistribution: List<Pair<String, Int>> = emptyList(),
    val dataQuality: DataQuality = DataQuality(),
    val chronicle: ReadingChronicle = ReadingChronicle()
)

data class StatsUiState(
    val profile: ReadingProfile = ReadingProfile(),
    val seriesProgress: List<SeriesProgress> = emptyList(),
    val readingDna: ReadingDnaSummary = ReadingDnaSummary(),
    val extras: StatsExtras = StatsExtras(),
    val deep: DeepReadingAnalytics = DeepReadingAnalytics(),
    val selectedScope: StatsTimeScope = StatsTimeScope.ALL_TIME,
    val trendMetric: TrendMetric = TrendMetric.BOOKS,
    val selectedMonth: Int? = null,
    val selectedGenre: String? = null,
    val isLoaded: Boolean = false
)

class StatsViewModel(
    bookRepository: BookRepository
) : ViewModel() {

    private val selectedScope = MutableStateFlow(StatsTimeScope.ALL_TIME)
    private val trendMetric = MutableStateFlow(TrendMetric.BOOKS)
    private val selectedMonth = MutableStateFlow<Int?>(null)
    private val selectedGenre = MutableStateFlow<String?>(null)

    private data class ComputedSnapshot(
        val profile: ReadingProfile,
        val series: List<SeriesProgress>,
        val dna: ReadingDnaSummary,
        val extras: StatsExtras,
        val deep: DeepReadingAnalytics,
        val scope: StatsTimeScope
    )

    private val computedFlow = combine(
        bookRepository.observeBooks(),
        selectedScope
    ) { books, scope ->
        val profile = ReadingStatsCalculator.compute(books)
        val series = SmartLibraryEngine.analyzeSeriesProgress(books)
        val dna = SmartLibraryEngine.computeReadingDna(books, series)
        val extras = computeExtras(books)
        val deep = ReadingStatsCalculator.computeDeepAnalytics(books, scope)
        ComputedSnapshot(
            profile = profile,
            series = series,
            dna = dna,
            extras = extras,
            deep = deep,
            scope = scope
        )
    }

    val uiState: StateFlow<StatsUiState> = combine(
        computedFlow,
        trendMetric,
        selectedMonth,
        selectedGenre
    ) { snap, metric, month, genre ->
        StatsUiState(
            profile = snap.profile,
            seriesProgress = snap.series,
            readingDna = snap.dna,
            extras = snap.extras,
            deep = snap.deep,
            selectedScope = snap.scope,
            trendMetric = metric,
            selectedMonth = month,
            selectedGenre = genre,
            isLoaded = true
        )
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

    fun selectScope(scope: StatsTimeScope) {
        selectedScope.value = scope
        selectedMonth.value = null
        selectedGenre.value = null
    }

    fun selectTrendMetric(metric: TrendMetric) {
        trendMetric.value = metric
    }

    fun selectMonth(month: Int?) {
        selectedMonth.value = if (selectedMonth.value == month) null else month
    }

    fun selectGenre(genre: String?) {
        selectedGenre.value = if (selectedGenre.value == genre) null else genre
    }

    private fun computeExtras(books: List<Book>): StatsExtras {
        val statusCounts = ReadingStatus.entries.associateWith { st -> books.count { it.status == st } }

        val yearDecades = books.mapNotNull { it.publishedYear }
            .groupBy { (it / 10) * 10 }
            .map { (decade, list) -> "${decade}er" to list.size }
            .sortedBy { it.first }

        val languages = books.map { it.language.trim() }
            .filter { it.isNotBlank() }
            .groupBy { it }
            .map { it.key to it.value.size }
            .sortedByDescending { it.second }
            .take(6)

        val addedPerMonth = books
            .filter { it.createdAt > 0L }
            .groupBy { b ->
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = b.createdAt }
                "%04d-%02d".format(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1)
            }
            .map { it.key to it.value.size }
            .sortedBy { it.first }
            .takeLast(12)

        val ratingHistogram = (1..5).map { r -> r to books.count { it.rating == r } }

        val avgSpicePerGenre = books
            .filter { it.genre.isNotBlank() && it.spiceLevel != null }
            .groupBy { it.genre }
            .map { (g, list) -> Triple(g, list.map { it.spiceLevel!!.toDouble() }.average(), list.size) }
            .sortedByDescending { it.third }
            .take(5)

        val avgPagesPerGenre = books
            .filter { it.genre.isNotBlank() && (it.pageCount ?: 0) > 0 }
            .groupBy { it.genre }
            .map { (g, list) -> g to (list.sumOf { it.pageCount!! } / list.size) }
            .sortedByDescending { it.second }
            .take(5)

        val chars = books.map { ReadingStatsCalculator.analyzeBookCharacteristics(it) }
        val topMoods = chars.flatMap { it.moods }
            .groupBy { it }
            .map { it.key to it.value.size }
            .sortedByDescending { it.second }
            .take(8)
        val pacingDistribution = chars
            .groupBy { it.pacing }
            .map { it.key to it.value.size }
            .sortedByDescending { it.second }

        val dq = DataQuality(
            total = books.size,
            missingCover = books.count { it.coverPath.isNullOrBlank() && it.coverUrl.isNullOrBlank() },
            missingPages = books.count { (it.pageCount ?: 0) <= 0 },
            missingRating = books.count { it.rating == null },
            missingGenre = books.count { it.genre.isBlank() },
            missingDescription = books.count { it.description.isBlank() }
        )

        val readBooks = books.filter { it.status == ReadingStatus.READ || it.finishedAt > 0 }
        val readPerYear = readBooks
            .mapNotNull { b ->
                val ts = b.finishedAt.takeIf { it > 0 } ?: b.updatedAt.takeIf { it > 0 } ?: b.createdAt.takeIf { it > 0 }
                ts?.let { java.util.Calendar.getInstance().apply { timeInMillis = it }.get(java.util.Calendar.YEAR) }
            }
            .groupBy { it }
            .map { it.key to it.value.size }
            .sortedBy { it.first }
        val durations = readBooks.mapNotNull { b ->
            if (b.startedReadingAt > 0 && b.finishedAt > 0 && b.finishedAt > b.startedReadingAt) {
                (b.finishedAt - b.startedReadingAt) / 86_400_000.0
            } else null
        }
        val avgDays = durations.takeIf { it.isNotEmpty() }?.average()
        val reading = books.filter { it.status == ReadingStatus.READING }
        val avgProgress = reading
            .mapNotNull { b -> b.pageCount?.takeIf { it > 0 }?.let { b.currentPage * 100 / it } }
            .takeIf { it.isNotEmpty() }?.average()?.toInt()
        val chronicle = ReadingChronicle(
            readPerYear = readPerYear,
            avgDaysPerBook = avgDays,
            pagesReadTotal = books.sumOf { it.currentPage },
            currentlyReading = reading.size,
            avgProgressReadingPct = avgProgress
        )

        return StatsExtras(
            statusCounts = statusCounts,
            yearDecades = yearDecades,
            languages = languages,
            addedPerMonth = addedPerMonth,
            ratingHistogram = ratingHistogram,
            avgSpicePerGenre = avgSpicePerGenre,
            avgPagesPerGenre = avgPagesPerGenre,
            topMoods = topMoods,
            pacingDistribution = pacingDistribution,
            dataQuality = dq,
            chronicle = chronicle
        )
    }
}
