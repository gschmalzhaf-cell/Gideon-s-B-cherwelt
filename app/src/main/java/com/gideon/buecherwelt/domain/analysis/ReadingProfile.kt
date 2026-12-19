package com.gideon.buecherwelt.domain.analysis

import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.data.local.TropesCatalog
import com.gideon.buecherwelt.domain.llm.TropeSuggestion
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class StatsTimeScope(val label: String) {
    ALL_TIME("Alle Zeit"),
    CURRENT_YEAR("Dieses Jahr"),
    PREVIOUS_YEAR("Vorjahr")
}

data class StatsHeroKpis(
    val totalBooksInLibrary: Int = 0,
    val scopedBooksCount: Int = 0,
    val readBooksCount: Int = 0,
    val totalPagesRead: Int = 0,
    val estimatedReadingHours: Double = 0.0,
    val avgRating: Double? = null,
    val completionRatePct: Int = 0,
    val pagesPerDay: Double? = null,
    val booksPerMonth: Double? = null
)

data class BookDurationRecord(
    val book: Book,
    val days: Double,
    val pagesPerDay: Double?
)

data class MonthlyReadingPoint(
    val year: Int,
    val month: Int,
    val label: String,
    val booksCount: Int,
    val pagesCount: Int,
    val previousYearBooksCount: Int = 0,
    val previousYearPagesCount: Int = 0
)

data class YearlyReadingPoint(
    val year: Int,
    val booksCount: Int,
    val pagesCount: Int,
    val avgRating: Double?
)

data class WeekdayStat(
    val dayOfWeek: DayOfWeek,
    val shortLabel: String,
    val fullLabel: String,
    val count: Int
)

data class SeasonStat(
    val label: String,
    val booksCount: Int,
    val pagesCount: Int
)

data class ReadingVelocityStats(
    val pagesPerDay: Double? = null,
    val booksPerMonth: Double? = null,
    val avgDaysPerBook: Double? = null,
    val medianDaysPerBook: Double? = null,
    val trackedDurationCount: Int = 0,
    val fastestRead: BookDurationRecord? = null,
    val slowestRead: BookDurationRecord? = null,
    val monthlyTrend: List<MonthlyReadingPoint> = emptyList(),
    val monthlyTrendYear: Int = 0,
    val hasYoYComparison: Boolean = false,
    val bestMonth: MonthlyReadingPoint? = null,
    val weekdayDistribution: List<WeekdayStat> = emptyList(),
    val favoriteWeekday: String? = null,
    val seasonDistribution: List<SeasonStat> = emptyList(),
    val favoriteSeason: String? = null,
    val activeMonthsCount: Int = 0,
    val currentMonthStreak: Int = 0,
    val longestMonthStreak: Int = 0,
    val consistencyScore: Int = 0,
    val consistencyLabel: String = "Im Aufbau",
    val yearlyTotals: List<YearlyReadingPoint> = emptyList()
)

data class RatingBucket(
    val stars: Int,
    val count: Int,
    val sharePct: Int
)

data class GenreInsight(
    val name: String,
    val bookCount: Int,
    val readCount: Int,
    val ratedCount: Int,
    val avgRating: Double?,
    val avgPages: Int?,
    val avgSpice: Double?,
    val fiveStarCount: Int,
    val sharePct: Int
)

data class TropeInsight(
    val name: String,
    val count: Int,
    val ratedCount: Int,
    val avgRating: Double?,
    val fiveStarCount: Int,
    val abandonedCount: Int
)

data class SpiceRatingBucket(
    val level: Int,
    val label: String,
    val count: Int,
    val ratedCount: Int,
    val avgRating: Double?
)

data class TasteCalibrationStats(
    val ratingDistribution: List<RatingBucket> = emptyList(),
    val ratedBooksCount: Int = 0,
    val avgRating: Double? = null,
    val fiveStarCount: Int = 0,
    val fiveStarRatePct: Int? = null,
    val dnfCount: Int = 0,
    val dnfRatePct: Int? = null,
    val criticProfileTitle: String = "Profil im Aufbau",
    val criticProfileSubtitle: String = "Bewerte mindestens 3 Bücher für deine Geschmacks-Kalibrierung.",
    val genreMatrix: List<GenreInsight> = emptyList(),
    val mostReadGenre: GenreInsight? = null,
    val sweetSpotGenre: GenreInsight? = null,
    val subgenreTop: List<GenreInsight> = emptyList(),
    val tropeAffinities: List<TropeInsight> = emptyList(),
    val topRatedTropes: List<TropeInsight> = emptyList(),
    val disappointingTropes: List<TropeInsight> = emptyList(),
    val avgSpice: Double? = null,
    val spiceRatingCorrelation: List<SpiceRatingBucket> = emptyList()
)

enum class LengthBucketKey(val label: String, val rangeLabel: String) {
    SHORT("Kurz", "< 250 S."),
    MEDIUM("Mittel", "250–450 S."),
    LONG("Lang", "450–650 S."),
    EPIC("Episch", "650+ S.")
}

data class LengthBucketStat(
    val key: LengthBucketKey,
    val count: Int,
    val readCount: Int,
    val sharePct: Int,
    val avgRating: Double?,
    val ratedCount: Int
)

data class LengthProfileStats(
    val buckets: List<LengthBucketStat> = emptyList(),
    val avgPageCount: Int? = null,
    val avgPageCountFiveStar: Int? = null,
    val comfortZoneBucket: LengthBucketStat? = null,
    val highestRatedBucket: LengthBucketStat? = null,
    val shortestBook: Book? = null,
    val longestBook: Book? = null,
    val booksWithPagesCount: Int = 0
)

data class StaleSubBook(
    val book: Book,
    val daysOnSub: Int
)

data class ActiveReadingItem(
    val book: Book,
    val currentPage: Int,
    val totalPages: Int?,
    val progressPct: Int?,
    val remainingPages: Int?,
    val estimatedRemainingHours: Double?
)

data class TbrHealthStats(
    val subCount: Int = 0,
    val subTotalPages: Int = 0,
    val subKnownPages: Int = 0,
    val subEstimatedBooksCount: Int = 0,
    val subEstimatedHours: Double = 0.0,
    val burnDownMonths: Double? = null,
    val burnDownLabel: String = "Noch nicht berechenbar",
    val dustCollectors: List<StaleSubBook> = emptyList(),
    val addedInScopeCount: Int = 0,
    val finishedInScopeCount: Int = 0,
    val netSubDelta: Int = 0,
    val subIntakeRatio: Double? = null,
    val healthStatusLabel: String = "Leerer SuB",
    val currentlyReadingBooks: List<ActiveReadingItem> = emptyList()
)

data class AuthorInsight(
    val name: String,
    val totalBooks: Int,
    val readCount: Int,
    val ratedCount: Int,
    val avgRating: Double?,
    val totalPages: Int,
    val fiveStarCount: Int
)

data class SeriesAndAuthorStats(
    val totalSeriesCount: Int = 0,
    val completedSeriesCount: Int = 0,
    val activeSeriesCount: Int = 0,
    val seriesCompletionRatePct: Int = 0,
    val totalMissingVolumes: Int = 0,
    val activeUnfinishedSeries: List<SeriesProgress> = emptyList(),
    val allSeries: List<SeriesProgress> = emptyList(),
    val topAuthors: List<AuthorInsight> = emptyList(),
    val highestRatedAuthors: List<AuthorInsight> = emptyList(),
    val uniqueAuthorsCount: Int = 0,
    val repeatAuthorsCount: Int = 0,
    val repeatAuthorRatioPct: Int = 0,
    val loyaltyLabel: String = "Im Aufbau"
)

enum class InsightAccent {
    PRIMARY,
    GOLD,
    SECONDARY,
    SPICE,
    ALERT
}

data class ReadingInsight(
    val id: String,
    val category: String,
    val headline: String,
    val detail: String,
    val accent: InsightAccent = InsightAccent.PRIMARY
)

data class ReadingMilestone(
    val id: String,
    val title: String,
    val valueText: String,
    val subtitle: String,
    val progressFraction: Float,
    val isUnlocked: Boolean,
    val badge: String
)

data class DeepReadingAnalytics(
    val scope: StatsTimeScope = StatsTimeScope.ALL_TIME,
    val currentYear: Int = LocalDate.now().year,
    val previousYear: Int = LocalDate.now().year - 1,
    val availableYears: List<Int> = emptyList(),
    val hasPreviousYearData: Boolean = false,
    val hero: StatsHeroKpis = StatsHeroKpis(),
    val velocity: ReadingVelocityStats = ReadingVelocityStats(),
    val taste: TasteCalibrationStats = TasteCalibrationStats(),
    val length: LengthProfileStats = LengthProfileStats(),
    val tbr: TbrHealthStats = TbrHealthStats(),
    val seriesAndAuthors: SeriesAndAuthorStats = SeriesAndAuthorStats(),
    val insights: List<ReadingInsight> = emptyList(),
    val milestones: List<ReadingMilestone> = emptyList()
)

data class ReaderArchetype(
    val title: String = "Literatur-Entdecker:in",
    val subtitle: String = "Deine Bücherwelt wächst – jedes gelesene Buch schärft dein persönliches Profil.",
    val badge: String = "Bibliophil"
)

data class ReadingProfile(
    val totalBooks: Int = 0,
    val statusCounts: Map<ReadingStatus, Int> = emptyMap(),
    val topGenres: List<Pair<String, Int>> = emptyList(),
    val genreDistribution: List<Pair<String, Int>> = emptyList(),
    val topTropes: List<Pair<String, Int>> = emptyList(),
    val topAuthors: List<Pair<String, Int>> = emptyList(),
    val topPublishers: List<Pair<String, Int>> = emptyList(),
    val dislikedGenres: List<Pair<String, Int>> = emptyList(),
    val dislikedTropes: List<Pair<String, Int>> = emptyList(),
    val dislikedAuthors: List<Pair<String, Int>> = emptyList(),
    val abandonedCount: Int = 0,
    val avgRating: Double? = null,
    val avgSpice: Double? = null,
    val favorites: List<Book> = emptyList(),
    val archetype: ReaderArchetype = ReaderArchetype(),
    val subRecommendations: List<Pair<Book, Pair<Int, String>>> = emptyList()
)

object ReadingStatsCalculator {

    private fun weight(book: Book): Int = when {
        book.status == ReadingStatus.READ && (book.rating ?: 0) >= 4 -> 3
        book.status == ReadingStatus.READ || book.status == ReadingStatus.READING -> 2
        else -> 1
    }

    private fun isNegative(book: Book): Boolean =
        book.status == ReadingStatus.ABANDONED ||
            (book.status == ReadingStatus.READ && book.rating != null && book.rating <= 2)

