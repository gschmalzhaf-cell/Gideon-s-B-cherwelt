package com.gideon.buecherwelt.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Internet-Recherche für Buchmetadaten:
 * 1) Fallback für den Cover-Scan (OCR + LLM-Hinweis -> Websuche -> Meta-Tags + Schema.org JSON-LD).
 * 2) Ergänzende Tiefenrecherche für fehlende Buchpunkte (Klappentext, Seitenzahl, Verlag, Genre, Reihe),
 *    wenn Katalog-APIs lückenhaft sind – nutzt strukturierte Schema.org/Book JSON-LD-Blöcke
 *    auf öffentlichen Verlags- und Buchhandelsseiten (ohne API-Key, strikt CAPTCHA-frei).
 */
class WebBookResearch(private val okHttpClient: OkHttpClient) {

    /** Ein Treffer einer Websuche. */
    data class WebHit(val url: String, val title: String)

    /**
     * Sucht im Web nach einem Buch anhand der OCR-Cover-Zeilen und optional eines
     * LLM-erkannten Titels/Autors. Liefert die Metadaten des ersten plausiblen Treffers.
     */
    suspend fun research(ocrLines: List<String>, llmTitle: String?, llmAuthor: String?): BookMetadata? =
        withContext(Dispatchers.IO) {
            val queries = buildQueries(ocrLines, llmTitle, llmAuthor)
            for (query in queries) {
                var hits = searchWeb(query)
                if (hits.isEmpty()) hits = searchWeb("$query buch")
                for (hit in hits.filter { it.url.startsWith("http") }.take(4)) {
                    val html = fetch(hit.url) ?: continue
                    if (isBlockedPage(html)) continue
                    val meta = extractMetadata(html, query)
                    if (meta != null && isPlausible(meta, query)) {
                        return@withContext meta
                    }
                }
            }
            null
        }

