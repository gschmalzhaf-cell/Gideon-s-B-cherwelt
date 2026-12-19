package com.gideon.buecherwelt.ui.screens.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.data.settings.LlmConfig
import com.gideon.buecherwelt.data.settings.SettingsRepository
import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.llm.LlmService
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.repository.BookRepository
import com.gideon.buecherwelt.domain.repository.TropeRepository
import com.gideon.buecherwelt.domain.usecase.BookEnrichmentService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryViewMode {
    GRID,
    LIST
}

enum class LibrarySortOrder(val label: String) {
    RECENT("Zuletzt"),
    TITLE("Titel A–Z"),
    AUTHOR("Autor:in"),
    RATING("Bewertung ★"),
    SERIES("Reihe & Band"),
    FIT_SCORE("Profil-Match")
}

data class LibraryUiState(
    val books: List<Book> = emptyList(),
    val profile: ReadingProfile = ReadingProfile(),
    val query: String = "",
    val genre: String? = null,
    val status: ReadingStatus? = null,
    val minRating: Int = 0,
    val trope: String? = null,
    val series: String? = null,
    val universe: String? = null,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENT,
    val viewMode: LibraryViewMode = LibraryViewMode.GRID,
    val yearlyGoal: Int = 24,
    val genres: List<String> = emptyList(),
    val tropes: List<String> = emptyList(),
    val seriesNames: List<String> = emptyList(),
    val universeNames: List<String> = emptyList(),
    val semanticQuery: String = "",
    val semanticActive: Boolean = false,
    val semanticLoading: Boolean = false,
    val semanticIds: Set<Long>? = null,
    val semanticExplanation: String? = null,
    val semanticError: String? = null,
    val llmConfigured: Boolean = false,
    val enriching: Boolean = false,
    val enrichProgress: Pair<Int, Int>? = null,
    val enrichMessage: String? = null
) {
    val readingBooks: List<Book>
        get() = books.filter { it.status == ReadingStatus.READING }

    val readCount: Int
        get() = books.count { it.status == ReadingStatus.READ }

    val readingCount: Int
        get() = books.count { it.status == ReadingStatus.READING }

    val plannedCount: Int
        get() = books.count { it.status == ReadingStatus.PLANNED }

    val booksReadThisYear: Int
        get() {
            val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            val cal = java.util.Calendar.getInstance()
            return books.count { b ->
                if (b.status != ReadingStatus.READ) return@count false
                val ts = when {
                    b.finishedAt > 0L -> b.finishedAt
                    b.updatedAt > 0L -> b.updatedAt
                    b.createdAt > 0L -> b.createdAt
                    else -> 0L
                }
                if (ts <= 0L) return@count false
                cal.timeInMillis = ts
                cal.get(java.util.Calendar.YEAR) == currentYear
            }
        }

    val hasActiveFilters: Boolean
        get() = query.isNotBlank() ||
            genre != null ||
            status != null ||
            minRating > 0 ||
            trope != null ||
            series != null ||
            universe != null ||
            semanticActive

    val filtered: List<Book>
        get() = computeFiltered(
            books = books,
            profile = profile,
            semanticActive = semanticActive,
            semanticIds = semanticIds,
            query = query,
            genre = genre,
            status = status,
            minRating = minRating,
            trope = trope,
            series = series,
            universe = universe,
            sortOrder = sortOrder
        )
}