    fun compute(books: List<Book>): ReadingProfile {
        if (books.isEmpty()) return ReadingProfile()
        val genres = mutableMapOf<String, Int>()
        val tropes = mutableMapOf<String, Int>()
        val authors = mutableMapOf<String, Int>()
        val publishers = mutableMapOf<String, Int>()
        val dislikedGenres = mutableMapOf<String, Int>()
        val dislikedTropes = mutableMapOf<String, Int>()
        val dislikedAuthors = mutableMapOf<String, Int>()
        val statusCounts = ReadingStatus.entries.associateWith { 0 }.toMutableMap()
        var spiceSum = 0
        var spiceCount = 0
        var ratingSum = 0
        var ratingCount = 0
        var abandoned = 0
        for (book in books) {
            val w = weight(book)
            statusCounts[book.status] = (statusCounts[book.status] ?: 0) + 1
            if (book.status == ReadingStatus.ABANDONED) abandoned++
            if (isNegative(book)) {
                if (book.genre.isNotBlank()) dislikedGenres[book.genre] = (dislikedGenres[book.genre] ?: 0) + 2
                if (book.author.isNotBlank()) dislikedAuthors[book.author] = (dislikedAuthors[book.author] ?: 0) + 2
                book.tropes.forEach { trope -> dislikedTropes[trope.name] = (dislikedTropes[trope.name] ?: 0) + 2 }
            }
            if (book.genre.isNotBlank()) genres[book.genre] = (genres[book.genre] ?: 0) + w
            if (book.author.isNotBlank()) authors[book.author] = (authors[book.author] ?: 0) + w
            if (book.publisher.isNotBlank()) publishers[book.publisher] = (publishers[book.publisher] ?: 0) + w
            book.tropes.forEach { trope -> tropes[trope.name] = (tropes[trope.name] ?: 0) + w }
            if (book.spiceLevel != null) {
                spiceSum += book.spiceLevel!!
                spiceCount++
            }
            if (book.rating != null) {
                ratingSum += book.rating!!
                ratingCount++
            }
        }
        val sortedGenres = genres.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
        fun Map<String, Int>.top(n: Int) =
            entries.sortedByDescending { it.value }.map { it.key to it.value }.take(n)
        val favorites = books
            .filter { it.status == ReadingStatus.READ && (it.rating ?: 0) >= 4 }
            .sortedWith(compareByDescending<Book> { it.rating ?: 0 }.thenBy { it.title.lowercase() })

        val avgRating = if (ratingCount > 0) ratingSum.toDouble() / ratingCount else null
        val avgSpice = if (spiceCount > 0) spiceSum.toDouble() / spiceCount else null
        val topGenres = sortedGenres.take(5)
        val topTropes = tropes.top(10)
        val topAuthors = authors.top(5)
        val topPublishers = publishers.top(5)

        val archetype = buildArchetype(
            totalBooks = books.size,
            readCount = statusCounts[ReadingStatus.READ] ?: 0,
            topGenre = topGenres.firstOrNull()?.first,
            topTrope = topTropes.firstOrNull()?.first,
            avgSpice = avgSpice,
            avgRating = avgRating
        )

        val baseProfile = ReadingProfile(
            totalBooks = books.size,
            statusCounts = statusCounts,
            topGenres = topGenres,
            genreDistribution = sortedGenres,
            topTropes = topTropes,
            topAuthors = topAuthors,
            topPublishers = topPublishers,
            dislikedGenres = dislikedGenres.top(5),
            dislikedTropes = dislikedTropes.top(5),
            dislikedAuthors = dislikedAuthors.top(5),
            abandonedCount = abandoned,
            avgRating = avgRating,
            avgSpice = avgSpice,
            favorites = favorites,
            archetype = archetype
        )

        val subRecs = books
            .filter { it.status == ReadingStatus.PLANNED }
            .map { b -> b to computeLocalFit(b, baseProfile, books) }
            .sortedByDescending { it.second.first }
            .take(5)

        return baseProfile.copy(subRecommendations = subRecs)
    }

    private fun buildArchetype(
        totalBooks: Int,
        readCount: Int,
        topGenre: String?,
        topTrope: String?,
        avgSpice: Double?,
        avgRating: Double?
    ): ReaderArchetype {
        val g = topGenre?.lowercase().orEmpty()
        val t = topTrope.orEmpty()
        val spice = avgSpice ?: 0.0
        val title = when {
            ("fantasy" in g || "romantasy" in g) && spice >= 2.5 -> "Romantasy- & Drachen-Chronist:in"
            "fantasy" in g -> "Weltenwanderer & Fantasy-Hüter:in"
            "romance" in g || "liebe" in g -> if (spice >= 3.0) "Leidenschaftliche:r Romance-Kenner:in" else "Herzblut-Romantiker:in"
            "thriller" in g || "krimi" in g -> "Spurensucher:in im Schatten"
            "sci" in g || "science" in g -> "Sternenreisende:r Visionär:in"
            totalBooks >= 25 -> "Meisterhafte:r Privatbibliothekar:in"
            else -> "Kurator:in der eigenen Bücherwelt"
        }
        val badge = when {
            readCount >= 20 -> "Meisterleser:in"
            (avgRating ?: 0.0) >= 4.3 -> "Feinschmecker:in"
            spice >= 3.2 -> "Spice-Liebhaber:in"
            topTrope != null -> "$topTrope-Fan"
            else -> "Bibliophil"
        }
        val subtitle = buildString {
            if (topGenre != null) {
                append("Dein Herz schlägt besonders für $topGenre")
                if (t.isNotBlank()) append(" mit „$t“")
                append(". ")
            }
            if (readCount > 0) {
                append("$readCount ${if (readCount == 1) "Buch" else "Bücher"} bereits gelesen")
                if (avgRating != null) append(" (Ø ${"%.1f".format(avgRating)} ★)")
                append(".")
            } else {
                append("$totalBooks ${if (totalBooks == 1) "Werk" else "Werke"} warten in deinen Regalen.")
            }
        }
        return ReaderArchetype(title = title, subtitle = subtitle, badge = badge)
    }

    /**
     * Berechnet lokal (100 % offline) einen Profil-Passgenauigkeits-Score (0–100)
     * samt deutscher Begründung anhand des Leseprofils (inkl. Reihen-Kontinuität & Universum).
     */
    private var fitCacheProfile: ReadingProfile? = null
    private val fitCache = HashMap<String, Pair<Int, String>>()

    /**
     * Memoisierte Variante von [computeLocalFitUncached]: Ergebnis pro Buch
     * (id + updatedAt) gecacht; der Cache wird geleert, sobald sich das Profil ändert.
     */
    fun computeLocalFit(
        book: Book,
        profile: ReadingProfile,
        allBooks: List<Book> = emptyList()
    ): Pair<Int, String> {
        synchronized(fitCache) {
            if (fitCacheProfile !== profile) {
                fitCache.clear()
                fitCacheProfile = profile
            }
            val key = "${book.id}_${book.updatedAt}"
            fitCache[key]?.let { return it }
            if (fitCache.size > 2000) fitCache.clear()
        }
        val result = computeLocalFitUncached(book, profile, allBooks)
        synchronized(fitCache) {
            fitCache["${book.id}_${book.updatedAt}"] = result
        }
        return result
    }

    private fun computeLocalFitUncached(
        book: Book,
        profile: ReadingProfile,
        allBooks: List<Book> = emptyList()
    ): Pair<Int, String> {
        if (profile.totalBooks == 0) {
            return 75 to "Neues Werk für deine Bibliothek – sammle weitere Bücher für ein präzises Leseprofil."
        }
        var score = 58
        val reasons = mutableListOf<String>()
        val dislikedHits = mutableListOf<String>()

        if (book.author.isNotBlank()) {
            val topAuthorIdx = profile.topAuthors.indexOfFirst { it.first.equals(book.author, ignoreCase = true) }
            if (topAuthorIdx >= 0) {
                score += if (topAuthorIdx == 0) 20 else 15
                reasons += "Lieblingsautor:in (${book.author})"
            }
            if (profile.dislikedAuthors.any { it.first.equals(book.author, ignoreCase = true) }) {
                score -= 22
                dislikedHits += "Autor:in (${book.author})"
            }
        }

        if (book.genre.isNotBlank()) {
            val topGenreIdx = profile.topGenres.indexOfFirst {
                it.first.equals(book.genre, ignoreCase = true) ||
                    book.genre.contains(it.first, ignoreCase = true) ||
                    it.first.contains(book.genre, ignoreCase = true)
            }
            if (topGenreIdx >= 0) {
                score += if (topGenreIdx == 0) 16 else 11
                reasons += "Top-Genre (${book.genre})"
            }
            if (profile.dislikedGenres.any { it.first.equals(book.genre, ignoreCase = true) }) {
                score -= 15
                dislikedHits += "Genre (${book.genre})"
            }
        }

        val matchingTropes = book.tropes.map { it.name }.filter { tName ->
            profile.topTropes.any { it.first.equals(tName, ignoreCase = true) }
        }
        if (matchingTropes.isNotEmpty()) {
            score += (matchingTropes.size * 7).coerceAtMost(21)
            reasons += "Deine Top-Tropes (${matchingTropes.take(2).joinToString(", ")})"
        }

        val dislikedTropes = book.tropes.map { it.name }.filter { tName ->
            profile.dislikedTropes.any { it.first.equals(tName, ignoreCase = true) }
        }
        if (dislikedTropes.isNotEmpty()) {
            score -= (dislikedTropes.size * 10).coerceAtMost(25)
            dislikedHits += "eher gemiedene Tropes (${dislikedTropes.first()})"
        }

        // Reihen-Kontinuität: direkter Folgeband einer gelesenen Reihe bekommt starken Boost
        var seriesBoostApplied = false
        if (book.seriesName.isNotBlank() && book.seriesIndex != null && allBooks.isNotEmpty()) {
            val prevVol = allBooks.firstOrNull {
                it.id != book.id &&
                    it.seriesName.equals(book.seriesName, ignoreCase = true) &&
                    it.seriesIndex == book.seriesIndex - 1 &&
                    it.status == ReadingStatus.READ
            }
            if (prevVol != null) {
                val prevRating = prevVol.rating ?: 4
                if (prevRating >= 3) {
                    score += if (prevRating >= 4) 18 else 10
                    reasons += "Direkte Fortsetzung nach Band ${book.seriesIndex - 1} von „${book.seriesName}“"
                    seriesBoostApplied = true
                }
            } else if (book.seriesIndex > 1 && book.status == ReadingStatus.PLANNED) {
                val unreadPredecessor = allBooks.any {
                    it.id != book.id &&
                        it.seriesName.equals(book.seriesName, ignoreCase = true) &&
                        (it.seriesIndex ?: Int.MAX_VALUE) < book.seriesIndex &&
                        it.status == ReadingStatus.PLANNED
                }
                if (unreadPredecessor) {
                    score -= 10
                }
            }
        }

        if (!seriesBoostApplied && book.seriesName.isNotBlank() &&
            profile.favorites.any { it.seriesName.equals(book.seriesName, ignoreCase = true) }
        ) {
            score += 12
            reasons += "Fortsetzung deiner Lieblingsreihe „${book.seriesName}“"
        }

        if (book.universeName.isNotBlank() &&
            profile.favorites.any { it.universeName.equals(book.universeName, ignoreCase = true) } &&
            reasons.none { it.contains(book.universeName, ignoreCase = true) }
        ) {
            score += 9
            reasons += "Lieblings-Universum „${book.universeName}“"
        }

        if (profile.avgSpice != null && book.spiceLevel != null) {
            val diff = kotlin.math.abs(profile.avgSpice - book.spiceLevel)
            if (diff <= 1.0) {
                score += 6
            } else if (diff >= 2.8) {
                score -= 6
            }
        }

        val finalScore = score.coerceIn(15, 99)
        val explanation = when {
            reasons.isNotEmpty() && dislikedHits.isEmpty() ->
                "Passt hervorragend wegen: ${reasons.joinToString(" · ")}."
            reasons.isNotEmpty() && dislikedHits.isNotEmpty() ->
                "Pluspunkte: ${reasons.joinToString(", ")} – aber Achtung bei: ${dislikedHits.joinToString(", ")}."
            dislikedHits.isNotEmpty() ->
                "Vorsicht: Überschneidung mit bisherigen Abbrüchen/Kritikpunkten (${dislikedHits.joinToString(", ")})."
            else ->
                "Frischer Impuls abseits deiner bisherigen Schwerpunkte – ideal zum Entdecken neuer Facetten."
        }
        return finalScore to explanation
    }

    data class BookCharacteristics(
        val moods: List<String> = emptyList(),
        val pacing: String = "Ausgewogen",
        val settingHints: List<String> = emptyList(),
        val spiceLabel: String = "",
        val estimatedHours: Double? = null,
        val suggestedTropes: List<String> = emptyList(),
        val detectedSeriesUniverse: SeriesUniverseInfo = SeriesUniverseInfo()
    )

