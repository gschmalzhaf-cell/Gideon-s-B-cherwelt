package com.gideon.buecherwelt.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.analysis.ReadingDnaSummary
import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.SeriesProgress
import com.gideon.buecherwelt.domain.analysis.SmartLibraryEngine
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.repository.BookRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class DataQuality(
    val total: Int = 0,
    val missingCover: Int = 0,
    val missingPages: Int = 0,
    val missingRating: Int = 0,
    val missingGenre: Int = 0,
    val missingDescription: Int = 0
)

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
    val extras: StatsExtras = StatsExtras()
)

class StatsViewModel(
    bookRepository: BookRepository
) : ViewModel() {

    val uiState: StateFlow<StatsUiState> = bookRepository.observeBooks()
        .map { books ->
            val profile = ReadingStatsCalculator.compute(books)
            val series = SmartLibraryEngine.analyzeSeriesProgress(books)
            val dna = SmartLibraryEngine.computeReadingDna(books, series)
            StatsUiState(
                profile = profile,
                seriesProgress = series,
                readingDna = dna,
                extras = computeExtras(books)
            )
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatsUiState())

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
            .filter { it.genre.isNotBlank() && it.pageCount != null }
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
            missingPages = books.count { it.pageCount == null },
            missingRating = books.count { it.rating == null },
            missingGenre = books.count { it.genre.isBlank() },
            missingDescription = books.count { it.description.isBlank() }
        )

        val readBooks = books.filter { it.status == ReadingStatus.READ || it.finishedAt > 0 }
        val readPerYear = readBooks
            .map { b ->
                val ts = if (b.finishedAt > 0) b.finishedAt else b.updatedAt
                java.util.Calendar.getInstance().apply { timeInMillis = ts }.get(java.util.Calendar.YEAR)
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
