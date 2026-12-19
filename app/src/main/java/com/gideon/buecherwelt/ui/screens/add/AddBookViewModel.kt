package com.gideon.buecherwelt.ui.screens.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.data.network.BookMetadata
import com.gideon.buecherwelt.data.network.BookMetadataFetcher
import com.gideon.buecherwelt.data.network.CoverCache
import com.gideon.buecherwelt.data.network.FetchResult
import com.gideon.buecherwelt.data.network.GenreNormalizer
import com.gideon.buecherwelt.data.network.MetadataFusion
import com.gideon.buecherwelt.data.network.SearchListResult
import com.gideon.buecherwelt.data.network.WebBookResearch
import com.gideon.buecherwelt.data.settings.LlmConfig
import com.gideon.buecherwelt.data.settings.SettingsRepository
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector
import com.gideon.buecherwelt.domain.llm.BookAttributeInference
import com.gideon.buecherwelt.domain.llm.CoverIdentifier
import com.gideon.buecherwelt.domain.llm.LlmService
import com.gideon.buecherwelt.domain.llm.TropeSuggestion
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import com.gideon.buecherwelt.domain.repository.BookRepository
import com.gideon.buecherwelt.domain.repository.TropeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FormInit(
    val isbn: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val author: String = "",
    val publisher: String = "",
    val publishedYear: Int? = null,
    val pageCount: Int? = null,
    val language: String = "",
    val description: String = "",
    val genre: String = "",
    val subgenre: String = "",
    val spice: Int = 0,
    val rating: Int? = null,
    val status: ReadingStatus = ReadingStatus.PLANNED,
    val notes: String = "",
    val seriesName: String = "",
    val seriesIndex: Int? = null,
    val universeName: String = "",
    val tropes: Set<String> = emptySet(),
    val coverUrl: String? = null,
    val coverPath: String? = null
)

data class BookForm(
    val title: String,
    val subtitle: String = "",
    val author: String,
    val publisher: String,
    val publishedYear: Int?,
    val pageCount: Int? = null,
    val language: String = "",
    val description: String,
    val genre: String,
    val subgenre: String,
    val spice: Int,
    val rating: Int?,
    val status: ReadingStatus,
    val notes: String,
    val seriesName: String,
    val seriesIndex: Int?,
    val universeName: String = "",
    val selectedTropes: Set<String>
)

sealed interface SaveResult {
    data class Saved(val bookId: Long) : SaveResult
    data class Duplicate(val existing: Book) : SaveResult
    data class Error(val message: String) : SaveResult
}

data class AddBookUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val statusInfo: String? = null,
    val formInit: FormInit? = null,
    val searchResults: List<BookMetadata> = emptyList(),
    val searchResultsEmpty: Boolean = false,
    val aiCompletionLoading: Boolean = false,
    val researchSources: List<String> = emptyList(),
    val researchUpdatedFields: List<String> = emptyList(),
    val allTropes: List<Trope> = emptyList(),
    val suggestions: TropeSuggestion? = null,
    val suggestionLoading: Boolean = false,
    val llmConfigured: Boolean = false,
    val saving: Boolean = false,
    val editBookId: Long? = null,
    val seriesNames: List<String> = emptyList(),
    val universeNames: List<String> = emptyList()
)