    fun analyzeBookCharacteristics(
        book: Book,
        catalog: List<Trope> = emptyList(),
        existingSeries: List<String> = emptyList(),
        existingUniverses: List<String> = emptyList()
    ): BookCharacteristics {
        val text = "${book.title} ${book.subtitle} ${book.description} ${book.genre} ${book.subgenre} ${book.seriesName} ${book.universeName}".lowercase()
        val assignedTropeNames = book.tropes.map { it.name }.toSet()

        val inferred = inferBookIntelligence(
            title = "${book.title} ${book.subtitle}".trim(),
            description = "${book.description} ${book.author} ${book.seriesName} ${book.universeName}",
            categories = listOfNotNull(
                book.genre.takeIf { it.isNotBlank() },
                book.subgenre.takeIf { it.isNotBlank() }
            ),
            catalog = catalog
        )
        val allTropeNames = (assignedTropeNames + inferred.tropes).map { it.lowercase() }

        // Moods / Atmosphäre
        val moods = mutableListOf<String>()
        if (allTropeNames.any { it in listOf("dragons", "chosen one", "hidden heir", "magic school", "portal fantasy", "fated mates") } ||
            listOf("magie", "drache", "königreich", "fantasy", "fae", "zauber").any { text.contains(it) }
        ) {
            moods += "Magisch & Episch"
        }
        if (allTropeNames.any { it in listOf("dark academia", "morally grey protagonist", "antihero", "revenge", "dystopie", "postapokalypse") } ||
            listOf("düster", "dunkel", "schatten", "geheimnis", "blut", "fluch", "abgrund", "mafia", "dark").any { text.contains(it) }
        ) {
            moods += "Düster & Geheimnisvoll"
        }
        if (allTropeNames.any { it in listOf("enemies to lovers", "friends to lovers", "slow burn", "forbidden love", "second chance", "grumpy x sunshine", "soulmates") } ||
            listOf("liebe", "herz", "romantisch", "gefühle", "leidenschaft", "kuss", "romance").any { text.contains(it) }
        ) {
            moods += "Emotional & Romantisch"
        }
        if (allTropeNames.any { it in listOf("cold case", "katzen-und-maus", "großer plot-twist am ende", "unzuverlässiger erzähler", "heist", "survival") } ||
            listOf("thriller", "krimi", "mord", "gefahr", "jagd", "überleben", "spannung", "verschwörung").any { text.contains(it) }
        ) {
            moods += "Spannend & Nervenaufreibend"
        }
        if (allTropeNames.any { it in listOf("found family", "childhood friends", "coming of age", "fake relationship") } ||
            listOf("humor", "warmherzig", "freundschaft", "familie", "sommer", "wohlfühl", "cozy").any { text.contains(it) }
        ) {
            moods += "Warmherzig & Charakterstark"
        }
        if (moods.isEmpty()) {
            moods += "Atmosphärisch & Fesselnd"
        }

        // Pacing
        val pacing = when {
            allTropeNames.contains("slow burn") || text.contains("slow burn") -> "Slow Burn (knisternder Aufbau)"
            listOf("thriller", "heist", "survival", "jagd", "atemlos", "pageturner").any { text.contains(it) } -> "Rasanter Pageturner"
            (book.pageCount ?: 0) >= 550 || text.contains("episch") || text.contains("chronik") -> "Episch & Weltbildend"
            else -> "Ausgewogenes Erzähltempo"
        }

        // Setting / Schauplatz-Hinweise
        val settings = mutableListOf<String>()
        val settingRules = listOf(
            "Akademie / Campus" to listOf("akademie", "academy", "college", "universität", "internat", "schule", "campus"),
            "Königreich / Hof" to listOf("königreich", "thron", "hof", "palast", "krone", "imperium"),
            "Kleinstadt" to listOf("kleinstadt", "dorf", "küstenstadt", "small town"),
            "Großstadt / Metropole" to listOf("new york", "london", "chicago", "berlin", "paris", "metropole"),
            "Zukunft / Weltraum" to listOf("weltraum", "planet", "galaxis", "raumschiff", "zukunft", "dystopie")
        )
        for ((label, kws) in settingRules) {
            if (kws.any { text.contains(it) }) settings += label
        }

        val effectiveSpice = book.spiceLevel ?: inferred.spice ?: 0
        val spiceLabel = TropesCatalog.spiceLevels.firstOrNull { it.first == effectiveSpice }?.second
            ?: TropesCatalog.spiceLevels.first().second

        val hours = book.pageCount?.takeIf { it > 0 }?.let { pages ->
            (pages / 50.0 * 10.0).toInt() / 10.0
        }

        val detectedSU = SeriesUniverseDetector.detect(
            title = book.title,
            subtitle = book.subtitle,
            author = book.author,
            description = book.description,
            existingSeries = existingSeries,
            existingUniverses = existingUniverses
        )

        val additionalTropes = inferred.tropes.filter { t ->
            assignedTropeNames.none { it.equals(t, ignoreCase = true) }
        }

        return BookCharacteristics(
            moods = moods.take(4),
            pacing = pacing,
            settingHints = settings.take(3),
            spiceLabel = spiceLabel,
            estimatedHours = hours,
            suggestedTropes = additionalTropes,
            detectedSeriesUniverse = detectedSU
        )
    }

    /**
     * Lokale Buch-Intelligenz: Erkennt automatisch passende Tropes, Genre und Spice-Level
     * aus Klappentext, Titel und Kategorien – komplett offline ohne API-Key!
     */
    fun inferBookIntelligence(
        title: String,
        description: String,
        categories: List<String>,
        catalog: List<Trope>
    ): TropeSuggestion {
        val text = "$title $description ${categories.joinToString(" ")}".lowercase()
        val matchedTropes = mutableSetOf<String>()

        // 1. Direkter Treffer aus Katalog
        catalog.forEach { trope ->
            if (trope.name.length >= 4 && text.contains(trope.name.lowercase())) {
                matchedTropes += trope.name
            }
        }

        // 2. Semantische Schlüsselwort-Regeln (Deutsch & Englisch)
        val rules: List<Pair<String, List<String>>> = listOf(
            "Enemies to Lovers" to listOf("feind", "erzfeind", "enemies", "hasst ihn", "hasst sie", "rival", "gegner", "widersacher", "fourth wing", "twisted hate", "cruel prince", "elfenkrone", "powerless"),
            "Friends to Lovers" to listOf("beste freunde", "besten freund", "friends to lovers", "kindheitsfreund", "freundschaft"),
            "Childhood Friends" to listOf("kindheit", "sandkasten", "seit sie kinder", "childhood"),
            "Forbidden Love" to listOf("verbotene liebe", "forbidden", "nicht lieben darf", "tabu", "unerlaubt", "verboten"),
            "Slow Burn" to listOf("slow burn", "langsam näher", "knisternde spannung", "allmählich"),
            "Forced Proximity" to listOf("gezwungen zusammen", "unter einem dach", "gefangen", "eingesperrt", "forced proximity", "zusammenarbeiten", "leibwächter", "bodyguard"),
            "Fake Relationship" to listOf("scheinbeziehung", "fake dating", "verlobung zum schein", "so tun als ob", "the deal"),
            "Marriage of Convenience" to listOf("zweckehe", "arrangierte ehe", "zwangsheirat", "marriage of convenience", "king of wrath", "brutal prince"),
            "Second Chance" to listOf("zweite chance", "second chance", "ex-freund", "jahre später wieder", "alte liebe", "wiedersehen", "begin again"),
            "Grumpy x Sunshine" to listOf("mürrisch", "grumpy", "sonnenschein", "sunshine", "verschlossen", "eiskalt", "the fine print", "icebreaker"),
            "Brother's Best Friend" to listOf("bester freund ihres bruders", "freund meines bruders", "brother's best friend", "twisted love"),
            "Boss-Employee" to listOf("chef", "praktikantin", "assistentin", "boss", "büro", "milliardär", "ceo"),
            "Secret Billionaire" to listOf("milliardär", "billionaire", "reich", "erbe eines imperiums"),
            "Secret Royal" to listOf("prinz", "prinzessin", "royal", "adel", "königsfamilie", "thronfolger", "twisted games"),
            "Chosen One" to listOf("auserwählt", "chosen one", "prophezeiung", "schicksal der welt", "harry potter", "shadow and bone", "goldene flammen"),
            "Magic School" to listOf("akademie", "zauberschule", "magische schule", "academy", "internat", "college", "basgiath", "hogwarts", "kingmakers", "maxton hall"),
            "Dark Academia" to listOf("dark academia", "geheimbund", "alte bibliothek", "elitäre universität", "kingmakers"),
            "Dragons" to listOf("drache", "drachen", "drachenreiter", "dragon", "fourth wing", "iron flame", "onyx storm", "flammengeküsst"),
            "Fated Mates" to listOf("seelenverwandt", "fated mates", "gefährte", "gefährtin", "mate", "reich der sieben höfe", "court of"),
            "Soulmates" to listOf("seelenverwandt", "soulmate", "füreinander bestimmt"),
            "Found Family" to listOf("wahlfamilie", "found family", "außenseiter-gruppe", "crew", "gefährten", "lied der krähen", "six of crows"),
            "Hidden Heir" to listOf("verlorene erbin", "thronfolger", "geheime prinzessin", "krone", "königreich", "erbe"),
            "Morally Grey Protagonist" to listOf("moralisch fragwürdig", "morally grey", "dunkle vergangenheit", "skrupellos", "mafia", "auftragskiller", "dieb"),
            "Antihero" to listOf("antiheld", "antihero", "verbrecher", "kriminell", "rücksichtslos"),
            "Ancient Evil erwacht" to listOf("uralte macht", "uraltes böses", "dunkle bedrohung", "dämonen", "schatten"),
            "Quest im Fantasy-Setting" to listOf("reise", "quest", "suche nach", "artefakt", "gefährliche mission"),
            "Heist im Fantasy-Setting" to listOf("unmöglicher einbruch", "raubzug", "krähen", "six of crows"),
            "Dystopie" to listOf("dystopie", "dystopian", "totalitär", "überwachungsstaat", "regime", "panem", "hunger games"),
            "Untergrund-Widerstand" to listOf("rebellion", "rebellen", "widerstand", "aufstand", "revolution"),
            "Postapokalypse" to listOf("apokalypse", "nach dem untergang", "endzeit", "überlebende"),
            "Zeitreise" to listOf("zeitreise", "time travel", "vergangenheit reisen", "jahrhundert", "rubinrot", "saphirblau", "smaragdgrün"),
            "KI wird selbstbewusst" to listOf("künstliche intelligenz", "android", "roboter", "ki "),
            "Unzuverlässiger Erzähler" to listOf("wahrheit oder lüge", "erinnerungslücken", "unreliable", "traue niemandem"),
            "Ermittler mit dunkler Vergangenheit" to listOf("kommissar", "detektiv", "ermittler", "polizist", "dämonen der vergangenheit"),
            "Cold Case" to listOf("cold case", "ungelöster fall", "vor jahren verschwunden", "alter mordfall"),
            "Kleine Stadt mit Geheimnissen" to listOf("kleinstadt", "dorf", "idyllisch", "dunkles geheimnis"),
            "Katzen-und-Maus" to listOf("katz-und-maus", "jagd", "verfolgung", "killer", "stalker"),
            "Großer Plot-Twist am Ende" to listOf("nichts ist wie es scheint", "wendepunkt", "plot twist", "abgrund"),
            "Coming of Age" to listOf("erwachsenwerden", "coming of age", "selbstfindung", "jugend", "erster sommer", "studium"),
            "Revenge" to listOf("rache", "vergeltung", "revenge", "rächen"),
            "Heist" to listOf("coup", "einbruch", "heist", "diebstahl", "meisterdieb"),
            "Survival" to listOf("überleben", "wildnis", "survival", "kampf ums überleben", "tödliche prüfung"),
            "Multiple POV" to listOf("perspektiven", "beide sichten", "wechselnde sicht"),
            "Cliffhanger am Ende" to listOf("cliffhanger", "auftakt", "erster band")
        )

        val catalogNames = catalog.map { it.name }.toSet().ifEmpty {
            TropesCatalog.entries.map { it.first }.toSet()
        }
        for ((tropeName, keywords) in rules) {
            if (tropeName in catalogNames && keywords.any { kw -> text.contains(kw) }) {
                matchedTropes += tropeName
            }
        }

        // 3. Genre-Erkennung
        val inferredGenres = mutableListOf<String>()
        val genreRules: List<Pair<String, List<String>>> = listOf(
            "Romantasy" to listOf("romantasy", "drachenreiter", "fae", "magie und leidenschaft", "fourth wing", "iron flame", "onyx storm", "sarah j. maas", "reich der sieben höfe", "blood and ash", "powerless", "caraval"),
            "Fantasy" to listOf("fantasy", "magie", "zauber", "drache", "königreich", "elfen", "dämon", "schattenjäger", "grisha", "tolkien", "harry potter"),
            "Dark Romance" to listOf("dark romance", "mafia", "kingmakers", "brutal birthright", "sophie lark", "rina kent", "haunting adeline"),
            "Romance" to listOf("romance", "liebesroman", "herzklopfen", "verliebt", "liebe", "new adult", "college", "elle kennedy", "ana huang", "mona kasten", "lauren asher", "hannah grace"),
            "Krimi & Thriller" to listOf("thriller", "krimi", "kommissar", "ermittler", "mord", "verbrechen", "psychothriller"),
            "Sci-Fi" to listOf("science fiction", "sci-fi", "weltraum", "galaxis", "zukunft", "planet", "raumschiff", "dune", "wüstenplanet"),
            "Historischer Roman" to listOf("historisch", "jahrhundert", "mittelalter", "viktorianisch"),
            "Sachbuch" to listOf("sachbuch", "ratgeber", "biografie", "geschichte", "wissenschaft")
        )
        for ((genreName, keywords) in genreRules) {
            if (keywords.any { kw -> text.contains(kw) }) {
                inferredGenres += genreName
            }
        }
        categories.forEach { cat ->
            val cleaned = cat.trim()
            if (cleaned.isNotBlank() && cleaned !in inferredGenres && inferredGenres.size < 3) {
                inferredGenres += cleaned
            }
        }

        // 4. Spice-Schätzung
        val inferredSpice: Int = when {
            listOf("erotica", "dark romance", "explizit", "open door", "smut", "brutal birthright", "kingmakers", "twisted", "kings of sin", "haunting adeline").any { text.contains(it) } -> 4
            listOf("leidenschaft", "sinnlich", "verführung", "knistern", "begehren", "romantasy", "fourth wing", "iron flame", "onyx storm", "silbernes feuer", "off-campus", "briar u", "icebreaker", "dreamland").any { text.contains(it) } -> 3
            listOf("romantik", "liebesgeschichte", "kuss", "verliebt", "romance", "new adult", "maxton hall", "again-reihe", "powerless").any { text.contains(it) } -> 2
            listOf("freundschaft", "gefühle", "jugendbuch", "rubinrot", "caraval", "elfenkrone").any { text.contains(it) } -> 1
            else -> 0
        }

        return TropeSuggestion(
            tropes = matchedTropes.take(8).toList(),
            genres = inferredGenres.distinct().take(3),
            spice = inferredSpice
        )
    }

