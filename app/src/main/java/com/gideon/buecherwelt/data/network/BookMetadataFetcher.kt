package com.gideon.buecherwelt.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.IOException

sealed interface SearchListResult {
    data class Success(val items: List<BookMetadata>) : SearchListResult
    data object Empty : SearchListResult
    data object NoNetwork : SearchListResult
    data class Error(val message: String) : SearchListResult
}

class BookMetadataFetcher(
    private val googleBooksApi: GoogleBooksApi,
    private val openLibraryApi: OpenLibraryApi,
    private val okHttpClient: OkHttpClient
) {
    private val dnbClient = DnbCatalogClient(okHttpClient)
    private val wikidataClient = WikidataWikipediaClient(okHttpClient)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun fetchByIdentifier(raw: String): FetchResult = withContext(Dispatchers.IO) {
        val trimmed = raw.trim()
        val resolvedUrl = if (isShortAmazonUrl(trimmed)) resolveRedirectUrl(trimmed) else null
        val effectiveInput = resolvedUrl ?: trimmed
        val candidates = classifyIdentifier(effectiveInput)
        val slugTitleHint = extractAmazonSlugTitle(effectiveInput)

        if (candidates.isEmpty() && slugTitleHint.isNullOrBlank()) {
            return@withContext FetchResult.Error(
                "Ungültige Eingabe – erwartet ISBN (10/13 Zeichen), ASIN (z. B. B0…), Amazon-Link oder Goodreads-ID (Zahl)."
            )
        }
        try {
            for ((kind, value) in candidates) {
                val metadata = when (kind) {
                    IdentifierKind.ISBN -> fetchIsbnMetadata(value)
                    IdentifierKind.ASIN -> fetchAsinMetadata(value)
                    IdentifierKind.GOODREADS -> olSearchFirst("id_goodreads:$value")?.toMetadata()?.enrichMetadata()
                }
                if (metadata != null && metadata.title.isNotBlank()) return@withContext FetchResult.Success(metadata)
            }
            if (!slugTitleHint.isNullOrBlank()) {
                val bySlug = searchAndRankByTitleAuthor(slugTitleHint, "", maxResults = 8).firstOrNull()
                if (bySlug != null && bySlug.title.isNotBlank()) {
                    return@withContext FetchResult.Success(bySlug)
                }
            }
            FetchResult.NotFound
        } catch (e: NoNetworkException) {
            FetchResult.NoNetwork
        } catch (e: Exception) {
            FetchResult.Error(e.message ?: "Unbekannter Fehler bei der Abfrage.")
        }
    }

    /**
     * Multi-Source-Tiefenrecherche für ein Buch (ISBN + Titel/Autor):
     * Fragt DNB (MARC21 + Inhaltstext), Google Books, Open Library (Edition + Work),
     * Apple Books (DE/US), Goodreads sowie Wikidata & Wikipedia (DE/EN) parallel ab und
     * verschmilzt alle kompatiblen Treffer intelligent über [MetadataFusion].
     */
    suspend fun deepResearch(
        isbn: String? = null,
        title: String = "",
        author: String = "",
        onPhase: (String) -> Unit = {}
    ): BookMetadata? = withContext(Dispatchers.IO) {
        val cleanIsbn = isbn?.let { normalizeIsbn(it) }
        val cleanTitle = title.trim()
        val cleanAuthor = author.trim()
        val baseTitle = stripSeriesFromTitle(cleanTitle)
        val primaryAuthor = cleanAuthor.substringBefore(",").substringBefore("&").trim()

        if (cleanIsbn == null && cleanTitle.isBlank()) return@withContext null

        onPhase("Durchsuche DNB, Google Books, Open Library, Apple Books & Wikidata…")

        val collected = mutableListOf<BookMetadata>()

        // Phase 1: Alle primären Quellen parallel abfragen
        coroutineScope {
            val isbnDeferred = if (cleanIsbn != null) {
                async {
                    try {
                        fetchIsbnMetadata(cleanIsbn, deep = true)
                    } catch (_: Exception) {
                        null
                    }
                }
            } else null

            val dnbTitleDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        dnbClient.searchByTitleAuthor(baseTitle, primaryAuthor, maxRecords = 4, fetchBlurbForFirst = true)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else null

            val gbTitleDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        val q = buildString {
                            append("intitle:\"$baseTitle\"")
                            if (primaryAuthor.isNotBlank()) append(" inauthor:\"$primaryAuthor\"")
                        }
                        val precise = googleBooksApi.search(q, 8).items
                            .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
                        if (precise.size >= 2) {
                            precise
                        } else {
                            val broadQ = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                            val broad = googleBooksApi.search(broadQ, 8).items
                                .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
                            precise + broad
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else null

            val olTitleDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        val docs = openLibraryApi.searchByTitleAuthor(
                            title = baseTitle,
                            author = primaryAuthor.ifBlank { null },
                            limit = 6
                        ).docs
                        docs.mapIndexed { idx, doc ->
                            val baseMeta = doc.toMetadata()
                            val wid = doc.workId
                            // Work-Lookup für den besten Treffer nachladen (Beschreibung, Subjects, Erstjahr)
                            if (idx == 0 && wid != null) {
                                enrichWithOlWork(baseMeta, wid)
                            } else {
                                baseMeta
                            }
                        }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else null

            val appleDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        val q = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                        fetchItunesBooks(q, limit = 6)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else null

            val wikidataDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        wikidataClient.research(baseTitle, primaryAuthor, cleanIsbn)
                    } catch (_: Exception) {
                        null
                    }
                }
            } else null

            val goodreadsDeferred = if (baseTitle.isNotBlank()) {
                async {
                    try {
                        val q = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                        fetchGoodreadsBooks(q).take(4)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            } else null

            isbnDeferred?.await()?.let { collected += it }
            dnbTitleDeferred?.await()?.let { collected += it }
            gbTitleDeferred?.await()?.let { collected += it }
            olTitleDeferred?.await()?.let { collected += it }
            appleDeferred?.await()?.let { collected += it }
            wikidataDeferred?.await()?.let { collected += it }
            goodreadsDeferred?.await()?.let { collected += it }
        }

        // Phase 2: Wenn wir nur eine ISBN hatten und jetzt Titel/Autor kennen -> Wikidata + DNB/Apple-Titel-Boost
        val interim = MetadataFusion.fuse(
            candidates = collected,
            targetTitle = cleanTitle,
            targetAuthor = cleanAuthor,
            targetIsbn = cleanIsbn
        ) ?: return@withContext null

        if (cleanTitle.isBlank() && interim.title.isNotBlank() &&
            ("Wikidata" !in interim.sources || interim.description.length < 80 || interim.seriesNameHint.isBlank())
        ) {
            onPhase("Vertiefe über Wikidata & Wikipedia…")
            val wikiExtra = try {
                wikidataClient.research(stripSeriesFromTitle(interim.title), interim.author, interim.isbn)
            } catch (_: Exception) {
                null
            }
            if (wikiExtra != null) {
                collected += wikiExtra
            }
        }

        MetadataFusion.fuse(
            candidates = collected,
            targetTitle = cleanTitle.ifBlank { interim.title },
            targetAuthor = cleanAuthor.ifBlank { interim.author },
            targetIsbn = cleanIsbn ?: interim.isbn
        )
    }

    private fun isShortAmazonUrl(raw: String): Boolean {
        val lower = raw.lowercase()
        return (lower.startsWith("http://") || lower.startsWith("https://")) &&
            (lower.contains("amzn.eu/") || lower.contains("amzn.to/") || lower.contains("a.co/"))
    }

    private fun resolveRedirectUrl(shortUrl: String): String? = try {
        val noRedirectClient = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        var current = shortUrl
        repeat(4) {
            val req = Request.Builder()
                .url(current)
                .header("Accept", "text/html,application/xhtml+xml")
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                val loc = resp.header("Location")
                if (resp.isRedirect && !loc.isNullOrBlank()) {
                    current = if (loc.startsWith("http")) loc else java.net.URL(java.net.URL(current), loc).toString()
                    if (amazonUrlRegex.containsMatchIn(current)) return current
                } else {
                    return current
                }
            }
        }
        current
    } catch (_: Exception) {
        null
    }

    private fun extractAmazonSlugTitle(urlOrText: String): String? {
        if (!urlOrText.contains("amazon.", ignoreCase = true)) return null
        val match = Regex("amazon\\.[^/]+/([^/?#]+)/dp/[A-Z0-9]{10}", RegexOption.IGNORE_CASE)
            .find(urlOrText) ?: return null
        val slug = match.groupValues[1]
            .replace(Regex("-(ebook|kindle|taschenbuch|gebundene|ausgabe|german|edition)$", RegexOption.IGNORE_CASE), "")
            .replace("-", " ")
            .trim()
        return slug.takeIf { it.length >= 3 && !it.equals("dp", ignoreCase = true) }
    }

    suspend fun fetchByIsbn(rawIsbn: String): FetchResult = fetchByIdentifier(rawIsbn)

    private suspend fun fetchIsbnMetadata(isbn: String, deep: Boolean = false): BookMetadata? {
        val variants = isbnVariants(isbn)
        var anyNetworkSuccess = false
        var hadIoError = false

        suspend fun <T> trySource(block: suspend () -> T): T? = withContext(Dispatchers.IO) {
            try {
                val res = block()
                anyNetworkSuccess = true
                res
            } catch (_: IOException) {
                hadIoError = true
                null
            } catch (_: HttpException) {
                anyNetworkSuccess = true
                null
            } catch (_: Exception) {
                null
            }
        }

        // Alle Hauptkataloge PARALLEL abfragen (nicht nach dem ersten Teil-Treffer abbrechen!)
        val candidates = mutableListOf<BookMetadata>()
        coroutineScope {
            val gbDef = async {
                for (v in variants) {
                    val direct = trySource { googleBooksApi.searchByIsbn("isbn:$v").items.firstOrNull()?.volumeInfo }
                    if (direct != null) return@async toMetadata(isbn, direct)
                    val broad = trySource {
                        val items = googleBooksApi.search(v, 5).items
                        items.firstOrNull { item ->
                            item.volumeInfo?.industryIdentifiers.orEmpty().any { id ->
                                normalizeIsbn(id.identifier.orEmpty()) in variants
                            }
                        }?.volumeInfo ?: items.firstOrNull()?.volumeInfo
                    }
                    if (broad != null) return@async toMetadata(isbn, broad)
                }
                null
            }

            val olDef = async {
                var editionMeta: BookMetadata? = null
                var searchMeta: BookMetadata? = null
                for (v in variants) {
                    if (editionMeta == null) {
                        val ol = trySource { openLibraryApi.getByIsbn(v) }
                        if (ol != null) {
                            val authors = ol.authors.orEmpty().mapNotNull { ref ->
                                ref.key?.substringAfterLast('/')?.let { key ->
                                    trySource { openLibraryApi.getAuthor(key)?.name }
                                }
                            }
                            val base = merge(isbn = isbn, gb = null, ol = ol, olAuthors = authors)
                            editionMeta = ol.primaryWorkId?.let { workId ->
                                enrichWithOlWork(base, workId)
                            } ?: base
                        }
                    }
                    if (searchMeta == null) {
                        val doc = trySource { openLibraryApi.search("isbn:$v", 5) }?.docs?.firstOrNull()
                        if (doc != null && !doc.title.isNullOrBlank()) {
                            val m = doc.toMetadata()
                            val wid = doc.workId
                            searchMeta = if (editionMeta == null && wid != null) {
                                enrichWithOlWork(m, wid)
                            } else m
                        }
                    }
                    if (editionMeta != null) break
                }
                listOfNotNull(editionMeta, searchMeta)
            }

            val dnbDef = async {
                for (v in variants) {
                    val dnb = trySource { dnbClient.fetchByIsbn(v, fetchBlurbLink = true) }
                    if (dnb != null && dnb.title.isNotBlank()) return@async dnb
                }
                null
            }

            val appleDef = async {
                for (v in variants) {
                    val apple = trySource { fetchItunesByIsbnRaw(v) }
                    if (apple != null && apple.title.isNotBlank()) return@async apple
                }
                null
            }

            gbDef.await()?.let { candidates += it }
            candidates += olDef.await()
            dnbDef.await()?.let { candidates += it }
            appleDef.await()?.let { candidates += it }
        }

        // Fallbacks, wenn keiner der 4 Hauptkataloge einen Treffer lieferte
        if (candidates.none { it.title.isNotBlank() }) {
            for (v in variants) {
                val gr = trySource { fetchGoodreadsBooksRaw(v).firstOrNull() }
                if (gr != null && gr.title.isNotBlank()) {
                    candidates += gr.copy(isbn = isbn)
                    break
                }
            }
        }
        if (candidates.none { it.title.isNotBlank() }) {
            val isbn10 = variants.firstOrNull { it.length == 10 }
            if (isbn10 != null) {
                val amz = trySource { fetchAmazonPublicMeta(isbn10) }
                if (amz != null && amz.title.isNotBlank()) {
                    candidates += amz.copy(isbn = isbn)
                }
            }
        }

        if (candidates.none { it.title.isNotBlank() } && hadIoError && !anyNetworkSuccess) {
            throw NoNetworkException()
        }

        var metadata = MetadataFusion.fuse(
            candidates = candidates,
            targetIsbn = isbn
        ) ?: return null

        // Wenn Titel gefunden wurde, aber noch wichtige Punkte fehlen (Cover, deutscher Klappentext, Reihe/Genre):
        // in Nicht-Deep-Aufrufen kurz über Titel/Autor + Wikidata nachschärfen
        if (!deep && metadata.title.isNotBlank() &&
            (metadata.coverUrl.isNullOrBlank() || metadata.description.length < 60 || metadata.categories.isEmpty())
        ) {
            coroutineScope {
                val titleEnrichDef = async {
                    try {
                        searchAndRankByTitleAuthor(metadata.title, metadata.author, maxResults = 6).firstOrNull()
                    } catch (_: Exception) {
                        null
                    }
                }
                val wikiDef = async {
                    try {
                        wikidataClient.research(stripSeriesFromTitle(metadata.title), metadata.author, isbn)
                    } catch (_: Exception) {
                        null
                    }
                }
                val extras = listOfNotNull(titleEnrichDef.await(), wikiDef.await())
                if (extras.isNotEmpty()) {
                    metadata = MetadataFusion.fuse(
                        candidates = listOf(metadata) + extras,
                        targetTitle = metadata.title,
                        targetAuthor = metadata.author,
                        targetIsbn = isbn
                    ) ?: metadata
                }
            }
        }

        if (metadata.coverUrl.isNullOrBlank() && metadata.title.isNotBlank()) {
            metadata = metadata.copy(
                coverUrl = "https://covers.openlibrary.org/b/isbn/$isbn-L.jpg?default=false"
            )
        }
        return metadata
    }

    private suspend fun enrichWithOlWork(base: BookMetadata, workId: String): BookMetadata {
        val work = try {
            openLibraryApi.getWork(workId)
        } catch (_: Exception) {
            null
        } ?: return base
        val workDesc = work.descriptionText()
        val workSubjects = work.allSubjects()
        val firstYear = parseYear(work.firstPublishDate)
        val mergedSubjects = (base.subjects + workSubjects).distinct().take(20)
        val normalized = GenreNormalizer.normalize(
            rawCategories = base.categories,
            rawSubjects = mergedSubjects,
            titleAndDescription = "${base.title} ${base.subtitle} ${base.description.ifBlank { workDesc }}"
        )
        return base.copy(
            description = base.description.ifBlank { workDesc },
            publishedYear = base.publishedYear ?: firstYear,
            categories = normalized.allGenres.ifEmpty { base.categories },
            subjects = mergedSubjects,
            sources = (base.sources + "Open Library").distinct()
        )
    }

    private fun fetchItunesByIsbnRaw(isbn: String): BookMetadata? {
        for (country in listOf("de", "us")) {
            val url = "https://itunes.apple.com/lookup?isbn=$isbn&country=$country"
            val body = okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            } ?: continue
            val parsed = parseItunesJson(body, country).firstOrNull()
            if (parsed != null && parsed.title.isNotBlank()) {
                return parsed.copy(isbn = isbn)
            }
        }
        return null
    }

    private fun fetchGoodreadsBooksRaw(query: String): List<BookMetadata> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "https://www.goodreads.com/book/auto_complete?format=json&q=$encoded"
        val body = okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        } ?: return emptyList()
        return parseGoodreadsJson(body)
    }

    private suspend fun olSearchFirst(query: String): OlDoc? =
        callApi { openLibraryApi.search(query, 5) }?.docs?.firstOrNull()

    private suspend fun fetchAsinMetadata(asin: String): BookMetadata? {
        // 1. Open Library: präzises id_amazon-Feld (immer zuerst – eindeutig)
        val fromOlAmazon = olSearchFirst("id_amazon:$asin")?.toMetadata()
        if (fromOlAmazon != null && fromOlAmazon.title.isNotBlank()) {
            return fromOlAmazon.enrichMetadata()
        }

        // 2. Amazon-Produktseite /dp/ASIN (nur HTTP 200 ohne CAPTCHA/Bot-Check)
        val fromAmazon = fetchAmazonPublicMeta(asin)
        if (fromAmazon != null && fromAmazon.title.isNotBlank()) {
            return fromAmazon.enrichMetadata()
        }

        // 3. Audnex public API (Hörbuch-/Audible-ASINs)
        val fromAudnex = fetchAudnex(asin)
        if (fromAudnex != null && fromAudnex.title.isNotBlank()) {
            return fromAudnex.enrichMetadata()
        }

        // 4. Google Books: nur Treffer, die die ASIN auch wirklich referenzieren
        val fromGb = callApi { googleBooksApi.search(asin, 10) }
            ?.items.orEmpty()
            .filter { item ->
                val v = item.volumeInfo ?: return@filter false
                v.industryIdentifiers.orEmpty().any { it.identifier.equals(asin, ignoreCase = true) } ||
                    (v.description ?: "").contains(asin, ignoreCase = true)
            }
            .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
            .firstOrNull { it.title.isNotBlank() }
        if (fromGb != null) {
            return fromGb.enrichMetadata()
        }

        // 5. Open Library Volltext: nur Treffer mit id_amazon == ASIN
        val fromOlGeneral = callApi { openLibraryApi.search(asin, 10) }
            ?.docs.orEmpty()
            .firstOrNull { doc -> doc.idAmazon.orEmpty().any { it.equals(asin, ignoreCase = true) } }
            ?.toMetadata()
        if (fromOlGeneral != null && fromOlGeneral.title.isNotBlank()) {
            return fromOlGeneral.enrichMetadata()
        }

        return null
    }

    private suspend fun fetchAmazonPublicMeta(asin: String): BookMetadata? {
        for (domain in listOf("www.amazon.de", "www.amazon.com")) {
            val url = "https://$domain/dp/$asin"
            val html = callApi {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            } ?: continue

            // Never bypass or parse CAPTCHA / bot-check pages
            if (html.contains("captcha", ignoreCase = true) ||
                html.contains("Robot Check", ignoreCase = true) ||
                html.contains("validateCaptcha", ignoreCase = true)
            ) {
                continue
            }

            val rawTitle = Regex("""<span[^>]*id="productTitle"[^>]*>\s*([^<]+?)\s*</span>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()
                ?: Regex("""<meta[^>]*name="title"[^>]*content="([^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)?.trim()
                ?: Regex("""<title>\s*([^<]+?)\s*</title>""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)?.trim()

            if (rawTitle.isNullOrBlank()) continue
            val cleanTitle = decodeHtmlEntities(rawTitle)
                .replace(Regex("""\s*:\s*Amazon\.[a-z.]+.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*\([^)]*Kindle[^)]*\)\s*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*eBook\s*:\s*.*$""", RegexOption.IGNORE_CASE), "")
                .trim()
            if (cleanTitle.isBlank() || cleanTitle.equals("Amazon.de", ignoreCase = true)) continue

            val author = Regex("""<span[^>]*class="[^"]*author[^"]*"[^>]*>[\s\S]*?<a[^>]*>([^<]+)</a>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)?.trim()?.let(::decodeHtmlEntities).orEmpty()

            val coverUrl = Regex("""data-old-hires="(https://[^"]+)"""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?: Regex("""<meta[^>]*property="og:image"[^>]*content="(https://[^"]+)"""", RegexOption.IGNORE_CASE)
                    .find(html)?.groupValues?.getOrNull(1)

            val description = Regex("""<div[^>]*id="bookDescription_feature_div"[^>]*>[\s\S]*?<span[^>]*>([\s\S]*?)</span>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("<[^>]+>"), " ")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.let(::decodeHtmlEntities)
                .orEmpty()

            return BookMetadata(
                title = cleanTitle,
                author = author,
                description = description,
                coverUrl = coverUrl,
                sources = listOf("Amazon")
            )
        }
        return null
    }

    private fun decodeHtmlEntities(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .trim()

    private suspend fun fetchGoodreadsBooks(query: String): List<BookMetadata> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "https://www.goodreads.com/book/auto_complete?format=json&q=$encoded"
        val body = callApi {
            okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } ?: return emptyList()
        return parseGoodreadsJson(body)
    }

    private fun parseGoodreadsJson(body: String): List<BookMetadata> = try {
        val arr = json.parseToJsonElement(body).jsonArray
        buildList {
            for (el in arr) {
                val obj = el.jsonObject
                val title = obj["bookTitleBare"]?.jsonPrimitive?.content?.trim().orEmpty()
                    .ifBlank { obj["title"]?.jsonPrimitive?.content?.trim().orEmpty() }
                if (title.isBlank()) continue
                val author = obj["author"]?.jsonObject?.get("name")?.jsonPrimitive?.content?.trim().orEmpty()
                val rawImg = obj["imageUrl"]?.jsonPrimitive?.content?.trim().orEmpty()
                val cover = rawImg
                    .takeIf { it.isNotBlank() && !it.contains("nophoto") }
                    ?.replace(Regex("\\._S[XY]\\d+_\\."), "._SX600_.")
                val pages = obj["numPages"]?.jsonPrimitive?.content?.toIntOrNull()?.takeIf { it in 20..3000 }
                add(
                    BookMetadata(
                        title = title,
                        author = author,
                        coverUrl = cover,
                        pageCount = pages,
                        sources = listOf("Goodreads")
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun fetchItunesBooks(query: String, limit: Int = 10): List<BookMetadata> {
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val result = mutableListOf<BookMetadata>()
        for (country in listOf("de", "us")) {
            val url = "https://itunes.apple.com/search?term=$encoded&media=ebook&country=$country&limit=$limit"
            val body = callApi {
                okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            } ?: continue
            result += parseItunesJson(body, country)
            if (result.size >= 3 && country == "de") break
        }
        return result
    }

    private fun parseItunesJson(body: String, country: String): List<BookMetadata> {
        val result = mutableListOf<BookMetadata>()
        try {
            val root = json.parseToJsonElement(body).jsonObject
            val arr = root["results"]?.jsonArray ?: return emptyList()
            for (el in arr) {
                val item = el.jsonObject
                val title = item["trackName"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (title.isBlank()) continue
                val author = item["artistName"]?.jsonPrimitive?.content?.trim().orEmpty()
                val desc = item["description"]?.jsonPrimitive?.content.orEmpty()
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val art = item["artworkUrl100"]?.jsonPrimitive?.content?.trim().orEmpty()
                    .ifBlank { item["artworkUrl60"]?.jsonPrimitive?.content?.trim().orEmpty() }
                    .replace("100x100bb", "600x600bb")
                    .replace("60x60bb", "600x600bb")
                    .ifBlank { null }
                val year = parseYear(item["releaseDate"]?.jsonPrimitive?.content)
                val genresArr = item["genres"]?.jsonArray
                val rawCats = buildList {
                    genresArr?.forEach { g ->
                        val name = g.jsonPrimitive.content.trim()
                        if (name.isNotBlank() && !name.equals("Books", ignoreCase = true) && !name.equals("Bücher", ignoreCase = true)) {
                            add(name)
                        }
                    }
                }.distinct().take(6)
                val normalized = GenreNormalizer.normalize(rawCats, rawCats, "$title $desc")
                result += BookMetadata(
                    title = title,
                    author = author,
                    publishedYear = year,
                    description = desc,
                    categories = normalized.allGenres.ifEmpty { rawCats },
                    coverUrl = art,
                    language = if (country == "de") "de" else "en",
                    sources = listOf("Apple Books"),
                    subjects = rawCats
                )
            }
        } catch (_: Exception) {
            // ignore malformed item
        }
        return result
    }

    private suspend fun fetchAudnex(asin: String): BookMetadata? {
        for (region in listOf("de", "us")) {
            val url = "https://api.audnex.us/books/$asin?region=$region"
            val body = callApi {
                okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            } ?: continue
            val parsed = parseAudnexJson(body)
            if (parsed != null && parsed.title.isNotBlank()) return parsed
        }
        return null
    }

    private fun parseAudnexJson(raw: String): BookMetadata? = try {
        val obj = json.parseToJsonElement(raw).jsonObject
        val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (title.isBlank()) return null
        val subtitle = obj["subtitle"]?.jsonPrimitive?.content?.trim().orEmpty()
        val authors = obj["authors"]?.jsonArray.orEmpty().mapNotNull {
            it.jsonObject["name"]?.jsonPrimitive?.content?.trim()?.takeIf { n -> n.isNotBlank() }
        }.joinToString(", ")
        val publisher = obj["publisherName"]?.jsonPrimitive?.content?.trim().orEmpty()
        val year = parseYear(obj["releaseDate"]?.jsonPrimitive?.content)
        val summary = obj["summary"]?.jsonPrimitive?.content.orEmpty()
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val image = obj["image"]?.jsonPrimitive?.content?.trim()?.ifBlank { null }
        val language = DnbCatalogClient.mapIsoLanguage(obj["language"]?.jsonPrimitive?.content.orEmpty())
        val rawCats = obj["genres"]?.jsonArray.orEmpty().mapNotNull {
            it.jsonObject["name"]?.jsonPrimitive?.content?.trim()?.takeIf { n -> n.isNotBlank() }
        }.distinct().take(6)
        val seriesPrimary = obj["seriesPrimary"]?.jsonObject
        val sName = seriesPrimary?.get("name")?.jsonPrimitive?.content?.trim().orEmpty()
        val sPos = seriesPrimary?.get("position")?.jsonPrimitive?.content?.trim().orEmpty()
        val sPosInt = Regex("\\d+").find(sPos)?.value?.toIntOrNull()?.takeIf { it in 1..99 }
        val seriesHints = if (sName.isNotBlank()) {
            listOf(if (sPos.isNotBlank()) "$sName #$sPos" else sName)
        } else emptyList()
        val isbn = normalizeIsbn(obj["isbn"]?.jsonPrimitive?.content.orEmpty())
        val normalized = GenreNormalizer.normalize(rawCats, rawCats, "$title $subtitle $summary")
        BookMetadata(
            isbn = isbn,
            title = title,
            subtitle = subtitle,
            author = authors,
            publisher = publisher,
            publishedYear = year,
            description = summary,
            categories = normalized.allGenres.ifEmpty { rawCats },
            coverUrl = image,
            language = language,
            seriesHints = seriesHints,
            sources = listOf("Audnex"),
            subjects = rawCats,
            seriesNameHint = sName,
            seriesIndexHint = sPosInt
        )
    } catch (_: Exception) {
        null
    }

    private suspend fun BookMetadata.enrichMetadata(): BookMetadata {
        val enriched = deepResearch(isbn = isbn, title = title, author = author)
        return if (enriched != null) {
            MetadataFusion.fuse(
                candidates = listOf(this, enriched),
                targetTitle = title,
                targetAuthor = author,
                targetIsbn = isbn
            ) ?: this
        } else {
            this
        }
    }

    private fun OlDoc.toMetadata(): BookMetadata {
        val rawSubjects = subjects?.take(12).orEmpty()
        val normalized = GenreNormalizer.normalize(rawSubjects, rawSubjects, "${title.orEmpty()} ${subtitle.orEmpty()}")
        val rawLang = language?.firstOrNull().orEmpty()
        return BookMetadata(
            isbn = isbn?.firstOrNull { it.length == 13 } ?: isbn?.firstOrNull(),
            title = title ?: "",
            subtitle = subtitle ?: "",
            author = authorName?.joinToString(", ").orEmpty(),
            publisher = publisher?.firstOrNull().orEmpty(),
            publishedYear = firstPublishYear,
            categories = normalized.allGenres.ifEmpty { rawSubjects.take(6) },
            coverUrl = coverId?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
            pageCount = numberOfPagesMedian?.takeIf { it in 20..3000 },
            language = DnbCatalogClient.mapIsoLanguage(rawLang),
            seriesHints = series.orEmpty(),
            sources = listOf("Open Library"),
            subjects = rawSubjects
        )
    }

    suspend fun search(query: String, maxResults: Int = 20): List<BookMetadata> = try {
        val candidates = classifyIdentifier(query)
        val gbQuery = candidates.firstOrNull { it.first == IdentifierKind.ISBN }
            ?.let { "isbn:${it.second}" } ?: query
        val olQuery = when {
            candidates.any { it.first == IdentifierKind.ISBN } ->
                "isbn:" + candidates.first { it.first == IdentifierKind.ISBN }.second
            candidates.any { it.first == IdentifierKind.ASIN } ->
                "id_amazon:" + candidates.first { it.first == IdentifierKind.ASIN }.second
            candidates.any { it.first == IdentifierKind.GOODREADS } ->
                "id_goodreads:" + candidates.first { it.first == IdentifierKind.GOODREADS }.second
            else -> query.replace("intitle:", "").replace("inauthor:", "")
        }
        coroutineScope {
            val gbDef = async { callApi { googleBooksApi.search(gbQuery, maxResults) }?.items.orEmpty() }
            val olDef = async { callApi { openLibraryApi.search(olQuery, maxResults) }?.docs.orEmpty() }
            val fromGb = gbDef.await().mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
            val fromOl = olDef.await().map { it.toMetadata() }
            (fromGb + fromOl)
        }
    } catch (_: NoNetworkException) {
        emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun searchAndRankByTitleAuthor(
        title: String,
        author: String,
        maxResults: Int = 12
    ): List<BookMetadata> {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return emptyList()
        val baseTitle = stripSeriesFromTitle(cleanTitle)
        val cleanAuthor = author.trim()
        val primaryAuthor = cleanAuthor.substringBefore(",").substringBefore("&").trim()

        val allCandidates = mutableListOf<BookMetadata>()

        // Alle Hauptkataloge parallel abfragen
        coroutineScope {
            val gbDef = async {
                val gbPreciseQuery = buildString {
                    append("intitle:\"$baseTitle\"")
                    if (primaryAuthor.isNotBlank()) append(" inauthor:\"$primaryAuthor\"")
                }
                val precise = callApi { googleBooksApi.search(gbPreciseQuery, maxResults) }
                    ?.items.orEmpty()
                    .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
                if (precise.size >= 3 && precise.any { !it.coverUrl.isNullOrBlank() }) {
                    precise
                } else {
                    val broadQuery = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                    val broad = callApi { googleBooksApi.search(broadQuery, maxResults) }
                        ?.items.orEmpty()
                        .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
                    precise + broad
                }
            }

            val olDef = async {
                val docs = callApi {
                    openLibraryApi.searchByTitleAuthor(
                        title = baseTitle,
                        author = primaryAuthor.ifBlank { null },
                        limit = 8
                    )
                }?.docs.orEmpty()
                docs.mapIndexed { idx, doc ->
                    val meta = doc.toMetadata()
                    val wid = doc.workId
                    if (idx == 0 && wid != null) enrichWithOlWork(meta, wid) else meta
                }
            }

            val dnbDef = async {
                try {
                    dnbClient.searchByTitleAuthor(baseTitle, primaryAuthor, maxRecords = 5, fetchBlurbForFirst = false)
                } catch (_: Exception) {
                    emptyList()
                }
            }

            val appleDef = async {
                val combinedQuery = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                try {
                    fetchItunesBooks(combinedQuery, limit = 8)
                } catch (_: Exception) {
                    emptyList()
                }
            }

            val grDef = async {
                val combinedQuery = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
                try {
                    fetchGoodreadsBooks(combinedQuery)
                } catch (_: Exception) {
                    emptyList()
                }
            }

            allCandidates += gbDef.await()
            allCandidates += olDef.await()
            allCandidates += dnbDef.await()
            allCandidates += appleDef.await()
            allCandidates += grDef.await()
        }

        if (allCandidates.isEmpty()) return emptyList()

        val scored = allCandidates
            .filter { it.title.isNotBlank() }
            .map { candidate -> candidate to scoreCandidate(candidate, cleanTitle, baseTitle, primaryAuthor) }
            .filter { it.second > -30 }
            .sortedByDescending { it.second }

        if (scored.isEmpty()) return emptyList()

        val ranked = scored.map { it.first }
        // Intelligente Fusion für den Top-Treffer (mit Bandnummer-Schutz & deutscher Klappentext-Priorität)
        val mergedTop = MetadataFusion.fuse(
            candidates = ranked.take(8),
            targetTitle = cleanTitle,
            targetAuthor = primaryAuthor
        ) ?: ranked.first()

        return listOf(mergedTop) + ranked.drop(1)
    }

    suspend fun findByTitleAuthor(title: String, author: String): FetchResult = try {
        val deep = deepResearch(isbn = null, title = title, author = author)
        if (deep != null && deep.title.isNotBlank()) {
            return FetchResult.Success(deep)
        }
        val ranked = searchAndRankByTitleAuthor(title, author)
        val best = ranked.firstOrNull()
        if (best != null) FetchResult.Success(best) else FetchResult.NotFound
    } catch (_: NoNetworkException) {
        FetchResult.NoNetwork
    } catch (e: Exception) {
        FetchResult.Error(e.message ?: "Unbekannter Fehler.")
    }

    /**
     * Sucht mehrere passende Bücher nach Titel (und optional Autor:in) über Google Books, Open Library,
     * DNB, Apple Books und Goodreads für die Auswahl beim Buch-Erfassen.
     */
    suspend fun searchByTitle(
        title: String,
        author: String = "",
        maxResults: Int = 15
    ): SearchListResult {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return SearchListResult.Empty
        return try {
            val ranked = searchAndRankByTitleAuthor(cleanTitle, author.trim(), maxResults = maxResults)
            val deduped = ranked
                .filter { it.title.isNotBlank() }
                .distinctBy { b ->
                    val t = b.title.lowercase().replace(Regex("[^a-z0-9äöüß]"), "").take(40)
                    val a = b.author.lowercase().substringBefore(",").replace(Regex("[^a-z0-9äöüß]"), "").take(20)
                    val id = b.isbn ?: b.coverUrl ?: ""
                    "$t|$a|${id.take(15)}"
                }
                .take(12)

            if (deduped.isEmpty()) SearchListResult.Empty else SearchListResult.Success(deduped)
        } catch (_: NoNetworkException) {
            SearchListResult.NoNetwork
        } catch (e: Exception) {
            SearchListResult.Error(e.message ?: "Fehler bei der Titelsuche.")
        }
    }

    /**
     * Liefert mehrere passende Cover-Kandidaten (verschiedene Ausgaben von Google Books, Apple Books,
     * Goodreads & Open Library) für die manuelle oder automatische Cover-Auswahl auf der Buchdetailseite.
     */
    suspend fun findCoverCandidates(
        title: String,
        author: String,
        isbn: String? = null
    ): List<BookMetadata> = try {
        val list = mutableListOf<BookMetadata>()
        if (!isbn.isNullOrBlank()) {
            when (val byIsbn = fetchByIsbn(isbn)) {
                is FetchResult.Success -> if (!byIsbn.metadata.coverUrl.isNullOrBlank()) {
                    list += byIsbn.metadata
                }
                else -> Unit
            }
            val cleanIsbn = normalizeIsbn(isbn)
            if (cleanIsbn != null) {
                list += BookMetadata(
                    isbn = cleanIsbn,
                    title = title,
                    author = author,
                    publisher = "Open Library ISBN-Cover",
                    coverUrl = "https://covers.openlibrary.org/b/isbn/$cleanIsbn-L.jpg?default=false",
                    sources = listOf("Open Library")
                )
            }
        }
        list += searchAndRankByTitleAuthor(title, author, maxResults = 15)
            .filter { !it.coverUrl.isNullOrBlank() }

        list.distinctBy { it.coverUrl }.take(8)
    } catch (_: Exception) {
        emptyList()
    }

    private fun scoreCandidate(
        candidate: BookMetadata,
        fullTitle: String,
        baseTitle: String,
        author: String
    ): Int {
        var score = 0
        val candTitle = candidate.title.trim().lowercase()
        val targetFull = fullTitle.trim().lowercase()
        val targetBase = baseTitle.trim().lowercase()
        val candAuthor = candidate.author.trim().lowercase()
        val targetAuthor = author.trim().lowercase()

        // Reject spam / study guides / summaries if not requested
        val spamKeywords = listOf(
            "summary of", "study guide", "workbook", "trivia", "analysis of",
            "lektürehilfe", "zusammenfassung", "coloring book", "malbuch", "notizbuch"
        )
        if (spamKeywords.any { kw -> candTitle.contains(kw) && !targetFull.contains(kw) }) {
            score -= 120
        }

        // Title match
        when {
            candTitle == targetFull || candTitle == targetBase -> score += 55
            candTitle.startsWith(targetBase) || targetBase.startsWith(candTitle) -> score += 38
            candTitle.contains(targetBase) || targetBase.contains(candTitle) -> score += 26
            else -> {
                val targetWords = targetBase.split(Regex("\\s+")).filter { it.length >= 3 }
                if (targetWords.isNotEmpty()) {
                    val matchedWords = targetWords.count { w -> candTitle.contains(w) }
                    score += (matchedWords * 25) / targetWords.size
                }
            }
        }

        // Author match
        if (targetAuthor.isNotBlank()) {
            val authorTokens = targetAuthor.split(Regex("\\s+")).filter { it.length >= 3 }
            val lastName = authorTokens.lastOrNull().orEmpty()
            when {
                candAuthor.contains(targetAuthor) || (targetAuthor.contains(candAuthor) && candAuthor.isNotBlank()) -> score += 45
                lastName.isNotBlank() && candAuthor.contains(lastName) -> score += 35
                candAuthor.isBlank() -> score -= 10
                else -> score -= 55
            }
        }

        // Cover availability
        if (!candidate.coverUrl.isNullOrBlank()) score += 30

        // Rich metadata bonus
        if (candidate.description.length > 80) score += 16
        if (MetadataFusion.isLikelyGerman(candidate.description)) score += 10
        if ((candidate.pageCount ?: 0) in 20..3000) score += 6
        if (candidate.categories.isNotEmpty()) score += 6
        if (candidate.language.equals("de", ignoreCase = true)) score += 8
        if ("DNB" in candidate.sources) score += 8

        return score
    }

    private suspend fun <T> callApi(block: suspend () -> T): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (_: IOException) {
            throw NoNetworkException()
        } catch (_: HttpException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun merge(
        isbn: String,
        gb: GbVolumeInfo?,
        ol: OlBook?,
        olAuthors: List<String>
    ): BookMetadata {
        val coverFromGb = gb?.imageLinks?.bestUrl()
        val coverFromOl = ol?.bestCoverId?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
        val sources = buildList {
            if (gb != null) add("Google Books")
            if (ol != null) add("Open Library")
        }
        val rawSubjects = (gb?.categories.orEmpty() + ol?.subjects.orEmpty()).distinct()
        val title = gb?.title?.ifBlank { null } ?: ol?.title.orEmpty()
        val subtitle = gb?.subtitle?.ifBlank { null } ?: ol?.subtitle.orEmpty()
        val desc = gb?.description?.ifBlank { null } ?: ol?.descriptionText().orEmpty()
        val normalized = GenreNormalizer.normalize(
            rawCategories = gb?.categories.orEmpty(),
            rawSubjects = rawSubjects,
            titleAndDescription = "$title $subtitle $desc"
        )
        return BookMetadata(
            isbn = isbn,
            title = title,
            subtitle = subtitle,
            author = gb?.authors?.joinToString(", ")?.ifBlank { null }
                ?: olAuthors.joinToString(", "),
            publisher = gb?.publisher?.ifBlank { null }
                ?: ol?.publishers?.firstOrNull().orEmpty(),
            publishedYear = parseYear(gb?.publishedDate) ?: parseYear(ol?.publishDate),
            description = desc,
            categories = normalized.allGenres.ifEmpty {
                gb?.categories?.take(6)
                    ?: ol?.subjects?.map { it.substringBefore('/') }?.distinct()?.take(6)
                    ?: emptyList()
            },
            coverUrl = coverFromGb ?: coverFromOl,
            pageCount = gb?.pageCount?.takeIf { it in 20..3000 } ?: ol?.numberOfPages?.takeIf { it in 20..3000 },
            language = DnbCatalogClient.mapIsoLanguage(gb?.language?.ifBlank { null } ?: ol?.primaryLanguage.orEmpty()),
            seriesHints = ol?.series.orEmpty(),
            sources = sources,
            subjects = rawSubjects.take(15)
        )
    }

    private fun toMetadata(isbn: String?, info: GbVolumeInfo): BookMetadata {
        val identifiers = info.industryIdentifiers.orEmpty()
        val isbn13 = identifiers.firstOrNull { it.type == "ISBN_13" }?.identifier
        val isbn10 = identifiers.firstOrNull { it.type == "ISBN_10" }?.identifier
        val rawCats = info.categories?.take(8).orEmpty()
        val title = info.title.orEmpty()
        val subtitle = info.subtitle.orEmpty()
        val desc = info.description.orEmpty()
        val normalized = GenreNormalizer.normalize(rawCats, rawCats, "$title $subtitle $desc")
        return BookMetadata(
            isbn = isbn ?: isbn13 ?: isbn10,
            title = title,
            subtitle = subtitle,
            author = info.authors?.joinToString(", ").orEmpty(),
            publisher = info.publisher.orEmpty(),
            publishedYear = parseYear(info.publishedDate),
            description = desc,
            categories = normalized.allGenres.ifEmpty { rawCats },
            coverUrl = info.imageLinks?.bestUrl(),
            pageCount = info.pageCount?.takeIf { it in 20..3000 },
            language = DnbCatalogClient.mapIsoLanguage(info.language.orEmpty()),
            sources = listOf("Google Books"),
            subjects = rawCats
        )
    }

    companion object {
        enum class IdentifierKind { ISBN, ASIN, GOODREADS }

        private val amazonUrlRegex = Regex("(?:dp|gp/product|gp/aw/d|ASIN)/([A-Z0-9]{10})", RegexOption.IGNORE_CASE)
        private val asinRegex = Regex("B0[A-Z0-9]{8}")

        /**
         * Bereinigt Buchtitel um Serien-/Band-Anhänge und Genre-Untertitel für sauberere Katalog-Abfragen.
         */
        fun stripSeriesFromTitle(raw: String): String =
            raw.replace(Regex("\\s*[(\\[][^()\\[\\]]*[)\\]]\\s*$"), "")
                .replace(Regex("\\s*[:–—-]\\s*(?:Band|Bd\\.?|Teil|Buch|Book|Vol\\.?|Volume|Jahr|Nr\\.?)\\s*[\\dIVXivx]+.*$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*[:–—-]\\s*(?:Roman|Thriller|Kriminalroman|Psychothriller|Fantasy-?Roman|Liebesroman|Trilogie|Dilogie|Sonderausgabe|Taschenbuch)\\s*$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s+#\\d+\\s*$"), "")
                .trim()
                .ifBlank { raw.trim() }

        fun classifyIdentifier(raw: String): List<Pair<IdentifierKind, String>> {
            val extracted = amazonUrlRegex.find(raw)?.groupValues?.getOrNull(1) ?: raw
            val cleaned = extracted.trim().uppercase().filter { it.isLetterOrDigit() }
            val result = mutableListOf<Pair<IdentifierKind, String>>()
            normalizeIsbn(extracted)?.let { isbn ->
                if (isbn.length != 10 || isbn10ChecksumOk(isbn)) result += IdentifierKind.ISBN to isbn
            }
            if (cleaned.matches(asinRegex)) {
                result += IdentifierKind.ASIN to cleaned
            }
            if (cleaned.all { it.isDigit() } && cleaned.length in 5..12) {
                result += IdentifierKind.GOODREADS to cleaned
            }
            return result
        }

        private fun isbn10ChecksumOk(isbn10: String): Boolean {
            if (isbn10.length != 10) return false
            val sum = isbn10.uppercase().mapIndexed { i, c ->
                (if (c == 'X') 10 else c.digitToIntOrNull() ?: return false) * (10 - i)
            }.sum()
            return sum % 11 == 0
        }

        fun isbnVariants(isbn: String): List<String> {
            val result = mutableListOf(isbn)
            if (isbn.length == 13 && isbn.startsWith("978")) {
                val core = isbn.substring(3, 12)
                val sum = core.mapIndexed { i, c -> c.digitToInt() * (10 - i) }.sum()
                val check = (11 - sum % 11) % 11
                result += core + (if (check == 10) "X" else check.toString())
            } else if (isbn.length == 10) {
                val full12 = "978${isbn.take(9)}"
                val sum = full12.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
                val check = (10 - sum % 10) % 10
                result += "$full12$check"
            }
            return result
        }

        fun normalizeIsbn(raw: String): String? {
            val withoutPrefix = raw.trim()
                .replace(Regex("(?i)\\b(?:ISBN|EAN)(?:[-\\s]?(?:13|10))?\\s*[:=]?\\s*"), "")
            val cleaned = withoutPrefix.uppercase().filter { it.isDigit() || it == 'X' }

            if (cleaned.length in listOf(15, 18) &&
                (cleaned.startsWith("978") || cleaned.startsWith("979")) &&
                cleaned.take(13).all { it.isDigit() }
            ) {
                return cleaned.take(13)
            }
            if (cleaned.length == 13 && cleaned.all { it.isDigit() }) return cleaned
            if (cleaned.length == 10 && cleaned.dropLast(1).all { it.isDigit() }) return cleaned

            val embedded13 = Regex("(97[89](?:[-\\s–—−]?\\d){10})").find(withoutPrefix)?.groupValues?.get(1)
            if (embedded13 != null) {
                val d13 = embedded13.filter { it.isDigit() }
                if (d13.length == 13) return d13
            }
            val embedded10 = Regex("((?:\\d[-\\s–—−]?){9}[\\dXx])").find(withoutPrefix)?.groupValues?.get(1)
            if (embedded10 != null) {
                val d10 = embedded10.uppercase().filter { it.isDigit() || it == 'X' }
                if (d10.length == 10 && d10.dropLast(1).all { it.isDigit() }) return d10
            }
            return null
        }

        fun parseYear(raw: String?): Int? =
            raw?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull()?.takeIf { y -> y in 1450..2035 } }
    }
}
