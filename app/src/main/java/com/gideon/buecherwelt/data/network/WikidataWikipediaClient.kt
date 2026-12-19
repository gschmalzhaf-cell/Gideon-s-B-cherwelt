package com.gideon.buecherwelt.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Strukturierte Buch-Recherche über Wikidata (P179 Reihe, P1545 Bandnummer, P1434 Buch-Universum,
 * P136 Genre, P921 Themen/Motive, P577 Erstveröffentlichung, P1104 Seiten, P1476 Originaltitel)
 * sowie Wikipedia (DE + EN REST-Summary). Arbeitet 100 % ohne API-Key über offene HTTPS-Endpunkte.
 */
class WikidataWikipediaClient(
    private val okHttpClient: OkHttpClient
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun research(
        title: String,
        author: String = "",
        isbn: String? = null
    ): BookMetadata? = withContext(Dispatchers.IO) {
        val cleanTitle = cleanQueryTitle(title)
        if (cleanTitle.isBlank()) return@withContext null

        val wikidataMeta = searchWikidataBook(cleanTitle, author, isbn)
        if (wikidataMeta != null && wikidataMeta.description.length >= 60) {
            return@withContext wikidataMeta
        }

        // Ergänze oder fallbacke auf Wikipedia (DE bevorzugt, dann EN)
        val wikiMeta = searchWikipediaBook(cleanTitle, author)
        when {
            wikidataMeta != null && wikiMeta != null -> MetadataFusion.fuse(
                candidates = listOf(wikidataMeta, wikiMeta),
                targetTitle = cleanTitle,
                targetAuthor = author,
                targetIsbn = isbn
            )
            wikidataMeta != null -> wikidataMeta
            else -> wikiMeta
        }
    }

    private fun searchWikidataBook(title: String, author: String, isbn: String?): BookMetadata? {
        val queries = buildList {
            if (author.isNotBlank()) {
                val surname = author.substringBefore(",").substringBefore("&").trim().substringAfterLast(' ')
                if (surname.length >= 2) add("$title $surname")
            }
            add(title)
        }.distinct()

        for (lang in listOf("de", "en")) {
            for (q in queries) {
                val qids = wbSearchEntities(q, lang)
                if (qids.isEmpty()) continue
                val entities = wbGetEntities(qids.take(4), props = "claims|labels|descriptions|sitelinks")
                for (qid in qids.take(4)) {
                    val entity = entities[qid] ?: continue
                    if (!isLikelyBookEntity(entity, title, author)) continue

                    // Sammle referenzierte QIDs (Reihe, Universum, Genre, Themen, Verlag, Autor)
                    val refQids = collectReferencedQids(entity)
                    val refLabels = if (refQids.isNotEmpty()) fetchLabelsForQids(refQids) else emptyMap()
                    var meta = parseWikidataEntity(entity, refLabels, fallbackIsbn = isbn) ?: continue

                    // Prüfe Autor-Übereinstimmung, sofern Autor bekannt und in Wikidata vorhanden
                    if (author.isNotBlank() && meta.author.isNotBlank() && !authorsCompatible(author, meta.author)) {
                        continue
                    }

                    // Falls Wikipedia-Artikel verlinkt ist, hole den sauberen Klappentext / Zusammenfassung
                    val sitelinks = entity["sitelinks"] as? JsonObject
                    val deWikiTitle = (sitelinks?.get("dewiki") as? JsonObject)?.get("title")?.jsonPrimitive?.content
                    val enWikiTitle = (sitelinks?.get("enwiki") as? JsonObject)?.get("title")?.jsonPrimitive?.content
                    val wikiSummary = deWikiTitle?.let { fetchWikipediaSummary(it, "de") }
                        ?: enWikiTitle?.let { fetchWikipediaSummary(it, "en") }

                    if (wikiSummary != null && wikiSummary.extract.length >= 60) {
                        val langTag = if (deWikiTitle != null) "de" else "en"
                        meta = meta.copy(
                            description = wikiSummary.extract,
                            language = meta.language.ifBlank { langTag },
                            sources = (meta.sources + "Wikipedia").distinct()
                        )
                    }
                    return meta
                }
            }
        }
        return null
    }

    private fun wbSearchEntities(query: String, lang: String): List<String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.wikidata.org/w/api.php?action=wbsearchentities" +
            "&search=$encoded&language=$lang&uselang=$lang&format=json&limit=5"
        val body = httpGet(url) ?: return emptyList()
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            root["search"]?.jsonArray.orEmpty().mapNotNull { el ->
                val obj = el.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val desc = obj["description"]?.jsonPrimitive?.content?.lowercase().orEmpty()
                // Filtere offensichtliche Nicht-Bücher (Filme, Songs, Orte, Personen) direkt aus
                val isFilmOrSong = listOf("film", "movie", "song", "album", "video game", "fernsehserie", "television series", "municipality", "gemeinde")
                    .any { desc.contains(it) && !desc.contains("roman") && !desc.contains("novel") && !desc.contains("buch") && !desc.contains("book") }
                if (isFilmOrSong) null else id
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun wbGetEntities(qids: List<String>, props: String): Map<String, JsonObject> {
        if (qids.isEmpty()) return emptyMap()
        val idsParam = qids.distinct().take(25).joinToString("|")
        val url = "https://www.wikidata.org/w/api.php?action=wbgetentities" +
            "&ids=$idsParam&props=$props&languages=de|en&format=json"
        val body = httpGet(url) ?: return emptyMap()
        return try {
            val root = json.parseToJsonElement(body).jsonObject
            val entities = root["entities"]?.jsonObject ?: return emptyMap()
            entities.mapNotNull { (k, v) -> (v as? JsonObject)?.let { k to it } }.toMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun fetchLabelsForQids(qids: List<String>): Map<String, String> {
        val entities = wbGetEntities(qids, props = "labels")
        return entities.mapNotNull { (qid, obj) ->
            val label = extractBestLabel(obj)
            if (label.isNotBlank()) qid to label else null
        }.toMap()
    }

    private fun searchWikipediaBook(title: String, author: String): BookMetadata? {
        val surname = author.substringBefore(",").substringBefore("&").trim().substringAfterLast(' ')
        for (lang in listOf("de", "en")) {
            val bookHint = if (lang == "de") "Roman" else "novel"
            val q = listOf(title, surname, bookHint).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(q, "UTF-8")
            val url = "https://$lang.wikipedia.org/w/api.php?action=query&list=search" +
                "&srsearch=$encoded&srlimit=4&format=json"
            val body = httpGet(url) ?: continue
            val hits = try {
                json.parseToJsonElement(body).jsonObject["query"]?.jsonObject
                    ?.get("search")?.jsonArray.orEmpty()
                    .mapNotNull { el ->
                        val o = el.jsonObject
                        val pageTitle = o["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val snippet = o["snippet"]?.jsonPrimitive?.content.orEmpty()
                        pageTitle to snippet
                    }
            } catch (_: Exception) {
                emptyList()
            }
            for ((pageTitle, snippet) in hits) {
                val lowerTitle = pageTitle.lowercase()
                val lowerSnippet = snippet.lowercase()
                val targetBase = title.lowercase()
                val titleOk = lowerTitle.contains(targetBase) || targetBase.contains(lowerTitle.substringBefore(" ("))
                if (!titleOk) continue
                val looksLikeBook = listOf("roman", "buch", "novel", "fantasy", "thriller", "trilogie", "buchreihe", "author", "autor", "erschien", "published")
                    .any { lowerSnippet.contains(it) || lowerTitle.contains(it) }
                if (!looksLikeBook) continue
                if (surname.length >= 3 && !lowerSnippet.contains(surname.lowercase()) && !lowerTitle.contains(surname.lowercase())) {
                    // Prüfe Summary unten noch einmal, bevor wir ablehnen
                }
                val summary = fetchWikipediaSummary(pageTitle, lang) ?: continue
                if (surname.length >= 3 && !summary.extract.contains(surname, ignoreCase = true)) {
                    continue
                }
                if (summary.extract.length < 60) continue
                val cleanPageTitle = pageTitle.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "").trim()
                val year = Regex("\\b(19|20)\\d{2}\\b").find(summary.extract)?.value?.toIntOrNull()
                val normalized = GenreNormalizer.normalize(emptyList(), emptyList(), "$cleanPageTitle ${summary.extract}")
                return BookMetadata(
                    title = cleanPageTitle,
                    author = author,
                    publishedYear = year,
                    description = summary.extract.take(1500),
                    categories = normalized.allGenres,
                    language = lang,
                    sources = listOf("Wikipedia")
                )
            }
        }
        return null
    }

    private data class WikiSummary(val title: String, val extract: String)

    private fun fetchWikipediaSummary(pageTitle: String, lang: String): WikiSummary? {
        val encoded = URLEncoder.encode(pageTitle.replace(" ", "_"), "UTF-8")
        val url = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded"
        val body = httpGet(url) ?: return null
        return try {
            val obj = json.parseToJsonElement(body).jsonObject
            val type = obj["type"]?.jsonPrimitive?.content.orEmpty()
            if (type == "disambiguation") return null
            val extract = obj["extract"]?.jsonPrimitive?.content?.trim().orEmpty()
            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (extract.isBlank()) null else WikiSummary(title, extract.take(1600))
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(url: String): String? = try {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "GideonsBuecherwelt/1.9 (Android; https://github.com/gschmalzhaf-cell/Gideon-s-B-cherwelt)")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (resp.isSuccessful) resp.body?.string() else null
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        // Wikidata-Klassen für Bücher / literarische Werke
        private val bookClassQids = setOf(
            "Q7725634",  // literary work
            "Q47461344", // written work
            "Q8261",     // novel
            "Q571",      // book
            "Q149537",   // novella
            "Q747381",   // light novel
            "Q21198342", // manga series
            "Q49084",    // short story
            "Q1279564",  // short story collection
            "Q1667921",  // novel series
            "Q277759",   // book series
            "Q213051",   // non-fiction
            "Q3331189"   // version, edition or translation
        )

        private fun cleanQueryTitle(raw: String): String =
            raw.replace(Regex("\\s*\\([^()]*\\)\\s*$"), "")
                .replace(Regex("\\s*[:–—-]\\s*(?:Band|Bd\\.?|Teil|Book|Roman|Thriller|Fantasy).*$", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { raw.trim() }

        private fun authorsCompatible(expected: String, actual: String): Boolean {
            val expSurname = expected.substringBefore(",").substringBefore("&").trim().lowercase().substringAfterLast(' ')
            val actLower = actual.lowercase()
            if (expSurname.length < 2) return true
            return actLower.contains(expSurname)
        }

        internal fun isLikelyBookEntity(entity: JsonObject, targetTitle: String, targetAuthor: String): Boolean {
            val claims = entity["claims"] as? JsonObject ?: return false
            val instanceOf = extractEntityIdClaims(claims, "P31")
            val hasBookClass = instanceOf.any { it in bookClassQids }
            val hasBookProps = claims.containsKey("P50") || claims.containsKey("P212") || claims.containsKey("P957")
            if (!hasBookClass && !hasBookProps) return false

            val labelDe = extractLabel(entity, "de").lowercase()
            val labelEn = extractLabel(entity, "en").lowercase()
            val descDe = extractDescription(entity, "de").lowercase()
            val descEn = extractDescription(entity, "en").lowercase()
            val allDesc = "$descDe $descEn"
            if (listOf("film", "movie", "fernsehserie", "television", "video game", "videospiel")
                    .any { allDesc.contains(it) } &&
                listOf("roman", "novel", "buch", "book", "literary").none { allDesc.contains(it) }
            ) {
                return false
            }

            val cleanTarget = targetTitle.lowercase().trim()
            val titleMatches = listOf(labelDe, labelEn).any { lbl ->
                lbl.isNotBlank() && (lbl == cleanTarget || lbl.contains(cleanTarget) || cleanTarget.contains(lbl))
            }
            if (!titleMatches) {
                val targetWords = cleanTarget.split(Regex("[^a-zäöüß0-9]+")).filter { it.length >= 3 }
                val labelWords = "$labelDe $labelEn"
                if (targetWords.isEmpty() || targetWords.count { labelWords.contains(it) } * 2 < targetWords.size) {
                    return false
                }
            }
            return true
        }

        internal fun collectReferencedQids(entity: JsonObject): List<String> {
            val claims = entity["claims"] as? JsonObject ?: return emptyList()
            val ids = mutableListOf<String>()
            for (prop in listOf("P50", "P179", "P1434", "P136", "P921", "P123")) {
                ids += extractEntityIdClaims(claims, prop)
            }
            return ids.distinct()
        }

        /**
         * Pure-JVM Parser für eine Wikidata-Entität + aufgelöste QID-Labels.
         */
        fun parseWikidataEntity(
            entity: JsonObject,
            resolvedLabels: Map<String, String>,
            fallbackIsbn: String? = null
        ): BookMetadata? {
            val claims = entity["claims"] as? JsonObject ?: return null
            val title = extractBestLabel(entity)
            if (title.isBlank()) return null

            val authors = extractEntityIdClaims(claims, "P50")
                .mapNotNull { resolvedLabels[it] }
                .distinct()
            val genres = extractEntityIdClaims(claims, "P136")
                .mapNotNull { resolvedLabels[it] }
                .distinct()
            val mainSubjects = extractEntityIdClaims(claims, "P921")
                .mapNotNull { resolvedLabels[it] }
                .distinct()
            val publisher = extractEntityIdClaims(claims, "P123")
                .mapNotNull { resolvedLabels[it] }
                .firstOrNull()
                .orEmpty()
            val universe = extractEntityIdClaims(claims, "P1434")
                .mapNotNull { resolvedLabels[it] }
                .firstOrNull()
                .orEmpty()

            // P179 (part of the series) + Qualifier P1545 (series ordinal)
            var seriesName = ""
            var seriesIndex: Int? = null
            val seriesHints = mutableListOf<String>()
            val p179 = claims["P179"] as? JsonArray
            p179?.forEach { stmtEl ->
                val stmt = stmtEl as? JsonObject ?: return@forEach
                val sQid = extractMainSnakEntityId(stmt) ?: return@forEach
                val sName = resolvedLabels[sQid].orEmpty()
                val ordRaw = extractQualifierString(stmt, "P1545")
                val ord = ordRaw?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() }?.takeIf { it in 1..99 }
                if (sName.isNotBlank()) {
                    seriesHints += if (ord != null) "$sName #$ord" else sName
                    if (seriesName.isBlank()) {
                        seriesName = sName
                        seriesIndex = ord
                    }
                }
            }

            // P577: Erscheinungsjahr
            val year = extractTimeYear(claims, "P577")
            // P1104: Seitenzahl
            val pages = extractQuantityInt(claims, "P1104")?.takeIf { it in 20..3000 }
            // P212 (ISBN-13) / P957 (ISBN-10)
            val isbn13 = extractStringClaim(claims, "P212")?.let { BookMetadataFetcher.normalizeIsbn(it) }
            val isbn10 = extractStringClaim(claims, "P957")?.let { BookMetadataFetcher.normalizeIsbn(it) }
            // P1476: Originaltitel (monolingualtext)
            val origTitle = extractMonolingualText(claims, "P1476")

            val allSubjects = (genres + mainSubjects).distinct()
            val normalizedGenres = GenreNormalizer.normalize(
                rawCategories = genres,
                rawSubjects = allSubjects,
                titleAndDescription = title
            )

            return BookMetadata(
                isbn = isbn13 ?: isbn10 ?: fallbackIsbn,
                title = title,
                author = authors.joinToString(", "),
                publisher = publisher,
                publishedYear = year,
                categories = normalizedGenres.allGenres.ifEmpty { genres.take(6) },
                pageCount = pages,
                seriesHints = seriesHints.distinct(),
                sources = listOf("Wikidata"),
                subjects = allSubjects.take(15),
                originalTitle = origTitle,
                seriesNameHint = seriesName,
                seriesIndexHint = seriesIndex,
                universeHint = universe
            )
        }

        private fun extractBestLabel(entity: JsonObject): String =
            extractLabel(entity, "de").ifBlank { extractLabel(entity, "en") }

        private fun extractLabel(entity: JsonObject, lang: String): String =
            ((entity["labels"] as? JsonObject)?.get(lang) as? JsonObject)
                ?.get("value")?.jsonPrimitive?.content?.trim().orEmpty()

        private fun extractDescription(entity: JsonObject, lang: String): String =
            ((entity["descriptions"] as? JsonObject)?.get(lang) as? JsonObject)
                ?.get("value")?.jsonPrimitive?.content?.trim().orEmpty()

        private fun extractEntityIdClaims(claims: JsonObject, prop: String): List<String> {
            val arr = claims[prop] as? JsonArray ?: return emptyList()
            return arr.mapNotNull { el -> extractMainSnakEntityId(el as? JsonObject ?: return@mapNotNull null) }
        }

        private fun extractMainSnakEntityId(stmt: JsonObject): String? =
            (((stmt["mainsnak"] as? JsonObject)
                ?.get("datavalue") as? JsonObject)
                ?.get("value") as? JsonObject)
                ?.get("id")?.jsonPrimitive?.content

        private fun extractStringClaim(claims: JsonObject, prop: String): String? {
            val arr = claims[prop] as? JsonArray ?: return null
            val first = arr.firstOrNull() as? JsonObject ?: return null
            return ((first["mainsnak"] as? JsonObject)
                ?.get("datavalue") as? JsonObject)
                ?.get("value")?.jsonPrimitive?.content?.trim()
        }

        private fun extractMonolingualText(claims: JsonObject, prop: String): String {
            val arr = claims[prop] as? JsonArray ?: return ""
            val first = arr.firstOrNull() as? JsonObject ?: return ""
            return (((first["mainsnak"] as? JsonObject)
                ?.get("datavalue") as? JsonObject)
                ?.get("value") as? JsonObject)
                ?.get("text")?.jsonPrimitive?.content?.trim().orEmpty()
        }

        private fun extractQualifierString(stmt: JsonObject, prop: String): String? {
            val qualifiers = stmt["qualifiers"] as? JsonObject ?: return null
            val arr = qualifiers[prop] as? JsonArray ?: return null
            val first = arr.firstOrNull() as? JsonObject ?: return null
            return (first["datavalue"] as? JsonObject)
                ?.get("value")?.jsonPrimitive?.content?.trim()
        }

        private fun extractTimeYear(claims: JsonObject, prop: String): Int? {
            val arr = claims[prop] as? JsonArray ?: return null
            val years = arr.mapNotNull { el ->
                val time = (((el as? JsonObject)?.get("mainsnak") as? JsonObject)
                    ?.get("datavalue") as? JsonObject)
                    ?.get("value") as? JsonObject
                val raw = time?.get("time")?.jsonPrimitive?.content ?: return@mapNotNull null
                Regex("""[+-]?(\d{4})""").find(raw)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in 1450..2030 }
            }
            return years.minOrNull()
        }

        private fun extractQuantityInt(claims: JsonObject, prop: String): Int? {
            val arr = claims[prop] as? JsonArray ?: return null
            val first = arr.firstOrNull() as? JsonObject ?: return null
            val amount = (((first["mainsnak"] as? JsonObject)
                ?.get("datavalue") as? JsonObject)
                ?.get("value") as? JsonObject)
                ?.get("amount")?.jsonPrimitive?.content ?: return null
            return amount.trimStart('+').substringBefore('.').toIntOrNull()
        }
    }
}
