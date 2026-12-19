package com.gideon.buecherwelt.intelligence

import com.gideon.buecherwelt.data.network.GenreNormalizer
import com.gideon.buecherwelt.domain.llm.BookAttributeInference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreAndTropeInferenceTest {

    @Test
    fun normalizesRawEnglishBisacAndDnbSubjectsToGermanGenres() {
        val romantasy = GenreNormalizer.normalize(
            rawCategories = listOf("Fiction / Fantasy / Romantic"),
            rawSubjects = listOf("Dragons", "Magic")
        )
        assertEquals("Romantasy", romantasy.genre)

        val psychothriller = GenreNormalizer.normalize(
            rawCategories = listOf("Fiction / Thrillers / Psychological"),
            rawSubjects = listOf("Domestic Noir", "Unreliable narrator")
        )
        assertEquals("Krimi & Thriller", psychothriller.genre)
        assertEquals("Psychothriller", psychothriller.subgenre)

        val dystopia = GenreNormalizer.normalize(
            rawCategories = listOf("Young Adult Fiction / Dystopian"),
            rawSubjects = listOf("Rebellion")
        )
        assertEquals("Sci-Fi", dystopia.genre)
        assertEquals("Dystopie", dystopia.subgenre)

        assertTrue(GenreNormalizer.isRawOrGenericGenre("Juvenile Fiction"))
        assertTrue(GenreNormalizer.isRawOrGenericGenre("Fiction / Fantasy / General"))
        assertFalse(GenreNormalizer.isRawOrGenericGenre("Romantasy"))
    }

    @Test
    fun infersBilingualTropesSpiceAndSeriesFromCatalogAndBlurb() {
        val inferred = BookAttributeInference.analyze(
            title = "Der Thron der Asche",
            subtitle = "Band 1 der Asche-Trilogie",
            author = "Autorin Test",
            description = "Als verlorene Erbin muss sie an einer tödlichen Akademie überleben und mit ihrem Erzfeind zusammenarbeiten. Nur ein Bett in der eisigen Festung entfacht eine knisternde Spannung – Slow Burn mit Drachen und einer uralten Bedrohung.",
            categories = listOf("Fiction / Fantasy / Romantic"),
            subjects = listOf("Dragons", "Magic School", "Enemies to Lovers")
        )

        assertEquals("Romantasy", inferred.genre)
        assertEquals("Asche", inferred.seriesName)
        assertEquals(1, inferred.seriesIndex)
        assertTrue("Dragons" in inferred.tropes)
        assertTrue("Enemies to Lovers" in inferred.tropes)
        assertTrue("Magic School" in inferred.tropes)
        assertTrue("Only One Bed" in inferred.tropes || "Forced Proximity" in inferred.tropes)
        assertTrue("Slow Burn" in inferred.tropes)
        assertEquals("Slow Burn", inferred.pacing)
        assertTrue((inferred.spice ?: 0) >= 2)
    }

    @Test
    fun detectsThrillerAndSciFiTropesAcrossExpandedCatalog() {
        val thriller = BookAttributeInference.analyze(
            title = "Schatten im Nebel",
            description = "Ein Cold Case erschüttert ein abgelegenes Dorf. Eine unschuldig angeklagte Frau gerät in ein Katz-und-Maus-Spiel voller Erinnerungslücken – nichts ist wie es scheint.",
            categories = listOf("Psychothriller")
        )
        assertTrue("Cold Case" in thriller.tropes)
        assertTrue("Unzuverlässiger Erzähler" in thriller.tropes)
        assertTrue("Großer Plot-Twist am Ende" in thriller.tropes)
        assertTrue("Falsch beschuldigt" in thriller.tropes)

        val scifi = BookAttributeInference.analyze(
            title = "Echo der Sterne",
            description = "Auf einem Generationsschiff wacht eine künstliche Intelligenz auf und erlebt den ersten Kontakt mit einer fremden Spezies in einer Zeitschleife.",
            categories = listOf("Science Fiction")
        )
        assertEquals("Sci-Fi", scifi.genre)
        assertTrue("Generationsschiff" in scifi.tropes)
        assertTrue("KI wird selbstbewusst" in scifi.tropes)
        assertTrue("First Contact" in scifi.tropes)
        assertTrue("Time Loop" in scifi.tropes)
    }
}
