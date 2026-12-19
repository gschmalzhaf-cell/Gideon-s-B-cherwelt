package com.gideon.buecherwelt.intelligence

import com.gideon.buecherwelt.data.local.ReadingStatus
import com.gideon.buecherwelt.domain.analysis.ReadingMood
import com.gideon.buecherwelt.domain.analysis.ReadingStatsCalculator
import com.gideon.buecherwelt.domain.analysis.SmartLibraryEngine
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartLibraryAndRecommendationTest {

    private val dragonTrope = Trope(1, "Dragons", "Fantasy", false)
    private val enemiesTrope = Trope(2, "Enemies to Lovers", "Romance", false)
    private val coldCaseTrope = Trope(3, "Cold Case", "Krimi/Thriller", false)

    private val sampleLibrary = listOf(
        Book(
            id = 1,
            title = "Fourth Wing",
            author = "Rebecca Yarros",
            genre = "Romantasy",
            seriesName = "Flammengeküsst",
            seriesIndex = 1,
            pageCount = 768,
            rating = 5,
            spiceLevel = 3,
            status = ReadingStatus.READ,
            tropes = listOf(dragonTrope, enemiesTrope)
        ),
        Book(
            id = 2,
            title = "Iron Flame",
            author = "Rebecca Yarros",
            genre = "Romantasy",
            seriesName = "Flammengeküsst",
            seriesIndex = 2,
            pageCount = 896,
            spiceLevel = 3,
            status = ReadingStatus.PLANNED,
            tropes = listOf(dragonTrope, enemiesTrope)
        ),
        Book(
            id = 3,
            title = "Onyx Storm",
            author = "Rebecca Yarros",
            genre = "Romantasy",
            seriesName = "Flammengeküsst",
            seriesIndex = 3,
            pageCount = 720,
            spiceLevel = 3,
            status = ReadingStatus.PLANNED,
            tropes = listOf(dragonTrope)
        ),
        Book(
            id = 4,
            title = "Kurzer Küstenkrimi",
            author = "Anna Nord",
            genre = "Krimi & Thriller",
            pageCount = 240,
            spiceLevel = 0,
            status = ReadingStatus.PLANNED,
            tropes = listOf(coldCaseTrope)
        ),
        Book(
            id = 5,
            title = "Schattenwelt Band 1",
            author = "Lena Nacht",
            genre = "Fantasy",
            seriesName = "Schattenwelt",
            seriesIndex = 1,
            pageCount = 410,
            rating = 4,
            status = ReadingStatus.READ
        ),
        Book(
            id = 6,
            title = "Schattenwelt Band 3",
            author = "Lena Nacht",
            genre = "Fantasy",
            seriesName = "Schattenwelt",
            seriesIndex = 3,
            pageCount = 430,
            status = ReadingStatus.PLANNED
        )
    )

    @Test
    fun detectsSeriesGapsAndFormatsGapSummary() {
        val progress = SmartLibraryEngine.analyzeSeriesProgress(sampleLibrary)
        val schattenwelt = progress.first { it.seriesName == "Schattenwelt" }
        assertTrue(schattenwelt.hasGap)
        assertEquals(listOf(2), schattenwelt.missingIndices)
        assertEquals("Band 2 fehlt in deiner Bibliothek!", schattenwelt.gapSummary())

        val flammengekuesst = progress.first { it.seriesName == "Flammengeküsst" }
        assertFalse(flammengekuesst.hasGap)
        assertEquals(2L, flammengekuesst.nextUnreadBook?.id)
    }

    @Test
    fun prioritizesSeriesContinuationAndPenalizesSkippedVolumeInNextReads() {
        val profile = ReadingStatsCalculator.compute(sampleLibrary)
        val picks = SmartLibraryEngine.recommendNextReads(
            books = sampleLibrary,
            profile = profile,
            mood = ReadingMood.ALL,
            limit = 5
        )
        assertTrue(picks.isNotEmpty())
        // Band 2 (Iron Flame) muss vor Band 3 (Onyx Storm) landen!
        val top = picks.first()
        assertEquals(2L, top.book.id)
        assertTrue(top.isSeriesContinuation)
        assertTrue(top.headlineReason.contains("Fortsetzung"))

        val band2Score = picks.first { it.book.id == 2L }.score
        val band3Score = picks.first { it.book.id == 3L }.score
        assertTrue("Band 2 ($band2Score) should outrank Band 3 ($band3Score)", band2Score > band3Score)
    }

    @Test
    fun smartSearchSupportsNumericPageLimitsNegationAndSynonyms() {
        val profile = ReadingStatsCalculator.compute(sampleLibrary)

        // Numerische Seitenbegrenzung + Einzelband
        val shortStandalone = SmartLibraryEngine.localSmartSearch(
            query = "ungelesen unter 300 seiten einzelband",
            books = sampleLibrary,
            profile = profile
        )
        assertEquals(listOf(4L), shortStandalone.bookIds)

        // Negation ("ohne romance") schließt Romantasy/Romance aus
        val noRomantasy = SmartLibraryEngine.localSmartSearch(
            query = "ungelesen ohne romantasy",
            books = sampleLibrary,
            profile = profile
        )
        assertTrue(4L in noRomantasy.bookIds || 6L in noRomantasy.bookIds)
        assertFalse(2L in noRomantasy.bookIds)
        assertFalse(3L in noRomantasy.bookIds)

        // Zweisprachige Synonym-Expansion ("drachen" findet Trope "Dragons")
        val dragons = SmartLibraryEngine.localSmartSearch(
            query = "drachen",
            books = sampleLibrary,
            profile = profile
        )
        assertTrue(1L in dragons.bookIds)
        assertTrue(2L in dragons.bookIds)
        assertFalse(4L in dragons.bookIds)
    }
}
