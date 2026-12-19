package com.gideon.buecherwelt.domain.analysis

import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.model.Book
import kotlin.math.abs

enum class ReadingMood(val label: String, val emoji: String) {
    ALL("Alle", "✨"),
    NEXT_IN_SERIES("Fortsetzung", "📖"),
    DARK("Düster", "🌙"),
    ROMANTIC("Romantisch", "❤️"),
    MAGICAL("Magisch", "🐉"),
    THRILLING("Spannend", "⚡"),
    COZY("Wohlfühl", "☕"),
    SHORT("Kurz", "⏱")
}

data class SmartSearchResult(
    val bookIds: List<Long>,
    val explanation: String,
    val activeHints: List<String> = emptyList()
)

data class SeriesProgress(
    val seriesName: String,
    val universeName: String,
    val author: String,
    val ownedBooks: List<Book>,
    val readCount: Int,
    val readingCount: Int,
    val plannedCount: Int,
    val nextUnreadBook: Book?,
    val missingIndices: List<Int>,
    val highestOwnedIndex: Int?
) {
    val totalOwned: Int get() = ownedBooks.size
    val progressFraction: Float
        get() = if (totalOwned == 0) 0f else readCount.toFloat() / totalOwned.toFloat()

    val hasGap: Boolean get() = missingIndices.isNotEmpty()

    fun gapSummary(): String = when (missingIndices.size) {
        0 -> ""
        1 -> "Band ${missingIndices.first()} fehlt in deiner Bibliothek!"
        2 -> "Bände ${missingIndices[0]} & ${missingIndices[1]} fehlen in deiner Bibliothek!"
        else -> "Bände ${missingIndices.dropLast(1).joinToString(", ")} & ${missingIndices.last()} fehlen in deiner Bibliothek!"
    }
}

data class NextReadPick(
    val book: Book,
    val score: Int,
    val headlineReason: String,
    val detailReasons: List<String> = emptyList(),
    val isSeriesContinuation: Boolean = false,
    val estimatedHours: Double? = null
)

data class SimilarLocalBook(
    val book: Book,
    val matchPercent: Int,
    val reasons: List<String>
)

data class ReadingDnaSummary(
    val totalReadPages: Int = 0,
    val estimatedReadHours: Double = 0.0,
    val subBookCount: Int = 0,
    val estimatedSubHours: Double = 0.0,
    val avgPageCount: Int? = null,
    val topMoods: List<Pair<String, Int>> = emptyList(),
    val activeSeriesCount: Int = 0,
    val totalMissingVolumes: Int = 0
)

/**
 * Lokale Bibliotheks-Intelligenz (100 % offline):
 * - Natürliche Stimmungs-, Intent-, Längen- & Negationssuche (ohne API-Key)
 * - Reihen-Wächter (Fortschritt, nächster Band im Regal, Lücken-Erkennung)
 * - Lokale Ähnlichkeitssuche im eigenen Bücherregal
 * - Erklärbarer SuB-Berater („Was soll ich als Nächstes lesen?“) & Lese-DNA-Auswertung
 */
object SmartLibraryEngine {

    private val stopWords = setOf(
        "ein", "eine", "einen", "einem", "einer", "der", "die", "das", "den", "dem", "des",
        "und", "oder", "aber", "mit", "ohne", "für", "von", "vom", "zu", "zum", "zur", "in",
        "im", "auf", "aus", "bei", "nach", "über", "unter", "nicht", "kein", "keine", "sehr",
        "viel", "wenig", "mehr", "buch", "bücher", "büchern", "roman", "romane", "geschichte",
        "seiten", "seite", "mir", "mich", "ich", "mein", "meine", "suche", "zeige", "bitte",
        "etwas", "was", "max", "maximal", "mindestens", "zwischen",
        "the", "and", "with", "for", "book", "books", "about", "that", "this"
    )

    private val moodKeywordMap: List<Pair<String, List<String>>> = listOf(
        "Magisch & Episch" to listOf("magisch", "magie", "fantasy", "drache", "drachen", "episch", "fae", "zauber", "elfen", "romantasy"),
        "Düster & Geheimnisvoll" to listOf("düster", "dunkel", "dark", "schatten", "geheimnis", "mafia", "blut", "fluch", "abgrund", "morally grey"),
        "Emotional & Romantisch" to listOf("romantisch", "romance", "liebe", "herz", "gefühle", "leidenschaft", "kuss", "knisternd", "liebesgeschichte"),
        "Spannend & Nervenaufreibend" to listOf("spannend", "thriller", "krimi", "mord", "spannung", "pageturner", "atemlos", "jagd", "survival", "twist"),
        "Warmherzig & Charakterstark" to listOf("warmherzig", "cozy", "wohlfühl", "humor", "lustig", "freundschaft", "sommer", "familie", "leicht")
    )

