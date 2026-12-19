package com.gideon.buecherwelt.data.network

import com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector

/**
 * Intelligente Multi-Source-Metadaten-Fusion:
 * Führt komplementäre Felder aus mehreren Buch-Quellen (DNB, Google Books, Open Library,
 * Apple Books, Wikidata, Wikipedia, Goodreads, Web) zusammen, validiert Ausreißer,
 * bevorzugt deutsche Klappentexte und schützt vor Verwechslungen (z. B. Band 2 vs. Band 1).
 */
object MetadataFusion {

    private val spamTitleKeywords = listOf(
        "summary of", "study guide", "workbook", "trivia", "analysis of",
        "lektürehilfe", "zusammenfassung", "coloring book", "malbuch", "notizbuch",
        "key takeaways", "quick read"
    )

    private val germanStopWords = listOf(
        " und ", " der ", " die ", " das ", " ein ", " eine ", " nicht ", " mit ",
        " für ", " von ", " sich ", " auch ", " wird ", " über ", " auf ", " ist ", " sein ", " ihr "
    )

    private val englishStopWords = listOf(
        " the ", " and ", " with ", " that ", " this ", " from ", " her ", " his ",
        " into ", " when ", " their ", " about ", " which ", " through ", " world "
    )

    /**
     * Prüft, ob ein Text sehr wahrscheinlich deutschsprachig ist.
     */
    fun isLikelyGerman(text: String): Boolean {
        if (text.length < 20) return false
        val lower = " ${text.lowercase()} "
        val hasUmlauts = text.any { it in "äöüßÄÖÜ" }
        val deHits = germanStopWords.count { lower.contains(it) }
        val enHits = englishStopWords.count { lower.contains(it) }
        return (hasUmlauts && deHits >= 1) || (deHits >= 3 && deHits > enHits)
    }

    /**
     * Führt mehrere Kandidaten zu einem konsolidierten, validierten [BookMetadata]-Datensatz zusammen.
     * Kandidaten, die offensichtlich ein anderes Buch oder einen anderen Band derselben Reihe betreffen,
     * werden vor dem Mergen herausgefiltert.
     */
    fun fuse(
        candidates: List<BookMetadata>,
        targetTitle: String = "",
        targetAuthor: String = "",
        targetIsbn: String? = null,
        preferredLanguage: String = "de"
    ): BookMetadata? {
        val valid = candidates
            .filter { it.title.isNotBlank() && !isSpamTitle(it.title, targetTitle) }
        if (valid.isEmpty()) return null

        val targetNorm = normalizeForMatch(targetTitle)
        val targetVol = SeriesUniverseDetector.extractVolumeNumber(targetTitle)

        // Bewerte jeden Kandidaten, um den besten Anker-Datensatz zu bestimmen
        val scored = valid.map { cand ->
            cand to scoreAnchor(cand, targetTitle, targetAuthor, targetIsbn, preferredLanguage)
        }.sortedByDescending { it.second }

        val anchor = scored.first().first
        val anchorVol = targetVol
            ?: anchor.seriesIndexHint
            ?: SeriesUniverseDetector.extractVolumeNumber("${anchor.title} ${anchor.subtitle}")

        // Nur wirklich kompatible Kandidaten (gleiches Buch, gleicher Band) werden verschmolzen!
        val compatible = scored
            .map { it.first }
            .filter { cand ->
                cand === anchor || areSameBook(anchor, cand, targetNorm, targetAuthor, anchorVol)
            }

        val allSources = compatible
            .flatMap { it.sources }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { sourceDisplayOrder(it) }

        val bestIsbn = pickBestIsbn(compatible, targetIsbn)
        val bestTitle = pickBestTitle(compatible, preferredLanguage)
        val bestSubtitle = pickBestSubtitle(compatible, bestTitle)
        val bestAuthor = pickBestAuthor(compatible, targetAuthor)
        val bestPublisher = pickBestPublisher(compatible)
        val bestYear = pickBestYear(compatible)
        val bestPageCount = pickBestPageCount(compatible)
        val bestLanguage = pickBestLanguage(compatible, preferredLanguage)
        val bestDescription = pickBestDescription(compatible, preferredLanguage)
        val bestCover = pickBestCover(compatible)
        val bestOriginalTitle = compatible.firstNotNullOfOrNull { it.originalTitle.takeIf { s -> s.isNotBlank() } }.orEmpty()

        val allSubjects = compatible
            .flatMap { it.subjects + it.categories }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(25)

        val normalizedGenres = GenreNormalizer.normalize(
            rawCategories = compatible.flatMap { it.categories }.distinct(),
            rawSubjects = allSubjects,
            titleAndDescription = "$bestTitle $bestSubtitle $bestDescription"
        )

        val allSeriesHints = compatible
            .flatMap { cand ->
                buildList {
                    if (cand.seriesNameHint.isNotBlank()) {
                        add(
                            if (cand.seriesIndexHint != null) "${cand.seriesNameHint} #${cand.seriesIndexHint}"
                            else cand.seriesNameHint
                        )
                    }
                    addAll(cand.seriesHints)
                }
            }
            .distinct()

        // Strukturierte Serien-Hinweise: DNB & Wikidata haben höchste Zuverlässigkeit
        val bestSeriesName = compatible
            .sortedByDescending { seriesSourcePriority(it) }
            .firstNotNullOfOrNull { it.seriesNameHint.takeIf { s -> s.isNotBlank() } }
            .orEmpty()
        val bestSeriesIndex = compatible
            .sortedByDescending { seriesSourcePriority(it) }
            .firstNotNullOfOrNull { it.seriesIndexHint?.takeIf { idx -> idx in 1..99 } }
        val bestUniverse = compatible
            .sortedByDescending { seriesSourcePriority(it) }
            .firstNotNullOfOrNull { it.universeHint.takeIf { s -> s.isNotBlank() } }
            .orEmpty()

        return BookMetadata(
            isbn = bestIsbn,
            title = bestTitle,
            subtitle = bestSubtitle,
            author = bestAuthor,
            publisher = bestPublisher,
            publishedYear = bestYear,
            description = bestDescription,
            categories = normalizedGenres.allGenres.ifEmpty { compatible.flatMap { it.categories }.distinct().take(6) },
            coverUrl = bestCover,
            pageCount = bestPageCount,
            language = bestLanguage,
            seriesHints = allSeriesHints,
            sources = allSources,
            subjects = allSubjects,
            originalTitle = bestOriginalTitle,
            seriesNameHint = bestSeriesName,
            seriesIndexHint = bestSeriesIndex,
            universeHint = bestUniverse
        )
    }