internal fun computeFiltered(
    books: List<Book>,
    profile: ReadingProfile,
    semanticActive: Boolean,
    semanticIds: Set<Long>?,
    query: String,
    genre: String?,
    status: ReadingStatus?,
    minRating: Int,
    trope: String?,
    series: String?,
    universe: String?,
    sortOrder: LibrarySortOrder
): List<Book> {
    val ids = if (semanticActive) semanticIds else null
    // Mehrere Suchbegriffe (per Leerzeichen getrennt) werden UND-verknüpft:
    // jeder Begriff muss in mindestens einem Feld des Buchs vorkommen.
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val qIsbnAll = isbnComparable(query)
    val matched = books.filter { book ->
        val bookIsbn = isbnComparable(book.isbn ?: "")
        val matchesQuery = terms.isEmpty() ||
            (qIsbnAll.length >= 10 && bookIsbn.contains(qIsbnAll)) ||
            terms.all { term ->
                val termIsbn = isbnComparable(term)
                book.title.contains(term, ignoreCase = true) ||
                    book.subtitle.contains(term, ignoreCase = true) ||
                    book.author.contains(term, ignoreCase = true) ||
                    book.seriesName.contains(term, ignoreCase = true) ||
                    book.universeName.contains(term, ignoreCase = true) ||
                    book.genre.contains(term, ignoreCase = true) ||
                    book.subgenre.contains(term, ignoreCase = true) ||
                    book.publisher.contains(term, ignoreCase = true) ||
                    book.notes.contains(term, ignoreCase = true) ||
                    book.description.contains(term, ignoreCase = true) ||
                    book.tropes.any { it.name.contains(term, ignoreCase = true) } ||
                    (termIsbn.length >= 4 && bookIsbn.contains(termIsbn))
            }

        (ids == null || book.id in ids) &&
            matchesQuery &&
            (genre == null || book.genre == genre) &&
            (status == null || book.status == status) &&
            (minRating == 0 || (book.rating ?: 0) >= minRating) &&
            (trope == null || book.tropes.any { it.name == trope }) &&
            (series == null || book.seriesName.equals(series, ignoreCase = true)) &&
            (universe == null || book.universeName.equals(universe, ignoreCase = true))
    }

    if (semanticActive && semanticIds != null) {
        val orderMap = semanticIds.withIndex().associate { it.value to it.index }
        return matched.sortedBy { orderMap[it.id] ?: Int.MAX_VALUE }
    }

    return when (sortOrder) {
        LibrarySortOrder.RECENT -> matched.sortedByDescending { maxOf(it.updatedAt, it.createdAt, it.id) }
        LibrarySortOrder.TITLE -> matched.sortedBy { it.title.lowercase() }
        LibrarySortOrder.AUTHOR -> matched.sortedWith(
            compareBy<Book> { it.author.ifBlank { "zzz" }.lowercase() }
                .thenBy { it.seriesName.lowercase() }
                .thenBy { it.seriesIndex ?: Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
        LibrarySortOrder.RATING -> matched.sortedWith(
            compareByDescending<Book> { it.rating ?: 0 }
                .thenByDescending { it.aiFitScore ?: ReadingStatsCalculator.computeLocalFit(it, profile).first }
                .thenBy { it.title.lowercase() }
        )
        LibrarySortOrder.SERIES -> matched.sortedWith(
            compareBy<Book> {
                it.seriesName.ifBlank { it.universeName.ifBlank { "zzz" } }.lowercase()
            }
                .thenBy { it.seriesIndex ?: Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )
        LibrarySortOrder.FIT_SCORE -> matched.sortedWith(
            compareByDescending<Book> {
                it.aiFitScore ?: ReadingStatsCalculator.computeLocalFit(it, profile).first
            }.thenByDescending { it.rating ?: 0 }
        )
    }
}

class LibraryViewModel(
    private val bookRepository: BookRepository,
    tropeRepository: TropeRepository,
    private val llmService: LlmService,
    settingsRepository: SettingsRepository,
    private val bookEnrichmentService: BookEnrichmentService
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var llmConfig: LlmConfig = LlmConfig()

    init {
        viewModelScope.launch {
            settingsRepository.llmConfig.collect { config ->
                llmConfig = config
                _state.update { it.copy(llmConfigured = config.isConfigured) }
            }
        }
        viewModelScope.launch {
            bookRepository.observeBooks().collect { books ->
                val profile = ReadingStatsCalculator.compute(books)
                _state.update {
                    it.copy(
                        books = books,
                        profile = profile,
                        genres = books.map { b -> b.genre }
                            .filter { g -> g.isNotBlank() }
                            .distinct()
                            .sorted(),
                        seriesNames = books.map { b -> b.seriesName }
                            .filter { s -> s.isNotBlank() }
                            .distinct()
                            .sortedBy { s -> s.lowercase() },
                        universeNames = books.map { b -> b.universeName }
                            .filter { u -> u.isNotBlank() }
                            .distinct()
                            .sortedBy { u -> u.lowercase() }
                    )
                }
            }
        }
        viewModelScope.launch {
            tropeRepository.observeAll().collect { all ->
                _state.update {
                    val fromBooks = it.books.flatMap { b -> b.tropes.map { t -> t.name } }
                    it.copy(tropes = (fromBooks + all.map { t -> t.name }).distinct().sorted())
                }
            }
        }
        viewModelScope.launch {
            bookEnrichmentService.ensureLibraryEnrichedInBackground()
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }
    fun setGenre(genre: String?) = _state.update { it.copy(genre = genre) }
    fun setStatus(status: ReadingStatus?) = _state.update { it.copy(status = status) }
    fun setMinRating(rating: Int) = _state.update { it.copy(minRating = rating) }
    fun setTrope(trope: String?) = _state.update { it.copy(trope = trope) }
    fun setSeries(series: String?) = _state.update { it.copy(series = series) }
    fun setUniverse(universe: String?) = _state.update { it.copy(universe = universe) }
    fun setSortOrder(order: LibrarySortOrder) = _state.update { it.copy(sortOrder = order) }
    fun setViewMode(mode: LibraryViewMode) = _state.update { it.copy(viewMode = mode) }
    fun setYearlyGoal(goal: Int) = _state.update { it.copy(yearlyGoal = goal.coerceIn(1, 365)) }
    fun toggleStatusFilter(target: ReadingStatus) = _state.update {
        it.copy(status = if (it.status == target) null else target)
    }

    fun updateReadingProgress(book: Book, newPage: Int) {
        viewModelScope.launch {
            val max = book.pageCount?.takeIf { it > 0 } ?: Int.MAX_VALUE
            val clamped = newPage.coerceIn(0, max)
            if (clamped == book.currentPage) return@launch
            val now = System.currentTimeMillis()
            val reachedEnd = book.pageCount != null && book.pageCount > 0 && clamped >= book.pageCount
            val updated = book.copy(
                currentPage = clamped,
                lastReadAt = now,
                startedReadingAt = if (book.startedReadingAt == 0L) now else book.startedReadingAt,
                finishedAt = if (reachedEnd) now else book.finishedAt,
                updatedAt = now
            )
            bookRepository.update(updated, book.tropes.map { it.id }.toSet())
        }
    }

    fun markBookFinished(book: Book) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = book.copy(
                status = ReadingStatus.READ,
                currentPage = book.pageCount?.takeIf { it > 0 } ?: book.currentPage,
                startedReadingAt = if (book.startedReadingAt == 0L) now else book.startedReadingAt,
                lastReadAt = now,
                finishedAt = now,
                updatedAt = now
            )
            bookRepository.update(updated, book.tropes.map { it.id }.toSet())
        }
    }

    fun resetFilters() = _state.update {
        it.copy(
            query = "",
            genre = null,
            status = null,
            minRating = 0,
            trope = null,
            series = null,
            universe = null,
            sortOrder = LibrarySortOrder.RECENT
        )
    }

    fun resetAllIncludingSemantic() {
        resetFilters()
        clearSemantic()
    }

    fun setSemanticQuery(query: String) = _state.update { it.copy(semanticQuery = query) }

    fun refreshLibraryCoversAndDetails() {
        if (_state.value.enriching) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    enriching = true,
                    enrichProgress = 0 to it.books.size,
                    enrichMessage = "Prüfe Cover, Reihen, Universen & Buchdetails…"
                )
            }
            var lastProgressUpdate = 0L
            val summary = bookEnrichmentService.refreshAllBooks(forceCovers = true) { done, total, _ ->
                // Fortschritt gedrosselt aktualisieren, damit die UI nicht pro Buch recomponiert
                val now = System.currentTimeMillis()
                if (done == total || done % 5 == 0 || now - lastProgressUpdate > 250) {
                    lastProgressUpdate = now
                    _state.update { it.copy(enrichProgress = done to total) }
                }
            }
            val msg = buildString {
                append("${summary.total} Bücher geprüft")
                if (summary.coversUpdated > 0) append(" · ${summary.coversUpdated} Cover geladen")
                if (summary.seriesOrUniverseDetected > 0) append(" · ${summary.seriesOrUniverseDetected} Reihen/Universen erkannt")
                if (summary.detailsUpdated > 0) append(" · ${summary.detailsUpdated} Details ergänzt")
            }
            _state.update {
                it.copy(
                    enriching = false,
                    enrichProgress = null,
                    enrichMessage = msg
                )
            }
        }
    }

    fun dismissEnrichMessage() = _state.update { it.copy(enrichMessage = null) }

    fun runQuickSmartPreset(presetQuery: String) {
        _state.update { it.copy(semanticQuery = presetQuery) }
        runSemanticSearch(preferLocal = true)
    }

    fun runSemanticSearch(preferLocal: Boolean = false) {
        val query = state.value.semanticQuery.trim()
        if (query.isEmpty()) return
        viewModelScope.launch {
            _state.update {
                it.copy(semanticLoading = true, semanticError = null, semanticActive = false)
            }
            val books = bookRepository.getAllBooks()
            val profile = state.value.profile

            if (!preferLocal && llmConfig.isConfigured) {
                val llmResult = llmService.semanticSearch(llmConfig, query, books)
                if (llmResult != null) {
                    _state.update {
                        it.copy(
                            semanticLoading = false,
                            semanticActive = true,
                            semanticIds = llmResult.ids.toSet(),
                            semanticExplanation = llmResult.explanation.ifBlank { null },
                            semanticError = null
                        )
                    }
                    return@launch
                }
            }

            // 100 % Offline Smart-Suche (direkt oder als automatischer Fallback)
            val local = com.gideon.buecherwelt.domain.analysis.SmartLibraryEngine.localSmartSearch(
                query = query,
                books = books,
                profile = profile
            )
            val prefix = if (!preferLocal && llmConfig.isConfigured) "Lokal (Offline-Fallback): " else ""
            _state.update {
                it.copy(
                    semanticLoading = false,
                    semanticActive = true,
                    semanticIds = local.bookIds.toSet(),
                    semanticExplanation = prefix + local.explanation,
                    semanticError = null
                )
            }
        }
    }

    fun clearSemantic() = _state.update {
        it.copy(
            semanticQuery = "",
            semanticActive = false,
            semanticLoading = false,
            semanticIds = null,
            semanticExplanation = null,
            semanticError = null
        )
    }
}

private fun isbnComparable(s: String): String =
    s.uppercase().filter { it != '-' && !it.isWhitespace() }