    // Zweisprachige Synonym-Gruppen für semantische Offline-Treffer
    private val synonymGroups: List<List<String>> = listOf(
        listOf("drache", "drachen", "dragon", "dragons", "drachenreiter"),
        listOf("liebesroman", "romance", "romantisch", "liebesgeschichte"),
        listOf("magie", "magisch", "zauber", "magic", "fantasy"),
        listOf("krimi", "thriller", "mord", "detektiv", "kommissar", "crime", "mystery"),
        listOf("weltraum", "weltall", "raumschiff", "sci-fi", "scifi", "science fiction", "galaxis"),
        listOf("zeitreise", "time travel", "zeitsprung"),
        listOf("feinde", "enemies", "enemies to lovers", "rivalen"),
        listOf("wahlfamilie", "found family", "gefährten"),
        listOf("akademie", "academy", "zauberschule", "magic school", "internat"),
        listOf("dystopie", "dystopian", "überwachungsstaat", "rebellion"),
        listOf("historisch", "mittelalter", "historical"),
        listOf("vampir", "vampire", "werwolf", "gestaltwandler", "fae")
    )

    fun localSmartSearch(
        query: String,
        books: List<Book>,
        profile: ReadingProfile
    ): SmartSearchResult {
        val raw = query.trim()
        if (raw.isBlank() || books.isEmpty()) {
            return SmartSearchResult(emptyList(), "Bitte gib eine Stimmung, ein Thema oder Suchbegriffe ein.")
        }
        val lower = raw.lowercase()
        val hints = mutableListOf<String>()

        // 0. Negationen erkennen (z. B. "kein romance", "ohne fantasy", "nicht düster", "keine reihe")
        val negatedTerms = mutableSetOf<String>()
        Regex("""\b(?:ohne|kein|keine|keinen|nicht)\s+([a-zäöüß-]{3,24})\b""").findAll(lower).forEach { m ->
            val term = m.groupValues[1].trim()
            if (term !in setOf("spice", "smut", "bewertung", "gelesen", "bewertet")) {
                negatedTerms += term
            }
        }
        val excludeSeries = negatedTerms.any { it in setOf("reihe", "reihen", "serie", "serien", "trilogie") } ||
            listOf("einzelband", "einzelbände", "standalone").any { lower.contains(it) }
        val onlySeries = !excludeSeries &&
            listOf("reihe", "buchreihe", "serie", "trilogie", "fortsetzung", "nächster band").any { lower.contains(it) }
        val onlySeriesContinuation = listOf("fortsetzung", "nächster band", "weiterlesen").any { lower.contains(it) }

        if (excludeSeries) hints += "Einzelband"
        else if (onlySeriesContinuation) hints += "Reihen-Fortsetzung"
        else if (onlySeries) hints += "Buchreihe"

        // 1. Status-Intents erkennen
        val statusFilter: ReadingStatus? = when {
            listOf("ungelesen", "sub", "tbr", "geplant", "als nächstes", "nächstes highlight", "was lesen", "noch nicht gelesen").any { lower.contains(it) } -> {
                hints += "Ungelesen (SuB)"
                ReadingStatus.PLANNED
            }
            listOf("aktuell", "lesend", "gerade", "lesepult").any { lower.contains(it) } -> {
                hints += "Aktuell lesend"
                ReadingStatus.READING
            }
            listOf("abgebrochen", "dnf").any { lower.contains(it) } -> {
                hints += "Abgebrochen"
                ReadingStatus.ABANDONED
            }
            listOf("gelesen", "fertig", "beendet").any { lower.contains(it) } -> {
                hints += "Gelesen"
                ReadingStatus.READ
            }
            else -> null
        }

        // 2. Bewertungs-Intents
        val minRating: Int? = when {
            listOf("5 sterne", "fünf sterne", "meisterwerk", "top-bewertet").any { lower.contains(it) } -> {
                hints += "5 ★"
                5
            }
            listOf("4 sterne", "vier sterne", "favorit", "lieblings", "gut bewertet", "beste").any { lower.contains(it) } -> {
                hints += "4–5 ★"
                4
            }
            else -> null
        }

        // 2b. „Unbewertet“-Intent
        var onlyUnrated = false
        if (listOf("unbewertet", "ohne bewertung", "nicht bewertet", "noch nicht bewertet").any { lower.contains(it) }) {
            onlyUnrated = true
            hints += "Ohne Bewertung"
        }

        // 3. Spice-Intents
        var minSpice: Int? = null
        var maxSpice: Int? = null
        when {
            listOf("ohne spice", "kein spice", "clean", "fade to black", "ohne smut").any { lower.contains(it) } -> {
                maxSpice = 1
                hints += "Ohne / wenig Spice"
            }
            listOf("wenig spice", "mild", "sanft").any { lower.contains(it) } -> {
                maxSpice = 2
                hints += "Milder Spice (≤ 2)"
            }
            listOf("sehr spicy", "viel spice", "open door", "smut", "erotisch", "heiß", "explicit").any { lower.contains(it) } -> {
                minSpice = 3
                hints += "Hoher Spice (≥ 3)"
            }
            listOf("spicy", "spice", "knisternd").any { lower.contains(it) } -> {
                minSpice = 2
                hints += "Mit Spice (≥ 2)"
            }
        }

        // 4. Präzise numerische & qualitative Längen-Intents
        var maxPages: Int? = null
        var minPages: Int? = null
        val betweenPagesMatch = Regex("""zwischen\s+(\d{2,4})\s+und\s+(\d{2,4})\s*(?:seiten|s\.)?""").find(lower)
        val underPagesMatch = Regex("""(?:unter|max(?:imal)?|bis|weniger\s+als)\s+(\d{2,4})\s*(?:seiten|s\.)?""").find(lower)
        val overPagesMatch = Regex("""(?:über|ab|mindestens|mehr\s+als)\s+(\d{2,4})\s*(?:seiten|s\.)?""").find(lower)
        when {
            betweenPagesMatch != null -> {
                minPages = betweenPagesMatch.groupValues[1].toIntOrNull()
                maxPages = betweenPagesMatch.groupValues[2].toIntOrNull()
                if (minPages != null && maxPages != null) hints += "$minPages–$maxPages S."
            }
            underPagesMatch != null -> {
                val limit = underPagesMatch.groupValues[1].toIntOrNull()?.takeIf { it in 50..2000 }
                if (limit != null) {
                    maxPages = limit
                    hints += "≤ $limit S."
                }
            }
            overPagesMatch != null -> {
                val limit = overPagesMatch.groupValues[1].toIntOrNull()?.takeIf { it in 50..2000 }
                if (limit != null) {
                    minPages = limit
                    hints += "≥ $limit S."
                }
            }
            listOf("kurz", "schnell", "wochenende", "dünn", "zwischendurch").any { lower.contains(it) } -> {
                maxPages = 360
                hints += "Kurz (≤ 360 S.)"
            }
            listOf("dick", "lang", "wälzer", "episch lang").any { lower.contains(it) } -> {
                minPages = 480
                hints += "Umfangreich (≥ 480 S.)"
            }
        }

        // 4b. Jahres-/Epochen-Intents
        val exactYear = Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(lower)?.groupValues?.get(1)?.toIntOrNull()
        val onlyClassics = lower.contains("klassiker")
        if (exactYear != null) hints += "Jahr $exactYear"
        if (onlyClassics) hints += "Klassiker"

        // 5. Stimmungs-Intents (negierte Stimmungen ignorieren!)
        val desiredMoods = mutableListOf<String>()
        for ((moodName, keywords) in moodKeywordMap) {
            if (keywords.any { kw -> lower.contains(kw) && kw !in negatedTerms }) {
                desiredMoods += moodName
                hints += moodName
            }
        }

        if (negatedTerms.isNotEmpty()) {
            hints += "Ohne: ${negatedTerms.take(2).joinToString(", ")}"
        }

        // 6. Spezial-Intent: Profil-Highlight / Empfehlung
        val highlightIntent = listOf("highlight", "empfehlung", "passt zu mir", "was lesen", "als nächstes").any { lower.contains(it) }
        if (highlightIntent) {
            hints += "Höchster Profil-Match"
        }

        val continuationIds = if (onlySeriesContinuation) {
            analyzeSeriesProgress(books)
                .filter { it.readCount > 0 || it.readingCount > 0 }
                .mapNotNull { it.nextUnreadBook?.id }
                .toSet()
        } else emptySet()

        // 7. Freitext-Tokens + Synonym-Expansion (ohne negierte Begriffe)
        val rawTokens = lower
            .split(Regex("[^a-zäöüß0-9]+"))
            .filter { it.length >= 3 && it !in stopWords && it !in negatedTerms && !it.all(Char::isDigit) }
            .distinct()

        val expandedTokens = buildSet {
            rawTokens.forEach { tok ->
                add(tok)
                synonymGroups.forEach { group ->
                    if (group.any { g -> g == tok || (tok.length >= 4 && g.startsWith(tok)) }) {
                        addAll(group)
                    }
                }
            }
        }

        val scored = books.mapNotNull { book ->
            // Harte Filter prüfen
            if (statusFilter != null && book.status != statusFilter) return@mapNotNull null
            if (minRating != null && (book.rating ?: 0) < minRating) return@mapNotNull null
            if (onlyUnrated && book.rating != null) return@mapNotNull null
            if (excludeSeries && book.seriesName.isNotBlank()) return@mapNotNull null
            if (onlySeries && book.seriesName.isBlank()) return@mapNotNull null
            if (onlySeriesContinuation && book.id !in continuationIds) return@mapNotNull null
            if (exactYear != null && book.publishedYear != exactYear) return@mapNotNull null
            if (onlyClassics && (book.publishedYear == null || book.publishedYear >= 2000) && !book.genre.contains("klassiker", ignoreCase = true)) {
                return@mapNotNull null
            }

            val chars = ReadingStatsCalculator.analyzeBookCharacteristics(book)
            val effectiveSpice = book.spiceLevel ?: 0
            if (maxSpice != null && effectiveSpice > maxSpice) return@mapNotNull null
            if (minSpice != null && effectiveSpice < minSpice) return@mapNotNull null
            if (maxPages != null && (book.pageCount == null || book.pageCount > maxPages)) return@mapNotNull null
            if (minPages != null && (book.pageCount == null || book.pageCount < minPages)) return@mapNotNull null

            val titleLower = "${book.title} ${book.subtitle}".lowercase()
            val authorLower = book.author.lowercase()
            val seriesUniLower = "${book.seriesName} ${book.universeName}".lowercase()
            val genreLower = "${book.genre} ${book.subgenre}".lowercase()
            val tropesLower = book.tropes.map { it.name.lowercase() }
            val descNotesLower = "${book.description} ${book.notes}".lowercase()
            val moodsLower = chars.moods.joinToString(" ").lowercase()

            // Negations-Ausschluss prüfen
            if (negatedTerms.any { neg ->
                    neg !in setOf("reihe", "reihen", "serie", "serien", "trilogie") && (
                        genreLower.contains(neg) ||
                            moodsLower.contains(neg) ||
                            tropesLower.any { it.contains(neg) }
                        )
                }
            ) {
                return@mapNotNull null
            }

            var score = 0

            // Mood-Matches
            if (desiredMoods.isNotEmpty()) {
                val moodHits = desiredMoods.count { dm -> chars.moods.any { it.equals(dm, ignoreCase = true) } }
                score += moodHits * 22
            }

            // Pacing & Setting Matches
            if (lower.contains("slow burn") && chars.pacing.contains("Slow Burn", ignoreCase = true)) score += 20
            if (lower.contains("pageturner") && chars.pacing.contains("Pageturner", ignoreCase = true)) score += 20
            chars.settingHints.forEach { setting ->
                if (expandedTokens.any { setting.lowercase().contains(it) }) score += 14
            }

            // Exakte Mehrwort-Trope-Treffer (z. B. "enemies to lovers", "found family")
            tropesLower.forEach { trope ->
                if (trope.length >= 4 && lower.contains(trope)) score += 28
            }

            // Direkte & synonym-erweiterte Feld-Matches
            for (tok in expandedTokens) {
                val weightMultiplier = if (tok in rawTokens) 1 else 0 // direkte Treffer stärker als Synonyme
                if (titleLower.contains(tok)) score += if (weightMultiplier == 1) 18 else 10
                if (authorLower.contains(tok)) score += if (weightMultiplier == 1) 16 else 8
                if (seriesUniLower.contains(tok)) score += if (weightMultiplier == 1) 15 else 8
                if (genreLower.contains(tok)) score += if (weightMultiplier == 1) 14 else 10
                if (tropesLower.any { it.contains(tok) }) score += if (weightMultiplier == 1) 16 else 11
                if (descNotesLower.contains(tok)) score += if (weightMultiplier == 1) 6 else 4
            }

            // Bonus bei strukturierten Intents (Status, Rating, Länge, Reihe, Highlight, Negation)
            val hasHardIntent = statusFilter != null || minRating != null || minSpice != null ||
                maxSpice != null || maxPages != null || minPages != null || highlightIntent ||
                onlyUnrated || excludeSeries || onlySeries || onlySeriesContinuation ||
                exactYear != null || onlyClassics || negatedTerms.isNotEmpty()
            if (hasHardIntent) {
                val fit = book.aiFitScore ?: ReadingStatsCalculator.computeLocalFit(book, profile, books).first
                score += if (highlightIntent) fit else (fit / 4)
                if (maxPages != null && book.pageCount != null) score += 10
                if (minPages != null && book.pageCount != null) score += 10
                if (onlySeriesContinuation) score += 25
            }

            if (score > 0) book.id to score else null
        }
            .sortedByDescending { it.second }
            .take(30)

        val ids = scored.map { it.first }
        val explanation = when {
            ids.isEmpty() -> "Keine passenden Bücher für „$raw“ gefunden – probiere andere Stichworte oder Stimmungen."
            hints.isNotEmpty() -> "${ids.size} Treffer · Erkannt: ${hints.distinct().joinToString(" · ")}"
            else -> "${ids.size} passende Bücher in deiner Bibliothek zu „$raw“ gefunden."
        }
        return SmartSearchResult(
            bookIds = ids,
            explanation = explanation,
            activeHints = hints.distinct()
        )
    }