    internal fun areSameBook(
        anchor: BookMetadata,
        other: BookMetadata,
        targetNorm: String,
        targetAuthor: String,
        anchorVol: Int?
    ): Boolean {
        // Exakter ISBN-Match -> garantiert dasselbe Buch
        val aIsbn = anchor.isbn?.let { BookMetadataFetcher.normalizeIsbn(it) }
        val oIsbn = other.isbn?.let { BookMetadataFetcher.normalizeIsbn(it) }
        if (aIsbn != null && oIsbn != null && aIsbn == oIsbn) return true

        // Bandnummer-Schutz: Wenn beide eine explizite Bandnummer haben und diese sich unterscheiden -> ablehnen!
        val otherVol = other.seriesIndexHint
            ?: SeriesUniverseDetector.extractVolumeNumber("${other.title} ${other.subtitle}")
        if (anchorVol != null && otherVol != null && anchorVol != otherVol) {
            return false
        }

        // Autor-Prüfung (falls beide bekannt)
        val refAuthor = targetAuthor.ifBlank { anchor.author }
        if (refAuthor.isNotBlank() && other.author.isNotBlank()) {
            val refSurname = extractSurname(refAuthor)
            val otherLower = other.author.lowercase()
            if (refSurname.length >= 3 && !otherLower.contains(refSurname)) {
                return false
            }
        }

        // Titel-Ähnlichkeit (inkl. Originaltitel-Match für Übersetzungen, z. B. Wikidata/EN-Ausgaben)
        val anchorTitles = listOf(anchor.title, anchor.originalTitle, targetNorm)
            .map(::normalizeForMatch)
            .filter { it.length >= 3 }
        val otherTitles = listOf(other.title, other.originalTitle)
            .map(::normalizeForMatch)
            .filter { it.length >= 3 }

        for (at in anchorTitles) {
            for (ot in otherTitles) {
                if (at == ot || at.contains(ot) || ot.contains(at)) return true
                val aWords = at.split(' ').filter { it.length >= 3 }.toSet()
                val oWords = ot.split(' ').filter { it.length >= 3 }.toSet()
                if (aWords.isNotEmpty() && oWords.isNotEmpty()) {
                    val overlap = aWords.intersect(oWords).size
                    val minSize = minOf(aWords.size, oWords.size)
                    if (overlap * 100 / minSize >= 60) return true
                }
            }
        }
        return false
    }

