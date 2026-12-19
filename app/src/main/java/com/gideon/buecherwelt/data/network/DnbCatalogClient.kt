package com.gideon.buecherwelt.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Client für die Deutsche Nationalbibliothek (DNB) SRU-Schnittstelle mit MARC21-XML-Parser
 * (inkl. oai_dc-Fallback). Liefert erstklassige bibliothekarische Daten für deutschsprachige Bücher:
 * Titel, Untertitel, Originaltitel, Autor:in, Verlag, Erscheinungsjahr, Seitenzahl (300 $a),
 * Buchreihe & Bandnummer (490/830 $a/$v), Sprache (041), Sachgruppen & Schlagwörter (082/084/650/653/655)
 * sowie ggf. den offiziellen DNB-Inhaltstext (Klappentext über 520 $a oder 856 $u).
 */
class DnbCatalogClient(
    private val okHttpClient: OkHttpClient
) {

    suspend fun fetchByIsbn(isbn: String, fetchBlurbLink: Boolean = true): BookMetadata? =
        withContext(Dispatchers.IO) {
            val records = queryMarc21("isbn=$isbn", fallbackIsbn = isbn, maxRecords = 3)
            val best = records.firstOrNull() ?: return@withContext null
            if (fetchBlurbLink && best.description.isBlank()) {
                val blurbUrl = extractBlurbUrlFromRaw(lastRawMarcXml)
                if (blurbUrl != null) {
                    val fetchedBlurb = fetchInhaltstext(blurbUrl)
                    if (!fetchedBlurb.isNullOrBlank()) {
                        return@withContext best.copy(description = fetchedBlurb)
                    }
                }
            }
            best
        }

    suspend fun searchByTitleAuthor(
        title: String,
        author: String = "",
        maxRecords: Int = 6,
        fetchBlurbForFirst: Boolean = false
    ): List<BookMetadata> = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace("\"", "").trim()
        if (cleanTitle.isBlank()) return@withContext emptyList()
        val cleanAuthor = author.replace("\"", "").trim()
        val cql = buildString {
            append("tit=\"$cleanTitle\"")
            if (cleanAuthor.isNotBlank()) {
                val surname = cleanAuthor.substringBefore(",").substringBefore("&").trim().substringAfterLast(' ')
                if (surname.length >= 2) append(" and per=\"$surname\"")
            }
        }
        val records = queryMarc21(cql, fallbackIsbn = null, maxRecords = maxRecords)
        if (records.isEmpty() && cleanAuthor.isNotBlank()) {
            // Breitere Suche ohne strenge Autor-Klausel (z. B. bei Pseudonymen oder Co-Autor:innen)
            return@withContext queryMarc21("tit=\"$cleanTitle\"", fallbackIsbn = null, maxRecords = maxRecords)
        }
        if (fetchBlurbForFirst && records.isNotEmpty() && records.first().description.isBlank()) {
            val blurbUrl = extractBlurbUrlFromRaw(lastRawMarcXml)
            if (blurbUrl != null) {
                val fetchedBlurb = fetchInhaltstext(blurbUrl)
                if (!fetchedBlurb.isNullOrBlank()) {
                    return@withContext listOf(records.first().copy(description = fetchedBlurb)) + records.drop(1)
                }
            }
        }
        records
    }

    @Volatile
    private var lastRawMarcXml: String = ""

    private fun queryMarc21(cql: String, fallbackIsbn: String?, maxRecords: Int): List<BookMetadata> {
        val encoded = URLEncoder.encode(cql, "UTF-8").replace("+", "%20")
        val marcUrl = "https://services.dnb.de/sru/dnb?version=1.1&operation=searchRetrieve" +
            "&query=$encoded&recordSchema=MARC21-xml&maximumRecords=$maxRecords"
        val marcBody = try {
            okHttpClient.newCall(Request.Builder().url(marcUrl).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
        if (!marcBody.isNullOrBlank()) {
            lastRawMarcXml = marcBody
            val parsed = parseMarc21Xml(marcBody, fallbackIsbn)
            if (parsed.isNotEmpty()) return parsed
        }
        // Fallback: oai_dc
        val dcUrl = "https://services.dnb.de/sru/dnb?version=1.1&operation=searchRetrieve" +
            "&query=$encoded&recordSchema=oai_dc&maximumRecords=$maxRecords"
        val dcBody = try {
            okHttpClient.newCall(Request.Builder().url(dcUrl).build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
        return if (!dcBody.isNullOrBlank()) {
            listOfNotNull(parseOaiDcXml(dcBody, fallbackIsbn))
        } else {
            emptyList()
        }
    }

    private fun fetchInhaltstext(url: String): String? = try {
        val safeUrl = url.replace("http://", "https://")
        okHttpClient.newCall(
            Request.Builder()
                .url(safeUrl)
                .header("Accept", "text/html,text/plain;q=0.9")
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string()?.take(25_000) ?: return null
            cleanInhaltstextHtml(raw)
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        private val dnbBlurbUrlRegex = Regex(
            """<subfield[^>]*code="u"[^>]*>(https?://deposit\.dnb\.de/cgi-bin/dokserv\?[^<]+)</subfield>""",
            RegexOption.IGNORE_CASE
        )

        internal fun extractBlurbUrlFromRaw(xml: String): String? {
            if (xml.isBlank()) return null
            // Bevorzuge Inhaltstext-Links (typ=text oder deposit.dnb.de/cgi-bin/dokserv)
            return dnbBlurbUrlRegex.findAll(xml)
                .map { decodeBasicXmlEntities(it.groupValues[1].trim()) }
                .firstOrNull { it.contains("typ=text", ignoreCase = true) || it.contains("dokserv", ignoreCase = true) }
        }

        internal fun cleanInhaltstextHtml(raw: String): String? {
            val stripped = raw
                .replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), " ")
                .let(::decodeBasicXmlEntities)
                .replace(Regex("[ \\t\\r]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
            if (stripped.length < 50) return null
            if (stripped.contains("404", ignoreCase = true) && stripped.length < 150) return null
            return stripped.take(1800)
        }

        /**
         * Parst eine DNB SRU MARC21-XML-Antwort vollständig auf der JVM (ohne Android-APIs).
         */
        fun parseMarc21Xml(xml: String, fallbackIsbn: String? = null): List<BookMetadata> {
            if (xml.isBlank()) return emptyList()
            return try {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isNamespaceAware = true
                }
                val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
                val recordNodes = doc.getElementsByTagNameNS("*", "record")
                val out = mutableListOf<BookMetadata>()
                for (i in 0 until recordNodes.length) {
                    val recEl = recordNodes.item(i) as? Element ?: continue
                    // SRU wraps <record><recordData><record> (MARC record inside SRU record)
                    val datafields = recEl.getElementsByTagNameNS("*", "datafield")
                    if (datafields.length == 0) continue
                    // Skip outer SRU <record> if it contains a nested MARC <record>
                    val nestedRecords = recEl.getElementsByTagNameNS("*", "record")
                    if (nestedRecords.length > 0) continue

                    val parsed = parseMarcRecordElement(recEl, fallbackIsbn)
                    if (parsed != null && parsed.title.isNotBlank()) {
                        out += parsed
                    }
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun parseMarcRecordElement(recordEl: Element, fallbackIsbn: String?): BookMetadata? {
            val fields = mutableMapOf<String, MutableList<Map<String, List<String>>>>()
            val datafieldNodes = recordEl.getElementsByTagNameNS("*", "datafield")
            for (i in 0 until datafieldNodes.length) {
                val df = datafieldNodes.item(i) as? Element ?: continue
                val tag = df.getAttribute("tag").trim()
                if (tag.isEmpty()) continue
                val subMap = mutableMapOf<String, MutableList<String>>()
                val subNodes = df.getElementsByTagNameNS("*", "subfield")
                for (j in 0 until subNodes.length) {
                    val sf = subNodes.item(j) as? Element ?: continue
                    val code = sf.getAttribute("code").trim()
                    val value = sf.textContent?.trim().orEmpty()
                    if (code.isNotEmpty() && value.isNotEmpty()) {
                        subMap.getOrPut(code) { mutableListOf() }.add(value)
                    }
                }
                fields.getOrPut(tag) { mutableListOf() }.add(subMap)
            }

            // 245: Titel + Untertitel + Band/Teil
            val f245 = fields["245"]?.firstOrNull() ?: return null
            val rawTitle = f245["a"]?.firstOrNull().orEmpty()
                .replace(Regex("\\s*[:/;=]\\s*$"), "")
                .trim()
            if (rawTitle.isBlank()) return null
            val rawSubtitle = listOfNotNull(
                f245["b"]?.firstOrNull()?.replace(Regex("\\s*[:/;=]\\s*$"), "")?.trim()?.takeIf { it.isNotBlank() },
                f245["n"]?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() },
                f245["p"]?.firstOrNull()?.replace(Regex("\\s*[:/;=]\\s*$"), "")?.trim()?.takeIf { it.isNotBlank() }
            ).joinToString(" – ")

            // 240 / 765: Originaltitel
            val originalTitle = fields["240"]?.firstOrNull()?.get("a")?.firstOrNull()
                ?: fields["765"]?.firstOrNull()?.get("t")?.firstOrNull()
                ?: ""

            // 100 / 700: Autor:innen (bevorzuge Verfasser / aut)
            val authors = mutableListOf<String>()
            for (tag in listOf("100", "700")) {
                fields[tag].orEmpty().forEach { sf ->
                    val role = (sf["4"].orEmpty() + sf["e"].orEmpty()).joinToString(" ").lowercase()
                    val isTranslatorOrIllustrator = listOf("trl", "übersetz", "ill", "nrt", "sprech", "edt", "herausgeb")
                        .any { role.contains(it) }
                    if (tag == "100" || !isTranslatorOrIllustrator) {
                        val name = sf["a"]?.firstOrNull()?.let(::normalizeDnbAuthor).orEmpty()
                        if (name.isNotBlank() && name !in authors) authors += name
                    }
                }
            }

            // 020: ISBNs
            val isbns = fields["020"].orEmpty().mapNotNull { sf ->
                sf["a"]?.firstOrNull()?.let { BookMetadataFetcher.normalizeIsbn(it) }
            }.distinct()
            val bestIsbn = isbns.firstOrNull { it.length == 13 } ?: isbns.firstOrNull() ?: fallbackIsbn

            // 264 / 260: Verlag & Erscheinungsjahr
            val pubField = fields["264"]?.firstOrNull() ?: fields["260"]?.firstOrNull()
            val publisher = pubField?.get("b")?.firstOrNull()
                ?.replace(Regex("\\s*[,:;]\\s*$"), "")
                ?.trim()
                .orEmpty()
            val year = pubField?.get("c")?.firstOrNull()?.let { BookMetadataFetcher.parseYear(it) }
                ?: fields["264"].orEmpty().firstNotNullOfOrNull { it["c"]?.firstOrNull()?.let(BookMetadataFetcher::parseYear) }

            // 300 $a: Seitenzahl (z. B. "448 Seiten", "512 S.", "XII, 392 S.")
            val pageCount = fields["300"].orEmpty().firstNotNullOfOrNull { sf ->
                sf["a"]?.firstOrNull()?.let(::parsePageCount)
            }

            // 041 $a: Sprache
            val langRaw = fields["041"]?.firstOrNull()?.get("a")?.firstOrNull().orEmpty()
            val language = mapIsoLanguage(langRaw).ifBlank { "de" }

            // 490 / 830 / 800: Buchreihe & Bandnummer
            val seriesHints = mutableListOf<String>()
            var seriesNameHint = ""
            var seriesIndexHint: Int? = null

            for (tag in listOf("490", "830", "800")) {
                fields[tag].orEmpty().forEach { sf ->
                    val sRaw = (if (tag == "800") sf["t"] else sf["a"])?.firstOrNull()
                        ?.replace(Regex("\\s*[;:,/]\\s*$"), "")
                        ?.trim()
                        .orEmpty()
                    val volRaw = sf["v"]?.firstOrNull()?.trim().orEmpty()
                    if (sRaw.length >= 2 && !isPublisherImprintNoise(sRaw)) {
                        val volNum = parseSeriesVolume(volRaw)
                        val hint = if (volRaw.isNotBlank()) "$sRaw ; $volRaw" else sRaw
                        if (hint !in seriesHints) seriesHints += hint
                        if (seriesNameHint.isBlank()) {
                            seriesNameHint = sRaw
                            seriesIndexHint = volNum
                        } else if (seriesIndexHint == null && volNum != null) {
                            seriesIndexHint = volNum
                        }
                    }
                }
            }

            // 520 $a: Abstract / Klappentext
            val description = fields["520"].orEmpty()
                .mapNotNull { it["a"]?.firstOrNull()?.trim() }
                .filter { it.length >= 25 }
                .maxByOrNull { it.length }
                .orEmpty()

            // 082 / 084 / 650 / 653 / 655 / 689: Sachgruppen & Schlagwörter
            val subjects = mutableListOf<String>()
            for (tag in listOf("650", "653", "655", "689")) {
                fields[tag].orEmpty().forEach { sf ->
                    sf["a"].orEmpty().forEach { s ->
                        val cleaned = s.replace(Regex("\\s*[;:,]\\s*$"), "").trim()
                        if (cleaned.length >= 2 && cleaned !in subjects) subjects += cleaned
                    }
                }
            }
            val sachgruppeGenres = mutableListOf<String>()
            for (tag in listOf("082", "084")) {
                fields[tag].orEmpty().forEach { sf ->
                    sf["a"].orEmpty().forEach { code ->
                        GenreNormalizer.mapDnbSachgruppe(code)?.let { g ->
                            if (g !in sachgruppeGenres) sachgruppeGenres += g
                        }
                    }
                }
            }

            val normalizedGenres = GenreNormalizer.normalize(
                rawCategories = sachgruppeGenres,
                rawSubjects = subjects,
                titleAndDescription = "$rawTitle $rawSubtitle $description"
            )

            return BookMetadata(
                isbn = bestIsbn,
                title = rawTitle,
                subtitle = rawSubtitle,
                author = authors.joinToString(", "),
                publisher = publisher,
                publishedYear = year,
                description = description,
                categories = normalizedGenres.allGenres.ifEmpty { subjects.take(6) },
                pageCount = pageCount,
                language = language,
                seriesHints = seriesHints,
                sources = listOf("DNB"),
                subjects = subjects.take(15),
                originalTitle = originalTitle.replace(Regex("\\s*[:/;=]\\s*$"), "").trim(),
                seriesNameHint = seriesNameHint,
                seriesIndexHint = seriesIndexHint
            )
        }

        /**
         * Pure-JVM Fallback-Parser für DNB `oai_dc` XML.
         */
        fun parseOaiDcXml(xml: String, fallbackIsbn: String? = null): BookMetadata? {
            if (xml.isBlank()) return null
            return try {
                val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
                val titles = nodeTexts(doc, "title")
                val rawTitle = titles.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
                val beforeSlash = rawTitle
                    .replace(Regex("^\\[[^\\]]*]\\s*;\\s*"), "")
                    .substringBefore(" / ")
                    .trim()
                val cleanTitle = beforeSlash.substringBefore(" : ").trim()
                val subtitle = if (" : " in beforeSlash) beforeSlash.substringAfter(" : ").trim() else ""
                val creator = nodeTexts(doc, "creator").firstOrNull().orEmpty()
                val cleanAuthor = normalizeDnbAuthor(creator)
                val publisher = nodeTexts(doc, "publisher").firstOrNull()?.substringAfterLast(": ")?.trim().orEmpty()
                val year = nodeTexts(doc, "date").firstNotNullOfOrNull { BookMetadataFetcher.parseYear(it) }
                val description = nodeTexts(doc, "description").firstOrNull { it.length >= 25 }.orEmpty()
                val rawSubjects = nodeTexts(doc, "subject")
                    .map { s -> Regex("^[0-9A-Z]{1,3}\\s+(.*)$").find(s)?.groupValues?.get(1) ?: s }
                    .distinct()
                val isbns = nodeTexts(doc, "identifier").mapNotNull { BookMetadataFetcher.normalizeIsbn(it) }.distinct()
                val language = nodeTexts(doc, "language").firstOrNull()?.let(::mapIsoLanguage).orEmpty().ifBlank { "de" }
                val normalized = GenreNormalizer.normalize(rawSubjects, rawSubjects, "$cleanTitle $subtitle $description")
                BookMetadata(
                    isbn = isbns.firstOrNull { it.length == 13 } ?: isbns.firstOrNull() ?: fallbackIsbn,
                    title = cleanTitle,
                    subtitle = subtitle,
                    author = cleanAuthor,
                    publisher = publisher,
                    publishedYear = year,
                    description = description,
                    categories = normalized.allGenres.ifEmpty { rawSubjects.take(6) },
                    language = language,
                    sources = listOf("DNB"),
                    subjects = rawSubjects.take(12)
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun nodeTexts(doc: org.w3c.dom.Document, localName: String): List<String> {
            val nodes = doc.getElementsByTagNameNS("*", localName)
            val list = mutableListOf<String>()
            for (i in 0 until nodes.length) {
                val text = nodes.item(i)?.textContent?.trim().orEmpty()
                if (text.isNotEmpty()) list += text
            }
            return list
        }

        internal fun normalizeDnbAuthor(raw: String): String {
            val stripped = raw
                .replace(Regex("\\s*\\[[^\\]]*]$"), "")
                .replace(Regex("\\s*,\\s*\\d{4}-\\d{0,4}$"), "")
                .trim()
                .trimEnd(',', '.')
            return if (", " in stripped) {
                val parts = stripped.split(", ", limit = 2)
                "${parts[1].trim()} ${parts[0].trim()}".trim()
            } else {
                stripped
            }
        }

        internal fun parsePageCount(extent: String): Int? {
            // Beispiele: "448 Seiten", "512 S.", "XII, 384 S. : Ill.", "1 Online-Ressource (416 Seiten)"
            val match = Regex("""\b(\d{2,4})\s*(?:Seiten|Seite|S\.|pages|p\.)""", RegexOption.IGNORE_CASE)
                .find(extent)
            val pages = match?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""\b(\d{2,4})\b""").find(extent)?.groupValues?.get(1)?.toIntOrNull()
            return pages?.takeIf { it in 20..3000 }
        }

        internal fun parseSeriesVolume(raw: String): Int? {
            if (raw.isBlank()) return null
            Regex("""\b(\d{1,3})\b""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                ?.takeIf { it in 1..99 }?.let { return it }
            return com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector.extractVolumeNumber(raw)
        }

        private fun isPublisherImprintNoise(series: String): Boolean {
            val l = series.lowercase()
            return listOf(
                "dtv", "rororo", "heyne", "goldmann", "fischer taschenbuch", "ullstein",
                "knaur", "bastei lübbe", "suhrkamp taschenbuch", "insel taschenbuch",
                "piper taschenbuch", "blanvalet", "penhaligon", "lyx", "kiwi", "diogenes",
                "pocket", "taschenbuch", "allgemeine reihe"
            ).any { l == it || l.startsWith("$it ") && l.contains("taschenbuch") }
        }

        internal fun mapIsoLanguage(code: String): String = when (code.trim().lowercase()) {
            "ger", "deu", "de", "deutsch" -> "de"
            "eng", "en", "english" -> "en"
            "fre", "fra", "fr" -> "fr"
            "spa", "es" -> "es"
            "ita", "it" -> "it"
            else -> code.trim().lowercase().take(2)
        }

        private fun decodeBasicXmlEntities(s: String): String = s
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
            .replace("&bdquo;", "„").replace("&ldquo;", "“")
    }
}
