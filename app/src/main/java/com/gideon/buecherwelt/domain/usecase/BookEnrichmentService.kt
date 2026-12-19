package com.gideon.buecherwelt.domain.usecase

import com.gideon.buecherwelt.data.network.BookMetadata
import com.gideon.buecherwelt.data.network.BookMetadataFetcher
import com.gideon.buecherwelt.data.network.CoverCache
import com.gideon.buecherwelt.data.network.GenreNormalizer
import com.gideon.buecherwelt.data.network.MetadataFusion
import com.gideon.buecherwelt.data.network.WebBookResearch
import com.gideon.buecherwelt.data.settings.LlmConfig
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector
import com.gideon.buecherwelt.domain.llm.AiBookCompletion
import com.gideon.buecherwelt.domain.llm.BookAttributeInference
import com.gideon.buecherwelt.domain.llm.LlmService
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import com.gideon.buecherwelt.domain.repository.BookRepository
import com.gideon.buecherwelt.domain.repository.TropeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class EnrichmentSummary(
    val total: Int,
    val coversUpdated: Int,
    val detailsUpdated: Int,
    val seriesOrUniverseDetected: Int
)

/**
 * Transparenter Bericht über eine durchgeführte Tiefenrecherche zu einem Buch:
 * listet verwendete Quellen (z. B. DNB, Open Library, Apple Books, Wikidata, KI)
 * und alle neu ergänzten bzw. verbesserten Felder.
 */
data class DeepResearchReport(
    val book: Book,
    val sourcesUsed: List<String> = emptyList(),
    val updatedFields: List<String> = emptyList(),
    val llmUsed: Boolean = false,
    val catalogMatchFound: Boolean = false
)

