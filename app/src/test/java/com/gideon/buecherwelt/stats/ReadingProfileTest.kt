package com.gideon.buecherwelt.stats

import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.analysis.LengthBucketKey
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.StatsTimeScope
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ReadingProfileTest {

    private val utc = ZoneOffset.UTC
    private val nowMillis = LocalDate.of(2026, 12, 19).atStartOfDay(utc).toInstant().toEpochMilli()

    private fun epoch(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(utc).toInstant().toEpochMilli()

    private fun trope(id: Long, name: String) = Trope(id = id, name = name, category = "Test", isCustom = false)

    @Test
    fun emptyLibraryReturnsSafeDefaultsWithoutCrashing() {
        val profile = ReadingStatsCalculator.compute(emptyList())
        assertEquals(0, profile.totalBooks)
        assertNull(profile.avgRating)

        val deep = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = emptyList(),
            scope = StatsTimeScope.ALL_TIME,
            nowMillis = nowMillis,
            zoneId = utc
        )
        assertEquals(2026, deep.currentYear)
        assertEquals(2025, deep.previousYear)
        assertEquals(0, deep.hero.totalBooksInLibrary)
        assertEquals(0, deep.hero.readBooksCount)
        assertEquals(0, deep.hero.totalPagesRead)
        assertNull(deep.hero.avgRating)
        assertFalse(deep.hasPreviousYearData)
        assertTrue(deep.insights.isEmpty())
    }

    @Test
    fun singleIncompleteBookHandledGracefully() {
        val sparse = Book(
            id = 1L,
            title = "Unbekanntes Manuskript",
            status = ReadingStatus.READ,
            createdAt = epoch(2026, 5, 10),
            updatedAt = epoch(2026, 5, 10)
        )
        val deep = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = listOf(sparse),
            scope = StatsTimeScope.ALL_TIME,
            nowMillis = nowMillis,
            zoneId = utc
        )
        assertEquals(1, deep.hero.totalBooksInLibrary)
        assertEquals(1, deep.hero.readBooksCount)
        assertEquals(0, deep.hero.totalPagesRead)
        assertNull(deep.velocity.avgDaysPerBook)
        assertNull(deep.velocity.fastestRead)
        assertNull(deep.taste.avgRating)
        assertEquals("Profil im Aufbau", deep.taste.criticProfileTitle)
        assertEquals(0, deep.length.booksWithPagesCount)
        assertTrue(deep.insights.isNotEmpty())
        assertTrue(deep.milestones.isNotEmpty())
    }

    @Test
    fun velocityStreaksAndYoYMonthlyTrendComputedAccurately() {
        val books = listOf(
            // 2025 book in Oct (YoY comparison baseline)
            Book(
                id = 1L,
                title = "Vorjahresbuch",
                author = "Autor A",
                status = ReadingStatus.READ,
                pageCount = 400,
                rating = 4,
                startedReadingAt = epoch(2025, 10, 1),
                finishedAt = epoch(2025, 10, 9),
                createdAt = epoch(2025, 9, 1)
            ),
            // 2026 Oct (2 books -> peak month), Nov, Dec -> 3-month streak ending Dec 2026
            Book(
                id = 2L,
                title = "Schneller Pageturner",
                author = "Autor A",
                status = ReadingStatus.READ,
                pageCount = 300,
                rating = 5,
                startedReadingAt = epoch(2026, 10, 2),
                finishedAt = epoch(2026, 10, 4), // 2 days -> 150 pages/day
                createdAt = epoch(2026, 1, 5)
            ),
            Book(
                id = 3L,
                title = "Herbst-Epos",
                author = "Autor B",
                status = ReadingStatus.READ,
                pageCount = 600,
                rating = 5,
                startedReadingAt = epoch(2026, 10, 5),
                finishedAt = epoch(2026, 10, 17), // 12 days -> 50 pages/day
                createdAt = epoch(2026, 2, 10)
            ),
            Book(
                id = 4L,
                title = "November-Lektüre",
                author = "Autor C",
                status = ReadingStatus.READ,
                pageCount = 400,
                rating = 4,
                startedReadingAt = epoch(2026, 11, 1),
                finishedAt = epoch(2026, 11, 9), // 8 days
                createdAt = epoch(2026, 3, 15)
            ),
            Book(
                id = 5L,
                title = "Dezember-Buch",
                author = "Autor A",
                status = ReadingStatus.READ,
                pageCount = 500,
                rating = 5,
                startedReadingAt = epoch(2026, 12, 1),
                finishedAt = epoch(2026, 12, 11), // 10 days
                createdAt = epoch(2026, 11, 20)
            )
        )

        val currentYearStats = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = books,
            scope = StatsTimeScope.CURRENT_YEAR,
            nowMillis = nowMillis,
            zoneId = utc
        )

        assertTrue(currentYearStats.hasPreviousYearData)
        assertEquals(4, currentYearStats.hero.readBooksCount)
        assertEquals(1800, currentYearStats.hero.totalPagesRead)

        // Duration records in 2026: 2, 8, 10, 12 -> avg = 8.0, median = 9.0
        assertEquals(8.0, currentYearStats.velocity.avgDaysPerBook!!, 0.05)
        assertEquals(9.0, currentYearStats.velocity.medianDaysPerBook!!, 0.05)
        assertEquals("Schneller Pageturner", currentYearStats.velocity.fastestRead?.book?.title)
        assertEquals("Herbst-Epos", currentYearStats.velocity.slowestRead?.book?.title)

        // Weighted pages/day: (300+600+400+500) / (2+12+8+10) = 1800 / 32 = 56.25
        assertEquals(56.25, currentYearStats.velocity.pagesPerDay!!, 0.1)

        // Peak month is October 2026 with 2 books and 900 pages, plus YoY Oct 2025 = 1 book
        assertTrue(currentYearStats.velocity.hasYoYComparison)
        assertEquals(10, currentYearStats.velocity.bestMonth?.month)
        assertEquals(2, currentYearStats.velocity.bestMonth?.booksCount)
        assertEquals(900, currentYearStats.velocity.bestMonth?.pagesCount)
        assertEquals(1, currentYearStats.velocity.bestMonth?.previousYearBooksCount)
        assertEquals(400, currentYearStats.velocity.bestMonth?.previousYearPagesCount)

        // Streak: Oct -> Nov -> Dec 2026 = 3 consecutive months
        assertEquals(3, currentYearStats.velocity.currentMonthStreak)
        assertEquals(3, currentYearStats.velocity.longestMonthStreak)
        assertEquals("Herbst", currentYearStats.velocity.favoriteSeason)

        // Previous year scope isolates 2025 book
        val prevYearStats = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = books,
            scope = StatsTimeScope.PREVIOUS_YEAR,
            nowMillis = nowMillis,
            zoneId = utc
        )
        assertEquals(1, prevYearStats.hero.readBooksCount)
        assertEquals(400, prevYearStats.hero.totalPagesRead)
    }

    @Test
    fun tasteCalibrationGenreQualityVsQuantityAndTropeAffinityWork() {
        val enemies = trope(1, "Enemies to Lovers")
        val dragons = trope(2, "Dragons")
        val loveTriangle = trope(3, "Love Triangle")

        val books = listOf(
            // Romance: 3 books, lower ratings (3, 3, 4 -> avg 3.33)
            Book(id = 1, title = "Rom 1", genre = "Romance", status = ReadingStatus.READ, rating = 3, spiceLevel = 1, pageCount = 280, tropes = listOf(loveTriangle)),
            Book(id = 2, title = "Rom 2", genre = "Romance", status = ReadingStatus.READ, rating = 3, spiceLevel = 1, pageCount = 300, tropes = listOf(loveTriangle)),
            Book(id = 3, title = "Rom 3", genre = "Romance", status = ReadingStatus.READ, rating = 4, spiceLevel = 2, pageCount = 310),
            // Fantasy: 2 books, both 5★ (avg 5.0) & longer (700, 720 pages) & higher spice
            Book(id = 4, title = "Fan 1", genre = "Fantasy", subgenre = "High Fantasy", status = ReadingStatus.READ, rating = 5, spiceLevel = 4, pageCount = 700, tropes = listOf(enemies, dragons)),
            Book(id = 5, title = "Fan 2", genre = "Fantasy", subgenre = "High Fantasy", status = ReadingStatus.READ, rating = 5, spiceLevel = 4, pageCount = 720, tropes = listOf(enemies, dragons)),
            // Abandoned book with Love Triangle
            Book(id = 6, title = "DNF Buch", genre = "Romance", status = ReadingStatus.ABANDONED, rating = 2, pageCount = 200, tropes = listOf(loveTriangle))
        )

        val deep = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = books,
            scope = StatsTimeScope.ALL_TIME,
            nowMillis = nowMillis,
            zoneId = utc
        )

        // Romance is most-read, Fantasy is sweet-spot (highest rated)
        assertEquals("Romance", deep.taste.mostReadGenre?.name)
        assertEquals("Fantasy", deep.taste.sweetSpotGenre?.name)
        assertEquals(5.0, deep.taste.sweetSpotGenre?.avgRating!!, 0.01)

        // Trope winners vs disappointments
        assertTrue(deep.taste.topRatedTropes.any { it.name == "Enemies to Lovers" && it.avgRating == 5.0 })
        assertTrue(deep.taste.disappointingTropes.any { it.name == "Love Triangle" && it.abandonedCount == 1 })

        // DNF rate: 1 abandoned / (5 read + 1 abandoned) = 17%
        assertEquals(1, deep.taste.dnfCount)
        assertEquals(17, deep.taste.dnfRatePct)

        // 5★ books are much longer than overall average -> triggers five_star_length & genre_quality_vs_quantity insights
        assertEquals(710, deep.length.avgPageCountFiveStar)
        assertTrue(deep.insights.any { it.id == "five_star_length" })
        assertTrue(deep.insights.any { it.id == "genre_quality_vs_quantity" })
        assertTrue(deep.insights.any { it.id == "spice_correlation" })

        // Length buckets
        val epicBucket = deep.length.buckets.first { it.key == LengthBucketKey.EPIC }
        assertEquals(2, epicBucket.count)
        assertEquals(5.0, epicBucket.avgRating!!, 0.01)
        assertEquals("Fan 2", deep.length.longestBook?.title)
        assertEquals("Rom 1", deep.length.shortestBook?.title)
    }

    @Test
    fun tbrHealthBurnDownDustCollectorsAndSeriesAuthorLoyalty() {
        val books = listOf(
            // Completed 2-book series by Author X
            Book(
                id = 1, title = "Krone 1", author = "Autorin X", seriesName = "Kronen-Saga", seriesIndex = 1,
                status = ReadingStatus.READ, rating = 5, pageCount = 400,
                startedReadingAt = epoch(2026, 10, 1), finishedAt = epoch(2026, 10, 11), createdAt = epoch(2026, 1, 1)
            ),
            Book(
                id = 2, title = "Krone 2", author = "Autorin X", seriesName = "Kronen-Saga", seriesIndex = 2,
                status = ReadingStatus.READ, rating = 5, pageCount = 450,
                startedReadingAt = epoch(2026, 11, 1), finishedAt = epoch(2026, 11, 10), createdAt = epoch(2026, 1, 2)
            ),
            // Active unfinished series with missing Band 2
            Book(
                id = 3, title = "Schatten 1", author = "Autorin Y", seriesName = "Schattenreich", seriesIndex = 1,
                status = ReadingStatus.READ, rating = 4, pageCount = 350,
                startedReadingAt = epoch(2026, 12, 1), finishedAt = epoch(2026, 12, 8), createdAt = epoch(2026, 2, 1)
            ),
            Book(
                id = 4, title = "Schatten 3", author = "Autorin Y", seriesName = "Schattenreich", seriesIndex = 3,
                status = ReadingStatus.PLANNED, pageCount = 500, createdAt = epoch(2025, 1, 15) // Oldest dust collector!
            ),
            // Currently reading book
            Book(
                id = 5, title = "Gerade offen", author = "Autorin Z",
                status = ReadingStatus.READING, pageCount = 400, currentPage = 200,
                startedReadingAt = epoch(2026, 12, 15), lastReadAt = epoch(2026, 12, 18), createdAt = epoch(2026, 12, 10)
            ),
            // Second planned book (missing pageCount -> uses library avg estimate)
            Book(
                id = 6, title = "Neuer SuB-Zugang", author = "Autorin X",
                status = ReadingStatus.PLANNED, pageCount = null, createdAt = epoch(2026, 11, 1)
            )
        )

        val deep = ReadingStatsCalculator.computeDeepAnalytics(
            allBooks = books,
            scope = StatsTimeScope.ALL_TIME,
            nowMillis = nowMillis,
            zoneId = utc
        )

        // TBR health
        assertEquals(2, deep.tbr.subCount)
        assertEquals(500, deep.tbr.subKnownPages)
        assertEquals(1, deep.tbr.subEstimatedBooksCount)
        assertTrue(deep.tbr.subTotalPages > 500)
        assertNotNull(deep.tbr.burnDownMonths)
        assertTrue(deep.tbr.burnDownMonths!! > 0.0)

        // Oldest dust collector should be "Schatten 3" (added Jan 15, 2025 -> ~703 days before Dec 19, 2026)
        assertEquals("Schatten 3", deep.tbr.dustCollectors.first().book.title)
        assertTrue(deep.tbr.dustCollectors.first().daysOnSub > 650)

        // Currently reading progress = 50%, remaining 200 pages = 4.0 hours
        assertEquals(1, deep.tbr.currentlyReadingBooks.size)
        val active = deep.tbr.currentlyReadingBooks.first()
        assertEquals(50, active.progressPct)
        assertEquals(200, active.remainingPages)
        assertEquals(4.0, active.estimatedRemainingHours!!, 0.01)

        // Series stats: 2 series total, 1 completed ("Kronen-Saga"), 1 active unfinished ("Schattenreich") with 1 missing volume (Band 2)
        assertEquals(2, deep.seriesAndAuthors.totalSeriesCount)
        assertEquals(1, deep.seriesAndAuthors.completedSeriesCount)
        assertEquals(1, deep.seriesAndAuthors.activeSeriesCount)
        assertEquals(1, deep.seriesAndAuthors.totalMissingVolumes)

        // Author loyalty: Autorin X (3 books) + Autorin Y (2 books) = 5 of 6 books by repeat authors = 83%
        assertEquals(3, deep.seriesAndAuthors.uniqueAuthorsCount)
        assertEquals(2, deep.seriesAndAuthors.repeatAuthorsCount)
        assertEquals(83, deep.seriesAndAuthors.repeatAuthorRatioPct)
        assertEquals("Autorin X", deep.seriesAndAuthors.topAuthors.first().name)

        // Milestones: totalPagesRead = 400 + 450 + 350 + 200 (currently reading) = 1400 -> > 1200 (Herr der Ringe unlocked!)
        assertEquals(1400, deep.hero.totalPagesRead)
        val classic = deep.milestones.first { it.id == "classic_equivalent" }
        assertTrue(classic.isUnlocked)
        assertTrue(classic.valueText.contains("Herr der Ringe"))

        // Backward-compatible ReadingStatsCalculator.compute() still works seamlessly
        val legacyProfile = ReadingStatsCalculator.compute(books)
        assertEquals(6, legacyProfile.totalBooks)
        assertEquals(3, legacyProfile.favorites.size)
    }
}
