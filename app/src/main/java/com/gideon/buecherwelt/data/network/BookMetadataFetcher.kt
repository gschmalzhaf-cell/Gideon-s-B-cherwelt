package com.gideon.buecherwelt.data.network

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import retrofit2.HttpException
import java.io.IOException
import java.io.StringReader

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

    suspend fun fetchByIdentifier(raw: String): FetchResult = withContext(Dispatchers.IO) {
        val trimmed = raw.trim()
        val resolvedUrl = if (isShortAmazonUrl(trimmed)) resolveRedirectUrl(trimmed) else null
        val effectiveInput = resolvedUrl ?: trimmed
        val candidates = classifyIdentifier(effectiveInput)
        val slugTitleHint = extractAmazonSlugTitle(effectiveInput)

        if (candidates.isEmpty() && slugTitleHint.isNullOrBlank() && !isBookstoreUrl(effectiveInput)) {
            return@withContext FetchResult.Error(
                "Ungültige Eingabe – erwartet ISBN (10/13 Zeichen), ASIN (z. B. B0…), Händler-Link (Amazon, Thalia, Hugendubel, GenialLokal, Booklooker, Goodreads) oder Goodreads-ID (Zahl)."
            )
        }
        try {
            // Händler-/Buchhandlungs-Link: Seite laden und Metadaten daraus ableiten
            // (ISBN aus URL/Seite -> Katalog; sonst og:title/Autor:in -> Katalog-Anreicherung)
            if (isBookstoreUrl(effectiveInput)) {
                val fromPage = fetchBookstorePageMeta(effectiveInput)
                if (fromPage != null && fromPage.title.isNotBlank()) {
                    return@withContext FetchResult.Success(fromPage)
                }
            }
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

    private suspend fun fetchIsbnMetadata(isbn: String): BookMetadata? {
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

        var gb: GbVolumeInfo? = null
        var ol: OlBook? = null
        var olAuthors: List<String> = emptyList()
        var olSearch: BookMetadata? = null

        for (v in variants) {
            if (gb == null) {
                gb = trySource { googleBooksApi.searchByIsbn("isbn:$v").items.firstOrNull()?.volumeInfo }
            }
            if (gb == null) {
                gb = trySource {
                    val items = googleBooksApi.search(v, 5).items
                    items.firstOrNull { item ->
                        item.volumeInfo?.industryIdentifiers.orEmpty().any { id ->
                            normalizeIsbn(id.identifier.orEmpty()) in variants
                        }
                    }?.volumeInfo ?: items.firstOrNull()?.volumeInfo
                }
            }
            if (ol == null) {
                ol = trySource { openLibraryApi.getByIsbn(v) }
                if (ol != null) {
                    olAuthors = ol!!.authors.orEmpty().mapNotNull { ref ->
                        ref.key?.substringAfterLast('/')?.let { key ->
                            trySource { openLibraryApi.getAuthor(key)?.name }
                        }
                    }
                }
            }
            if (olSearch == null) {
                val doc = trySource { openLibraryApi.search("isbn:$v", 5) }?.docs?.firstOrNull()
                if (doc != null && !doc.title.isNullOrBlank()) olSearch = doc.toMetadata()
            }
            if (gb != null && (ol != null || olSearch != null)) break
        }

        var metadata = merge(isbn = isbn, gb = gb, ol = ol, olAuthors = olAuthors)
        if (olSearch != null) {
            val s = olSearch!!
            metadata = metadata.copy(
                title = metadata.title.ifBlank { s.title },
                subtitle = metadata.subtitle.ifBlank { s.subtitle },
                author = metadata.author.ifBlank { s.author },
                publisher = metadata.publisher.ifBlank { s.publisher },
                publishedYear = metadata.publishedYear ?: s.publishedYear,
                categories = metadata.categories.ifEmpty { s.categories },
                coverUrl = metadata.coverUrl ?: s.coverUrl,
                pageCount = metadata.pageCount ?: s.pageCount,
                language = metadata.language.ifBlank { s.language },
                seriesHints = (metadata.seriesHints + s.seriesHints).distinct()
            )
        }

        // Fallback 1: Deutsche Nationalbibliothek (DNB) – ideal für deutsche Bücher
        if (metadata.title.isBlank()) {
            for (v in variants) {
                val dnb = trySource { fetchDnbRaw(v) }
                if (dnb != null && dnb.title.isNotBlank()) {
                    metadata = metadata.copy(
                        title = dnb.title,
                        subtitle = metadata.subtitle.ifBlank { dnb.subtitle },
                        author = metadata.author.ifBlank { dnb.author },
                        publisher = metadata.publisher.ifBlank { dnb.publisher },
                        publishedYear = metadata.publishedYear ?: dnb.publishedYear,
                        categories = metadata.categories.ifEmpty { dnb.categories },
                        description = metadata.description.ifBlank { dnb.description }
                    )
                    break
                }
            }
        }

        // Fallback 2: Apple Books (iTunes Lookup API nach ISBN)
        if (metadata.title.isBlank()) {
            for (v in variants) {
                val apple = trySource { fetchItunesByIsbnRaw(v) }
                if (apple != null && apple.title.isNotBlank()) {
                    metadata = metadata.copy(
                        title = apple.title,
                        subtitle = metadata.subtitle.ifBlank { apple.subtitle },
                        author = metadata.author.ifBlank { apple.author },
                        publisher = metadata.publisher.ifBlank { apple.publisher },
                        publishedYear = metadata.publishedYear ?: apple.publishedYear,
                        description = metadata.description.ifBlank { apple.description },
                        categories = metadata.categories.ifEmpty { apple.categories },
                        coverUrl = metadata.coverUrl ?: apple.coverUrl,
                        language = metadata.language.ifBlank { apple.language }
                    )
                    break
                }
            }
        }

        // Fallback 3: Goodreads Autocomplete (große Abdeckung für Indie-, Romance- & Neuerscheinungen)
        if (metadata.title.isBlank()) {
            for (v in variants) {
                val gr = trySource { fetchGoodreadsBooksRaw(v).firstOrNull() }
                if (gr != null && gr.title.isNotBlank()) {
                    metadata = metadata.copy(
                        title = gr.title,
                        author = metadata.author.ifBlank { gr.author },
                        coverUrl = metadata.coverUrl ?: gr.coverUrl,
                        pageCount = metadata.pageCount ?: gr.pageCount
                    )
                    break
                }
            }
        }

        // Fallback 4: Öffentliche Amazon-Metadaten für ISBN-10 (entspricht Print-ASIN, strikt CAPTCHA-frei)
        if (metadata.title.isBlank()) {
            val isbn10 = variants.firstOrNull { it.length == 10 }
            if (isbn10 != null) {
                val amz = trySource { fetchAmazonPublicMeta(isbn10) }
                if (amz != null && amz.title.isNotBlank()) {
                    metadata = metadata.copy(
                        title = amz.title,
                        author = metadata.author.ifBlank { amz.author },
                        description = metadata.description.ifBlank { amz.description },
                        coverUrl = metadata.coverUrl ?: amz.coverUrl
                    )
                }
            }
        }

        // Nur dann NoNetwork melden, wenn wirklich KEINE einzige Quelle erreichbar war
        if (metadata.title.isBlank() && hadIoError && !anyNetworkSuccess) {
            throw NoNetworkException()
        }

        // Wenn Titel gefunden wurde, aber Cover oder Klappentext fehlen: über Titel+Autor anreichern
        if (metadata.title.isNotBlank() && (metadata.coverUrl.isNullOrBlank() || metadata.description.isBlank())) {
            val enriched = try {
                searchAndRankByTitleAuthor(metadata.title, metadata.author).firstOrNull()
            } catch (_: Exception) {
                null
            }
            if (enriched != null) {
                metadata = metadata.copy(
                    subtitle = metadata.subtitle.ifBlank { enriched.subtitle },
                    author = metadata.author.ifBlank { enriched.author },
                    publisher = metadata.publisher.ifBlank { enriched.publisher },
                    publishedYear = metadata.publishedYear ?: enriched.publishedYear,
                    description = metadata.description.ifBlank { enriched.description },
                    categories = metadata.categories.ifEmpty { enriched.categories },
                    coverUrl = metadata.coverUrl ?: enriched.coverUrl,
                    pageCount = metadata.pageCount ?: enriched.pageCount,
                    language = metadata.language.ifBlank { enriched.language },
                    seriesHints = (metadata.seriesHints + enriched.seriesHints).distinct()
                )
            }
        }
        if (metadata.coverUrl.isNullOrBlank() && metadata.title.isNotBlank()) {
            metadata = metadata.copy(
                coverUrl = "https://covers.openlibrary.org/b/isbn/$isbn-L.jpg?default=false"
            )
        }
        return metadata
    }

    private fun fetchDnbRaw(isbn: String): BookMetadata? {
        val cql = "isbn=$isbn"
        val encoded = java.net.URLEncoder.encode(cql, "UTF-8").replace("+", "%20")
        val url = "https://services.dnb.de/sru/dnb?version=1.1&operation=searchRetrieve" +
            "&query=$encoded&recordSchema=oai_dc&maximumRecords=5"
        val body = okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        } ?: return null
        return parseDnbDc(body, isbn)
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

    private suspend fun fetchDnb(isbn: String): BookMetadata? =
        fetchDnbQuery("isbn=$isbn", fallbackIsbn = isbn)

    private suspend fun fetchDnbQuery(cql: String, fallbackIsbn: String? = null): BookMetadata? {
        val encoded = java.net.URLEncoder.encode(cql, "UTF-8").replace("+", "%20")
        val url = "https://services.dnb.de/sru/dnb?version=1.1&operation=searchRetrieve" +
            "&query=$encoded&recordSchema=oai_dc&maximumRecords=5"
        val body = callApi {
            okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } ?: return null
        return parseDnbDc(body, fallbackIsbn)
    }

    private fun parseDnbDc(xml: String, isbn: String?): BookMetadata? {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var title = ""
        var creator = ""
        var publisher = ""
        var date = ""
        val subjects = mutableListOf<String>()
        var tag = ""
        var records = 0
        val isbns = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && records <= 1) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.substringAfterLast(':')
                    if (tag == "record") records++
                }
                XmlPullParser.END_TAG -> {
                    tag = ""
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty() && tag.isNotEmpty()) {
                        when (tag) {
                            "title" -> if (title.isEmpty()) title = text
                            "creator" -> if (creator.isEmpty()) creator = text
                            "publisher" -> if (publisher.isEmpty()) publisher = text
                            "date" -> if (date.isEmpty()) date = text
                            "subject" -> if (subjects.size < 6) subjects += text
                            "identifier" -> {
                                val normalized = normalizeIsbn(text)
                                if (normalized != null && normalized !in isbns) isbns += normalized
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        if (title.isEmpty()) return null
        val beforeSlash = title
            .replace(Regex("^\\[[^\\]]*\\]\\s*;\\s*"), "")
            .substringBefore(" / ")
            .trim()
        val cleanTitle = beforeSlash.substringBefore(" : ").trim()
        val subtitle = if (" : " in beforeSlash) beforeSlash.substringAfter(" : ").trim() else ""
        val cleanAuthor = creator
            .replace(Regex("\\s*\\[[^\\]]*\\]$"), "")
            .let { c -> if (", " in c) c.split(", ", limit = 2).let { (l, f) -> "$f $l" } else c }
            .trim()
        val cleanPublisher = publisher.substringAfterLast(": ").trim()
        val year = Regex("\\d{4}").find(date)?.value?.toIntOrNull()
        val categories = subjects
            .map { s -> Regex("^[0-9A-Z]{1,3}\\s+(.*)$").find(s)?.groupValues?.get(1) ?: s }
            .distinct()
        return BookMetadata(
            isbn = isbns.firstOrNull { it.length == 13 } ?: isbns.firstOrNull() ?: isbn,
            title = cleanTitle,
            subtitle = subtitle,
            author = cleanAuthor,
            publisher = cleanPublisher,
            publishedYear = year,
            categories = categories
        )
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
        //    (Volltextsuche nach "B0…" liefert sonst beliebige Fehltreffer)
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
                coverUrl = coverUrl
            )
        }
        return null
    }

    private val bookstoreHosts = listOf(
        "thalia.de", "hugendubel.de", "geniallokal.de", "booklooker.de",
        "medimops.de", "libri.de", "buecher.de", "amazon.", "goodreads.com", "storygraph.com"
    )

    private fun isBookstoreUrl(raw: String): Boolean {
        val t = raw.trim().lowercase()
        return t.startsWith("http") && bookstoreHosts.any { t.contains(it) }
    }

    /**
     * Lädt eine Händler-/Buchhandlungs-Seite (Thalia, Hugendubel, GenialLokal, Booklooker,
     * Medimops, Amazon, Goodreads …) und leitet Buch-Metadaten daraus ab:
     * ISBN aus URL/Seite hat Vorrang (dann Katalog), sonst og:title + Autor:in mit
     * Katalog-Anreicherung. Seiteninhalte (Klappentext, Cover, Seitenzahl, Jahr) werden
     * als zusätzliche Detailquelle in die Katalogdaten gemergt.
     */
    private suspend fun fetchBookstorePageMeta(url: String): BookMetadata? {
        val html = callApi { fetchHtml(url) } ?: return null
        if (html.contains("captcha", ignoreCase = true) ||
            html.contains("Robot Check", ignoreCase = true) ||
            html.contains("validateCaptcha", ignoreCase = true)
        ) return null

        val metas = metaTags(html)
        val pageTitle = decodeHtmlEntities(
            (metas["og:title"] ?: titleTag(html).orEmpty())
                .replace(Regex("\\s*[|–-]\\s*(?:Thalia|Hugendubel|GenialLokal|Booklooker|Medimops|bücher\\.de|Goodreads|Storygraph|Amazon)\\b.*$", RegexOption.IGNORE_CASE), "")
                .trim()
        )
        val author = decodeHtmlEntities(metas["author"].orEmpty()).take(80)
        val desc = decodeHtmlEntities(metas["og:description"] ?: metas["description"].orEmpty())
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1200)
        val cover = metas["og:image"]?.take(500)
        val pagesFromPage = Regex("(\\d{2,5})\\s*(?:Seiten|pages)\\b", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.toIntOrNull()
        val yearFromPage = Regex("\\b(19|20)\\d{2}\\b")
            .find(metas["books:release_date"] ?: metas["datePublished"] ?: desc)?.value?.toIntOrNull()

        // 1. ISBN aus URL oder Seite -> Katalog-Metadaten, angereichert um Seiten-Details
        val isbn = normalizeIsbn(url)
            ?: Regex("97[89][0-9\\-\\s]{9,16}[0-9Xx]").find(html)?.value?.let { normalizeIsbn(it) }
        if (isbn != null) {
            val byIsbn = fetchIsbnMetadata(isbn)
            if (byIsbn != null && byIsbn.title.isNotBlank()) {
                return byIsbn.copy(
                    description = byIsbn.description.ifBlank { desc },
                    coverUrl = byIsbn.coverUrl ?: cover,
                    pageCount = byIsbn.pageCount ?: pagesFromPage,
                    publishedYear = byIsbn.publishedYear ?: yearFromPage
                ).enrichMetadata()
            }
        }

        // 2. Sonst über Seitentitel + Autor:in im Katalog suchen, Seiten-Details mergen
        if (pageTitle.isNotBlank() && pageTitle.length in 3..200) {
            val base = searchAndRankByTitleAuthor(pageTitle, author, maxResults = 5).firstOrNull()
                ?: BookMetadata(
                    isbn = isbn,
                    title = pageTitle,
                    author = author,
                    description = desc,
                    coverUrl = cover,
                    pageCount = pagesFromPage,
                    publishedYear = yearFromPage
                )
            return base.copy(
                description = base.description.ifBlank { desc },
                coverUrl = base.coverUrl ?: cover,
                pageCount = base.pageCount ?: pagesFromPage,
                publishedYear = base.publishedYear ?: yearFromPage
            ).enrichMetadata()
        }
        return null
    }

    private suspend fun fetchHtml(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GideonsBuecherwelt/1.8")
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8")
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.string()?.take(1_500_000)
        }
    }

    private fun titleTag(html: String): String? =
        Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)

    private fun metaTags(html: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).forEach { m ->
            val tag = m.value
            val key = metaAttr(tag, "property") ?: metaAttr(tag, "name") ?: return@forEach
            val content = metaAttr(tag, "content") ?: return@forEach
            map[key.lowercase()] = content
        }
        return map
    }

    private fun metaAttr(tag: String, name: String): String? =
        Regex("$name\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
            ?: Regex("$name\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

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
        val arr = org.json.JSONArray(body)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("bookTitleBare").trim()
                    .ifBlank { obj.optString("title").trim() }
                if (title.isBlank()) continue
                val author = obj.optJSONObject("author")?.optString("name")?.trim().orEmpty()
                val rawImg = obj.optString("imageUrl").trim()
                val cover = rawImg
                    .takeIf { it.isNotBlank() && !it.contains("nophoto") }
                    ?.replace(Regex("\\._S[XY]\\d+_\\."), "._SX600_.")
                val pages = obj.optInt("numPages", 0).takeIf { it > 0 }
                add(
                    BookMetadata(
                        title = title,
                        author = author,
                        coverUrl = cover,
                        pageCount = pages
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
            if (result.isNotEmpty()) break
        }
        return result
    }

    private fun parseItunesJson(body: String, country: String): List<BookMetadata> {
        val result = mutableListOf<BookMetadata>()
        try {
            val obj = org.json.JSONObject(body)
            val arr = obj.optJSONArray("results") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("trackName").trim()
                if (title.isBlank()) continue
                val author = item.optString("artistName").trim()
                val desc = item.optString("description")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val art = item.optString("artworkUrl100").trim()
                    .ifBlank { item.optString("artworkUrl60").trim() }
                    .replace("100x100bb", "600x600bb")
                    .replace("60x60bb", "600x600bb")
                    .ifBlank { null }
                val year = parseYear(item.optString("releaseDate"))
                val genresArr = item.optJSONArray("genres")
                val cats = buildList {
                    if (genresArr != null) {
                        for (g in 0 until genresArr.length()) {
                            val name = genresArr.optString(g).trim()
                            if (name.isNotBlank() && !name.equals("Books", ignoreCase = true) && !name.equals("Bücher", ignoreCase = true)) {
                                add(name)
                            }
                        }
                    }
                }.distinct().take(6)
                result += BookMetadata(
                    title = title,
                    author = author,
                    publishedYear = year,
                    description = desc,
                    categories = cats,
                    coverUrl = art,
                    language = if (country == "de") "de" else "en"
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
        val obj = org.json.JSONObject(raw)
        val title = obj.optString("title").trim()
        if (title.isBlank()) return null
        val subtitle = obj.optString("subtitle").trim()
        val authorsArr = obj.optJSONArray("authors")
        val authors = buildList {
            if (authorsArr != null) {
                for (i in 0 until authorsArr.length()) {
                    val name = authorsArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotBlank()) add(name)
                }
            }
        }.joinToString(", ")
        val publisher = obj.optString("publisherName").trim()
        val year = parseYear(obj.optString("releaseDate"))
        val summary = obj.optString("summary")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val image = obj.optString("image").trim().ifBlank { null }
        val language = obj.optString("language").trim()
        val genresArr = obj.optJSONArray("genres")
        val categories = buildList {
            if (genresArr != null) {
                for (i in 0 until genresArr.length()) {
                    val name = genresArr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotBlank()) add(name)
                }
            }
        }.distinct().take(6)
        val seriesPrimary = obj.optJSONObject("seriesPrimary")
        val seriesHints = buildList {
            if (seriesPrimary != null) {
                val sName = seriesPrimary.optString("name").trim()
                val sPos = seriesPrimary.optString("position").trim()
                if (sName.isNotBlank()) {
                    add(if (sPos.isNotBlank()) "$sName #$sPos" else sName)
                }
            }
        }
        val isbn = normalizeIsbn(obj.optString("isbn"))
        BookMetadata(
            isbn = isbn,
            title = title,
            subtitle = subtitle,
            author = authors,
            publisher = publisher,
            publishedYear = year,
            description = summary,
            categories = categories,
            coverUrl = image,
            language = language,
            seriesHints = seriesHints
        )
    } catch (_: Exception) {
        null
    }

    private suspend fun BookMetadata.enrichMetadata(): BookMetadata {
        var current = isbn?.let { fetchIsbnMetadata(it) } ?: this
        if (current.title.isNotBlank() && (current.coverUrl.isNullOrBlank() || current.description.isBlank() || current.pageCount == null)) {
            val ranked = searchAndRankByTitleAuthor(current.title, current.author, maxResults = 8).firstOrNull()
            if (ranked != null) {
                current = current.copy(
                    isbn = current.isbn ?: ranked.isbn,
                    subtitle = current.subtitle.ifBlank { ranked.subtitle },
                    author = current.author.ifBlank { ranked.author },
                    publisher = current.publisher.ifBlank { ranked.publisher },
                    publishedYear = current.publishedYear ?: ranked.publishedYear,
                    description = current.description.ifBlank { ranked.description },
                    categories = current.categories.ifEmpty { ranked.categories },
                    coverUrl = current.coverUrl ?: ranked.coverUrl,
                    pageCount = current.pageCount ?: ranked.pageCount,
                    language = current.language.ifBlank { ranked.language },
                    seriesHints = (current.seriesHints + ranked.seriesHints).distinct()
                )
            }
        }
        return current
    }

    private fun OlDoc.toMetadata(): BookMetadata = BookMetadata(
        isbn = isbn?.firstOrNull { it.length == 13 } ?: isbn?.firstOrNull(),
        title = title ?: "",
        subtitle = subtitle ?: "",
        author = authorName?.joinToString(", ").orEmpty(),
        publisher = publisher?.firstOrNull().orEmpty(),
        publishedYear = firstPublishYear,
        categories = subjects?.take(6).orEmpty(),
        coverUrl = coverId?.takeIf { it > 0 }?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" },
        pageCount = numberOfPagesMedian?.takeIf { it > 0 },
        language = language?.firstOrNull().orEmpty(),
        seriesHints = series.orEmpty()
    )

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
        val gb = callApi { googleBooksApi.search(gbQuery, maxResults) }?.items.orEmpty()
        val ol = callApi { openLibraryApi.search(olQuery, maxResults) }?.docs.orEmpty()
        val fromGb = gb.mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
        val fromOl = ol.map { it.toMetadata() }
        (fromGb + fromOl)
    } catch (e: NoNetworkException) {
        emptyList()
    } catch (e: Exception) {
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

        // 1. Google Books precise query
        val gbPreciseQuery = buildString {
            append("intitle:\"$baseTitle\"")
            if (primaryAuthor.isNotBlank()) append(" inauthor:\"$primaryAuthor\"")
        }
        val gbPrecise = callApi { googleBooksApi.search(gbPreciseQuery, maxResults) }
            ?.items.orEmpty()
            .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
        allCandidates += gbPrecise

        // 2. Google Books broader query (if precise had few results or none with cover)
        if (allCandidates.none { !it.coverUrl.isNullOrBlank() } || allCandidates.size < 3) {
            val gbBroadQuery = buildString {
                append(baseTitle)
                if (primaryAuthor.isNotBlank()) append(" $primaryAuthor")
            }
            val gbBroad = callApi { googleBooksApi.search(gbBroadQuery, maxResults) }
                ?.items.orEmpty()
                .mapNotNull { it.volumeInfo?.let { v -> toMetadata(null, v) } }
            allCandidates += gbBroad
        }

        // 3. Open Library dedicated title + author search
        val olDocs = callApi {
            openLibraryApi.searchByTitleAuthor(
                title = baseTitle,
                author = primaryAuthor.ifBlank { null },
                limit = 10
            )
        }?.docs.orEmpty().map { it.toMetadata() }
        allCandidates += olDocs

        // 4. Apple Books (iTunes) & Goodreads (crucial for German indie / KDP / self-published eBooks)
        if (allCandidates.size < 5 || allCandidates.none { it.title.equals(baseTitle, ignoreCase = true) && !it.coverUrl.isNullOrBlank() }) {
            val combinedQuery = listOf(baseTitle, primaryAuthor).filter { it.isNotBlank() }.joinToString(" ")
            allCandidates += fetchItunesBooks(combinedQuery, limit = 8)
            allCandidates += fetchGoodreadsBooks(combinedQuery)
        }

        if (allCandidates.isEmpty()) return emptyList()

        val scored = allCandidates
            .filter { it.title.isNotBlank() }
            .map { candidate -> candidate to scoreCandidate(candidate, cleanTitle, baseTitle, primaryAuthor) }
            .filter { it.second > -30 }
            .sortedByDescending { it.second }

        if (scored.isEmpty()) return emptyList()

        // Merge top candidate with best cover and best description from same-book editions
        val ranked = scored.map { it.first }
        val top = ranked.first()
        val bestCover = ranked.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl
        val bestDesc = ranked.firstOrNull { it.description.length > top.description.length }?.description ?: top.description
        val bestSubtitle = ranked.firstOrNull { it.subtitle.isNotBlank() }?.subtitle ?: top.subtitle
        val bestPages = ranked.firstOrNull { (it.pageCount ?: 0) > 0 }?.pageCount ?: top.pageCount
        val bestYear = top.publishedYear ?: ranked.firstOrNull { it.publishedYear != null }?.publishedYear
        val bestPublisher = top.publisher.ifBlank { ranked.firstOrNull { it.publisher.isNotBlank() }?.publisher.orEmpty() }
        val bestCategories = (top.categories + ranked.flatMap { it.categories }).distinct().take(6)
        val bestSeriesHints = ranked.flatMap { it.seriesHints }.distinct()

        val mergedTop = top.copy(
            coverUrl = top.coverUrl ?: bestCover,
            description = bestDesc,
            subtitle = top.subtitle.ifBlank { bestSubtitle },
            pageCount = bestPages,
            publishedYear = bestYear,
            publisher = bestPublisher,
            categories = bestCategories,
            seriesHints = bestSeriesHints
        )

        return listOf(mergedTop) + ranked.drop(1)
    }

    suspend fun findByTitleAuthor(title: String, author: String): FetchResult = try {
        val ranked = searchAndRankByTitleAuthor(title, author)
        val best = ranked.firstOrNull()
        if (best != null && (!best.coverUrl.isNullOrBlank() || best.description.isNotBlank())) {
            return FetchResult.Success(best)
        }
        val baseTitle = stripSeriesFromTitle(title.trim())
        val cql = buildString {
            append("tit=\"${baseTitle.replace("\"", "")}\"")
            if (author.isNotBlank()) append(" and per=\"${author.trim().replace("\"", "")}\"")
        }
        val dnb = fetchDnbQuery(cql)
        if (dnb != null && dnb.title.isNotBlank()) {
            val isbn = dnb.isbn
            if (isbn != null) {
                val byIsbn = fetchByIdentifier(isbn)
                if (byIsbn is FetchResult.Success) return byIsbn
            }
            return FetchResult.Success(
                if (best != null) {
                    dnb.copy(
                        coverUrl = dnb.coverUrl ?: best.coverUrl,
                        description = dnb.description.ifBlank { best.description },
                        pageCount = dnb.pageCount ?: best.pageCount,
                        seriesHints = (dnb.seriesHints + best.seriesHints).distinct()
                    )
                } else dnb
            )
        }
        if (best != null) FetchResult.Success(best) else FetchResult.NotFound
    } catch (e: NoNetworkException) {
        FetchResult.NoNetwork
    } catch (e: Exception) {
        FetchResult.Error(e.message ?: "Unbekannter Fehler.")
    }

    /**
     * Sucht mehrere passende Bücher nach Titel (und optional Autor:in) über Google Books, Open Library und DNB
     * für die Auswahl beim Buch-Erfassen.
     */
    suspend fun searchByTitle(
        title: String,
        author: String = "",
        maxResults: Int = 15
    ): SearchListResult {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return SearchListResult.Empty
        return try {
            val ranked = searchAndRankByTitleAuthor(cleanTitle, author.trim(), maxResults = maxResults).toMutableList()
            if (ranked.size < 3) {
                val baseTitle = stripSeriesFromTitle(cleanTitle)
                val cql = buildString {
                    append("tit=\"${baseTitle.replace("\"", "")}\"")
                    if (author.isNotBlank()) append(" and per=\"${author.trim().replace("\"", "")}\"")
                }
                val dnb = fetchDnbQuery(cql)
                if (dnb != null && dnb.title.isNotBlank()) {
                    val enrichedDnb = dnb.isbn?.let { fetchIsbnMetadata(it) } ?: dnb
                    ranked += enrichedDnb
                }
            }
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
     * Liefert mehrere passende Cover-Kandidaten (verschiedene Ausgaben von Google Books & Open Library)
     * für die manuelle oder automatische Cover-Auswahl auf der Buchdetailseite.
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
                    coverUrl = "https://covers.openlibrary.org/b/isbn/$cleanIsbn-L.jpg?default=false"
                )
            }
        }
        list += searchAndRankByTitleAuthor(title, author, maxResults = 15)
            .filter { !it.coverUrl.isNullOrBlank() }

        list.distinctBy { it.coverUrl }.take(8)
    } catch (e: Exception) {
        emptyList()
    }

    private fun stripSeriesFromTitle(raw: String): String =
        raw.replace(Regex("\\s*\\([^()]*\\)\\s*$"), "")
            .substringBefore(" – Band ")
            .substringBefore(" - Band ")
            .substringBefore(": Band ")
            .substringBefore(" – Teil ")
            .substringBefore(" - Teil ")
            .trim()
            .ifBlank { raw.trim() }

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
                candAuthor.contains(targetAuthor) || targetAuthor.contains(candAuthor) && candAuthor.isNotBlank() -> score += 45
                lastName.isNotBlank() && candAuthor.contains(lastName) -> score += 35
                candAuthor.isBlank() -> score -= 10
                else -> score -= 55
            }
        }

        // Cover availability
        if (!candidate.coverUrl.isNullOrBlank()) {
            score += 35
        }

        // Rich metadata bonus
        if (candidate.description.length > 60) score += 15
        if ((candidate.pageCount ?: 0) > 0) score += 5
        if (candidate.categories.isNotEmpty()) score += 5
        if (candidate.language.equals("de", ignoreCase = true)) score += 6

        return score
    }

    private suspend fun <T> callApi(block: suspend () -> T): T? = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: IOException) {
            throw NoNetworkException()
        } catch (e: HttpException) {
            null
        } catch (e: Exception) {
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
        return BookMetadata(
            isbn = isbn,
            title = gb?.title?.ifBlank { null } ?: ol?.title.orEmpty(),
            subtitle = gb?.subtitle?.ifBlank { null } ?: ol?.subtitle.orEmpty(),
            author = gb?.authors?.joinToString(", ")?.ifBlank { null }
                ?: olAuthors.joinToString(", "),
            publisher = gb?.publisher?.ifBlank { null }
                ?: ol?.publishers?.firstOrNull().orEmpty(),
            publishedYear = parseYear(gb?.publishedDate) ?: parseYear(ol?.publishDate),
            description = gb?.description.orEmpty(),
            categories = gb?.categories?.take(6)
                ?: ol?.subjects?.map { it.substringBefore('/') }?.distinct()?.take(6)
                ?: emptyList(),
            coverUrl = coverFromGb ?: coverFromOl,
            pageCount = gb?.pageCount?.takeIf { it > 0 } ?: ol?.numberOfPages?.takeIf { it > 0 },
            language = gb?.language.orEmpty(),
            seriesHints = ol?.series.orEmpty()
        )
    }

    private fun toMetadata(isbn: String?, info: GbVolumeInfo): BookMetadata {
        val identifiers = info.industryIdentifiers.orEmpty()
        val isbn13 = identifiers.firstOrNull { it.type == "ISBN_13" }?.identifier
        val isbn10 = identifiers.firstOrNull { it.type == "ISBN_10" }?.identifier
        return BookMetadata(
            isbn = isbn ?: isbn13 ?: isbn10,
            title = info.title.orEmpty(),
            subtitle = info.subtitle.orEmpty(),
            author = info.authors?.joinToString(", ").orEmpty(),
            publisher = info.publisher.orEmpty(),
            publishedYear = parseYear(info.publishedDate),
            description = info.description.orEmpty(),
            categories = info.categories?.take(6).orEmpty(),
            coverUrl = info.imageLinks?.bestUrl(),
            pageCount = info.pageCount?.takeIf { it > 0 },
            language = info.language.orEmpty()
        )
    }

    companion object {
        enum class IdentifierKind { ISBN, ASIN, GOODREADS }

        private val amazonUrlRegex = Regex("(?:dp|gp/product|gp/aw/d|ASIN)/([A-Z0-9]{10})", RegexOption.IGNORE_CASE)
        private val asinRegex = Regex("B0[A-Z0-9]{8}")

        fun classifyIdentifier(raw: String): List<Pair<IdentifierKind, String>> {
            val extracted = amazonUrlRegex.find(raw)?.groupValues?.getOrNull(1) ?: raw
            val cleaned = extracted.trim().uppercase().filter { it.isLetterOrDigit() }
            val result = mutableListOf<Pair<IdentifierKind, String>>()
            // ISBN nur mit gültiger Prüfziffer übernehmen (sonst Fehltreffer bei reinen Zahlen-IDs)
            normalizeIsbn(extracted)?.let { isbn ->
                if (isbn.length != 10 || isbn10ChecksumOk(isbn)) result += IdentifierKind.ISBN to isbn
            }
            // Echte ASINs beginnen mit "B0" – keine beliebigen Wörter als ASIN behandeln
            if (cleaned.matches(asinRegex)) {
                result += IdentifierKind.ASIN to cleaned
            }
            if (cleaned.all { it.isDigit() } && cleaned.length in 5..12) {
                result += IdentifierKind.GOODREADS to cleaned
            }
            // Goodreads-URL (z. B. goodreads.com/book/show/12345) -> ID extrahieren
            Regex("goodreads\\.com/(?:book/show|book)/(\\d+)", RegexOption.IGNORE_CASE)
                .find(raw)?.groupValues?.get(1)?.let { result += IdentifierKind.GOODREADS to it }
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
            // Entferne typische Präfixe wie "ISBN-13:", "ISBN-10:", "ISBN", "EAN-13:", "EAN:"
            val withoutPrefix = raw.trim()
                .replace(Regex("(?i)\\b(?:ISBN|EAN)(?:[-\\s]?(?:13|10))?\\s*[:=]?\\s*"), "")
            val cleaned = withoutPrefix.uppercase().filter { it.isDigit() || it == 'X' }

            // EAN-13 mit 2- oder 5-stelligem Preis-Zusatz (z. B. 978342321999051299)
            if (cleaned.length in listOf(15, 18) &&
                (cleaned.startsWith("978") || cleaned.startsWith("979")) &&
                cleaned.take(13).all { it.isDigit() }
            ) {
                return cleaned.take(13)
            }
            if (cleaned.length == 13 && cleaned.all { it.isDigit() }) return cleaned
            if (cleaned.length == 10 && cleaned.dropLast(1).all { it.isDigit() }) return cleaned

            // Fallback: eingebettete 13-stellige (978/979) oder 10-stellige ISBN mit Bindestrichen/Leerzeichen extrahieren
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
            raw?.let { Regex("\\d{4}").find(it)?.value?.toIntOrNull() }
    }
}