    /**
     * Gezielte Web-Recherche für fehlende Buch-Attribute (z. B. Klappentext, Seitenzahl, Verlag, Genre)
     * anhand von Titel, Autor:in und optionaler ISBN.
     */
    suspend fun researchMissingFields(
        title: String,
        author: String = "",
        isbn: String? = null
    ): BookMetadata? = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return@withContext null
        val surname = author.substringBefore(",").substringBefore("&").trim().substringAfterLast(' ')
        val query = buildString {
            if (!isbn.isNullOrBlank()) {
                append(isbn.trim())
                append(" ")
            }
            append("\"$cleanTitle\"")
            if (surname.length >= 2) append(" $surname")
            append(" Buch")
        }
        val hits = searchWeb(query)
        val collected = mutableListOf<BookMetadata>()
        for (hit in prioritizeBookDomains(hits).take(4)) {
            val html = fetch(hit.url) ?: continue
            if (isBlockedPage(html)) continue
            val meta = extractMetadata(html, "$cleanTitle $author")
            if (meta != null && isPlausible(meta, "$cleanTitle $author")) {
                collected += meta
                if (meta.description.length >= 120 && meta.pageCount != null && meta.publisher.isNotBlank()) {
                    break
                }
            }
        }
        if (collected.isEmpty()) return@withContext null
        MetadataFusion.fuse(
            candidates = collected,
            targetTitle = cleanTitle,
            targetAuthor = author,
            targetIsbn = isbn
        )
    }

    private fun prioritizeBookDomains(hits: List<WebHit>): List<WebHit> {
        val preferred = listOf(
            "thalia.de", "hugendubel.de", "lovelybooks.de", "luebbe.de", "penguin.de",
            "carlsen.de", "piper.de", "rowohlt.de", "fischerverlage.de", "dtv.de",
            "droemer-knaur.de", "loewe-verlag.de", "ullstein.de", "osander.de", "osiander.de",
            "buchhandel.de", "buecher.de", "medimops.de", "goodreads.com", "storygraph.com"
        )
        return hits
            .filter { it.url.startsWith("http") }
            .sortedByDescending { hit ->
                val u = hit.url.lowercase()
                if (preferred.any { u.contains(it) }) 1 else 0
            }
    }

    /** Baut Suchanfragen aus LLM-Ergebnis und OCR-Zeilen (Titel/Autor-Kombinationen zuerst). */
    private fun buildQueries(ocrLines: List<String>, llmTitle: String?, llmAuthor: String?): List<String> {
        val out = mutableListOf<String>()
        if (!llmTitle.isNullOrBlank()) {
            out += if (!llmAuthor.isNullOrBlank()) "$llmTitle $llmAuthor" else llmTitle.trim()
        }
        val lines = ocrLines
            .map { it.trim() }
            .filter { it.any(Char::isLetter) && it.length in 4..80 }
            .distinct()
            .take(6)
        if (lines.size >= 2) out += "${lines[0]} ${lines[1]}"
        if (lines.size >= 3) out += "${lines[0]} ${lines[1]} ${lines[2]}"
        out += lines.take(3)
        return out
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 3 }
            .distinct()
            .take(4)
    }

    /** Websuche über DuckDuckGo (html + lite) und Bing – jeweils ohne API-Key. */
    private suspend fun searchWeb(query: String): List<WebHit> {
        val q = URLEncoder.encode(query, "UTF-8")
        val ddg = fetch("https://html.duckduckgo.com/html/?q=$q")?.let(::parseDdg).orEmpty()
        if (ddg.isNotEmpty()) return ddg
        val lite = fetch("https://lite.duckduckgo.com/lite/?q=$q")?.let(::parseDdgLite).orEmpty()
        if (lite.isNotEmpty()) return lite
        return fetch("https://www.bing.com/search?q=$q&count=15")?.let(::parseBing).orEmpty()
    }

    private fun parseDdg(html: String): List<WebHit> =
        Regex(
            "<a[^>]+class=\"[^\"]*result__a[^\"]*\"[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(html).mapNotNull { m ->
            val url = decodeDdgRedirect(m.groupValues[1])
            val title = cleanText(m.groupValues[2])
            if (url.startsWith("http") && title.isNotBlank()) WebHit(url, title) else null
        }.toList()

    private fun parseDdgLite(html: String): List<WebHit> =
        Regex(
            "<a[^>]+class='result-link'[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(html).mapNotNull { m ->
            val url = m.groupValues[1]
            val title = cleanText(m.groupValues[2])
            if (url.startsWith("http") && title.isNotBlank()) WebHit(url, title) else null
        }.toList()

    private fun parseBing(html: String): List<WebHit> =
        Regex(
            "<h2[^>]*>\\s*<a[^>]+href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).findAll(html).mapNotNull { m ->
            val url = m.groupValues[1]
            val title = cleanText(m.groupValues[2])
            if (url.startsWith("http") && title.isNotBlank()) WebHit(url, title) else null
        }.toList()

    private fun decodeDdgRedirect(href: String): String {
        if (href.contains("uddg=")) {
            val enc = Regex("uddg=([^&]+)").find(href)?.groupValues?.get(1)
            if (enc != null) return runCatching { URLDecoder.decode(enc, "UTF-8") }.getOrDefault(href)
        }
        return if (href.startsWith("//")) "https:$href" else href
    }

    /** Lädt eine Seite (GET) und liefert den HTML-Body (gekappt). */
    private suspend fun fetch(url: String): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) GideonsBuecherwelt/1.9")
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8")
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                if (body.length > 1_500_000) body.take(1_500_000) else body
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        private val jsonLdScriptRegex = Regex(
            """<script[^>]+type=["']application/ld\+json["'][^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE
        )

        private fun isBlockedPage(html: String): Boolean =
            html.contains("captcha", ignoreCase = true) ||
                html.contains("Robot Check", ignoreCase = true) ||
                html.contains("validateCaptcha", ignoreCase = true) ||
                html.contains("cf-challenge", ignoreCase = true)

        /**
         * Extrahiert Buch-Metadaten aus HTML: kombiniert strukturierte Schema.org/Book JSON-LD-Blöcke
         * mit OpenGraph-/Meta-Tags (100 % pure JVM).
         */
        fun extractMetadata(html: String, query: String = ""): BookMetadata? {
            val fromJsonLd = extractSchemaOrgBook(html)
            val metas = metaTags(html)
            val titleTag = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1).orEmpty()
            var metaTitle = cleanText(metas["og:title"] ?: titleTag)
            if (metaTitle.length < 3) metaTitle = cleanText(query)
            val isbnRaw = Regex("97[89][0-9\\-\\s]{9,16}[0-9Xx]").find(html)?.value
            val metaIsbn = isbnRaw?.let { runCatching { BookMetadataFetcher.normalizeIsbn(it) }.getOrNull() }
            val metaAuthor = cleanText(metas["author"].orEmpty()).take(80)
            val metaDesc = cleanText(metas["og:description"] ?: metas["description"].orEmpty()).take(1200)
            val metaCover = metas["og:image"]?.take(500)
            val metaYear = Regex("\\b(19|20)\\d{2}\\b").find(metaDesc)?.value?.toIntOrNull()
            val metaPages = Regex("""\b(\d{2,4})\s*(?:Seiten|pages)\b""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 20..3000 }

            val fallback = BookMetadata(
                isbn = metaIsbn,
                title = metaTitle,
                author = metaAuthor,
                description = metaDesc,
                coverUrl = metaCover,
                publishedYear = metaYear,
                pageCount = metaPages,
                sources = listOf("Web")
            )
            if (fromJsonLd == null) return fallback
            return fromJsonLd.copy(
                isbn = fromJsonLd.isbn ?: fallback.isbn,
                title = fromJsonLd.title.ifBlank { fallback.title },
                author = fromJsonLd.author.ifBlank { fallback.author },
                description = if (fromJsonLd.description.length >= 60) fromJsonLd.description else fallback.description.ifBlank { fromJsonLd.description },
                coverUrl = fromJsonLd.coverUrl ?: fallback.coverUrl,
                publishedYear = fromJsonLd.publishedYear ?: fallback.publishedYear,
                pageCount = fromJsonLd.pageCount ?: fallback.pageCount,
                sources = (fromJsonLd.sources + "Web").distinct()
            )
        }

        /**
         * Extrahiert Schema.org `@type: "Book"` aus `<script type="application/ld+json">` Blöcken.
         */
        fun extractSchemaOrgBook(html: String): BookMetadata? {
            for (match in jsonLdScriptRegex.findAll(html)) {
                val raw = match.groupValues[1].trim()
                if (raw.isBlank()) continue
                val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: continue
                val bookObj = findBookJsonObject(parsed) ?: continue
                val title = cleanText(strField(bookObj, "name"))
                if (title.isBlank()) continue
                val author = extractNameList(bookObj["author"]).joinToString(", ")
                val publisher = extractNameList(bookObj["publisher"]).firstOrNull().orEmpty()
                val isbn = strField(bookObj, "isbn").let { if (it.isNotBlank()) BookMetadataFetcher.normalizeIsbn(it) else null }
                val pages = bookObj["numberOfPages"]?.let { el ->
                    (el as? JsonPrimitive)?.content?.filter { it.isDigit() }?.toIntOrNull()?.takeIf { it in 20..3000 }
                }
                val year = BookMetadataFetcher.parseYear(strField(bookObj, "datePublished"))
                val lang = DnbCatalogClient.mapIsoLanguage(strField(bookObj, "inLanguage"))
                val desc = cleanText(strField(bookObj, "description")).take(1600)
                val cover = extractImageUrl(bookObj["image"])
                val rawGenres = extractStringList(bookObj["genre"])
                val seriesHints = extractNameList(bookObj["isPartOf"])
                val normalized = GenreNormalizer.normalize(rawGenres, rawGenres, "$title $desc")

                return BookMetadata(
                    isbn = isbn,
                    title = title,
                    author = author,
                    publisher = publisher,
                    publishedYear = year,
                    description = desc,
                    categories = normalized.allGenres.ifEmpty { rawGenres.take(6) },
                    coverUrl = cover,
                    pageCount = pages,
                    language = lang,
                    seriesHints = seriesHints,
                    sources = listOf("Web"),
                    subjects = rawGenres.take(10),
                    seriesNameHint = seriesHints.firstOrNull().orEmpty()
                )
            }
            return null
        }

        private fun findBookJsonObject(el: JsonElement): JsonObject? = when (el) {
            is JsonObject -> {
                val types = extractStringList(el["@type"]).map { it.lowercase() }
                if (types.any { it == "book" || it.endsWith("/book") || it == "audiobook" }) {
                    el
                } else {
                    el["@graph"]?.let(::findBookJsonObject)
                        ?: el["mainEntity"]?.let(::findBookJsonObject)
                }
            }
            is JsonArray -> el.firstNotNullOfOrNull(::findBookJsonObject)
            else -> null
        }

        private fun strField(obj: JsonObject, key: String): String =
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()

        private fun extractStringList(el: JsonElement?): List<String> = when (el) {
            is JsonPrimitive -> if (el.isString && el.content.isNotBlank()) listOf(cleanText(el.content)) else emptyList()
            is JsonArray -> el.flatMap(::extractStringList).distinct()
            else -> emptyList()
        }

        private fun extractNameList(el: JsonElement?): List<String> = when (el) {
            is JsonPrimitive -> if (el.isString && el.content.isNotBlank()) listOf(cleanText(el.content)) else emptyList()
            is JsonObject -> {
                val n = strField(el, "name")
                if (n.isNotBlank()) listOf(cleanText(n)) else emptyList()
            }
            is JsonArray -> el.flatMap(::extractNameList).distinct()
            else -> emptyList()
        }

        private fun extractImageUrl(el: JsonElement?): String? = when (el) {
            is JsonPrimitive -> if (el.isString && el.content.startsWith("http")) el.content.trim() else null
            is JsonObject -> strField(el, "url").takeIf { it.startsWith("http") }
            is JsonArray -> el.firstNotNullOfOrNull(::extractImageUrl)
            else -> null
        }

        /** Nur plausible Treffer akzeptieren: ISBN vorhanden oder Titel enthält Suchwort. */
        internal fun isPlausible(meta: BookMetadata, query: String): Boolean {
            val t = meta.title.lowercase()
            if (t.length < 3 || t.length > 140) return false
            if (meta.isbn != null) return true
            val words = query.lowercase()
                .split(Regex("[^a-zäöüß0-9]+"))
                .filter { it.length >= 4 && it !in setOf("buch", "books", "roman", "novel") }
            return words.any { t.contains(it) }
        }

        /** Alle <meta>-Tags als Attribut-Map (property/name -> content). */
        private fun metaTags(html: String): Map<String, String> {
            val map = mutableMapOf<String, String>()
            Regex("<meta\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).forEach { m ->
                val tag = m.value
                val key = attr(tag, "property") ?: attr(tag, "name") ?: return@forEach
                val content = attr(tag, "content") ?: return@forEach
                map[key.lowercase()] = content
            }
            return map
        }

        private fun attr(tag: String, name: String): String? =
            Regex("$name\\s*=\\s*\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)
                ?: Regex("$name\\s*=\\s*'([^']*)'", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)

        internal fun cleanText(s: String): String = decodeHtmlEntitiesPure(
            s.replace(Regex("<[^>]+>"), " ")
        )
            .replace(Regex("\\s+"), " ")
            .let { if (it.contains(" | ")) it.substringBefore(" | ") else it }
            .trim()
            .trimEnd('-', '–', '—', ':', ';', '.', ',')

        private fun decodeHtmlEntitiesPure(raw: String): String {
            var out = raw
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .replace("&auml;", "ä").replace("&ouml;", "ö").replace("&uuml;", "ü")
                .replace("&Auml;", "Ä").replace("&Ouml;", "Ö").replace("&Uuml;", "Ü")
                .replace("&szlig;", "ß").replace("&ndash;", "–").replace("&mdash;", "—")
                .replace("&bdquo;", "„").replace("&ldquo;", "“").replace("&hellip;", "…")
                .replace("&raquo;", "»").replace("&laquo;", "«")
            // Numerische HTML-Entities (z. B. &#228; oder &#xE4;)
            out = Regex("&#(\\d+);").replace(out) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
            out = Regex("&#x([0-9a-fA-F]+);").replace(out) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
            }
            return out
        }
    }
}