class BookEnrichmentService(
    private val bookRepository: BookRepository,
    private val tropeRepository: TropeRepository,
    private val metadataFetcher: BookMetadataFetcher,
    private val coverCache: CoverCache
) {
    private val backgroundMutex = Mutex()
    @Volatile
    private var initialPassDone = false

    /**
     * Führt beim App-Start einmalig im Hintergrund eine automatische Anreicherung durch:
     * 1) Offline-Erkennung von Buchreihen, Bandnummern, Universen, Genres und Tropes für alle Bücher.
     * 2) Online-Nachladen fehlender oder ungültiger Buchcover sowie fehlender Klappentexte/Seitenzahlen/Genres.
     */
    suspend fun ensureLibraryEnrichedInBackground() = withContext(Dispatchers.IO) {
        if (initialPassDone || !backgroundMutex.tryLock()) return@withContext
        try {
            val allBooks = bookRepository.getAllBooks()
            if (allBooks.isEmpty()) {
                initialPassDone = true
                return@withContext
            }
            val catalog = tropeRepository.getAll()
            val existingSeries = allBooks.map { it.seriesName }.filter { it.isNotBlank() }.distinct().toMutableList()
            val existingUniverses = allBooks.map { it.universeName }.filter { it.isNotBlank() }.distinct().toMutableList()

            // Pass 1: Schnelle Offline-Erkennung (Reihe, Band, Universum, Genre, Tropes)
            for (book in allBooks) {
                val updatedOffline = enrichOfflineFields(book, catalog, existingSeries, existingUniverses)
                if (updatedOffline != null) {
                    val (newBook, newTropeIds) = updatedOffline
                    bookRepository.update(newBook, newTropeIds)
                    if (newBook.seriesName.isNotBlank() && newBook.seriesName !in existingSeries) {
                        existingSeries += newBook.seriesName
                    }
                    if (newBook.universeName.isNotBlank() && newBook.universeName !in existingUniverses) {
                        existingUniverses += newBook.universeName
                    }
                }
            }

            // Pass 2: Online-Nachladen für Bücher mit fehlendem Cover, Klappentext, Seitenzahl oder Genre
            val booksNeedingNetwork = bookRepository.getAllBooks().filter { b ->
                !CoverCache.isValidCoverFile(b.coverPath) ||
                    b.description.isBlank() ||
                    b.pageCount == null ||
                    GenreNormalizer.isRawOrGenericGenre(b.genre)
            }
            for (book in booksNeedingNetwork) {
                try {
                    deepResearchInternal(
                        book = book,
                        forceCoverRefresh = !CoverCache.isValidCoverFile(book.coverPath),
                        overwriteExisting = false,
                        catalog = catalog,
                        existingSeries = existingSeries,
                        existingUniverses = existingUniverses
                    )
                } catch (_: Exception) {
                    // Offline oder Einzelfehler ignorieren
                }
            }
            initialPassDone = true
        } finally {
            backgroundMutex.unlock()
        }
    }

    /**
     * Aktualisiert ein einzelnes Buch (Cover + Metadaten + Reihe/Universum + Tropes).
     */
    suspend fun refreshBook(
        bookId: Long,
        forceCoverRefresh: Boolean = true
    ): Result<Book> = withContext(Dispatchers.IO) {
        deepResearchBook(
            bookId = bookId,
            forceCoverRefresh = forceCoverRefresh,
            overwriteExisting = false
        ).map { it.book }
    }

    /**
     * Mehrstufige Tiefenrecherche für ein einzelnes Buch („Weitere Punkte recherchieren“):
     * 1) Multi-Source-Katalogrecherche (DNB MARC21 + Inhaltstext, Google Books, Open Library Edition+Work,
     *    Apple Books DE/US, Goodreads, Wikidata & Wikipedia).
     * 2) Optionaler Web-JSON-LD-Fallback für fehlende Attribute.
     * 3) Deterministische lokale Buch-Intelligenz (Genre-/Subgenre-Normalisierung, 72-Trope-Erkennung,
     *    Buchreihe, Bandnummer & Buch-Universum, Spice-Einstufung).
     * 4) Optional: Faktenbasierte KI-Synthese (wenn LLM-Key konfiguriert ist), die alle gesammelten
     *    Katalogdaten nutzt, um verbliebene Lücken halluzinationsfrei zu schließen.
     */
    suspend fun deepResearchBook(
        bookId: Long,
        forceCoverRefresh: Boolean = false,
        overwriteExisting: Boolean = false,
        llmService: LlmService? = null,
        llmConfig: LlmConfig = LlmConfig(),
        webBookResearch: WebBookResearch? = null,
        onPhase: (String) -> Unit = {}
    ): Result<DeepResearchReport> = withContext(Dispatchers.IO) {
        try {
            val current = bookRepository.getBook(bookId)
                ?: return@withContext Result.failure(IllegalArgumentException("Buch nicht gefunden."))
            val allBooks = bookRepository.getAllBooks()
            val catalog = tropeRepository.getAll()
            val existingSeries = allBooks.map { it.seriesName }.filter { it.isNotBlank() }.distinct()
            val existingUniverses = allBooks.map { it.universeName }.filter { it.isNotBlank() }.distinct()

            val report = deepResearchInternal(
                book = current,
                forceCoverRefresh = forceCoverRefresh,
                overwriteExisting = overwriteExisting,
                catalog = catalog,
                existingSeries = existingSeries,
                existingUniverses = existingUniverses,
                llmService = llmService,
                llmConfig = llmConfig,
                webBookResearch = webBookResearch,
                onPhase = onPhase
            )
            Result.success(report)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Ersetzt das Cover eines Buches gezielt durch eine ausgewählte Cover-URL.
     */
    suspend fun applyCoverFromUrl(bookId: Long, newCoverUrl: String): Result<Book> =
        withContext(Dispatchers.IO) {
            try {
                val current = bookRepository.getBook(bookId)
                    ?: return@withContext Result.failure(IllegalArgumentException("Buch nicht gefunden."))
                val key = "${CoverCache.keyFor(current.isbn, current.title, current.author)}_${current.id}"
                val newPath = coverCache.download(newCoverUrl, key, forceRefresh = true)
                    ?: return@withContext Result.failure(IllegalStateException("Cover konnte nicht heruntergeladen werden."))
                val updated = current.copy(
                    coverUrl = newCoverUrl,
                    coverPath = newPath,
                    updatedAt = System.currentTimeMillis()
                )
                bookRepository.update(updated, current.tropes.map { it.id }.toSet())
                Result.success(updated)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Aktualisiert alle Bücher in der Bibliothek (Cover & Details & Reihen/Universen) mit Fortschrittsanzeige.
     */
    suspend fun refreshAllBooks(
        forceCovers: Boolean = true,
        onProgress: (done: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> }
    ): EnrichmentSummary = withContext(Dispatchers.IO) {
        val books = bookRepository.getAllBooks()
        if (books.isEmpty()) return@withContext EnrichmentSummary(0, 0, 0, 0)

        val catalog = tropeRepository.getAll()
        val existingSeries = books.map { it.seriesName }.filter { it.isNotBlank() }.distinct().toMutableList()
        val existingUniverses = books.map { it.universeName }.filter { it.isNotBlank() }.distinct().toMutableList()

        var coversUpdated = 0
        var detailsUpdated = 0
        var seriesUpdated = 0

        books.forEachIndexed { idx, book ->
            onProgress(idx + 1, books.size, book.title)
            try {
                val hadValidCover = CoverCache.isValidCoverFile(book.coverPath)
                val hadSeriesOrUni = book.seriesName.isNotBlank() || book.universeName.isNotBlank()
                val report = deepResearchInternal(
                    book = book,
                    forceCoverRefresh = forceCovers || !hadValidCover,
                    overwriteExisting = false,
                    catalog = catalog,
                    existingSeries = existingSeries,
                    existingUniverses = existingUniverses
                )
                val updated = report.book
                if (CoverCache.isValidCoverFile(updated.coverPath) && (!hadValidCover || updated.coverPath != book.coverPath || forceCovers)) {
                    coversUpdated++
                }
                if (updated.description != book.description ||
                    updated.pageCount != book.pageCount ||
                    updated.genre != book.genre ||
                    updated.subgenre != book.subgenre ||
                    updated.tropes.size > book.tropes.size
                ) {
                    detailsUpdated++
                }
                if ((!hadSeriesOrUni && (updated.seriesName.isNotBlank() || updated.universeName.isNotBlank())) ||
                    updated.seriesIndex != book.seriesIndex
                ) {
                    seriesUpdated++
                }
                if (updated.seriesName.isNotBlank() && updated.seriesName !in existingSeries) {
                    existingSeries += updated.seriesName
                }
                if (updated.universeName.isNotBlank() && updated.universeName !in existingUniverses) {
                    existingUniverses += updated.universeName
                }
            } catch (_: Exception) {
                // Nächstes Buch fortsetzen
            }
        }
        EnrichmentSummary(
            total = books.size,
            coversUpdated = coversUpdated,
            detailsUpdated = detailsUpdated,
            seriesOrUniverseDetected = seriesUpdated
        )
    }

    private suspend fun enrichOfflineFields(
        book: Book,
        catalog: List<Trope>,
        existingSeries: List<String>,
        existingUniverses: List<String>
    ): Pair<Book, Set<Long>>? {
        val inferred = BookAttributeInference.analyze(
            title = book.title,
            subtitle = book.subtitle,
            author = book.author,
            description = book.description,
            categories = listOfNotNull(
                book.genre.takeIf { it.isNotBlank() },
                book.subgenre.takeIf { it.isNotBlank() }
            ),
            catalog = catalog,
            existingSeries = existingSeries,
            existingUniverses = existingUniverses
        )
        val fallbackLocal = ReadingStatsCalculator.inferBookIntelligence(
            title = "${book.title} ${book.subtitle}".trim(),
            description = "${book.description} ${book.author} ${inferred.seriesName} ${inferred.universeName}",
            categories = listOfNotNull(
                book.genre.takeIf { it.isNotBlank() },
                book.subgenre.takeIf { it.isNotBlank() }
            ),
            catalog = catalog
        )

        val newSeries = book.seriesName.ifBlank { inferred.seriesName }
        val newIndex = book.seriesIndex ?: inferred.seriesIndex
        val newUniverse = book.universeName.ifBlank { inferred.universeName }
        val newGenre = if (GenreNormalizer.isRawOrGenericGenre(book.genre)) {
            inferred.genre.ifBlank { fallbackLocal.genres.firstOrNull().orEmpty() }.ifBlank { book.genre }
        } else {
            book.genre
        }
        val newSubgenre = book.subgenre.ifBlank {
            inferred.subgenre.ifBlank { fallbackLocal.genres.getOrNull(1).orEmpty() }
        }
        val newSpice = book.spiceLevel ?: inferred.spice ?: fallbackLocal.spice
        val validCoverPath = book.coverPath?.takeIf { CoverCache.isValidCoverFile(it) }

        val mergedTropeNames = (inferred.tropes + fallbackLocal.tropes).distinct().take(6)
        val existingTropeIds = book.tropes.map { it.id }.toSet()
        val finalTropeIds = if (existingTropeIds.isEmpty() && mergedTropeNames.isNotEmpty()) {
            tropeRepository.resolveIds(mergedTropeNames)
        } else {
            existingTropeIds
        }

        val changed = newSeries != book.seriesName ||
            newIndex != book.seriesIndex ||
            newUniverse != book.universeName ||
            newGenre != book.genre ||
            newSubgenre != book.subgenre ||
            newSpice != book.spiceLevel ||
            validCoverPath != book.coverPath ||
            finalTropeIds != existingTropeIds

        if (!changed) return null

        val updatedBook = book.copy(
            seriesName = newSeries,
            seriesIndex = newIndex,
            universeName = newUniverse,
            genre = newGenre,
            subgenre = newSubgenre,
            spiceLevel = newSpice,
            coverPath = validCoverPath
        )
        return updatedBook to finalTropeIds
    }

    private suspend fun deepResearchInternal(
        book: Book,
        forceCoverRefresh: Boolean,
        overwriteExisting: Boolean,
        catalog: List<Trope>,
        existingSeries: List<String>,
        existingUniverses: List<String>,
        llmService: LlmService? = null,
        llmConfig: LlmConfig = LlmConfig(),
        webBookResearch: WebBookResearch? = null,
        onPhase: (String) -> Unit = {}
    ): DeepResearchReport {
        val sourcesUsed = LinkedHashSet<String>()

        // Stufe 1: Parallele Multi-Source-Katalogrecherche (DNB, Google Books, Open Library + Work, Apple Books, Wikidata/Wikipedia, Goodreads)
        var meta: BookMetadata? = try {
            metadataFetcher.deepResearch(
                isbn = book.isbn,
                title = book.title,
                author = book.author,
                onPhase = onPhase
            )
        } catch (_: Exception) {
            null
        }
        meta?.sources?.forEach { sourcesUsed += it }

        // Stufe 2: Optionaler Web-JSON-LD-Fallback, wenn wichtige harte Fakten noch fehlen
        val stillNeedsWeb = meta == null ||
            (book.description.isBlank() && meta.description.length < 60) ||
            (book.pageCount == null && meta.pageCount == null) ||
            (book.publisher.isBlank() && meta.publisher.isBlank())
        if (stillNeedsWeb && webBookResearch != null) {
            onPhase("Ergänze über Verlags- & Buchhandelsdaten im Web…")
            val webMeta = try {
                webBookResearch.researchMissingFields(book.title, book.author, book.isbn ?: meta?.isbn)
            } catch (_: Exception) {
                null
            }
            if (webMeta != null) {
                sourcesUsed += "Web"
                meta = if (meta == null) {
                    webMeta
                } else {
                    MetadataFusion.fuse(
                        candidates = listOf(meta, webMeta),
                        targetTitle = book.title,
                        targetAuthor = book.author,
                        targetIsbn = book.isbn ?: meta.isbn
                    ) ?: meta
                }
            }
        }

        // Stufe 3: Deterministische lokale Buch-Intelligenz (Genre, Subgenre, 72 Tropes, Reihe, Band, Universum, Spice)
        onPhase("Analysiere Genre, Reihe, Universum & Tropes…")
        val mergedCategories = (listOfNotNull(
            book.genre.takeIf { it.isNotBlank() && !GenreNormalizer.isRawOrGenericGenre(it) },
            book.subgenre.takeIf { it.isNotBlank() }
        ) + meta?.categories.orEmpty()).distinct()
        val allSeriesHints = buildList {
            meta?.seriesNameHint?.takeIf { it.isNotBlank() }?.let { s ->
                add(meta.seriesIndexHint?.let { "$s #$it" } ?: s)
            }
            addAll(meta?.seriesHints.orEmpty())
        }.distinct()

        val interimDesc = chooseDescription(
            existing = book.description,
            candidate = meta?.description.orEmpty(),
            overwrite = overwriteExisting
        )
        val interimSubtitle = chooseString(book.subtitle, meta?.subtitle.orEmpty(), overwriteExisting)
        val interimAuthor = chooseString(book.author, meta?.author.orEmpty(), overwriteExisting)

        val inferred = BookAttributeInference.analyze(
            title = book.title,
            subtitle = interimSubtitle,
            author = interimAuthor,
            description = interimDesc,
            categories = mergedCategories,
            subjects = meta?.subjects.orEmpty(),
            seriesHints = allSeriesHints,
            catalog = catalog,
            existingSeries = existingSeries,
            existingUniverses = existingUniverses
        )
        val fallbackLocal = ReadingStatsCalculator.inferBookIntelligence(
            title = "${book.title} $interimSubtitle".trim(),
            description = "$interimDesc $interimAuthor ${inferred.seriesName} ${inferred.universeName}",
            categories = mergedCategories,
            catalog = catalog
        )

        val detectedSeries = inferred.seriesName.ifBlank { meta?.seriesNameHint.orEmpty() }
        val detectedIndex = inferred.seriesIndex ?: meta?.seriesIndexHint
        val detectedUniverse = inferred.universeName.ifBlank { meta?.universeHint.orEmpty() }

        // Stufe 4: Optionale faktenbasierte KI-Synthese (nur wenn LLM konfiguriert ist und noch Lücken da sind)
        var llmCompletion: AiBookCompletion? = null
        var llmUsed = false
        val prelimGenre = resolveGenre(book.genre, inferred.genre, meta?.categories?.firstOrNull().orEmpty(), overwriteExisting)
        val prelimSubgenre = resolveSubgenre(book.subgenre, inferred.subgenre, meta?.categories?.getOrNull(1).orEmpty(), prelimGenre, overwriteExisting)
        val prelimTropes = (inferred.tropes + fallbackLocal.tropes).distinct()
        val needsGermanDesc = interimDesc.length < 60 ||
            (!MetadataFusion.isLikelyGerman(interimDesc) && (book.language.isBlank() || book.language.equals("de", ignoreCase = true)))

        val shouldInvokeLlm = llmService != null && llmConfig.isConfigured && (
            overwriteExisting ||
                needsGermanDesc ||
                prelimGenre.isBlank() ||
                prelimSubgenre.isBlank() ||
                (book.tropes.size + prelimTropes.size) < 3 ||
                (book.seriesName.isBlank() && detectedSeries.isBlank()) ||
                (book.pageCount == null && meta?.pageCount == null) ||
                (book.publisher.isBlank() && meta?.publisher.isNullOrBlank())
            )

        if (shouldInvokeLlm && llmService != null) {
            onPhase("KI wertet Katalogdaten aus & ergänzt fehlende Punkte…")
            val result = try {
                llmService.groundedDeepResearch(
                    config = llmConfig,
                    title = book.title,
                    subtitle = interimSubtitle,
                    author = interimAuthor,
                    isbn = book.isbn ?: meta?.isbn.orEmpty(),
                    publisher = book.publisher.ifBlank { meta?.publisher.orEmpty() },
                    publishedYear = book.publishedYear ?: meta?.publishedYear,
                    pageCount = book.pageCount ?: meta?.pageCount,
                    language = book.language.ifBlank { meta?.language.orEmpty() },
                    existingDescription = interimDesc,
                    existingGenre = prelimGenre,
                    existingSubgenre = prelimSubgenre,
                    existingSeriesName = book.seriesName.ifBlank { detectedSeries },
                    existingSeriesIndex = book.seriesIndex ?: detectedIndex,
                    existingUniverseName = book.universeName.ifBlank { detectedUniverse },
                    catalogMetadata = meta,
                    needsGermanDescription = needsGermanDesc
                )
            } catch (_: Exception) {
                null
            }
            if (result != null && result.found) {
                llmCompletion = result
                llmUsed = true
                sourcesUsed += "KI"
            }
        }

        // Stufe 5: Respektvolles Zusammenführen (Nutzerdaten schützen, sofern overwriteExisting == false) + Diff-Bericht
        val effectiveIsbn = book.isbn?.ifBlank { null }
            ?: meta?.isbn?.ifBlank { null }
            ?: llmCompletion?.isbn?.let { BookMetadataFetcher.normalizeIsbn(it) }

        val effectiveCoverUrl = if (overwriteExisting) {
            meta?.coverUrl ?: book.coverUrl
        } else {
            book.coverUrl?.takeIf { it.isNotBlank() && CoverCache.isValidCoverFile(book.coverPath) }
                ?: meta?.coverUrl
                ?: book.coverUrl
        }
        val cacheKey = "${CoverCache.keyFor(effectiveIsbn, book.title, book.author)}_${book.id}"
        val hadValidCover = CoverCache.isValidCoverFile(book.coverPath)
        val newCoverPath = if (forceCoverRefresh || !hadValidCover) {
            coverCache.downloadWithFallback(
                primaryUrl = effectiveCoverUrl,
                isbn = effectiveIsbn,
                key = cacheKey,
                forceRefresh = forceCoverRefresh
            ) ?: book.coverPath?.takeIf { CoverCache.isValidCoverFile(it) }
        } else {
            book.coverPath
        }

        val finalSubtitle = chooseString(
            book.subtitle,
            meta?.subtitle.orEmpty().ifBlank { llmCompletion?.subtitle.orEmpty() },
            overwriteExisting
        )
        val finalAuthor = chooseString(
            book.author,
            meta?.author.orEmpty().ifBlank { llmCompletion?.author.orEmpty() },
            overwriteExisting
        )
        val finalPublisher = chooseString(
            book.publisher,
            meta?.publisher.orEmpty().ifBlank { llmCompletion?.publisher.orEmpty() },
            overwriteExisting
        )
        val finalYear = if (overwriteExisting) {
            meta?.publishedYear ?: llmCompletion?.publishedYear ?: book.publishedYear
        } else {
            book.publishedYear ?: meta?.publishedYear ?: llmCompletion?.publishedYear
        }
        val finalPages = if (overwriteExisting) {
            meta?.pageCount ?: llmCompletion?.pageCount ?: book.pageCount
        } else {
            book.pageCount ?: meta?.pageCount ?: llmCompletion?.pageCount
        }
        val finalLanguage = chooseString(
            book.language,
            meta?.language.orEmpty().ifBlank { llmCompletion?.language.orEmpty() },
            overwriteExisting
        )

        // Klappentext: wenn deutsch benötigt wurde und LLM einen deutschen Klappentext geliefert hat -> bevorzugen!
        val candidateDesc = when {
            needsGermanDesc && llmCompletion != null && llmCompletion.description.length >= 60 -> llmCompletion.description
            meta?.description.orEmpty().length >= 60 -> meta?.description.orEmpty()
            llmCompletion != null && llmCompletion.description.length >= 60 -> llmCompletion.description
            else -> meta?.description.orEmpty()
        }
        val finalDescription = chooseDescription(book.description, candidateDesc, overwriteExisting)

        val finalGenre = resolveGenre(
            existing = book.genre,
            inferredGenre = inferred.genre.ifBlank { llmCompletion?.genre.orEmpty() },
            catalogFallback = llmCompletion?.genre.orEmpty().ifBlank { meta?.categories?.firstOrNull().orEmpty() },
            overwrite = overwriteExisting
        )
        val finalSubgenre = resolveSubgenre(
            existing = book.subgenre,
            inferredSubgenre = inferred.subgenre.ifBlank { llmCompletion?.subgenre.orEmpty() },
            catalogFallback = llmCompletion?.subgenre.orEmpty().ifBlank { meta?.categories?.getOrNull(1).orEmpty() },
            primaryGenre = finalGenre,
            overwrite = overwriteExisting
        )

        val candidateSeries = detectedSeries.ifBlank { llmCompletion?.seriesName.orEmpty() }
        val candidateIndex = detectedIndex ?: llmCompletion?.seriesIndex
        val candidateUniverse = detectedUniverse.ifBlank { llmCompletion?.universeName.orEmpty() }

        val finalSeries = chooseString(book.seriesName, candidateSeries, overwriteExisting)
        val finalSeriesIndex = if (overwriteExisting) {
            candidateIndex ?: book.seriesIndex
        } else {
            book.seriesIndex ?: candidateIndex
        }
        val finalUniverse = chooseString(book.universeName, candidateUniverse, overwriteExisting)

        val candidateSpice = llmCompletion?.spice ?: inferred.spice ?: fallbackLocal.spice
        val finalSpice = if (!overwriteExisting && book.spiceLevel != null && book.spiceLevel > 0) {
            book.spiceLevel
        } else {
            candidateSpice ?: book.spiceLevel
        }

        // Tropes: bestehende Tropes behalten und neu erkannte (Katalog + LLM) sauber hinzufügen
        val catalogNameSet = catalog.map { it.name }.toSet()
        val llmValidTropes = llmCompletion?.tropes.orEmpty().filter { t ->
            catalogNameSet.any { it.equals(t, ignoreCase = true) }
        }.map { t ->
            catalogNameSet.first { it.equals(t, ignoreCase = true) }
        }
        val discoveredTropeNames = (llmValidTropes + inferred.tropes + fallbackLocal.tropes)
            .distinct()
            .take(8)

        val existingTropeIds = book.tropes.map { it.id }.toSet()
        val discoveredTropeIds = if (discoveredTropeNames.isNotEmpty()) {
            tropeRepository.resolveIds(discoveredTropeNames)
        } else emptySet()
        val finalTropeIds = if (existingTropeIds.isEmpty() || overwriteExisting) {
            (existingTropeIds + discoveredTropeIds)
        } else {
            // Auch bei vorhandenen Tropes ergänzen wir bis zu 3 neue, wenn das Buch erst sehr wenige (< 3) hat
            if (existingTropeIds.size < 3) {
                val extras = (discoveredTropeIds - existingTropeIds).take(5 - existingTropeIds.size)
                existingTropeIds + extras
            } else {
                existingTropeIds
            }
        }
        val addedTropesCount = (finalTropeIds - existingTropeIds).size

        val updated = book.copy(
            isbn = effectiveIsbn,
            subtitle = finalSubtitle,
            author = finalAuthor,
            publisher = finalPublisher,
            publishedYear = finalYear,
            description = finalDescription,
            coverUrl = effectiveCoverUrl,
            coverPath = newCoverPath,
            genre = finalGenre,
            subgenre = finalSubgenre,
            spiceLevel = finalSpice,
            seriesName = finalSeries,
            seriesIndex = finalSeriesIndex,
            universeName = finalUniverse,
            pageCount = finalPages,
            language = finalLanguage,
            updatedAt = System.currentTimeMillis()
        )

        val updatedFields = buildList {
            if (updated.isbn != book.isbn && !updated.isbn.isNullOrBlank()) add("ISBN")
            if (updated.subtitle != book.subtitle && updated.subtitle.isNotBlank()) add("Untertitel")
            if (updated.author != book.author && updated.author.isNotBlank()) add("Autor:in")
            if (updated.genre != book.genre && updated.genre.isNotBlank()) add("Genre")
            if (updated.subgenre != book.subgenre && updated.subgenre.isNotBlank()) add("Subgenre")
            if ((updated.seriesName != book.seriesName && updated.seriesName.isNotBlank()) ||
                (updated.seriesIndex != book.seriesIndex && updated.seriesIndex != null)
            ) add("Buchreihe & Band")
            if (updated.universeName != book.universeName && updated.universeName.isNotBlank()) add("Universum")
            if (updated.pageCount != book.pageCount && updated.pageCount != null) add("Seitenzahl")
            if (updated.publisher != book.publisher && updated.publisher.isNotBlank()) add("Verlag")
            if (updated.publishedYear != book.publishedYear && updated.publishedYear != null) add("Erscheinungsjahr")
            if (updated.language != book.language && updated.language.isNotBlank()) add("Sprache")
            if (updated.description != book.description && updated.description.isNotBlank()) add("Klappentext")
            if (updated.spiceLevel != book.spiceLevel && updated.spiceLevel != null) add("Spice-Level")
            if (addedTropesCount > 0) add(if (addedTropesCount == 1) "1 Trope" else "$addedTropesCount Tropes")
            if (CoverCache.isValidCoverFile(updated.coverPath) && (!hadValidCover || updated.coverPath != book.coverPath)) {
                add("Cover")
            }
        }

        if (updatedFields.isNotEmpty() || finalTropeIds != existingTropeIds) {
            bookRepository.update(updated, finalTropeIds)
        }
        val persisted = bookRepository.getBook(book.id) ?: updated

        return DeepResearchReport(
            book = persisted,
            sourcesUsed = sourcesUsed.toList(),
            updatedFields = updatedFields,
            llmUsed = llmUsed,
            catalogMatchFound = meta != null
        )
    }

    private fun chooseString(existing: String, candidate: String, overwrite: Boolean): String =
        if (overwrite && candidate.isNotBlank()) candidate.trim()
        else existing.ifBlank { candidate.trim() }

    private fun chooseDescription(existing: String, candidate: String, overwrite: Boolean): String {
        val cleanCand = candidate.trim()
        if (cleanCand.isBlank()) return existing
        if (overwrite) return cleanCand
        if (existing.isBlank()) return cleanCand
        // Wenn bestehende Beschreibung nur ein sehr kurzer englischer Stub ist und wir einen guten deutschen Klappentext gefunden haben
        if (existing.length < 60 && cleanCand.length >= 120) return cleanCand
        if (!MetadataFusion.isLikelyGerman(existing) && MetadataFusion.isLikelyGerman(cleanCand) && cleanCand.length >= 100) {
            return cleanCand
        }
        return existing
    }

    private fun resolveGenre(
        existing: String,
        inferredGenre: String,
        catalogFallback: String,
        overwrite: Boolean
    ): String {
        val best = inferredGenre.ifBlank { catalogFallback }.trim()
        if (best.isBlank()) return existing
        return if (overwrite || GenreNormalizer.isRawOrGenericGenre(existing)) best else existing
    }

    private fun resolveSubgenre(
        existing: String,
        inferredSubgenre: String,
        catalogFallback: String,
        primaryGenre: String,
        overwrite: Boolean
    ): String {
        val best = inferredSubgenre.ifBlank { catalogFallback }
            .trim()
            .takeIf { it.isNotBlank() && !it.equals(primaryGenre, ignoreCase = true) }
            .orEmpty()
        if (best.isBlank()) return existing
        return if (overwrite || existing.isBlank() || GenreNormalizer.isRawOrGenericGenre(existing)) best else existing
    }

    companion object {
        /**
         * Ermittelt alle noch fehlenden oder unvollständigen Buch-Attribute für die UI-Anzeige
         * („Weitere Punkte recherchieren“).
         */
        fun missingAttributes(book: Book): List<String> = buildList {
            if (GenreNormalizer.isRawOrGenericGenre(book.genre)) add("Genre")
            if (book.subgenre.isBlank()) add("Subgenre")
            if (book.pageCount == null || book.pageCount <= 0) add("Seitenzahl")
            if (book.publisher.isBlank()) add("Verlag")
            if (book.publishedYear == null) add("Jahr")
            if (book.description.length < 60) add("Klappentext")
            if (book.tropes.isEmpty()) add("Tropes")
            if (book.seriesName.isBlank()) add("Buchreihe")
            if (book.isbn.isNullOrBlank()) add("ISBN")
            if (!CoverCache.isValidCoverFile(book.coverPath) && book.coverUrl.isNullOrBlank()) add("Cover")
        }
    }
}
