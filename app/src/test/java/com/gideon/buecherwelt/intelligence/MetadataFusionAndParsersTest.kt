package com.gideon.buecherwelt.intelligence

import com.gideon.buecherwelt.data.network.BookMetadata
import com.gideon.buecherwelt.data.network.BookMetadataFetcher
import com.gideon.buecherwelt.data.network.DnbCatalogClient
import com.gideon.buecherwelt.data.network.MetadataFusion
import com.gideon.buecherwelt.data.network.WebBookResearch
import com.gideon.buecherwelt.data.network.WikidataWikipediaClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataFusionAndParsersTest {

    @Test
    fun parsesDnbMarc21XmlCompletely() {
        val sampleMarcXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <searchRetrieveResponse xmlns="http://www.loc.gov/zing/srw/">
              <records>
                <record>
                  <recordData>
                    <record xmlns="http://www.loc.gov/MARC21/slim">
                      <datafield tag="020" ind1=" " ind2=" ">
                        <subfield code="a">978-3-423-28340-3</subfield>
                      </datafield>
                      <datafield tag="041" ind1=" " ind2=" ">
                        <subfield code="a">ger</subfield>
                      </datafield>
                      <datafield tag="100" ind1="1" ind2=" ">
                        <subfield code="a">Yarros, Rebecca</subfield>
                        <subfield code="4">aut</subfield>
                      </datafield>
                      <datafield tag="240" ind1="1" ind2="0">
                        <subfield code="a">Fourth Wing</subfield>
                      </datafield>
                      <datafield tag="245" ind1="1" ind2="0">
                        <subfield code="a">Fourth Wing – Flammengeküsst :</subfield>
                        <subfield code="b">Roman</subfield>
                      </datafield>
                      <datafield tag="264" ind1=" " ind2="1">
                        <subfield code="b">dtv Verlagsgesellschaft,</subfield>
                        <subfield code="c">2023</subfield>
                      </datafield>
                      <datafield tag="300" ind1=" " ind2=" ">
                        <subfield code="a">768 Seiten : Illustrationen</subfield>
                      </datafield>
                      <datafield tag="490" ind1="1" ind2=" ">
                        <subfield code="a">Flammengeküsst ;</subfield>
                        <subfield code="v">Band 1</subfield>
                      </datafield>
                      <datafield tag="650" ind1=" " ind2="7">
                        <subfield code="a">Fantasy</subfield>
                      </datafield>
                      <datafield tag="653" ind1=" " ind2=" ">
                        <subfield code="a">Romantasy</subfield>
                        <subfield code="a">Drachenreiter</subfield>
                      </datafield>
                    </record>
                  </recordData>
                </record>
              </records>
            </searchRetrieveResponse>
        """.trimIndent()

        val results = DnbCatalogClient.parseMarc21Xml(sampleMarcXml)
        assertEquals(1, results.size)
        val meta = results.first()
        assertEquals("9783423283403", meta.isbn)
        assertEquals("Fourth Wing – Flammengeküsst", meta.title)
        assertEquals("Roman", meta.subtitle)
        assertEquals("Rebecca Yarros", meta.author)
        assertEquals("dtv Verlagsgesellschaft", meta.publisher)
        assertEquals(2023, meta.publishedYear)
        assertEquals(768, meta.pageCount)
        assertEquals("de", meta.language)
        assertEquals("Fourth Wing", meta.originalTitle)
        assertEquals("Flammengeküsst", meta.seriesNameHint)
        assertEquals(1, meta.seriesIndexHint)
        assertTrue("DNB" in meta.sources)
        assertTrue("Romantasy" in meta.categories)
    }

    @Test
    fun parsesWikidataEntityClaimsForSeriesUniverseAndGenre() {
        val entityJson = """
            {
              "labels": {
                "de": {"value": "Fourth Wing – Flammengeküsst"},
                "en": {"value": "Fourth Wing"}
              },
              "claims": {
                "P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q8261"}}}}],
                "P50": [{"mainsnak": {"datavalue": {"value": {"id": "Q100"}}}}],
                "P179": [{
                  "mainsnak": {"datavalue": {"value": {"id": "Q200"}}},
                  "qualifiers": {
                    "P1545": [{"datavalue": {"value": "1"}}]
                  }
                }],
                "P1434": [{"mainsnak": {"datavalue": {"value": {"id": "Q300"}}}}],
                "P136": [{"mainsnak": {"datavalue": {"value": {"id": "Q400"}}}}],
                "P577": [{"mainsnak": {"datavalue": {"value": {"time": "+2023-05-02T00:00:00Z"}}}}],
                "P1104": [{"mainsnak": {"datavalue": {"value": {"amount": "+528"}}}}]
              }
            }
        """.trimIndent()
        val obj = Json.parseToJsonElement(entityJson).jsonObject
        val labels = mapOf(
            "Q100" to "Rebecca Yarros",
            "Q200" to "The Empyrean",
            "Q300" to "Empyrean-Universum",
            "Q400" to "Romantic Fantasy"
        )
        val parsed = WikidataWikipediaClient.parseWikidataEntity(obj, labels)
        assertNotNull(parsed)
        assertEquals("Rebecca Yarros", parsed!!.author)
        assertEquals("The Empyrean", parsed.seriesNameHint)
        assertEquals(1, parsed.seriesIndexHint)
        assertEquals("Empyrean-Universum", parsed.universeHint)
        assertEquals(2023, parsed.publishedYear)
        assertEquals(528, parsed.pageCount)
        assertTrue("Romantasy" in parsed.categories)
        assertTrue("Wikidata" in parsed.sources)
    }

    @Test
    fun fusesMultiSourceMetadataPreferringGermanBlurbAndGuardingVolumeMismatch() {
        val dnb = BookMetadata(
            isbn = "9783423283403",
            title = "Fourth Wing – Flammengeküsst",
            author = "Rebecca Yarros",
            publisher = "dtv",
            publishedYear = 2023,
            pageCount = 768,
            language = "de",
            seriesNameHint = "Flammengeküsst",
            seriesIndexHint = 1,
            sources = listOf("DNB"),
            subjects = listOf("Fantasy", "Drachen")
        )
        val googleEn = BookMetadata(
            title = "Fourth Wing",
            author = "Rebecca Yarros",
            description = "Twenty-year-old Violet Sorrengail was supposed to enter the Scribe Quadrant, living a quiet life among books and history.",
            coverUrl = "https://books.google.com/books/content?id=abc&zoom=1",
            language = "en",
            sources = listOf("Google Books"),
            categories = listOf("Fiction / Fantasy / Romantic")
        )
        val appleDe = BookMetadata(
            title = "Fourth Wing – Flammengeküsst",
            author = "Rebecca Yarros",
            description = "Violets Traum ist es, Schriftgelehrte am Basgiath War College zu werden. Doch ihre Mutter zwingt sie in den tödlichen Quadranten der Drachenreiter.",
            coverUrl = "https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg",
            language = "de",
            sources = listOf("Apple Books")
        )
        // Falscher Band (Band 2!) darf NICHT in Band 1 verschmolzen werden
        val wrongVolume = BookMetadata(
            title = "Iron Flame – Flammengeküsst Band 2",
            author = "Rebecca Yarros",
            pageCount = 912,
            seriesNameHint = "Flammengeküsst",
            seriesIndexHint = 2,
            description = "Band 2 Beschreibung, die nicht übernommen werden darf!",
            sources = listOf("Goodreads")
        )

        val fused = MetadataFusion.fuse(
            candidates = listOf(googleEn, dnb, appleDe, wrongVolume),
            targetTitle = "Fourth Wing – Flammengeküsst",
            targetAuthor = "Rebecca Yarros",
            targetIsbn = "9783423283403"
        )

        assertNotNull(fused)
        assertEquals(768, fused!!.pageCount) // DNB Band 1, NICHT 912 aus Band 2!
        assertEquals("dtv", fused.publisher)
        assertEquals(1, fused.seriesIndexHint)
        assertTrue(fused.description.contains("Basgiath War College"))
        assertTrue(MetadataFusion.isLikelyGerman(fused.description))
        assertTrue("DNB" in fused.sources)
        assertTrue("Apple Books" in fused.sources)
        assertFalse("Goodreads" in fused.sources) // Band 2 wurde herausgefiltert!
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg", fused.coverUrl)
    }

    @Test
    fun extractsSchemaOrgBookJsonLdFromWebHtml() {
        val html = """
            <html><head>
            <script type="application/ld+json">
            {
              "@context": "https://schema.org",
              "@type": "Book",
              "name": "Die verborgene Bibliothek",
              "author": {"@type": "Person", "name": "Clara Stern"},
              "publisher": {"@type": "Organization", "name": "Piper Verlag"},
              "isbn": "978-3-492-07123-4",
              "numberOfPages": 432,
              "datePublished": "2024-09-15",
              "inLanguage": "de",
              "genre": ["Fantasy", "Mystery"],
              "description": "In einer geheimen Bibliothek unter den Straßen Berlins erwachen vergessene Geschichten zum Leben.",
              "image": "https://example.org/cover.jpg"
            }
            </script>
            </head><body></body></html>
        """.trimIndent()

        val extracted = WebBookResearch.extractSchemaOrgBook(html)
        assertNotNull(extracted)
        assertEquals("Die verborgene Bibliothek", extracted!!.title)
        assertEquals("Clara Stern", extracted.author)
        assertEquals("Piper Verlag", extracted.publisher)
        assertEquals("9783492071234", extracted.isbn)
        assertEquals(432, extracted.pageCount)
        assertEquals(2024, extracted.publishedYear)
        assertEquals("de", extracted.language)
        assertTrue(extracted.description.contains("geheimen Bibliothek"))
        assertEquals("https://example.org/cover.jpg", extracted.coverUrl)
    }

    @Test
    fun stripsNoiseAndSeriesTagsFromTitleQueries() {
        assertEquals("Fourth Wing", BookMetadataFetcher.stripSeriesFromTitle("Fourth Wing (The Empyrean, Book 1)"))
        assertEquals("Schattenkrone", BookMetadataFetcher.stripSeriesFromTitle("Schattenkrone – Band 3"))
        assertEquals("Der Augensammler", BookMetadataFetcher.stripSeriesFromTitle("Der Augensammler: Psychothriller"))
        assertEquals("Nebelwelt", BookMetadataFetcher.stripSeriesFromTitle("Nebelwelt [Trilogie 2]"))
    }
}