    private fun scoreAnchor(
        cand: BookMetadata,
        targetTitle: String,
        targetAuthor: String,
        targetIsbn: String?,
        preferredLanguage: String
    ): Int {
        var score = 0
        if (targetIsbn != null && cand.isbn != null) {
            val tNorm = BookMetadataFetcher.normalizeIsbn(targetIsbn)
            val cNorm = BookMetadataFetcher.normalizeIsbn(cand.isbn)
            if (tNorm != null && tNorm == cNorm) score += 60
        }
        val tNorm = normalizeForMatch(targetTitle)
        val cNorm = normalizeForMatch(cand.title)
        if (tNorm.isNotBlank()) {
            when {
                cNorm == tNorm -> score += 50
                cNorm.startsWith(tNorm) || tNorm.startsWith(cNorm) -> score += 35
                cNorm.contains(tNorm) || tNorm.contains(cNorm) -> score += 22
            }
        }
        if (targetAuthor.isNotBlank() && cand.author.isNotBlank()) {
            val surname = extractSurname(targetAuthor)
            if (surname.length >= 2 && cand.author.lowercase().contains(surname)) score += 30
            else score -= 35
        }
        if ("DNB" in cand.sources) score += 16
        if ("Google Books" in cand.sources) score += 12
        if ("Apple Books" in cand.sources) score += 10
        if ("Open Library" in cand.sources) score += 8
        if (cand.language.equals(preferredLanguage, ignoreCase = true)) score += 10
        if (!cand.coverUrl.isNullOrBlank()) score += 10
        if (cand.description.length >= 80) score += 10
        if ((cand.pageCount ?: 0) in 20..3000) score += 6
        return score
    }

    private fun pickBestIsbn(list: List<BookMetadata>, targetIsbn: String?): String? {
        val normalizedTarget = targetIsbn?.let { BookMetadataFetcher.normalizeIsbn(it) }
        val all = (listOfNotNull(normalizedTarget) + list.mapNotNull { it.isbn?.let(BookMetadataFetcher::normalizeIsbn) }).distinct()
        return all.firstOrNull { it.length == 13 } ?: all.firstOrNull()
    }

    private fun pickBestTitle(list: List<BookMetadata>, preferredLanguage: String): String {
        val preferred = list.firstOrNull {
            ("DNB" in it.sources || it.language.equals(preferredLanguage, ignoreCase = true)) &&
                it.title.isNotBlank() &&
                !it.title.equals(it.title.uppercase())
        }
        return (preferred ?: list.first()).title.trim()
    }

    private fun pickBestSubtitle(list: List<BookMetadata>, bestTitle: String): String {
        val titleLower = bestTitle.lowercase()
        return list
            .map { it.subtitle.trim() }
            .filter { it.isNotBlank() && !it.equals(titleLower, ignoreCase = true) }
            .sortedByDescending { sub ->
                var s = 0
                if (isLikelyGerman(sub)) s += 20
                if (sub.length in 6..120) s += 10
                s
            }
            .firstOrNull()
            .orEmpty()
    }

    private fun pickBestAuthor(list: List<BookMetadata>, targetAuthor: String): String {
        val candidates = list.map { it.author.trim() }.filter { it.isNotBlank() }
        if (candidates.isEmpty()) return targetAuthor.trim()
        return candidates.maxByOrNull { a ->
            var s = 0
            if ("," !in a) s += 15 // "Vorname Nachname" bevorzugen
            if (a != a.uppercase() && a != a.lowercase()) s += 10
            if (a.length in 5..60) s += 5
            s
        }.orEmpty()
    }

    private fun pickBestPublisher(list: List<BookMetadata>): String {
        val prioritized = list.sortedByDescending { cand ->
            when {
                "DNB" in cand.sources -> 30
                "Google Books" in cand.sources -> 20
                "Apple Books" in cand.sources -> 15
                "Open Library" in cand.sources -> 10
                else -> 5
            }
        }
        return prioritized
            .map { it.publisher.substringAfterLast(": ").trim().trimEnd(',', ';') }
            .firstOrNull { it.length >= 2 }
            .orEmpty()
    }

    private fun pickBestYear(list: List<BookMetadata>): Int? {
        val valid = list.mapNotNull { cand ->
            val y = cand.publishedYear?.takeIf { it in 1450..2030 } ?: return@mapNotNull null
            val prio = when {
                "DNB" in cand.sources -> 30
                "Google Books" in cand.sources -> 22
                "Apple Books" in cand.sources -> 18
                "Wikidata" in cand.sources -> 16
                else -> 10
            }
            y to prio
        }
        return valid.maxByOrNull { it.second }?.first
    }