    /**
     * Analysiert alle Buchreihen in der Bibliothek:
     * - Wie viele Bände sind gelesen/lesend/geplant?
     * - Welcher Band liegt als direkte Fortsetzung im Regal bereit?
     * - Welche Bandnummern fehlen dazwischen (Lücken-Erkennung)?
     */
    fun analyzeSeriesProgress(books: List<Book>): List<SeriesProgress> {
        val grouped = books
            .filter { it.seriesName.isNotBlank() }
            .groupBy { normalizeSeriesKey(it.seriesName) }

        return grouped.values.map { group ->
            val sorted = group.sortedWith(
                compareBy<Book> { it.seriesIndex ?: Int.MAX_VALUE }
                    .thenBy { it.publishedYear ?: Int.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )
            // Wähle den am häufigsten verwendeten, sauber geschriebenen Reihennamen
            val canonicalName = group
                .groupingBy { it.seriesName.trim() }
                .eachCount()
                .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length })
                ?.key
                ?: sorted.first().seriesName.trim()
            val universe = sorted.firstOrNull { it.universeName.isNotBlank() }?.universeName.orEmpty()
            val author = sorted.firstOrNull { it.author.isNotBlank() }?.author.orEmpty()

            val readCount = sorted.count { it.status == ReadingStatus.READ }
            val readingCount = sorted.count { it.status == ReadingStatus.READING }
            val plannedCount = sorted.count { it.status == ReadingStatus.PLANNED }

            val ownedIndices = sorted.mapNotNull { it.seriesIndex }.filter { it > 0 }.toSet()
            val highestIndex = ownedIndices.maxOrNull()
            val missing = if (highestIndex != null && highestIndex > 1) {
                (1 until highestIndex).filter { it !in ownedIndices }
            } else {
                emptyList()
            }

            // Nächster ungelesener Band in sinnvoller Reihenfolge
            val maxReadOrReadingIdx = sorted
                .filter { it.status == ReadingStatus.READ || it.status == ReadingStatus.READING }
                .mapNotNull { it.seriesIndex }
                .maxOrNull()

            val nextUnread = if (maxReadOrReadingIdx != null) {
                sorted.firstOrNull {
                    it.status == ReadingStatus.PLANNED &&
                        (it.seriesIndex == null || it.seriesIndex > maxReadOrReadingIdx)
                } ?: sorted.firstOrNull { it.status == ReadingStatus.PLANNED }
            } else {
                sorted.firstOrNull { it.status == ReadingStatus.PLANNED }
            }

            SeriesProgress(
                seriesName = canonicalName,
                universeName = universe,
                author = author,
                ownedBooks = sorted,
                readCount = readCount,
                readingCount = readingCount,
                plannedCount = plannedCount,
                nextUnreadBook = nextUnread,
                missingIndices = missing,
                highestOwnedIndex = highestIndex
            )
        }.sortedWith(
            compareByDescending<SeriesProgress> { it.readCount > 0 && it.nextUnreadBook != null }
                .thenByDescending { it.missingIndices.isNotEmpty() }
                .thenByDescending { it.totalOwned }
                .thenBy { it.seriesName.lowercase() }
        )
    }

    /**
     * Findet fehlende Bandnummern in der Reihe eines bestimmten Buches (z. B. für Hinweis auf der Detailseite).
     */
    fun findSeriesGapsForBook(book: Book, allBooks: List<Book>): SeriesProgress? {
        if (book.seriesName.isBlank()) return null
        val targetKey = normalizeSeriesKey(book.seriesName)
        return analyzeSeriesProgress(allBooks).firstOrNull { normalizeSeriesKey(it.seriesName) == targetKey }
    }

    private fun normalizeSeriesKey(raw: String): String = raw
        .trim()
        .lowercase()
        .replace(Regex("[-–—\\s]+"), " ")
        .trim()

    /**
     * Findet ähnliche Bücher direkt im eigenen Regal (100 % offline, sofort verfügbar).
     */
    fun findSimilarInLibrary(
        target: Book,
        allBooks: List<Book>,
        limit: Int = 6
    ): List<SimilarLocalBook> {
        val others = allBooks.filter { it.id != target.id }
        if (others.isEmpty()) return emptyList()

        val targetTropes = target.tropes.map { it.name.lowercase() }.toSet()
        val targetChars = ReadingStatsCalculator.analyzeBookCharacteristics(target)
        val targetMoods = targetChars.moods.toSet()

        return others.mapNotNull { candidate ->
            var points = 0
            val reasons = mutableListOf<String>()

            // 1. Gemeinsame Tropes
            val sharedTropes = candidate.tropes.filter { it.name.lowercase() in targetTropes }
            if (sharedTropes.isNotEmpty()) {
                points += (sharedTropes.size * 16).coerceAtMost(42)
                reasons += "Tropes: ${sharedTropes.take(2).joinToString(", ") { it.name }}"
            }

            // 2. Gleiche Autor:in
            if (target.author.isNotBlank() && candidate.author.equals(target.author, ignoreCase = true)) {
                points += 18
                reasons += "Gleiche Autor:in"
            }

            // 3. Gleiches Universum
            if (target.universeName.isNotBlank() &&
                candidate.universeName.equals(target.universeName, ignoreCase = true)
            ) {
                points += 16
                reasons += "Universum: ${target.universeName}"
            }

            // 4. Gleiches Genre / Subgenre
            if (target.genre.isNotBlank() && candidate.genre.equals(target.genre, ignoreCase = true)) {
                points += 14
                reasons += target.genre
            }
            if (target.subgenre.isNotBlank() && candidate.subgenre.equals(target.subgenre, ignoreCase = true)) {
                points += 8
            }

            // 5. Ähnliche Stimmung & Pacing
            val candChars = ReadingStatsCalculator.analyzeBookCharacteristics(candidate)
            val sharedMoods = candChars.moods.filter { it in targetMoods }
            if (sharedMoods.isNotEmpty()) {
                points += (sharedMoods.size * 9).coerceAtMost(18)
                if (reasons.size < 2) reasons += sharedMoods.first()
            }
            if (candChars.pacing == targetChars.pacing) {
                points += 5
            }

            // 6. Ähnlicher Spice-Level
            if (target.spiceLevel != null && candidate.spiceLevel != null &&
                abs(target.spiceLevel - candidate.spiceLevel) <= 1
            ) {
                points += 6
            }

            if (points < 22) return@mapNotNull null
            val percent = (38 + points).coerceIn(45, 99)
            SimilarLocalBook(
                book = candidate,
                matchPercent = percent,
                reasons = reasons.distinct().take(3)
            )
        }
            .sortedWith(
                compareByDescending<SimilarLocalBook> { it.matchPercent }
                    .thenByDescending { it.book.rating ?: 0 }
            )
            .take(limit)
    }

    /**
     * Intelligenter „Was soll ich als Nächstes lesen?“-Berater (SuB-Picks):
     * Kombiniert Reihen-Kontinuität (direkte Fortsetzung nach gut bewertetem Vorgänger),
     * Autoren-Streak, bewertungskalibrierte Trope-/Genre-Affinität, Stimmungs- & Längen-Match
     * mit klaren, erklärbaren deutschen Gründen.
     */
    fun recommendNextReads(
        books: List<Book>,
        profile: ReadingProfile,
        mood: ReadingMood = ReadingMood.ALL,
        limit: Int = 6
    ): List<NextReadPick> {
        val planned = books.filter { it.status == ReadingStatus.PLANNED }
        if (planned.isEmpty()) return emptyList()

        val seriesProgress = analyzeSeriesProgress(books)
        val seriesByKey = seriesProgress.associateBy { normalizeSeriesKey(it.seriesName) }

        // Autoren-Streak: Autor:innen mit mindestens einem 4–5★ gelesenen Buch
        val hotAuthors = books
            .filter { it.status == ReadingStatus.READ && (it.rating ?: 0) >= 4 && it.author.isNotBlank() }
            .groupBy { it.author.trim().lowercase() }
            .mapValues { (_, list) -> list.mapNotNull { it.rating }.average() }

        // Bewertungskalibrierte Trope-Gewichte aus 5★-Favoriten
        val fiveStarTropes = books
            .filter { it.status == ReadingStatus.READ && it.rating == 5 }
            .flatMap { it.tropes.map { t -> t.name.lowercase() } }
            .groupingBy { it }
            .eachCount()

        val candidates = planned.filter { book ->
            when (mood) {
                ReadingMood.ALL -> true
                ReadingMood.NEXT_IN_SERIES -> {
                    if (book.seriesName.isBlank()) false
                    else {
                        val sp = seriesByKey[normalizeSeriesKey(book.seriesName)]
                        sp != null && (sp.readCount > 0 || sp.readingCount > 0) && sp.nextUnreadBook?.id == book.id
                    }
                }
                ReadingMood.SHORT -> book.pageCount != null && book.pageCount in 1..360
                else -> {
                    val chars = ReadingStatsCalculator.analyzeBookCharacteristics(book)
                    when (mood) {
                        ReadingMood.DARK -> chars.moods.any { it.contains("Düster", ignoreCase = true) }
                        ReadingMood.ROMANTIC -> chars.moods.any { it.contains("Romantisch", ignoreCase = true) } || (book.spiceLevel ?: 0) >= 2
                        ReadingMood.MAGICAL -> chars.moods.any { it.contains("Magisch", ignoreCase = true) }
                        ReadingMood.THRILLING -> chars.moods.any { it.contains("Spannend", ignoreCase = true) }
                        ReadingMood.COZY -> chars.moods.any { it.contains("Warmherzig", ignoreCase = true) }
                        else -> true
                    }
                }
            }
        }

        return candidates.map { book ->
            val (baseFit, baseReason) = ReadingStatsCalculator.computeLocalFit(book, profile, books)
            var score = baseFit
            val detailReasons = mutableListOf<String>()
            var isContinuation = false

            // 1. Reihen-Kontinuität prüfen (Boost für direkten Folgeband, Malus wenn Vorgänger noch ungelesen!)
            if (book.seriesName.isNotBlank()) {
                val sp = seriesByKey[normalizeSeriesKey(book.seriesName)]
                val idx = book.seriesIndex
                if (sp != null && idx != null) {
                    val prevRead = sp.ownedBooks.firstOrNull {
                        it.seriesIndex == idx - 1 && it.status == ReadingStatus.READ
                    }
                    val earlierPlanned = sp.ownedBooks.firstOrNull {
                        it.id != book.id &&
                            it.status == ReadingStatus.PLANNED &&
                            it.seriesIndex != null &&
                            it.seriesIndex < idx
                    }
                    if (prevRead != null && (prevRead.rating ?: 4) >= 4) {
                        isContinuation = true
                        score += if (prevRead.rating == 5) 16 else 10
                        val starSuffix = prevRead.rating?.let { " ($it★)" }.orEmpty()
                        detailReasons += "Direkte Fortsetzung nach Band ${idx - 1}$starSuffix von „${sp.seriesName}“"
                    } else if (sp.nextUnreadBook?.id == book.id && (sp.readCount > 0 || sp.readingCount > 0)) {
                        isContinuation = true
                        score += 8
                        detailReasons += "Nächster Band in deiner laufenden Reihe „${sp.seriesName}“"
                    } else if (earlierPlanned != null) {
                        score -= 18
                        detailReasons += "Hinweis: Band ${earlierPlanned.seriesIndex} liegt noch ungelesen davor"
                    }
                }
            }

            // 2. Autoren-Streak
            val authorAvg = hotAuthors[book.author.trim().lowercase()]
            if (authorAvg != null && authorAvg >= 4.2 && detailReasons.none { it.contains(book.author, ignoreCase = true) }) {
                score += 6
                detailReasons += "Starke Autor:innen-Trefferquote (${book.author}, Ø ${"%.1f".format(authorAvg)}★)"
            }

            // 3. 5★-Trope-Affinität
            val matchedFiveStarTropes = book.tropes
                .filter { (fiveStarTropes[it.name.lowercase()] ?: 0) > 0 }
                .sortedByDescending { fiveStarTropes[it.name.lowercase()] ?: 0 }
            if (matchedFiveStarTropes.isNotEmpty()) {
                score += (matchedFiveStarTropes.size * 4).coerceAtMost(10)
                detailReasons += "Deine 5★-Tropes: ${matchedFiveStarTropes.take(2).joinToString(", ") { it.name }}"
            }

            // 4. Stimmungs- & Längen-Hinweis
            val hours = book.pageCount?.takeIf { it > 0 }?.let { (it / 50.0 * 10.0).toInt() / 10.0 }
            if (mood != ReadingMood.ALL && mood != ReadingMood.NEXT_IN_SERIES) {
                val moodHint = if (mood == ReadingMood.SHORT && book.pageCount != null) {
                    "Kompakt (${book.pageCount} S., ca. ${hours ?: 4.0} Std.)"
                } else {
                    "Passt zu deiner Stimmung (${mood.label})"
                }
                detailReasons += moodHint
            } else if (hours != null && book.pageCount != null && book.pageCount <= 340) {
                detailReasons += "Schnelle Lektüre (${book.pageCount} S., ca. $hours Std.)"
            }

            val finalScore = score.coerceIn(15, 99)
            val headline = if (detailReasons.isNotEmpty()) {
                detailReasons.take(2).joinToString(" · ")
            } else {
                baseReason
            }

            NextReadPick(
                book = book,
                score = finalScore,
                headlineReason = headline,
                detailReasons = detailReasons.distinct(),
                isSeriesContinuation = isContinuation,
                estimatedHours = hours
            )
        }
            .sortedWith(
                compareByDescending<NextReadPick> { it.score }
                    .thenByDescending { it.isSeriesContinuation }
                    .thenBy { it.book.title.lowercase() }
            )
            .take(limit)
    }

    /**
     * Stimmungsbasierter SuB-Berater: Filtert und priorisiert ungelesene Bücher
     * nach aktueller Leselaune und persönlichem Profil (delegiert an [recommendNextReads]).
     */
    fun filterSubByMood(
        books: List<Book>,
        profile: ReadingProfile,
        mood: ReadingMood,
        limit: Int = 6
    ): List<Pair<Book, Pair<Int, String>>> =
        recommendNextReads(books, profile, mood, limit).map { pick ->
            pick.book to (pick.score to pick.headlineReason)
        }

    /**
     * Erstellt die Lese-DNA-Zusammenfassung (Seiten, Lesezeit, SuB-Umfang, Top-Stimmungen, Reihen-Check).
     */
    fun computeReadingDna(
        books: List<Book>,
        seriesProgress: List<SeriesProgress>
    ): ReadingDnaSummary {
        if (books.isEmpty()) return ReadingDnaSummary()
        val readBooks = books.filter { it.status == ReadingStatus.READ }
        val plannedBooks = books.filter { it.status == ReadingStatus.PLANNED }

        val readPages = readBooks.sumOf { it.pageCount ?: 350 }
        val readHours = (readPages / 50.0 * 10.0).toInt() / 10.0

        val subPages = plannedBooks.sumOf { it.pageCount ?: 350 }
        val subHours = (subPages / 50.0 * 10.0).toInt() / 10.0

        val knownPages = books.mapNotNull { it.pageCount?.takeIf { p -> p > 0 } }
        val avgPages = if (knownPages.isNotEmpty()) knownPages.average().toInt() else null

        val moodCounts = mutableMapOf<String, Int>()
        books.forEach { b ->
            val w = if (b.status == ReadingStatus.READ && (b.rating ?: 0) >= 4) 2 else 1
            ReadingStatsCalculator.analyzeBookCharacteristics(b).moods.forEach { m ->
                moodCounts[m] = (moodCounts[m] ?: 0) + w
            }
        }
        val topMoods = moodCounts.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
            .take(4)

        val activeSeries = seriesProgress.count { it.readCount > 0 || it.readingCount > 0 }
        val totalMissing = seriesProgress.sumOf { it.missingIndices.size }

        return ReadingDnaSummary(
            totalReadPages = readPages,
            estimatedReadHours = readHours,
            subBookCount = plannedBooks.size,
            estimatedSubHours = subHours,
            avgPageCount = avgPages,
            topMoods = topMoods,
            activeSeriesCount = activeSeries,
            totalMissingVolumes = totalMissing
        )
    }
}
