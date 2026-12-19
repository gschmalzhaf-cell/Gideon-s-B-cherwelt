package com.gideon.buecherwelt.intelligence

import com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesUniverseDetectorTest {

    @Test
    fun detectsKnownGermanAndEnglishBooksWithSeriesAndUniverse() {
        val fourthWing = SeriesUniverseDetector.detect(
            title = "Fourth Wing – Flammengeküsst",
            author = "Rebecca Yarros"
        )
        assertEquals("Flammengeküsst (Empyrean)", fourthWing.seriesName)
        assertEquals(1, fourthWing.seriesIndex)
        assertEquals("Empyrean-Universum", fourthWing.universeName)

        val tintenblut = SeriesUniverseDetector.detect(
            title = "Tintenblut",
            author = "Cornelia Funke"
        )
        assertEquals("Tintenwelt", tintenblut.seriesName)
        assertEquals(2, tintenblut.seriesIndex)
        assertEquals("Tintenwelt-Universum", tintenblut.universeName)

        val housemaid = SeriesUniverseDetector.detect(
            title = "Wenn sie wüsste",
            author = "Freida McFadden"
        )
        assertEquals("Housemaid-Reihe", housemaid.seriesName)
        assertEquals(1, housemaid.seriesIndex)
    }

    @Test
    fun parsesDnbSemicolonAndWikidataSeriesStrings() {
        val dnb = SeriesUniverseDetector.parseSeriesString("Schattenchroniken ; Band 3")
        assertEquals("Schattenchroniken", dnb?.first)
        assertEquals(3, dnb?.second)

        val dnbRoman = SeriesUniverseDetector.parseSeriesString("Nebelsturm ; IV")
        assertEquals("Nebelsturm", dnbRoman?.first)
        assertEquals(4, dnbRoman?.second)

        val wikidata = SeriesUniverseDetector.parseSeriesString("The Empyrean #2")
        assertEquals("The Empyrean", wikidata?.first)
        assertEquals(2, wikidata?.second)

        val bracketed = SeriesUniverseDetector.extractFromTitleOrSubtitle("Die vergessene Krone [Sternenreich Band 3]")
        assertEquals("Sternenreich", bracketed?.first)
        assertEquals(3, bracketed?.second)
    }

    @Test
    fun extractsGermanEnglishAndRomanVolumeNumbers() {
        assertEquals(3, SeriesUniverseDetector.extractVolumeNumber("Sturmkrone – Band 3"))
        assertEquals(2, SeriesUniverseDetector.extractVolumeNumber("Bd. 2 der neuen Trilogie"))
        assertEquals(4, SeriesUniverseDetector.extractVolumeNumber("Teil 4 von 5"))
        assertEquals(7, SeriesUniverseDetector.extractVolumeNumber("Sternenfall Band VII"))
        assertEquals(12, SeriesUniverseDetector.extractVolumeNumber("Chronik Vol. XII"))
        assertEquals(1, SeriesUniverseDetector.extractVolumeNumber("Der große Auftakt der Sternenfeuer-Trilogie"))
        assertEquals(3, SeriesUniverseDetector.extractVolumeNumber("Das packende Finale der Trilogie"))
        assertEquals(2, SeriesUniverseDetector.extractVolumeNumber("Book Two in the Frost Saga"))
        assertNull(SeriesUniverseDetector.extractVolumeNumber("Ein ganz normaler Einzelroman"))
    }

    @Test
    fun detectsSeriesFromApiHintsAndDescription() {
        val fromApi = SeriesUniverseDetector.detect(
            title = "Asche der Sterne",
            author = "Lena Beispiel",
            apiSeries = listOf("Sternenstaub-Chroniken ; Band 2")
        )
        assertEquals("Sternenstaub-Chroniken", fromApi.seriesName)
        assertEquals(2, fromApi.seriesIndex)

        val fromDesc = SeriesUniverseDetector.detect(
            title = "Nacht über Valoria",
            author = "Max Beispiel",
            description = "Der zweite Band der großen „Valoria“-Trilogie spielt im Valoria-Universum."
        )
        assertEquals("Valoria", fromDesc.seriesName)
        assertEquals(2, fromDesc.seriesIndex)
        assertTrue(fromDesc.universeName.contains("Valoria"))
    }
}