    /**
     * Erkennt aus einem Buchtitel (und optionalen Metadaten) automatisch Serienname + Bandnummer.
     */
    fun detectSeriesFromTitle(rawTitle: String, existingSeries: List<String> = emptyList()): Pair<String, Int?>? {
        val info = SeriesUniverseDetector.detect(
            title = rawTitle,
            existingSeries = existingSeries
        )
        return if (info.seriesName.isNotBlank()) info.seriesName to info.seriesIndex else null
    }

    // =========================================================================
    // Tiefe Lese-Analytik (100 % deterministisch, offline, null-sicher)
    // =========================================================================

    private val germanMonthShort = listOf(
        "Jan", "Feb", "Mär", "Apr", "Mai", "Jun",
        "Jul", "Aug", "Sep", "Okt", "Nov", "Dez"
    )

    private val germanMonthFull = listOf(
        "Januar", "Februar", "März", "April", "Mai", "Juni",
        "Juli", "August", "September", "Oktober", "November", "Dezember"
    )

    private fun Long.toLocalDateOrNull(zoneId: ZoneId): LocalDate? =
        if (this > 0L) Instant.ofEpochMilli(this).atZone(zoneId).toLocalDate() else null

    private fun effectiveReadTimestamp(book: Book): Long? =
        book.finishedAt.takeIf { it > 0L }
            ?: book.lastReadAt.takeIf { it > 0L }
            ?: book.updatedAt.takeIf { it > 0L }
            ?: book.createdAt.takeIf { it > 0L }

    private fun effectiveReadDate(book: Book, zoneId: ZoneId): LocalDate? =
        effectiveReadTimestamp(book)?.toLocalDateOrNull(zoneId)

    private fun effectiveBookReadPages(book: Book): Int = when (book.status) {
        ReadingStatus.READ -> book.pageCount?.takeIf { it > 0 } ?: book.currentPage.coerceAtLeast(0)
        ReadingStatus.READING, ReadingStatus.ABANDONED -> {
            val cap = book.pageCount?.takeIf { it > 0 } ?: Int.MAX_VALUE
            book.currentPage.coerceIn(0, cap)
        }
        ReadingStatus.PLANNED -> 0
    }

    private fun lengthBucketFor(pages: Int): LengthBucketKey = when {
        pages < 250 -> LengthBucketKey.SHORT
        pages <= 450 -> LengthBucketKey.MEDIUM
        pages <= 650 -> LengthBucketKey.LONG
        else -> LengthBucketKey.EPIC
    }

    private fun formatDe1(value: Double): String = String.format(Locale.GERMAN, "%.1f", value)
    private fun formatDe2(value: Double): String = String.format(Locale.GERMAN, "%.2f", value)