class AddBookViewModel(
    private val bookRepository: BookRepository,
    private val tropeRepository: TropeRepository,
    private val metadataFetcher: BookMetadataFetcher,
    private val coverCache: CoverCache,
    settingsRepository: SettingsRepository,
    private val llmService: LlmService,
    private val coverIdentifier: CoverIdentifier,
    private val editBookId: Long?,
    private val webBookResearch: WebBookResearch? = null
) : ViewModel() {

    private val _state = MutableStateFlow(AddBookUiState(editBookId = editBookId))
    val state: StateFlow<AddBookUiState> = _state.asStateFlow()

    private var llmConfig: LlmConfig = LlmConfig()

    init {
        viewModelScope.launch {
            settingsRepository.llmConfig.collect { config ->
                llmConfig = config
                _state.update { it.copy(llmConfigured = config.isConfigured) }
            }
        }
        viewModelScope.launch {
            tropeRepository.observeAll().collect { tropes ->
                _state.update { it.copy(allTropes = tropes) }
            }
        }
        viewModelScope.launch {
            bookRepository.observeSeriesNames().collect { names ->
                _state.update { it.copy(seriesNames = names) }
            }
        }
        viewModelScope.launch {
            bookRepository.observeUniverseNames().collect { names ->
                _state.update { it.copy(universeNames = names) }
            }
        }
        if (editBookId != null) {
            viewModelScope.launch { loadForEdit(editBookId) }
        }
    }

    private suspend fun loadForEdit(id: Long) {
        val book = bookRepository.getBook(id) ?: return
        _state.update {
            it.copy(
                formInit = FormInit(
                    isbn = book.isbn,
                    title = book.title,
                    subtitle = book.subtitle,
                    author = book.author,
                    publisher = book.publisher,
                    publishedYear = book.publishedYear,
                    pageCount = book.pageCount,
                    language = book.language,
                    description = book.description,
                    genre = book.genre,
                    subgenre = book.subgenre,
                    spice = book.spiceLevel ?: 0,
                    rating = book.rating,
                    status = book.status,
                    notes = book.notes,
                    seriesName = book.seriesName,
                    seriesIndex = book.seriesIndex,
                    universeName = book.universeName,
                    tropes = book.tropes.map { t -> t.name }.toSet(),
                    coverUrl = book.coverUrl,
                    coverPath = book.coverPath
                )
            )
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
    fun dismissStatusInfo() = _state.update {
        it.copy(statusInfo = null, researchSources = emptyList(), researchUpdatedFields = emptyList())
    }
    fun clearSearchResults() = _state.update { it.copy(searchResults = emptyList(), searchResultsEmpty = false) }

    fun onIsbnSubmitted(rawIsbn: String) {
        if (rawIsbn.isBlank()) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    error = null,
                    statusInfo = "Recherchiere ISBN über DNB, Google Books, Open Library & Apple Books…",
                    suggestions = null,
                    searchResults = emptyList(),
                    searchResultsEmpty = false,
                    researchSources = emptyList(),
                    researchUpdatedFields = emptyList()
                )
            }
            val kinds = BookMetadataFetcher.classifyIdentifier(rawIsbn)
            val isAsin = kinds.any { it.first == BookMetadataFetcher.Companion.IdentifierKind.ASIN }
            when (val result = metadataFetcher.fetchByIsbn(rawIsbn)) {
                is FetchResult.Success -> applyMetadata(result.metadata, rawIsbn)
                is FetchResult.NotFound -> {
                    if (llmConfig.isConfigured) {
                        val aiResolved = runAiCompletionInternal(identifier = rawIsbn.trim())
                        if (aiResolved) return@launch
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            statusInfo = null,
                            error = if (isAsin) {
                                "Zu dieser ASIN wurden keine Katalogdaten gefunden (Open Library id_amazon, Amazon-Produktseite, Audnex & Google Books geprüft). Tipp: Nutze die Titel-Suche oder fülle Titel + Autor:in aus."
                            } else {
                                "Zu dieser ISBN wurden keine Daten gefunden (DNB, Google Books, Open Library, Apple Books & Goodreads geprüft). Tipp: Prüfe die Ziffern, nutze die Titel-Suche oder lege das Buch unten manuell an."
                            }
                        )
                    }
                }
                is FetchResult.NoNetwork -> _state.update {
                    it.copy(
                        loading = false,
                        statusInfo = null,
                        error = "Keine Netzwerkverbindung. Manuelle Erfassung ist trotzdem möglich."
                    )
                }
                is FetchResult.Error -> _state.update {
                    it.copy(loading = false, statusInfo = null, error = result.message)
                }
            }
        }
    }

    fun searchByTitle(titleQuery: String, authorQuery: String = "") {
        if (titleQuery.isBlank()) return
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    error = null,
                    statusInfo = "Suche in DNB, Google Books, Open Library, Apple Books & Goodreads…",
                    searchResults = emptyList(),
                    searchResultsEmpty = false
                )
            }
            when (val res = metadataFetcher.searchByTitle(titleQuery, authorQuery)) {
                is SearchListResult.Success -> _state.update {
                    it.copy(loading = false, statusInfo = null, searchResults = res.items, searchResultsEmpty = false)
                }
                is SearchListResult.Empty -> _state.update {
                    it.copy(loading = false, statusInfo = null, searchResults = emptyList(), searchResultsEmpty = true)
                }
                is SearchListResult.NoNetwork -> _state.update {
                    it.copy(loading = false, statusInfo = null, error = "Keine Netzwerkverbindung für die Titelsuche.")
                }
                is SearchListResult.Error -> _state.update {
                    it.copy(loading = false, statusInfo = null, error = res.message)
                }
            }
        }
    }

    fun selectSearchResult(meta: BookMetadata) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    error = null,
                    statusInfo = "Vertiefe Buchdetails über DNB, Open Library Works & Wikidata…",
                    searchResults = emptyList(),
                    searchResultsEmpty = false
                )
            }
            val deep = metadataFetcher.deepResearch(
                isbn = meta.isbn,
                title = meta.title,
                author = meta.author
            )
            val merged = if (deep != null) {
                MetadataFusion.fuse(
                    candidates = listOf(meta, deep),
                    targetTitle = meta.title,
                    targetAuthor = meta.author,
                    targetIsbn = meta.isbn
                ) ?: meta
            } else meta
            applyMetadata(merged, merged.isbn)
        }
    }

    /**
     * Tiefenrecherche für das aktuelle Formular – funktioniert AUCH OHNE LLM-API-Key!
     * Kombiniert Multi-Source-Katalogrecherche (DNB, Google Books, Open Library Works, Apple Books,
     * Wikidata/Wikipedia + Web JSON-LD), deterministische Buch-Intelligenz (Genre, Subgenre, 72 Tropes,
     * Reihe, Band, Universum, Spice) und – sofern konfiguriert – faktenbasierte KI-Synthese.
     * Überschreibt keine bereits manuell ausgefüllten Felder.
     */
    fun deepResearchCurrentForm(
        identifier: String = "",
        title: String = "",
        subtitle: String = "",
        author: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        language: String = "",
        description: String = "",
        genre: String = "",
        subgenre: String = "",
        seriesName: String = "",
        seriesIndex: Int? = null,
        universeName: String = "",
        spice: Int = 0,
        selectedTropes: Set<String> = emptySet(),
        coverUrl: String? = null,
        coverPath: String? = null
    ) {
        if (identifier.isBlank() && title.isBlank()) {
            _state.update { it.copy(error = "Bitte mindestens einen Buchtitel oder eine Kennung (ISBN/ASIN) eingeben.") }
            return
        }
        viewModelScope.launch {
            runDeepResearchInternal(
                identifier = identifier,
                title = title,
                subtitle = subtitle,
                author = author,
                publisher = publisher,
                publishedYear = publishedYear,
                pageCount = pageCount,
                language = language,
                description = description,
                genre = genre,
                subgenre = subgenre,
                seriesName = seriesName,
                seriesIndex = seriesIndex,
                universeName = universeName,
                spice = spice,
                selectedTropes = selectedTropes,
                coverUrl = coverUrl,
                coverPath = coverPath,
                useLlmIfConfigured = true
            )
        }
    }

    fun completeWithAi(
        identifier: String = "",
        title: String = "",
        subtitle: String = "",
        author: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        language: String = "",
        description: String = "",
        genre: String = "",
        subgenre: String = "",
        seriesName: String = "",
        seriesIndex: Int? = null,
        universeName: String = "",
        spice: Int = 0,
        selectedTropes: Set<String> = emptySet(),
        coverUrl: String? = null,
        coverPath: String? = null
    ) {
        if (!llmConfig.isConfigured) {
            _state.update { it.copy(error = "Für die KI-Vervollständigung bitte zuerst einen LLM-API-Key in den Einstellungen hinterlegen.") }
            return
        }
        if (identifier.isBlank() && title.isBlank()) {
            _state.update { it.copy(error = "Bitte mindestens einen Buchtitel oder eine Kennung (ISBN/ASIN) eingeben.") }
            return
        }
        viewModelScope.launch {
            runAiCompletionInternal(
                identifier = identifier,
                title = title,
                subtitle = subtitle,
                author = author,
                publisher = publisher,
                publishedYear = publishedYear,
                pageCount = pageCount,
                language = language,
                description = description,
                genre = genre,
                subgenre = subgenre,
                seriesName = seriesName,
                seriesIndex = seriesIndex,
                universeName = universeName,
                spice = spice,
                selectedTropes = selectedTropes,
                coverUrl = coverUrl,
                coverPath = coverPath
            )
        }
    }

    private suspend fun runDeepResearchInternal(
        identifier: String = "",
        title: String = "",
        subtitle: String = "",
        author: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        language: String = "",
        description: String = "",
        genre: String = "",
        subgenre: String = "",
        seriesName: String = "",
        seriesIndex: Int? = null,
        universeName: String = "",
        spice: Int = 0,
        selectedTropes: Set<String> = emptySet(),
        coverUrl: String? = null,
        coverPath: String? = null,
        useLlmIfConfigured: Boolean = true
    ): Boolean {
        _state.update {
            it.copy(
                aiCompletionLoading = true,
                error = null,
                statusInfo = "Durchsuche DNB, Google Books, Open Library, Apple Books & Wikidata…",
                researchSources = emptyList(),
                researchUpdatedFields = emptyList()
            )
        }

        val cleanIsbn = BookMetadataFetcher.normalizeIsbn(identifier) ?: _state.value.formInit?.isbn
        val sourcesUsed = LinkedHashSet<String>()

        // 1. Multi-Source-Katalogrecherche zuerst (reale Fakten statt Blindflug!)
        var onlineMeta: BookMetadata? = metadataFetcher.deepResearch(
            isbn = cleanIsbn,
            title = title.trim(),
            author = author.trim()
        ) { phase ->
            _state.update { it.copy(statusInfo = phase) }
        }
        if (onlineMeta == null && identifier.isNotBlank()) {
            when (val r = metadataFetcher.fetchByIdentifier(identifier.trim())) {
                is FetchResult.Success -> onlineMeta = r.metadata
                else -> Unit
            }
        }
        onlineMeta?.sources?.forEach { sourcesUsed += it }

        // 2. Web JSON-LD Fallback falls wichtige Felder noch fehlen
        if ((onlineMeta == null || onlineMeta.description.length < 60 || onlineMeta.pageCount == null) &&
            webBookResearch != null && title.isNotBlank()
        ) {
            _state.update { it.copy(statusInfo = "Prüfe Verlags- & Buchhandelsdaten…") }
            val webMeta = try {
                webBookResearch.researchMissingFields(title.trim(), author.trim(), cleanIsbn)
            } catch (_: Exception) {
                null
            }
            if (webMeta != null) {
                sourcesUsed += "Web"
                onlineMeta = if (onlineMeta == null) webMeta else MetadataFusion.fuse(
                    candidates = listOf(onlineMeta, webMeta),
                    targetTitle = title.trim(),
                    targetAuthor = author.trim(),
                    targetIsbn = cleanIsbn
                ) ?: onlineMeta
            }
        }

        // 3. Deterministische lokale Intelligenz auf Katalog- + Eingabedaten
        val interimTitle = title.ifBlank { onlineMeta?.title.orEmpty() }
        val interimSubtitle = subtitle.ifBlank { onlineMeta?.subtitle.orEmpty() }
        val interimAuthor = author.ifBlank { onlineMeta?.author.orEmpty() }
        val interimDesc = description.ifBlank { onlineMeta?.description.orEmpty() }
        val seriesHints = buildList {
            onlineMeta?.seriesNameHint?.takeIf { it.isNotBlank() }?.let { s ->
                add(onlineMeta?.seriesIndexHint?.let { "$s #$it" } ?: s)
            }
            addAll(onlineMeta?.seriesHints.orEmpty())
        }.distinct()

        val inferred = BookAttributeInference.analyze(
            title = interimTitle,
            subtitle = interimSubtitle,
            author = interimAuthor,
            description = interimDesc,
            categories = (listOfNotNull(genre.takeIf { it.isNotBlank() }, subgenre.takeIf { it.isNotBlank() }) + onlineMeta?.categories.orEmpty()).distinct(),
            subjects = onlineMeta?.subjects.orEmpty(),
            seriesHints = seriesHints,
            catalog = _state.value.allTropes,
            existingSeries = _state.value.seriesNames,
            existingUniverses = _state.value.universeNames
        )

        // 4. Optionale faktenbasierte KI-Synthese
        var completion: com.gideon.buecherwelt.domain.llm.AiBookCompletion? = null
        if (useLlmIfConfigured && llmConfig.isConfigured) {
            _state.update { it.copy(statusInfo = "KI wertet Katalogdaten aus & ergänzt fehlende Punkte…") }
            val needsGermanDesc = interimDesc.length < 60 || !MetadataFusion.isLikelyGerman(interimDesc)
            completion = llmService.groundedDeepResearch(
                config = llmConfig,
                title = interimTitle.ifBlank { title.trim() },
                subtitle = interimSubtitle,
                author = interimAuthor,
                isbn = cleanIsbn ?: onlineMeta?.isbn.orEmpty(),
                publisher = publisher.ifBlank { onlineMeta?.publisher.orEmpty() },
                publishedYear = publishedYear ?: onlineMeta?.publishedYear,
                pageCount = pageCount ?: onlineMeta?.pageCount,
                language = language.ifBlank { onlineMeta?.language.orEmpty() },
                existingDescription = interimDesc,
                existingGenre = genre.ifBlank { inferred.genre },
                existingSubgenre = subgenre.ifBlank { inferred.subgenre },
                existingSeriesName = seriesName.ifBlank { inferred.seriesName },
                existingSeriesIndex = seriesIndex ?: inferred.seriesIndex,
                existingUniverseName = universeName.ifBlank { inferred.universeName },
                catalogMetadata = onlineMeta,
                needsGermanDescription = needsGermanDesc
            )
            if (completion != null && completion.found) {
                sourcesUsed += "KI"
            } else {
                completion = null
            }
        }

        if (onlineMeta == null && completion == null && inferred.tropes.isEmpty() && inferred.genre.isBlank() && inferred.seriesName.isBlank()) {
            _state.update {
                it.copy(
                    loading = false,
                    aiCompletionLoading = false,
                    statusInfo = null,
                    error = "Keine weiteren Buchdaten in den Katalogen gefunden. Prüfe Titel/Autor:in oder ergänze die Felder manuell."
                )
            }
            return false
        }

        val finalTitle = title.ifBlank { onlineMeta?.title.orEmpty() }.ifBlank { completion?.title.orEmpty() }
        val finalSubtitle = subtitle.ifBlank { onlineMeta?.subtitle.orEmpty() }.ifBlank { completion?.subtitle.orEmpty() }
        val finalAuthor = author.ifBlank { onlineMeta?.author.orEmpty() }.ifBlank { completion?.author.orEmpty() }
        val finalIsbn = cleanIsbn
            ?: onlineMeta?.isbn
            ?: completion?.isbn?.let { BookMetadataFetcher.normalizeIsbn(it) }
        val finalPublisher = publisher.ifBlank { onlineMeta?.publisher.orEmpty() }.ifBlank { completion?.publisher.orEmpty() }
        val finalYear = publishedYear ?: onlineMeta?.publishedYear ?: completion?.publishedYear
        val finalPages = pageCount ?: onlineMeta?.pageCount ?: completion?.pageCount
        val finalLang = language.ifBlank { onlineMeta?.language.orEmpty() }.ifBlank { completion?.language.orEmpty() }

        val finalDesc = when {
            description.isNotBlank() -> description
            completion != null && completion.description.length >= 60 && !MetadataFusion.isLikelyGerman(onlineMeta?.description.orEmpty()) ->
                completion.description
            !onlineMeta?.description.isNullOrBlank() -> onlineMeta!!.description
            else -> completion?.description.orEmpty()
        }

        val finalGenre = if (!GenreNormalizer.isRawOrGenericGenre(genre)) {
            genre
        } else {
            inferred.genre.ifBlank { completion?.genre.orEmpty() }.ifBlank { onlineMeta?.categories?.firstOrNull().orEmpty() }.ifBlank { genre }
        }
        val finalSubgenre = subgenre.ifBlank {
            inferred.subgenre.ifBlank { completion?.subgenre.orEmpty() }
                .ifBlank { onlineMeta?.categories?.getOrNull(1).orEmpty() }
                .takeIf { !it.equals(finalGenre, ignoreCase = true) }.orEmpty()
        }

        val finalSeries = seriesName.ifBlank { inferred.seriesName }.ifBlank { onlineMeta?.seriesNameHint.orEmpty() }.ifBlank { completion?.seriesName.orEmpty() }
        val finalSeriesIdx = seriesIndex ?: inferred.seriesIndex ?: onlineMeta?.seriesIndexHint ?: completion?.seriesIndex
        val finalUniverse = universeName.ifBlank { inferred.universeName }.ifBlank { onlineMeta?.universeHint.orEmpty() }.ifBlank { completion?.universeName.orEmpty() }
        val finalSpice = if (spice > 0) spice else (completion?.spice ?: inferred.spice ?: 0)

        val discoveredTropes = (completion?.tropes.orEmpty() + inferred.tropes).filter { it.isNotBlank() }.distinct().take(7)
        val finalTropes = (selectedTropes + discoveredTropes).toSet()

        val finalCoverUrl = coverUrl ?: onlineMeta?.coverUrl
        val finalCoverPath = coverPath ?: coverCache.downloadWithFallback(
            primaryUrl = finalCoverUrl,
            isbn = finalIsbn,
            key = CoverCache.keyFor(finalIsbn, finalTitle, finalAuthor),
            forceRefresh = false
        )

        val updatedFields = buildList {
            if (finalIsbn != null && cleanIsbn == null) add("ISBN")
            if (finalSubtitle.isNotBlank() && subtitle.isBlank()) add("Untertitel")
            if (finalAuthor.isNotBlank() && author.isBlank()) add("Autor:in")
            if (finalPublisher.isNotBlank() && publisher.isBlank()) add("Verlag")
            if (finalYear != null && publishedYear == null) add("Jahr")
            if (finalPages != null && pageCount == null) add("Seitenzahl")
            if (finalGenre.isNotBlank() && finalGenre != genre) add("Genre")
            if (finalSubgenre.isNotBlank() && subgenre.isBlank()) add("Subgenre")
            if (finalSeries.isNotBlank() && seriesName.isBlank()) add("Buchreihe")
            if (finalSeriesIdx != null && seriesIndex == null) add("Band")
            if (finalUniverse.isNotBlank() && universeName.isBlank()) add("Universum")
            if (finalDesc.isNotBlank() && description.isBlank()) add("Klappentext")
            val addedTropes = (finalTropes - selectedTropes).size
            if (addedTropes > 0) add("$addedTropes Tropes")
            if (finalCoverPath != null && coverPath == null) add("Cover")
        }

        val sourcesList = sourcesUsed.toList()
        val infoMsg = when {
            updatedFields.isNotEmpty() && sourcesList.isNotEmpty() ->
                "Recherchiert via ${sourcesList.joinToString(", ")} · Ergänzt: ${updatedFields.joinToString(", ")}"
            updatedFields.isNotEmpty() ->
                "Ergänzt: ${updatedFields.joinToString(", ")}"
            sourcesList.isNotEmpty() ->
                "Geprüft via ${sourcesList.joinToString(", ")} – alle gefundenen Felder waren bereits ausgefüllt."
            else ->
                "Lokale Buch-Intelligenz ausgeführt."
        }

        _state.update {
            it.copy(
                loading = false,
                aiCompletionLoading = false,
                searchResults = emptyList(),
                searchResultsEmpty = false,
                statusInfo = infoMsg,
                researchSources = sourcesList,
                researchUpdatedFields = updatedFields,
                suggestions = TropeSuggestion(
                    tropes = discoveredTropes,
                    genres = listOfNotNull(finalGenre.takeIf { g -> g.isNotBlank() }, finalSubgenre.takeIf { g -> g.isNotBlank() }),
                    spice = finalSpice,
                    seriesName = finalSeries,
                    seriesIndex = finalSeriesIdx,
                    universeName = finalUniverse
                ),
                formInit = FormInit(
                    isbn = finalIsbn,
                    title = finalTitle,
                    subtitle = finalSubtitle,
                    author = finalAuthor,
                    publisher = finalPublisher,
                    publishedYear = finalYear,
                    pageCount = finalPages,
                    language = finalLang,
                    description = finalDesc,
                    genre = finalGenre,
                    subgenre = finalSubgenre,
                    spice = finalSpice,
                    rating = _state.value.formInit?.rating,
                    status = _state.value.formInit?.status ?: ReadingStatus.PLANNED,
                    notes = _state.value.formInit?.notes.orEmpty(),
                    seriesName = finalSeries,
                    seriesIndex = finalSeriesIdx,
                    universeName = finalUniverse,
                    tropes = finalTropes,
                    coverUrl = finalCoverUrl,
                    coverPath = finalCoverPath
                )
            )
        }
        return true
    }

    private suspend fun runAiCompletionInternal(
        identifier: String = "",
        title: String = "",
        subtitle: String = "",
        author: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        language: String = "",
        description: String = "",
        genre: String = "",
        subgenre: String = "",
        seriesName: String = "",
        seriesIndex: Int? = null,
        universeName: String = "",
        spice: Int = 0,
        selectedTropes: Set<String> = emptySet(),
        coverUrl: String? = null,
        coverPath: String? = null
    ): Boolean = runDeepResearchInternal(
        identifier = identifier,
        title = title,
        subtitle = subtitle,
        author = author,
        publisher = publisher,
        publishedYear = publishedYear,
        pageCount = pageCount,
        language = language,
        description = description,
        genre = genre,
        subgenre = subgenre,
        seriesName = seriesName,
        seriesIndex = seriesIndex,
        universeName = universeName,
        spice = spice,
        selectedTropes = selectedTropes,
        coverUrl = coverUrl,
        coverPath = coverPath,
        useLlmIfConfigured = true
    )

    fun onCoverImageFailed() {
        _state.update { it.copy(loading = false, error = "Bild konnte nicht geladen werden.") }
    }

    fun onCoverImage(path: String) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    error = null,
                    suggestions = null,
                    statusInfo = "Cover wird analysiert…"
                )
            }
            when (val result = coverIdentifier.identify(path, llmConfig) { phase ->
                _state.update { it.copy(statusInfo = phase) }
            }) {
                is FetchResult.Success -> applyMetadata(result.metadata, result.metadata.isbn)
                is FetchResult.NotFound -> _state.update {
                    it.copy(
                        loading = false,
                        statusInfo = null,
                        error = "Buch auf dem Cover nicht erkannt (KI/OCR + Kataloge + Websuche). Bitte manuell ausfüllen."
                    )
                }
                is FetchResult.NoNetwork -> _state.update {
                    it.copy(loading = false, statusInfo = null, error = "Keine Netzwerkverbindung. Manuelle Erfassung ist trotzdem möglich.")
                }
                is FetchResult.Error -> _state.update {
                    it.copy(loading = false, statusInfo = null, error = result.message)
                }
            }
        }
    }

    private suspend fun applyMetadata(meta: BookMetadata, rawIsbn: String?) {
        val effectiveIsbn = meta.isbn ?: rawIsbn?.let { r -> BookMetadataFetcher.normalizeIsbn(r) }
        val coverPath = coverCache.downloadWithFallback(
            primaryUrl = meta.coverUrl,
            isbn = effectiveIsbn,
            key = CoverCache.keyFor(effectiveIsbn, meta.title, meta.author),
            forceRefresh = true
        )
        val seriesHints = buildList {
            if (meta.seriesNameHint.isNotBlank()) {
                add(meta.seriesIndexHint?.let { "${meta.seriesNameHint} #$it" } ?: meta.seriesNameHint)
            }
            addAll(meta.seriesHints)
        }.distinct()

        val inferred = BookAttributeInference.analyze(
            title = meta.title,
            subtitle = meta.subtitle,
            author = meta.author,
            description = meta.description,
            categories = meta.categories,
            subjects = meta.subjects,
            seriesHints = seriesHints,
            catalog = _state.value.allTropes,
            existingSeries = _state.value.seriesNames,
            existingUniverses = _state.value.universeNames
        )
        val fallbackLocal = ReadingStatsCalculator.inferBookIntelligence(
            title = "${meta.title} ${meta.subtitle}".trim(),
            description = "${meta.description} ${meta.author} ${inferred.seriesName} ${inferred.universeName}",
            categories = meta.categories,
            catalog = _state.value.allTropes
        )
        val allTropes = (inferred.tropes + fallbackLocal.tropes).distinct().take(6)
        val resolvedGenre = inferred.genre.ifBlank { meta.categories.firstOrNull().orEmpty() }
            .ifBlank { fallbackLocal.genres.firstOrNull().orEmpty() }
        val resolvedSubgenre = inferred.subgenre.ifBlank { meta.categories.getOrNull(1).orEmpty() }
            .ifBlank { fallbackLocal.genres.getOrNull(1).orEmpty() }
            .takeIf { !it.equals(resolvedGenre, ignoreCase = true) }.orEmpty()
        val resolvedSeries = inferred.seriesName.ifBlank { meta.seriesNameHint }
        val resolvedIndex = inferred.seriesIndex ?: meta.seriesIndexHint
        val resolvedUniverse = inferred.universeName.ifBlank { meta.universeHint }
        val resolvedSpice = inferred.spice ?: fallbackLocal.spice ?: 0

        val localSuggestions = TropeSuggestion(
            tropes = allTropes,
            genres = listOfNotNull(resolvedGenre.takeIf { it.isNotBlank() }, resolvedSubgenre.takeIf { it.isNotBlank() }),
            spice = resolvedSpice,
            seriesName = resolvedSeries,
            seriesIndex = resolvedIndex,
            universeName = resolvedUniverse
        )

        val statusSummary = if (meta.sources.isNotEmpty()) {
            "Recherchiert via ${meta.sources.joinToString(", ")}"
        } else null

        _state.update {
            it.copy(
                loading = false,
                statusInfo = statusSummary,
                researchSources = meta.sources,
                researchUpdatedFields = emptyList(),
                suggestions = if (
                    localSuggestions.tropes.isNotEmpty() ||
                    localSuggestions.genres.isNotEmpty() ||
                    (localSuggestions.spice ?: 0) > 0
                ) localSuggestions else null,
                formInit = FormInit(
                    isbn = effectiveIsbn,
                    title = meta.title,
                    subtitle = meta.subtitle,
                    author = meta.author,
                    publisher = meta.publisher,
                    publishedYear = meta.publishedYear,
                    pageCount = meta.pageCount,
                    language = meta.language,
                    description = meta.description,
                    genre = resolvedGenre,
                    subgenre = resolvedSubgenre,
                    spice = resolvedSpice,
                    seriesName = resolvedSeries,
                    seriesIndex = resolvedIndex,
                    universeName = resolvedUniverse,
                    tropes = allTropes.take(5).toSet(),
                    coverUrl = meta.coverUrl,
                    coverPath = coverPath
                )
            )
        }
    }

    fun suggestTropes(
        currentTitle: String? = null,
        currentSubtitle: String? = null,
        currentAuthor: String? = null,
        currentDescription: String? = null,
        currentGenre: String? = null,
        currentSubgenre: String? = null
    ) {
        val form = _state.value.formInit
        val title = currentTitle ?: form?.title.orEmpty()
        val subtitle = currentSubtitle ?: form?.subtitle.orEmpty()
        val author = currentAuthor ?: form?.author.orEmpty()
        val description = currentDescription ?: form?.description.orEmpty()
        val categories = listOfNotNull(
            (currentGenre ?: form?.genre)?.takeIf { it.isNotBlank() },
            (currentSubgenre ?: form?.subgenre)?.takeIf { it.isNotBlank() }
        )

        val inferred = BookAttributeInference.analyze(
            title = title,
            subtitle = subtitle,
            author = author,
            description = description,
            categories = categories,
            catalog = _state.value.allTropes,
            existingSeries = _state.value.seriesNames,
            existingUniverses = _state.value.universeNames
        )
        val localFallback = TropeSuggestion(
            tropes = inferred.tropes,
            genres = inferred.genres,
            spice = inferred.spice,
            seriesName = inferred.seriesName,
            seriesIndex = inferred.seriesIndex,
            universeName = inferred.universeName
        )

        if (!llmConfig.isConfigured) {
            _state.update {
                it.copy(
                    suggestions = localFallback,
                    error = if (localFallback.tropes.isEmpty() && localFallback.genres.isEmpty()) {
                        "Für mehr Vorschläge Klappentext eingeben, oben „Weitere Punkte recherchieren“ tippen oder einen LLM-Key hinterlegen."
                    } else null
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(suggestionLoading = true, error = null) }
            val suggestion = llmService.suggestTropes(
                config = llmConfig,
                title = "$title $subtitle".trim(),
                author = author,
                description = description,
                categories = categories
            )?.let { llmSug ->
                llmSug.copy(
                    tropes = (llmSug.tropes + localFallback.tropes).distinct().take(8),
                    seriesName = llmSug.seriesName.ifBlank { inferred.seriesName },
                    seriesIndex = llmSug.seriesIndex ?: inferred.seriesIndex,
                    universeName = llmSug.universeName.ifBlank { inferred.universeName }
                )
            }
            _state.update {
                it.copy(
                    suggestionLoading = false,
                    suggestions = suggestion ?: localFallback,
                    error = if (suggestion == null) {
                        "LLM-Abfrage nicht erreichbar – intelligente lokale Analyse aus den Buchdaten angezeigt."
                    } else it.error
                )
            }
        }
    }

    fun save(
        form: BookForm,
        isbn: String?,
        coverUrl: String?,
        coverPath: String?,
        onResult: (SaveResult) -> Unit
    ) {
        if (form.title.isBlank()) {
            onResult(SaveResult.Error("Bitte mindestens einen Titel angeben."))
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val now = System.currentTimeMillis()
            val autoSU = if (form.seriesName.isBlank() || form.seriesIndex == null || form.universeName.isBlank()) {
                SeriesUniverseDetector.detect(
                    title = form.title,
                    subtitle = form.subtitle,
                    author = form.author,
                    description = form.description,
                    existingSeries = _state.value.seriesNames,
                    existingUniverses = _state.value.universeNames
                )
            } else null

            val incoming = Book(
                id = _state.value.editBookId ?: 0L,
                isbn = isbn?.ifBlank { null },
                title = form.title.trim(),
                subtitle = form.subtitle.trim(),
                author = form.author.trim(),
                publisher = form.publisher.trim(),
                publishedYear = form.publishedYear,
                pageCount = form.pageCount,
                language = form.language.trim(),
                description = form.description.trim(),
                coverUrl = coverUrl,
                coverPath = coverPath,
                genre = form.genre.trim(),
                subgenre = form.subgenre.trim(),
                spiceLevel = form.spice,
                rating = form.rating,
                status = form.status,
                notes = form.notes.trim(),
                seriesName = form.seriesName.trim().ifBlank { autoSU?.seriesName.orEmpty() },
                seriesIndex = form.seriesIndex ?: autoSU?.seriesIndex,
                universeName = form.universeName.trim().ifBlank { autoSU?.universeName.orEmpty() },
                tropes = emptyList(),
                createdAt = now,
                updatedAt = now
            )
            val tropeIds = tropeRepository.resolveIds(form.selectedTropes)
            if (_state.value.editBookId != null) {
                val existing = bookRepository.getBook(_state.value.editBookId!!)
                val preserved = existing?.let {
                    incoming.copy(
                        aiSummary = it.aiSummary,
                        aiFitScore = it.aiFitScore,
                        aiFitReason = it.aiFitReason,
                        aiInsightsAt = it.aiInsightsAt
                    )
                } ?: incoming
                bookRepository.update(preserved, tropeIds)
                _state.update { it.copy(saving = false) }
                onResult(SaveResult.Saved(_state.value.editBookId!!))
                return@launch
            }
            val duplicate = bookRepository.findDuplicate(incoming.title, incoming.author, incoming.isbn)
            if (duplicate != null) {
                _state.update { it.copy(saving = false) }
                onResult(SaveResult.Duplicate(duplicate))
                return@launch
            }
            val id = bookRepository.insert(incoming, tropeIds)
            _state.update { it.copy(saving = false) }
            onResult(SaveResult.Saved(id))
        }
    }

    fun mergeDuplicate(
        existing: Book,
        form: BookForm,
        isbn: String?,
        coverUrl: String?,
        coverPath: String?,
        onResult: (SaveResult) -> Unit
    ) {
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            val incoming = Book(
                id = 0,
                isbn = isbn?.ifBlank { null },
                title = form.title.trim(),
                subtitle = form.subtitle.trim(),
                author = form.author.trim(),
                publisher = form.publisher.trim(),
                publishedYear = form.publishedYear,
                pageCount = form.pageCount,
                language = form.language.trim(),
                description = form.description.trim(),
                coverUrl = coverUrl,
                coverPath = coverPath,
                genre = form.genre.trim(),
                subgenre = form.subgenre.trim(),
                spiceLevel = form.spice,
                rating = form.rating,
                status = form.status,
                notes = form.notes.trim(),
                seriesName = form.seriesName.trim(),
                seriesIndex = form.seriesIndex,
                universeName = form.universeName.trim()
            )
            val tropeIds = tropeRepository.resolveIds(form.selectedTropes)
            val merged = bookRepository.merge(existing, incoming, tropeIds)
            _state.update { it.copy(saving = false) }
            onResult(SaveResult.Saved(merged.id))
        }
    }
}