    private fun pickBestPageCount(list: List<BookMetadata>): Int? {
        val valid = list.mapNotNull { cand ->
            val p = cand.pageCount?.takeIf { it in 20..3000 } ?: return@mapNotNull null
            val prio = when {
                "DNB" in cand.sources -> 35
                "Google Books" in cand.sources -> 25
                "Open Library" in cand.sources -> 18
                "Goodreads" in cand.sources -> 15
                "Wikidata" in cand.sources -> 12
                else -> 8
            }
            p to prio
        }
        return valid.maxByOrNull { it.second }?.first
    }

    private fun pickBestLanguage(list: List<BookMetadata>, preferredLanguage: String): String {
        val langs = list.map { it.language.trim().lowercase() }.filter { it.isNotBlank() }
        if (langs.any { it == preferredLanguage }) return preferredLanguage
        return langs.firstOrNull().orEmpty()
    }

    private fun pickBestDescription(list: List<BookMetadata>, preferredLanguage: String): String {
        val candidates = list
            .map { cand ->
                val cleaned = cleanDescription(cand.description)
                cand to cleaned
            }
            .filter { (_, desc) -> desc.length >= 35 && !isBoilerplateDescription(desc) }

        if (candidates.isEmpty()) {
            return list.firstOrNull { it.description.isNotBlank() }?.description?.let(::cleanDescription).orEmpty()
        }

        return candidates.maxByOrNull { (cand, desc) ->
            var s = 0
            val german = isLikelyGerman(desc) || cand.language.equals("de", ignoreCase = true)
            if (preferredLanguage.equals("de", ignoreCase = true)) {
                if (german) s += 80 else s -= 20
            }
            if ("DNB" in cand.sources || "Apple Books" in cand.sources) s += 15
            if ("Google Books" in cand.sources) s += 12
            if ("Wikipedia" in cand.sources) s += 8
            // Bevorzuge informative Klappentexte (180..1500 Zeichen) statt 1-Satz-Stubs
            s += when {
                desc.length in 180..1600 -> 30
                desc.length in 80..179 -> 18
                desc.length > 1600 -> 20
                else -> 5
            }
            s
        }?.second.orEmpty()
    }

    private fun pickBestCover(list: List<BookMetadata>): String? {
        val urls = list.mapNotNull { cand ->
            val url = cand.coverUrl?.trim()?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val prio = when {
                url.contains("mzstatic.com") -> 35 // Apple Books 600x600 hochauflösend
                url.contains("books.google") && (url.contains("zoom=1") || url.contains("large")) -> 30
                url.contains("gr-assets.com") -> 26
                url.contains("books.google") -> 24
                url.contains("covers.openlibrary.org/b/id/") -> 20
                url.contains("covers.openlibrary.org/b/isbn/") -> 10
                else -> 18
            }
            url to prio
        }
        return urls.maxByOrNull { it.second }?.first
    }

    private fun seriesSourcePriority(cand: BookMetadata): Int = when {
        "DNB" in cand.sources -> 40
        "Wikidata" in cand.sources -> 38
        "Audnex" in cand.sources -> 34
        "Open Library" in cand.sources -> 24
        else -> 10
    }

    private fun sourceDisplayOrder(source: String): Int = when (source) {
        "DNB" -> 1
        "Google Books" -> 2
        "Open Library" -> 3
        "Apple Books" -> 4
        "Wikidata" -> 5
        "Wikipedia" -> 6
        "Goodreads" -> 7
        "Audnex" -> 8
        "Web" -> 9
        else -> 10
    }

    private fun cleanDescription(raw: String): String = raw
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(Regex("[ \\t\\r]+"), " ")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()

    private fun isBoilerplateDescription(desc: String): Boolean {
        val l = desc.lowercase()
        return l.startsWith("no description available") ||
            l.startsWith("beschreibung folgt") ||
            l.startsWith("cover image") ||
            l == "n/a"
    }

    private fun isSpamTitle(title: String, targetTitle: String): Boolean {
        val l = title.lowercase()
        val t = targetTitle.lowercase()
        return spamTitleKeywords.any { kw -> l.contains(kw) && !t.contains(kw) }
    }

    private fun normalizeForMatch(raw: String): String = raw
        .lowercase()
        .replace(Regex("\\s*\\([^()]*\\)\\s*$"), "")
        .replace(Regex("[^a-zäöüß0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun extractSurname(author: String): String {
        val primary = author.substringBefore("&").substringBefore(";").trim()
        return if ("," in primary) {
            primary.substringBefore(",").trim().lowercase()
        } else {
            primary.substringAfterLast(' ').trim().lowercase()
        }
    }
}