    /**
     * Berechnet sämtliche vertiefenden Lese-Statistiken für den gewählten Zeitraum
     * ([StatsTimeScope.ALL_TIME], [StatsTimeScope.CURRENT_YEAR], [StatsTimeScope.PREVIOUS_YEAR]).
     */
    fun computeDeepAnalytics(
        allBooks: List<Book>,
        scope: StatsTimeScope = StatsTimeScope.ALL_TIME,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DeepReadingAnalytics {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val currentYear = today.year
        val previousYear = currentYear - 1

        if (allBooks.isEmpty()) {
            return DeepReadingAnalytics(
                scope = scope,
                currentYear = currentYear,
                previousYear = previousYear
            )
        }

        val allReadBooks = allBooks.filter { it.status == ReadingStatus.READ || it.finishedAt > 0L }
        val availableYears = (
            allReadBooks.mapNotNull { effectiveReadDate(it, zoneId)?.year } +
                allBooks.mapNotNull { it.createdAt.toLocalDateOrNull(zoneId)?.year }
            ).distinct().sortedDescending()

        val hasPreviousYearData = allReadBooks.any { effectiveReadDate(it, zoneId)?.year == previousYear } ||
            allBooks.any { it.createdAt.toLocalDateOrNull(zoneId)?.year == previousYear }

        val targetYear: Int? = when (scope) {
            StatsTimeScope.ALL_TIME -> null
            StatsTimeScope.CURRENT_YEAR -> currentYear
            StatsTimeScope.PREVIOUS_YEAR -> previousYear
        }

        val scopedReadBooks = if (targetYear == null) {
            allReadBooks
        } else {
            allReadBooks.filter { effectiveReadDate(it, zoneId)?.year == targetYear }
        }

        val scopedBooks = if (targetYear == null) {
            allBooks
        } else {
            allBooks.filter { book ->
                val finishedY = effectiveReadDate(book, zoneId)?.year
                val startedY = book.startedReadingAt.toLocalDateOrNull(zoneId)?.year
                val lastReadY = book.lastReadAt.toLocalDateOrNull(zoneId)?.year
                val createdY = book.createdAt.toLocalDateOrNull(zoneId)?.year
                when (book.status) {
                    ReadingStatus.READ -> finishedY == targetYear
                    ReadingStatus.READING -> startedY == targetYear || lastReadY == targetYear || createdY == targetYear
                    ReadingStatus.ABANDONED -> lastReadY == targetYear ||
                        book.updatedAt.toLocalDateOrNull(zoneId)?.year == targetYear ||
                        createdY == targetYear
                    ReadingStatus.PLANNED -> createdY == targetYear
                }
            }
        }

        val scopedAbandonedCount = if (targetYear == null) {
            allBooks.count { it.status == ReadingStatus.ABANDONED }
        } else {
            scopedBooks.count { it.status == ReadingStatus.ABANDONED }
        }

        val velocity = computeVelocity(
            allReadBooks = allReadBooks,
            scopedReadBooks = scopedReadBooks,
            scopedAbandonedCount = scopedAbandonedCount,
            scope = scope,
            today = today,
            zoneId = zoneId
        )

        val taste = computeTasteCalibration(
            scopedBooks = scopedBooks,
            scopedReadBooks = scopedReadBooks,
            scopedAbandonedCount = scopedAbandonedCount
        )

        val length = computeLengthProfile(
            scopedBooks = scopedBooks,
            scopedReadBooks = scopedReadBooks
        )

        val tbr = computeTbrHealth(
            allBooks = allBooks,
            allReadBooks = allReadBooks,
            scopedReadBooks = scopedReadBooks,
            targetYear = targetYear,
            velocity = velocity,
            avgLibraryPageCount = allBooks.mapNotNull { it.pageCount?.takeIf { p -> p > 0 } }
                .takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: 350,
            today = today,
            zoneId = zoneId
        )

        val seriesAndAuthors = computeSeriesAndAuthors(
            allBooks = allBooks,
            scopedBooks = scopedBooks
        )

        // Hero KPIs
        val readPages = scopedReadBooks.sumOf { effectiveBookReadPages(it) }
        val inProgressPages = if (targetYear == null || targetYear == currentYear) {
            allBooks.filter { it.status == ReadingStatus.READING }.sumOf { effectiveBookReadPages(it) }
        } else {
            0
        }
        val totalPagesRead = readPages + inProgressPages
        val estimatedHours = ((totalPagesRead / 50.0) * 10.0).roundToInt() / 10.0
        val finishedOrAbandoned = scopedReadBooks.size + scopedAbandonedCount
        val completionRatePct = if (finishedOrAbandoned > 0) {
            ((scopedReadBooks.size * 100.0) / finishedOrAbandoned).roundToInt()
        } else {
            0
        }

        val hero = StatsHeroKpis(
            totalBooksInLibrary = allBooks.size,
            scopedBooksCount = scopedBooks.size,
            readBooksCount = scopedReadBooks.size,
            totalPagesRead = totalPagesRead,
            estimatedReadingHours = estimatedHours,
            avgRating = taste.avgRating,
            completionRatePct = completionRatePct,
            pagesPerDay = velocity.pagesPerDay,
            booksPerMonth = velocity.booksPerMonth
        )

        val insights = generateInsights(
            hero = hero,
            velocity = velocity,
            taste = taste,
            length = length,
            tbr = tbr,
            seriesAndAuthors = seriesAndAuthors
        )

        val milestones = buildMilestones(
            totalPagesRead = totalPagesRead,
            readBooksCount = scopedReadBooks.size,
            fiveStarCount = taste.fiveStarCount,
            completedSeriesCount = seriesAndAuthors.completedSeriesCount
        )

        return DeepReadingAnalytics(
            scope = scope,
            currentYear = currentYear,
            previousYear = previousYear,
            availableYears = availableYears,
            hasPreviousYearData = hasPreviousYearData,
            hero = hero,
            velocity = velocity,
            taste = taste,
            length = length,
            tbr = tbr,
            seriesAndAuthors = seriesAndAuthors,
            insights = insights,
            milestones = milestones
        )
    }

    private fun computeVelocity(
        allReadBooks: List<Book>,
        scopedReadBooks: List<Book>,
        scopedAbandonedCount: Int,
        scope: StatsTimeScope,
        today: LocalDate,
        zoneId: ZoneId
    ): ReadingVelocityStats {
        // Duration records from explicitly tracked start -> finish reads
        val durationRecords = scopedReadBooks.mapNotNull { book ->
            if (book.startedReadingAt > 0L && book.finishedAt > book.startedReadingAt) {
                val rawDays = (book.finishedAt - book.startedReadingAt) / 86_400_000.0
                val days = rawDays.coerceAtLeast(0.5)
                val pages = book.pageCount?.takeIf { it > 0 }
                val ppd = pages?.let { it / days.coerceAtLeast(1.0) }
                BookDurationRecord(book = book, days = days, pagesPerDay = ppd)
            } else {
                null
            }
        }

        val sortedDays = durationRecords.map { it.days }.sorted()
        val avgDays = sortedDays.takeIf { it.isNotEmpty() }?.average()
        val medianDays = if (sortedDays.isEmpty()) {
            null
        } else {
            val mid = sortedDays.size / 2
            if (sortedDays.size % 2 == 1) sortedDays[mid] else (sortedDays[mid - 1] + sortedDays[mid]) / 2.0
        }

        val fastestRead = durationRecords.minWithOrNull(
            compareBy<BookDurationRecord> { it.days }.thenByDescending { it.book.pageCount ?: 0 }
        )
        val slowestRead = if (durationRecords.size >= 2) {
            durationRecords.maxWithOrNull(
                compareBy<BookDurationRecord> { it.days }.thenByDescending { it.book.pageCount ?: 0 }
            )
        } else {
            null
        }

        // Pages per day: prefer weighted duration records; fallback to dated span in scope
        val durationWithPages = durationRecords.filter { (it.book.pageCount ?: 0) > 0 }
        val pagesPerDayFromDurations = if (durationWithPages.isNotEmpty()) {
            val totalP = durationWithPages.sumOf { it.book.pageCount ?: 0 }.toDouble()
            val totalD = durationWithPages.sumOf { it.days.coerceAtLeast(1.0) }
            if (totalD > 0.0) totalP / totalD else null
        } else {
            null
        }

        val datedScopedReads = scopedReadBooks.mapNotNull { book ->
            effectiveReadDate(book, zoneId)?.let { book to it }
        }
        val scopedSpanDays: Long = when (scope) {
            StatsTimeScope.CURRENT_YEAR -> today.dayOfYear.toLong().coerceAtLeast(1L)
            StatsTimeScope.PREVIOUS_YEAR -> if (LocalDate.of(today.year - 1, 1, 1).isLeapYear) 366L else 365L
            StatsTimeScope.ALL_TIME -> {
                val earliest = datedScopedReads.minOfOrNull { it.second }
                if (earliest != null) {
                    (ChronoUnit.DAYS.between(earliest, today) + 1L).coerceAtLeast(1L)
                } else {
                    0L
                }
            }
        }

        val scopedPagesSum = scopedReadBooks.sumOf { effectiveBookReadPages(it) }
        val pagesPerDayFallback = if (scopedPagesSum > 0 && scopedSpanDays >= 7L && datedScopedReads.size >= 2) {
            scopedPagesSum.toDouble() / scopedSpanDays.toDouble()
        } else {
            null
        }
        val pagesPerDay = pagesPerDayFromDurations ?: pagesPerDayFallback

        val scopedMonthsSpan: Double = when (scope) {
            StatsTimeScope.CURRENT_YEAR -> (today.monthValue - 1 + today.dayOfMonth / 30.0).coerceAtLeast(1.0)
            StatsTimeScope.PREVIOUS_YEAR -> 12.0
            StatsTimeScope.ALL_TIME -> {
                val earliest = datedScopedReads.minOfOrNull { it.second }
                if (earliest != null) {
                    val months = ChronoUnit.MONTHS.between(YearMonth.from(earliest), YearMonth.from(today)) + 1L
                    months.coerceAtLeast(1L).toDouble()
                } else {
                    0.0
                }
            }
        }
        val booksPerMonth = if (scopedReadBooks.isNotEmpty() && scopedMonthsSpan > 0.0) {
            scopedReadBooks.size.toDouble() / scopedMonthsSpan
        } else {
            null
        }

        // Yearly totals across all history
        val allDatedReads = allReadBooks.mapNotNull { book ->
            effectiveReadDate(book, zoneId)?.let { book to it }
        }
        val readsByYear = allDatedReads.groupBy { it.second.year }
        val yearlyTotals = readsByYear.entries
            .sortedBy { it.key }
            .map { (year, list) ->
                val books = list.map { it.first }
                val ratings = books.mapNotNull { it.rating }
                YearlyReadingPoint(
                    year = year,
                    booksCount = books.size,
                    pagesCount = books.sumOf { effectiveBookReadPages(it) },
                    avgRating = ratings.takeIf { it.isNotEmpty() }?.average()
                )
            }

        // Monthly trend (12 months for trendYear + YoY overlay for trendYear - 1)
        val trendYear = when (scope) {
            StatsTimeScope.CURRENT_YEAR -> today.year
            StatsTimeScope.PREVIOUS_YEAR -> today.year - 1
            StatsTimeScope.ALL_TIME -> readsByYear.keys.maxOrNull() ?: today.year
        }
        val prevTrendYear = trendYear - 1
        val trendYearByMonth = readsByYear[trendYear].orEmpty().groupBy { it.second.monthValue }
        val prevYearByMonth = readsByYear[prevTrendYear].orEmpty().groupBy { it.second.monthValue }
        val hasYoY = readsByYear[prevTrendYear].orEmpty().isNotEmpty()

        val monthlyTrend = (1..12).map { month ->
            val currentList = trendYearByMonth[month].orEmpty().map { it.first }
            val prevList = prevYearByMonth[month].orEmpty().map { it.first }
            MonthlyReadingPoint(
                year = trendYear,
                month = month,
                label = germanMonthShort[month - 1],
                booksCount = currentList.size,
                pagesCount = currentList.sumOf { effectiveBookReadPages(it) },
                previousYearBooksCount = prevList.size,
                previousYearPagesCount = prevList.sumOf { effectiveBookReadPages(it) }
            )
        }

        val bestMonth = monthlyTrend
            .filter { it.booksCount > 0 }
            .maxWithOrNull(compareBy<MonthlyReadingPoint> { it.booksCount }.thenBy { it.pagesCount })

        // Weekday pattern (prefer explicit finishedAt/lastReadAt; fallback to effective date)
        val explicitActivityDates = scopedReadBooks.mapNotNull { book ->
            val ts = book.finishedAt.takeIf { it > 0L } ?: book.lastReadAt.takeIf { it > 0L }
            ts?.toLocalDateOrNull(zoneId)
        }
        val weekdayDates = explicitActivityDates.ifEmpty { datedScopedReads.map { it.second } }
        val weekdayMeta = listOf(
            Triple(DayOfWeek.MONDAY, "Mo", "Montag"),
            Triple(DayOfWeek.TUESDAY, "Di", "Dienstag"),
            Triple(DayOfWeek.WEDNESDAY, "Mi", "Mittwoch"),
            Triple(DayOfWeek.THURSDAY, "Do", "Donnerstag"),
            Triple(DayOfWeek.FRIDAY, "Fr", "Freitag"),
            Triple(DayOfWeek.SATURDAY, "Sa", "Samstag"),
            Triple(DayOfWeek.SUNDAY, "So", "Sonntag")
        )
        val weekdayCounts = weekdayDates.groupingBy { it.dayOfWeek }.eachCount()
        val weekdayDistribution = weekdayMeta.map { (dow, shortLbl, fullLbl) ->
            WeekdayStat(
                dayOfWeek = dow,
                shortLabel = shortLbl,
                fullLabel = fullLbl,
                count = weekdayCounts[dow] ?: 0
            )
        }
        val favoriteWeekday = weekdayDistribution
            .filter { it.count > 0 }
            .maxByOrNull { it.count }
            ?.fullLabel

        // Season pattern (Frühling 3-5, Sommer 6-8, Herbst 9-11, Winter 12/1/2)
        val seasonDefs = listOf(
            "Frühling" to setOf(3, 4, 5),
            "Sommer" to setOf(6, 7, 8),
            "Herbst" to setOf(9, 10, 11),
            "Winter" to setOf(12, 1, 2)
        )
        val seasonDistribution = seasonDefs.map { (label, months) ->
            val matches = datedScopedReads.filter { it.second.monthValue in months }.map { it.first }
            SeasonStat(
                label = label,
                booksCount = matches.size,
                pagesCount = matches.sumOf { effectiveBookReadPages(it) }
            )
        }
        val favoriteSeason = seasonDistribution
            .filter { it.booksCount > 0 }
            .maxWithOrNull(compareBy<SeasonStat> { it.booksCount }.thenBy { it.pagesCount })
            ?.label

        // Monthly reading streaks across all history
        val activeYearMonthsAll = allDatedReads.map { YearMonth.from(it.second) }.distinct().sorted()
        var longestStreak = 0
        var run = 0
        var prevYm: YearMonth? = null
        for (ym in activeYearMonthsAll) {
            run = if (prevYm != null && prevYm.plusMonths(1) == ym) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            prevYm = ym
        }

        val currentYm = YearMonth.from(today)
        val activeYmSet = activeYearMonthsAll.toSet()
        var currentStreak = 0
        var cursor = when {
            currentYm in activeYmSet -> currentYm
            currentYm.minusMonths(1) in activeYmSet -> currentYm.minusMonths(1)
            else -> null
        }
        while (cursor != null && cursor in activeYmSet) {
            currentStreak++
            cursor = cursor.minusMonths(1)
        }

        val scopedActiveMonths = datedScopedReads.map { YearMonth.from(it.second) }.distinct().size
        val expectedMonths = when (scope) {
            StatsTimeScope.CURRENT_YEAR -> today.monthValue.coerceAtLeast(1)
            StatsTimeScope.PREVIOUS_YEAR -> 12
            StatsTimeScope.ALL_TIME -> {
                val earliest = datedScopedReads.minOfOrNull { it.second }
                if (earliest != null) {
                    (ChronoUnit.MONTHS.between(YearMonth.from(earliest), currentYm) + 1L)
                        .toInt().coerceIn(1, 24)
                } else {
                    1
                }
            }
        }
        val monthCoverage = (scopedActiveMonths.toDouble() / expectedMonths.toDouble()).coerceIn(0.0, 1.0)
        val finishRatio = if (scopedReadBooks.size + scopedAbandonedCount > 0) {
            scopedReadBooks.size.toDouble() / (scopedReadBooks.size + scopedAbandonedCount).toDouble()
        } else {
            0.0
        }
        val streakBonus = (currentStreak.coerceAtMost(6) / 6.0) * 15.0
        val consistencyScore = if (scopedReadBooks.isEmpty()) {
            0
        } else {
            (monthCoverage * 60.0 + finishRatio * 25.0 + streakBonus).roundToInt().coerceIn(0, 100)
        }
        val consistencyLabel = when {
            scopedReadBooks.isEmpty() -> "Noch keine Daten"
            consistencyScore >= 80 -> "Sehr konstant"
            consistencyScore >= 60 -> "Guter Rhythmus"
            consistencyScore >= 35 -> "Phasenweise aktiv"
            else -> "Im Aufbau"
        }

        return ReadingVelocityStats(
            pagesPerDay = pagesPerDay,
            booksPerMonth = booksPerMonth,
            avgDaysPerBook = avgDays,
            medianDaysPerBook = medianDays,
            trackedDurationCount = durationRecords.size,
            fastestRead = fastestRead,
            slowestRead = slowestRead,
            monthlyTrend = monthlyTrend,
            monthlyTrendYear = trendYear,
            hasYoYComparison = hasYoY,
            bestMonth = bestMonth,
            weekdayDistribution = weekdayDistribution,
            favoriteWeekday = favoriteWeekday,
            seasonDistribution = seasonDistribution,
            favoriteSeason = favoriteSeason,
            activeMonthsCount = scopedActiveMonths,
            currentMonthStreak = currentStreak,
            longestMonthStreak = longestStreak,
            consistencyScore = consistencyScore,
            consistencyLabel = consistencyLabel,
            yearlyTotals = yearlyTotals
        )
    }

    private fun computeTasteCalibration(
        scopedBooks: List<Book>,
        scopedReadBooks: List<Book>,
        scopedAbandonedCount: Int
    ): TasteCalibrationStats {
        val ratingSource = scopedBooks.filter { it.rating != null && it.rating in 1..5 }
        val ratedCount = ratingSource.size
        val avgRating = if (ratedCount > 0) ratingSource.map { it.rating!!.toDouble() }.average() else null
        val fiveStarCount = ratingSource.count { it.rating == 5 }
        val fiveStarRatePct = if (ratedCount > 0) ((fiveStarCount * 100.0) / ratedCount).roundToInt() else null

        val ratingDistribution = (5 downTo 1).map { stars ->
            val count = ratingSource.count { it.rating == stars }
            val pct = if (ratedCount > 0) ((count * 100.0) / ratedCount).roundToInt() else 0
            RatingBucket(stars = stars, count = count, sharePct = pct)
        }

        val finishedAndDnf = scopedReadBooks.size + scopedAbandonedCount
        val dnfRatePct = if (finishedAndDnf > 0) ((scopedAbandonedCount * 100.0) / finishedAndDnf).roundToInt() else null

        val (criticTitle, criticSubtitle) = when {
            ratedCount < 3 || avgRating == null ->
                "Profil im Aufbau" to "Bewerte mindestens 3 Bücher, um deine Geschmacks-Kalibrierung zu entschlüsseln."
            avgRating >= 4.45 && (fiveStarRatePct ?: 0) >= 50 ->
                "Begeisterte:r Genießer:in" to "Du wählst treffsicher aus: Ø ${formatDe2(avgRating)} ★ und $fiveStarRatePct % 5-Sterne-Highlights."
            avgRating >= 4.05 ->
                "Wohlwollende:r Kurator:in" to "Solide Trefferquote mit Ø ${formatDe2(avgRating)} ★ ($fiveStarRatePct % Fünf-Sterne-Favoriten)."
            avgRating >= 3.45 ->
                "Ausgewogene:r Kritiker:in" to "Differenzierte Skala mit Ø ${formatDe2(avgRating)} ★ – du nutzt das gesamte Sternespektrum."
            else ->
                "Strenge:r Literaturkritiker:in" to "Hoher Anspruch (Ø ${formatDe2(avgRating)} ★) – ein 5-Sterne-Buch muss dich wirklich umhauen."
        }

        // Genre Quality vs Quantity Matrix
        val genreBooks = scopedBooks.filter { it.genre.isNotBlank() }
        val totalWithGenre = genreBooks.size.coerceAtLeast(1)
        val genreMatrix = genreBooks
            .groupBy { it.genre.trim() }
            .map { (name, list) ->
                val rated = list.mapNotNull { it.rating }
                val pages = list.mapNotNull { it.pageCount?.takeIf { p -> p > 0 } }
                val spices = list.mapNotNull { it.spiceLevel }
                GenreInsight(
                    name = name,
                    bookCount = list.size,
                    readCount = list.count { it.status == ReadingStatus.READ },
                    ratedCount = rated.size,
                    avgRating = rated.takeIf { it.isNotEmpty() }?.average(),
                    avgPages = pages.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    avgSpice = spices.takeIf { it.isNotEmpty() }?.average(),
                    fiveStarCount = rated.count { it == 5 },
                    sharePct = ((list.size * 100.0) / totalWithGenre).roundToInt()
                )
            }
            .sortedWith(compareByDescending<GenreInsight> { it.bookCount }.thenByDescending { it.avgRating ?: 0.0 })
            .take(8)

        val mostReadGenre = genreMatrix.maxWithOrNull(
            compareBy<GenreInsight> { it.readCount }.thenBy { it.bookCount }
        )

        val minRatedForSweetSpot = if (genreMatrix.any { it.ratedCount >= 2 }) 2 else 1
        val sweetSpotGenre = genreMatrix
            .filter { it.ratedCount >= minRatedForSweetSpot && it.avgRating != null }
            .maxWithOrNull(compareBy<GenreInsight> { it.avgRating ?: 0.0 }.thenBy { it.ratedCount })

        val subgenreBooks = scopedBooks.filter { it.subgenre.isNotBlank() }
        val totalWithSub = subgenreBooks.size.coerceAtLeast(1)
        val subgenreTop = subgenreBooks
            .groupBy { it.subgenre.trim() }
            .map { (name, list) ->
                val rated = list.mapNotNull { it.rating }
                val pages = list.mapNotNull { it.pageCount?.takeIf { p -> p > 0 } }
                val spices = list.mapNotNull { it.spiceLevel }
                GenreInsight(
                    name = name,
                    bookCount = list.size,
                    readCount = list.count { it.status == ReadingStatus.READ },
                    ratedCount = rated.size,
                    avgRating = rated.takeIf { it.isNotEmpty() }?.average(),
                    avgPages = pages.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    avgSpice = spices.takeIf { it.isNotEmpty() }?.average(),
                    fiveStarCount = rated.count { it == 5 },
                    sharePct = ((list.size * 100.0) / totalWithSub).roundToInt()
                )
            }
            .sortedWith(compareByDescending<GenreInsight> { it.bookCount }.thenByDescending { it.avgRating ?: 0.0 })
            .take(6)

        // Trope Affinity (frequency + average rating + DNF risk)
        val tropeAccumulator = mutableMapOf<String, MutableList<Book>>()
        scopedBooks.forEach { book ->
            book.tropes.forEach { trope ->
                val clean = trope.name.trim()
                if (clean.isNotBlank()) {
                    tropeAccumulator.getOrPut(clean) { mutableListOf() }.add(book)
                }
            }
        }
        val tropeAffinities = tropeAccumulator.map { (name, list) ->
            val rated = list.mapNotNull { it.rating }
            TropeInsight(
                name = name,
                count = list.size,
                ratedCount = rated.size,
                avgRating = rated.takeIf { it.isNotEmpty() }?.average(),
                fiveStarCount = rated.count { it == 5 },
                abandonedCount = list.count { it.status == ReadingStatus.ABANDONED }
            )
        }.sortedWith(compareByDescending<TropeInsight> { it.count }.thenByDescending { it.avgRating ?: 0.0 })

        val minTropeRated = if (tropeAffinities.any { it.ratedCount >= 2 }) 2 else 1
        val topRatedTropes = tropeAffinities
            .filter { it.ratedCount >= minTropeRated && (it.avgRating ?: 0.0) >= 4.0 }
            .sortedWith(compareByDescending<TropeInsight> { it.avgRating ?: 0.0 }.thenByDescending { it.ratedCount })
            .take(6)

        val disappointingTropes = tropeAffinities
            .filter {
                (it.ratedCount >= 1 && (it.avgRating ?: 5.0) <= 3.2) || it.abandonedCount > 0
            }
            .sortedWith(compareBy<TropeInsight> { it.avgRating ?: 3.5 }.thenByDescending { it.abandonedCount })
            .take(5)

        // Spice correlation
        val spiceBooks = scopedBooks.filter { it.spiceLevel != null }
        val avgSpice = spiceBooks.takeIf { it.isNotEmpty() }?.map { it.spiceLevel!!.toDouble() }?.average()
        val spiceLabels = TropesCatalog.spiceLevels.toMap()
        val spiceCorrelation = (0..5).mapNotNull { level ->
            val matching = spiceBooks.filter { it.spiceLevel == level }
            if (matching.isEmpty()) return@mapNotNull null
            val rated = matching.mapNotNull { it.rating }
            SpiceRatingBucket(
                level = level,
                label = spiceLabels[level] ?: "Level $level",
                count = matching.size,
                ratedCount = rated.size,
                avgRating = rated.takeIf { it.isNotEmpty() }?.average()
            )
        }

        return TasteCalibrationStats(
            ratingDistribution = ratingDistribution,
            ratedBooksCount = ratedCount,
            avgRating = avgRating,
            fiveStarCount = fiveStarCount,
            fiveStarRatePct = fiveStarRatePct,
            dnfCount = scopedAbandonedCount,
            dnfRatePct = dnfRatePct,
            criticProfileTitle = criticTitle,
            criticProfileSubtitle = criticSubtitle,
            genreMatrix = genreMatrix,
            mostReadGenre = mostReadGenre,
            sweetSpotGenre = sweetSpotGenre,
            subgenreTop = subgenreTop,
            tropeAffinities = tropeAffinities.take(12),
            topRatedTropes = topRatedTropes,
            disappointingTropes = disappointingTropes,
            avgSpice = avgSpice,
            spiceRatingCorrelation = spiceCorrelation
        )
    }

    private fun computeLengthProfile(
        scopedBooks: List<Book>,
        scopedReadBooks: List<Book>
    ): LengthProfileStats {
        val booksWithPages = scopedBooks.filter { (it.pageCount ?: 0) > 0 }
        val readWithPages = scopedReadBooks.filter { (it.pageCount ?: 0) > 0 }
        val totalCount = booksWithPages.size.coerceAtLeast(1)

        val buckets = LengthBucketKey.entries.map { key ->
            val matching = booksWithPages.filter { lengthBucketFor(it.pageCount!!) == key }
            val matchingRead = readWithPages.filter { lengthBucketFor(it.pageCount!!) == key }
            val rated = matching.mapNotNull { it.rating }
            LengthBucketStat(
                key = key,
                count = matching.size,
                readCount = matchingRead.size,
                sharePct = if (booksWithPages.isNotEmpty()) ((matching.size * 100.0) / totalCount).roundToInt() else 0,
                avgRating = rated.takeIf { it.isNotEmpty() }?.average(),
                ratedCount = rated.size
            )
        }

        val avgPageCount = (readWithPages.ifEmpty { booksWithPages })
            .takeIf { it.isNotEmpty() }
            ?.map { it.pageCount!! }
            ?.average()
            ?.roundToInt()

        val fiveStarPages = booksWithPages.filter { it.rating == 5 }.map { it.pageCount!! }
        val avgPageCountFiveStar = fiveStarPages.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val comfortZone = buckets
            .filter { it.count > 0 }
            .maxWithOrNull(compareBy<LengthBucketStat> { it.readCount }.thenBy { it.count })

        val minRatedBucket = if (buckets.any { it.ratedCount >= 2 }) 2 else 1
        val highestRated = buckets
            .filter { it.ratedCount >= minRatedBucket && it.avgRating != null }
            .maxWithOrNull(compareBy<LengthBucketStat> { it.avgRating ?: 0.0 }.thenBy { it.ratedCount })

        val extremaPool = readWithPages.ifEmpty { booksWithPages }
        val shortest = extremaPool.minByOrNull { it.pageCount!! }
        val longest = if (extremaPool.size >= 2) extremaPool.maxByOrNull { it.pageCount!! } else null

        return LengthProfileStats(
            buckets = buckets,
            avgPageCount = avgPageCount,
            avgPageCountFiveStar = avgPageCountFiveStar,
            comfortZoneBucket = comfortZone,
            highestRatedBucket = highestRated,
            shortestBook = shortest,
            longestBook = longest,
            booksWithPagesCount = booksWithPages.size
        )
    }

    private fun computeTbrHealth(
        allBooks: List<Book>,
        allReadBooks: List<Book>,
        scopedReadBooks: List<Book>,
        targetYear: Int?,
        velocity: ReadingVelocityStats,
        avgLibraryPageCount: Int,
        today: LocalDate,
        zoneId: ZoneId
    ): TbrHealthStats {
        val planned = allBooks.filter { it.status == ReadingStatus.PLANNED }
        val knownPages = planned.mapNotNull { it.pageCount?.takeIf { p -> p > 0 } }.sum()
        val estimatedBooksCount = planned.count { (it.pageCount ?: 0) <= 0 }
        val totalSubPages = knownPages + estimatedBooksCount * avgLibraryPageCount
        val subEstimatedHours = ((totalSubPages / 50.0) * 10.0).roundToInt() / 10.0

        // Pace for burn-down: prefer scope's booksPerMonth, fallback to all-time books/month
        val effectiveBooksPerMonth: Double? = velocity.booksPerMonth ?: run {
            val dated = allReadBooks.mapNotNull { effectiveReadDate(it, zoneId) }
            val earliest = dated.minOrNull()
            if (allReadBooks.isNotEmpty() && earliest != null) {
                val months = (ChronoUnit.MONTHS.between(YearMonth.from(earliest), YearMonth.from(today)) + 1L)
                    .coerceAtLeast(1L).toDouble()
                allReadBooks.size.toDouble() / months
            } else {
                null
            }
        }

        val burnDownMonths: Double? = when {
            planned.isEmpty() -> 0.0
            velocity.pagesPerDay != null && velocity.pagesPerDay >= 2.0 && totalSubPages > 0 ->
                (totalSubPages / (velocity.pagesPerDay * 30.4375))
            effectiveBooksPerMonth != null && effectiveBooksPerMonth > 0.05 ->
                planned.size.toDouble() / effectiveBooksPerMonth
            else -> null
        }

        val burnDownLabel = when {
            planned.isEmpty() -> "SuB ist leer – Zeit für Neuzugänge!"
            burnDownMonths == null -> "Lies noch etwas weiter für eine Tempo-Prognose"
            burnDownMonths < 1.0 -> {
                val weeks = (burnDownMonths * 4.3).roundToInt().coerceAtLeast(1)
                "ca. $weeks ${if (weeks == 1) "Woche" else "Wochen"}"
            }
            burnDownMonths < 18.0 -> "ca. ${formatDe1(burnDownMonths)} Monate"
            else -> "ca. ${formatDe1(burnDownMonths / 12.0)} Jahre"
        }

        // Dust collectors ("Staubfänger" – oldest unread books on SuB)
        val dustCollectors = planned.mapNotNull { book ->
            val createdDate = book.createdAt.toLocalDateOrNull(zoneId) ?: return@mapNotNull null
            val days = ChronoUnit.DAYS.between(createdDate, today).toInt()
            if (days >= 1) StaleSubBook(book = book, daysOnSub = days) else null
        }.sortedByDescending { it.daysOnSub }.take(5)

        // Added vs finished in scope
        val addedInScopeCount = if (targetYear == null) {
            allBooks.size
        } else {
            allBooks.count { it.createdAt.toLocalDateOrNull(zoneId)?.year == targetYear }
        }
        val finishedInScopeCount = scopedReadBooks.size
        val netSubDelta = addedInScopeCount - finishedInScopeCount
        val subIntakeRatio = if (addedInScopeCount > 0) {
            finishedInScopeCount.toDouble() / addedInScopeCount.toDouble()
        } else {
            null
        }

        val healthLabel = when {
            planned.isEmpty() -> "SuB bezwungen"
            finishedInScopeCount > 0 && netSubDelta < 0 -> "Schrumpfend · Stark!"
            finishedInScopeCount > 0 && netSubDelta == 0 -> "Im Gleichgewicht"
            subIntakeRatio != null && subIntakeRatio >= 0.75 -> "Stabil unter Kontrolle"
            else -> "Wachsender Lesestapel"
        }

        // Currently reading overview
        val reading = allBooks
            .filter { it.status == ReadingStatus.READING }
            .sortedByDescending { it.lastReadAt.coerceAtLeast(it.updatedAt) }
            .map { book ->
                val total = book.pageCount?.takeIf { it > 0 }
                val current = book.currentPage.coerceAtLeast(0).let { c ->
                    if (total != null) c.coerceAtMost(total) else c
                }
                val pct = total?.let { ((current * 100.0) / it).roundToInt().coerceIn(0, 100) }
                val remaining = total?.let { (it - current).coerceAtLeast(0) }
                val remHours = remaining?.let { ((it / 50.0) * 10.0).roundToInt() / 10.0 }
                ActiveReadingItem(
                    book = book,
                    currentPage = current,
                    totalPages = total,
                    progressPct = pct,
                    remainingPages = remaining,
                    estimatedRemainingHours = remHours
                )
            }

        return TbrHealthStats(
            subCount = planned.size,
            subTotalPages = totalSubPages,
            subKnownPages = knownPages,
            subEstimatedBooksCount = estimatedBooksCount,
            subEstimatedHours = subEstimatedHours,
            burnDownMonths = burnDownMonths,
            burnDownLabel = burnDownLabel,
            dustCollectors = dustCollectors,
            addedInScopeCount = addedInScopeCount,
            finishedInScopeCount = finishedInScopeCount,
            netSubDelta = netSubDelta,
            subIntakeRatio = subIntakeRatio,
            healthStatusLabel = healthLabel,
            currentlyReadingBooks = reading
        )
    }

    private fun computeSeriesAndAuthors(
        allBooks: List<Book>,
        scopedBooks: List<Book>
    ): SeriesAndAuthorStats {
        val allSeries = SmartLibraryEngine.analyzeSeriesProgress(allBooks)
        val completedSeries = allSeries.count { sp ->
            sp.totalOwned >= 2 && sp.readCount >= sp.totalOwned && sp.missingIndices.isEmpty()
        }
        val activeUnfinished = allSeries.filter { sp ->
            (sp.readCount > 0 || sp.readingCount > 0) &&
                (sp.readCount < sp.totalOwned || sp.missingIndices.isNotEmpty())
        }
        val completionPct = if (allSeries.isNotEmpty()) {
            val totalOwnedInSeries = allSeries.sumOf { it.totalOwned }.coerceAtLeast(1)
            val totalReadInSeries = allSeries.sumOf { it.readCount }
            ((totalReadInSeries * 100.0) / totalOwnedInSeries).roundToInt()
        } else {
            0
        }
        val missingTotal = allSeries.sumOf { it.missingIndices.size }

        val authorSource = scopedBooks.ifEmpty { allBooks }.filter { it.author.isNotBlank() }
        val authorGroups = authorSource.groupBy { it.author.trim() }
        val authorInsights = authorGroups.map { (name, list) ->
            val rated = list.mapNotNull { it.rating }
            AuthorInsight(
                name = name,
                totalBooks = list.size,
                readCount = list.count { it.status == ReadingStatus.READ },
                ratedCount = rated.size,
                avgRating = rated.takeIf { it.isNotEmpty() }?.average(),
                totalPages = list.filter { it.status == ReadingStatus.READ }.sumOf { effectiveBookReadPages(it) },
                fiveStarCount = rated.count { it == 5 }
            )
        }

        val topAuthors = authorInsights
            .sortedWith(
                compareByDescending<AuthorInsight> { it.readCount }
                    .thenByDescending { it.totalBooks }
                    .thenByDescending { it.avgRating ?: 0.0 }
            )
            .take(8)

        val minRatedAuthor = if (authorInsights.any { it.ratedCount >= 2 }) 2 else 1
        val highestRatedAuthors = authorInsights
            .filter { it.ratedCount >= minRatedAuthor && it.avgRating != null }
            .sortedWith(
                compareByDescending<AuthorInsight> { it.avgRating ?: 0.0 }
                    .thenByDescending { it.ratedCount }
                    .thenByDescending { it.totalBooks }
            )
            .take(5)

        val uniqueAuthors = authorGroups.size
        val repeatAuthors = authorGroups.count { it.value.size >= 2 }
        val booksByRepeatAuthors = authorGroups.values.filter { it.size >= 2 }.sumOf { it.size }
        val repeatRatioPct = if (authorSource.isNotEmpty()) {
            ((booksByRepeatAuthors * 100.0) / authorSource.size).roundToInt()
        } else {
            0
        }
        val loyaltyLabel = when {
            authorSource.size < 3 -> "Im Aufbau"
            repeatRatioPct >= 55 -> "Sehr treue:r Stammleser:in"
            repeatRatioPct >= 30 -> "Ausgewogene Mischung"
            else -> "Entdeckungsfreudig"
        }

        return SeriesAndAuthorStats(
            totalSeriesCount = allSeries.size,
            completedSeriesCount = completedSeries,
            activeSeriesCount = activeUnfinished.size,
            seriesCompletionRatePct = completionPct,
            totalMissingVolumes = missingTotal,
            activeUnfinishedSeries = activeUnfinished,
            allSeries = allSeries,
            topAuthors = topAuthors,
            highestRatedAuthors = highestRatedAuthors,
            uniqueAuthorsCount = uniqueAuthors,
            repeatAuthorsCount = repeatAuthors,
            repeatAuthorRatioPct = repeatRatioPct,
            loyaltyLabel = loyaltyLabel
        )
    }

    private fun generateInsights(
        hero: StatsHeroKpis,
        velocity: ReadingVelocityStats,
        taste: TasteCalibrationStats,
        length: LengthProfileStats,
        tbr: TbrHealthStats,
        seriesAndAuthors: SeriesAndAuthorStats
    ): List<ReadingInsight> {
        val insights = mutableListOf<ReadingInsight>()

        // 1. 5★-Längen-Effekt
        val avgP = length.avgPageCount
        val avg5P = length.avgPageCountFiveStar
        if (avgP != null && avg5P != null && abs(avg5P - avgP) >= 25) {
            val diff = avg5P - avgP
            val dir = if (diff > 0) "länger" else "kürzer"
            insights += ReadingInsight(
                id = "five_star_length",
                category = "Längen-Effekt",
                headline = "Deine 5★-Bücher sind im Schnitt ${abs(diff)} Seiten $dir",
                detail = "5-Sterne-Favoriten: Ø $avg5P Seiten gegenüber Ø $avgP Seiten insgesamt.",
                accent = InsightAccent.GOLD
            )
        }

        // 2. Sweet-Spot-Genre vs. Meistgelesenes Genre
        val sweet = taste.sweetSpotGenre
        val most = taste.mostReadGenre
        if (sweet != null && sweet.avgRating != null) {
            if (most != null && !sweet.name.equals(most.name, ignoreCase = true) &&
                (most.avgRating == null || sweet.avgRating - most.avgRating >= 0.25)
            ) {
                insights += ReadingInsight(
                    id = "genre_quality_vs_quantity",
                    category = "Qualität vs. Quantität",
                    headline = "${sweet.name} ist dein Qualitäts-Champion (${formatDe1(sweet.avgRating)} ★)",
                    detail = "Du liest zwar am häufigsten ${most.name}, aber ${sweet.name} erzielt deine höchsten Bewertungen.",
                    accent = InsightAccent.GOLD
                )
            } else {
                insights += ReadingInsight(
                    id = "genre_sweet_spot",
                    category = "Sweet-Spot-Genre",
                    headline = "${sweet.name} ist dein stärkstes Genre mit ${formatDe1(sweet.avgRating)} ★",
                    detail = "${sweet.ratedCount} bewertete ${if (sweet.ratedCount == 1) "Werk" else "Werke"} und ${sweet.fiveStarCount}× 5 Sterne.",
                    accent = InsightAccent.PRIMARY
                )
            }
        }

        // 3. Trope-Garant
        val topTrope = taste.topRatedTropes.firstOrNull()
        if (topTrope != null && topTrope.avgRating != null && topTrope.avgRating >= 4.2) {
            insights += ReadingInsight(
                id = "trope_winner",
                category = "Trope-Garant",
                headline = "„${topTrope.name}“ trifft fast immer ins Schwarze",
                detail = "Ø ${formatDe1(topTrope.avgRating)} ★ bei ${topTrope.ratedCount} bewerteten Büchern (${topTrope.fiveStarCount}× 5★).",
                accent = InsightAccent.SECONDARY
            )
        }

        // 4. Schnellster Pageturner
        val fastest = velocity.fastestRead
        if (fastest != null) {
            val daysText = if (fastest.days < 1.5) "unter 1 Tag" else "${formatDe1(fastest.days)} Tagen"
            insights += ReadingInsight(
                id = "fastest_read",
                category = "Pageturner-Rekord",
                headline = "„${fastest.book.title}“ hast du in $daysText verschlungen",
                detail = fastest.pagesPerDay?.let { "Das entspricht ca. ${it.roundToInt()} Seiten pro Tag." }
                    ?: "Dein bisher höchstes Lesetempo.",
                accent = InsightAccent.PRIMARY
            )
        }

        // 5. Stärkster Lesemonat
        val bestMonth = velocity.bestMonth
        if (bestMonth != null && bestMonth.booksCount >= 2) {
            val monthName = germanMonthFull.getOrElse(bestMonth.month - 1) { bestMonth.label }
            val pagesSuffix = if (bestMonth.pagesCount > 0) " (${bestMonth.pagesCount} Seiten)" else ""
            insights += ReadingInsight(
                id = "best_month",
                category = "Lese-Hochphase",
                headline = "$monthName ${bestMonth.year} war dein stärkster Monat",
                detail = "${bestMonth.booksCount} abgeschlossene Bücher$pagesSuffix.",
                accent = InsightAccent.SECONDARY
            )
        }

        // 6. SuB-Prognose
        if (tbr.subCount > 0 && tbr.burnDownMonths != null && tbr.burnDownMonths > 0.0) {
            insights += ReadingInsight(
                id = "sub_burndown",
                category = "SuB-Prognose",
                headline = "Dein SuB reicht bei aktuellem Tempo noch ${tbr.burnDownLabel}",
                detail = "${tbr.subCount} ungelesene Bücher (~${tbr.subTotalPages} Seiten · ca. ${formatDe1(tbr.subEstimatedHours)} Std.).",
                accent = InsightAccent.PRIMARY
            )
        }

        // 7. Spice-Korrelation
        val spicyRated = taste.spiceRatingCorrelation.filter { it.level >= 3 && it.avgRating != null }
        val mildRated = taste.spiceRatingCorrelation.filter { it.level <= 1 && it.avgRating != null }
        if (spicyRated.isNotEmpty() && mildRated.isNotEmpty()) {
            val spicyAvg = spicyRated.sumOf { (it.avgRating ?: 0.0) * it.ratedCount } /
                spicyRated.sumOf { it.ratedCount }.coerceAtLeast(1)
            val mildAvg = mildRated.sumOf { (it.avgRating ?: 0.0) * it.ratedCount } /
                mildRated.sumOf { it.ratedCount }.coerceAtLeast(1)
            val diff = spicyAvg - mildAvg
            if (abs(diff) >= 0.35) {
                val higher = if (diff > 0) "mit hohem Spice-Level (3–5)" else "mit wenig Spice (0–1)"
                insights += ReadingInsight(
                    id = "spice_correlation",
                    category = "Spice-Kompass",
                    headline = "Bücher $higher bewertest du im Schnitt ${formatDe1(abs(diff))} ★ besser",
                    detail = "Spice 3–5: Ø ${formatDe1(spicyAvg)} ★ vs. Spice 0–1: Ø ${formatDe1(mildAvg)} ★.",
                    accent = InsightAccent.SPICE
                )
            }
        }

        // 8. Autoren-Treue
        if (seriesAndAuthors.repeatAuthorsCount >= 2 && seriesAndAuthors.repeatAuthorRatioPct >= 35) {
            insights += ReadingInsight(
                id = "author_loyalty",
                category = "Autoren-Treue",
                headline = "${seriesAndAuthors.repeatAuthorRatioPct} % deiner Bücher stammen von Stamm-Autor:innen",
                detail = "${seriesAndAuthors.repeatAuthorsCount} Autor:innen sind mehrfach in deinem Regal vertreten.",
                accent = InsightAccent.SECONDARY
            )
        }

        // 9. Reihen-Lücken-Warnung
        if (seriesAndAuthors.totalMissingVolumes > 0) {
            insights += ReadingInsight(
                id = "series_gaps",
                category = "Reihen-Wächter",
                headline = "In deinen Reihen fehlen noch ${seriesAndAuthors.totalMissingVolumes} Bände",
                detail = "${seriesAndAuthors.activeSeriesCount} laufende Reihen warten auf ihre Fortsetzung.",
                accent = InsightAccent.ALERT
            )
        }

        // Fallback if library is tiny
        if (insights.isEmpty() && hero.totalBooksInLibrary > 0) {
            insights += ReadingInsight(
                id = "getting_started",
                category = "Auftakt",
                headline = "Deine Lese-Chronik erwacht zum Leben",
                detail = "Mit Bewertungen, Seitenzahlen und Lesedaten schalten sich hier automatisch tiefe Muster frei.",
                accent = InsightAccent.PRIMARY
            )
        }

        return insights.take(6)
    }

    private fun buildMilestones(
        totalPagesRead: Int,
        readBooksCount: Int,
        fiveStarCount: Int,
        completedSeriesCount: Int
    ): List<ReadingMilestone> {
        // 1. Bücherturm (100 Seiten ≈ 0,7 cm Buchdicke)
        val towerCm = totalPagesRead * 0.007
        val towerValue = if (towerCm >= 100.0) {
            "${formatDe2(towerCm / 100.0)} m"
        } else {
            "${towerCm.roundToInt()} cm"
        }
        val towerTargetCm = when {
            towerCm < 50 -> 50.0
            towerCm < 100 -> 100.0
            towerCm < 200 -> 200.0
            else -> 500.0
        }

        // 2. Klassiker-Äquivalent (Der Herr der Ringe Trilogie ≈ 1.200 S., Harry Potter ≈ 4.200 S.)
        val (classicValue, classicSubtitle, classicProgress) = when {
            totalPagesRead >= 4200 -> Triple(
                "${formatDe1(totalPagesRead / 4200.0)}× Harry Potter",
                "Komplettreihe (à 4.200 Seiten) bereits übertroffen!",
                1f
            )
            totalPagesRead >= 1200 -> Triple(
                "${formatDe1(totalPagesRead / 1200.0)}× Herr der Ringe",
                "Nächstes Ziel: Harry-Potter-Gesamtwerk (4.200 S.)",
                (totalPagesRead / 4200f).coerceIn(0f, 1f)
            )
            else -> Triple(
                "${((totalPagesRead * 100) / 1200).coerceIn(0, 100)} % Mittelerde",
                "Auf dem Weg zu „Der Herr der Ringe“ (1.200 S.)",
                (totalPagesRead / 1200f).coerceIn(0f, 1f)
            )
        }

        // 3. Seiten-Meilenstein
        val pageSteps = listOf(1_000, 5_000, 10_000, 25_000, 50_000, 100_000)
        val nextPageGoal = pageSteps.firstOrNull { totalPagesRead < it } ?: 100_000
        val pageTierBadge = when {
            totalPagesRead >= 50_000 -> "Chronik-Legende"
            totalPagesRead >= 25_000 -> "Meister-Vielleser"
            totalPagesRead >= 10_000 -> "10k-Club"
            totalPagesRead >= 5_000 -> "Seiten-Entdecker"
            totalPagesRead >= 1_000 -> "Erstes Tausend"
            else -> "Startblock"
        }

        // 4. Bücher-Meilenstein
        val bookSteps = listOf(5, 10, 25, 50, 100, 250)
        val nextBookGoal = bookSteps.firstOrNull { readBooksCount < it } ?: 250
        val bookBadge = when {
            readBooksCount >= 100 -> "Jahrhundert-Regal"
            readBooksCount >= 50 -> "Bibliotheks-Hüter"
            readBooksCount >= 25 -> "Bücherwurm"
            readBooksCount >= 10 -> "Zweistellig"
            readBooksCount >= 5 -> "Stammleser"
            else -> "Auftakt"
        }

        val milestones = mutableListOf(
            ReadingMilestone(
                id = "book_tower",
                title = "Dein Bücherturm",
                valueText = towerValue,
                subtitle = "Gestapelte Buchrücken-Höhe deiner gelesenen Seiten",
                progressFraction = (towerCm / towerTargetCm).toFloat().coerceIn(0f, 1f),
                isUnlocked = towerCm >= 10.0,
                badge = if (towerCm >= 100.0) "Meter-Marke" else "Wächst"
            ),
            ReadingMilestone(
                id = "classic_equivalent",
                title = "Klassiker-Äquivalent",
                valueText = classicValue,
                subtitle = classicSubtitle,
                progressFraction = classicProgress,
                isUnlocked = totalPagesRead >= 1200,
                badge = if (totalPagesRead >= 4200) "Episch" else "Vergleich"
            ),
            ReadingMilestone(
                id = "pages_tier",
                title = "Seiten-Meilenstein",
                valueText = "$totalPagesRead / $nextPageGoal S.",
                subtitle = if (totalPagesRead >= nextPageGoal) "Höchste Stufe erreicht!" else "Noch ${nextPageGoal - totalPagesRead} Seiten bis zur nächsten Stufe",
                progressFraction = (totalPagesRead.toFloat() / nextPageGoal.toFloat()).coerceIn(0f, 1f),
                isUnlocked = totalPagesRead >= 1000,
                badge = pageTierBadge
            ),
            ReadingMilestone(
                id = "books_tier",
                title = "Bücher-Meilenstein",
                valueText = "$readBooksCount / $nextBookGoal Bücher",
                subtitle = if (readBooksCount >= nextBookGoal) "Meistermarke geknackt!" else "Noch ${nextBookGoal - readBooksCount} Bücher bis zum nächsten Rang",
                progressFraction = (readBooksCount.toFloat() / nextBookGoal.toFloat()).coerceIn(0f, 1f),
                isUnlocked = readBooksCount >= 5,
                badge = bookBadge
            )
        )

        if (fiveStarCount > 0 || completedSeriesCount > 0) {
            milestones += ReadingMilestone(
                id = "five_star_vault",
                title = "5★-Schatzkammer",
                valueText = "$fiveStarCount Meisterwerke",
                subtitle = if (completedSeriesCount > 0) "$completedSeriesCount komplette Reihen abgeschlossen" else "Deine absoluten Spitzenbewertungen",
                progressFraction = (fiveStarCount / 10f).coerceIn(0f, 1f),
                isUnlocked = fiveStarCount >= 3,
                badge = if (fiveStarCount >= 10) "Gold-Kurator" else "Favoriten"
            )
        }

        return milestones
    }
}


