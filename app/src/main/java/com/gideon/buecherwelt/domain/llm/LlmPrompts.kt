package com.gideon.buecherwelt.domain.llm

import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.model.Book
import com.gideon.buecherwelt.domain.model.Trope
import com.gideon.buecherwelt.domain.recommendation.RecommendationEngine
import com.gideon.buecherwelt.domain.recommendation.ScoredCandidate
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object LlmPrompts {

    fun tropeSuggestion(
        catalog: List<Trope>,
        title: String,
        author: String,
        description: String,
        categories: List<String>
    ): Pair<String, String> {
        val system = """
            Du analysierst Bücher und schlägst passende Book-Tropes sowie Buchreihe, Bandnummer und Buch-Universum vor.
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne erklärenden Text:
            {"tropes": ["..."], "genres": ["..."], "spice": 0, "seriesName": "", "seriesIndex": null, "universeName": ""}
            - "tropes": maximal 8 Namen, exakt so geschrieben wie im Katalog.
            - "genres": 1-3 passende Genre-Bezeichnungen.
            - "spice": ganze Zahl 0-5 (0 = keine Liebesszenen, 5 = sehr explizit / Open Door).
            - "seriesName": Name der Buchreihe (leer lassen, wenn Einzelband ohne Reihe).
            - "seriesIndex": Bandnummer als ganze Zahl (z. B. 1, 2, 3) oder null.
            - "universeName": Name des übergeordneten Buch-Universums / der Buchwelt (z. B. "Grishaverse", "Maasverse", "Schattenjäger-Universum", "Empyrean-Universum"), sonst leer.
        """.trimIndent()
        val catalogText = catalog.joinToString("\n") { "- ${it.name} (${it.category})" }
        val user = """
            Trope-Katalog:
            $catalogText

            Buch:
            Titel: $title
            Autor:in: $author
            Kategorien: ${categories.joinToString(", ").ifBlank { "keine" }}
            Klappentext: ${description.ifBlank { "keiner vorhanden" }.take(2500)}
        """.trimIndent()
        return system to user
    }

    fun completeBook(
        catalog: List<Trope>,
        identifier: String = "",
        title: String = "",
        subtitle: String = "",
        author: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        description: String = "",
        genre: String = "",
        seriesName: String = "",
        universeName: String = ""
    ): Pair<String, String> {
        val system = """
            Du bist ein präziser Buch-Assistent für eine persönliche Bibliothek.
            Deine Aufgabe: Identifiziere das gesuchte Buch anhand von Kennung (ISBN/ASIN/Goodreads-ID), Titel oder Autor:in und vervollständige fehlende Buchdaten.
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt ohne erklärenden Text:
            {
              "found": true,
              "title": "",
              "subtitle": "",
              "author": "",
              "isbn": "",
              "publisher": "",
              "publishedYear": null,
              "pageCount": null,
              "language": "de",
              "description": "",
              "genre": "",
              "subgenre": "",
              "seriesName": "",
              "seriesIndex": null,
              "universeName": "",
              "spice": 0,
              "tropes": []
            }
            Regeln:
            - Wenn du die Kennung (z. B. eine unbekannte ASIN) oder das Buch NICHT sicher kennst, setze "found": false und erfinde KEINE Fakten!
            - Erfinde NIEMALS eine ISBN oder ASIN. "isbn" nur, wenn du die echte ISBN des eindeutig identifizierten Buches kennst (10/13 Stellen, gültige Prüfziffer) – sonst leer. Eine ASIN/Kennung aus der Eingabe ist NIEMALS der Wert für "isbn".
            - Fülle Fakten (publisher, publishedYear, pageCount, language, subtitle) nur aus, wenn du dir zu 100 % sicher bist. Im Zweifel leer lassen bzw. null – falsche Daten sind schlimmer als fehlende. "publishedYear" realistisch (1400–2100), "pageCount" realistisch (10–10000).
            - "title" / "author": nur setzen, wenn du das Buch eindeutig identifiziert hast.
            - "description": spoilerfreier, aussagekräftiger deutscher Klappentext (3-5 Sätze), NUR wenn "found": true und KEIN Klappentext übergeben wurde; bei Unsicherheit leer lassen.
            - "seriesName" / "seriesIndex": Name der Buchreihe und Bandnummer (ganze Zahl), falls Teil einer Reihe.
            - "universeName": Name des übergeordneten Buch-Universums (z. B. "Maasverse", "Grishaverse", "Empyrean-Universum", "Schattenjäger-Universum"), sonst leer.
            - "spice": ganze Zahl 0-5, nur bei eindeutiger Einschätzung.
            - "tropes": maximal 8 passende Namen exakt wie im Katalog.
        """.trimIndent()
        val catalogText = catalog.joinToString(", ") { it.name }
        val user = buildString {
            appendLine("Vorhandene Angaben:")
            if (identifier.isNotBlank()) appendLine("- Kennung (ISBN/ASIN/ID): $identifier")
            if (title.isNotBlank()) appendLine("- Titel: $title")
            if (subtitle.isNotBlank()) appendLine("- Untertitel: $subtitle")
            if (author.isNotBlank()) appendLine("- Autor:in: $author")
            if (publisher.isNotBlank()) appendLine("- Verlag: $publisher")
            if (publishedYear != null) appendLine("- Erscheinungsjahr: $publishedYear")
            if (pageCount != null) appendLine("- Seitenzahl: $pageCount")
            if (genre.isNotBlank()) appendLine("- Genre: $genre")
            if (seriesName.isNotBlank()) appendLine("- Buchreihe: $seriesName")
            if (universeName.isNotBlank()) appendLine("- Buch-Universum: $universeName")
            if (description.isNotBlank()) appendLine("- Vorhandener Klappentext: ${description.take(1500)}")
            appendLine()
            appendLine("Verfügbare Tropes: $catalogText")
        }
        return system to user
    }

    /**
     * Faktenbasierter Tiefenrecherche-Prompt: Füttert reale Katalogdaten (DNB, Google Books,
     * Open Library, Apple Books, Wikidata/Wikipedia) in das LLM, damit fehlende Buchpunkte
     * (Genre, Subgenre, Reihe, Band, Universum, Tropes, Spice, deutscher Klappentext, Stimmung, Pacing)
     * ohne Halluzinationen ergänzt werden.
     */
    fun groundedDeepResearch(
        catalog: List<Trope>,
        title: String,
        subtitle: String = "",
        author: String = "",
        isbn: String = "",
        publisher: String = "",
        publishedYear: Int? = null,
        pageCount: Int? = null,
        language: String = "",
        existingDescription: String = "",
        existingGenre: String = "",
        existingSubgenre: String = "",
        existingSeriesName: String = "",
        existingSeriesIndex: Int? = null,
        existingUniverseName: String = "",
        catalogMetadata: com.gideon.buecherwelt.data.network.BookMetadata? = null,
        needsGermanDescription: Boolean = false
    ): Pair<String, String> {
        val system = """
            Du bist ein akribischer literarischer Recherche-Assistent für eine deutschsprachige Buchbibliothek.
            Du erhältst verifizierte Fakten aus Buchkatalogen (DNB, Google Books, Open Library, Apple Books, Wikidata/Wikipedia)
            und ergänzt ausschließlich die noch fehlenden Buch-Attribute, streng faktenbasiert.
            Antworte AUSSCHLIESSLICH mit einem validen JSON-Objekt ohne Markdown-Fences oder Begleittext:
            {
              "found": true,
              "title": "",
              "subtitle": "",
              "author": "",
              "isbn": "",
              "publisher": "",
              "publishedYear": null,
              "pageCount": null,
              "language": "de",
              "description": "",
              "genre": "",
              "subgenre": "",
              "seriesName": "",
              "seriesIndex": null,
              "universeName": "",
              "spice": null,
              "tropes": [],
              "mood": "",
              "pacing": "",
              "themes": []
            }
            Strenge Qualitätsregeln:
            1. HALLUZINIERE KEINE harten Zahlen oder Kennungen: Setze "isbn", "pageCount", "publishedYear" und "publisher" NUR, wenn sie in den Katalogdaten stehen oder du das Buch zu 100 % sicher kennst; sonst null bzw. "".
            2. "genre" & "subgenre": Nutze klare, saubere deutsche Bezeichnungen (z. B. Genre "Romantasy", Subgenre "High Fantasy" oder "New Adult", "Psychothriller", "Dystopie", "Urban Fantasy", "Historischer Roman") – niemals englische BISAC-Strings wie "Juvenile Fiction".
            3. "seriesName" & "seriesIndex": Exakter Reihenname und Bandnummer (ganze Zahl >= 1), falls das Buch Teil einer Buchreihe ist; bei Einzelbänden leer bzw. null.
            4. "universeName": Übergeordnetes Buch-Universum (z. B. "Maasverse", "Grishaverse", "Empyrean-Universum", "Cosmere", "Mittelerde"), sonst "".
            5. "tropes": Wähle bis zu 8 wirklich passende Tropes EXAKT geschrieben wie in der Katalog-Liste unten.
            6. "spice": Ganze Zahl 0–5 (0 = keine Liebesszenen, 5 = sehr explizit) nur bei klarer Einordnung, sonst null.
            7. "description": Wenn "deutscher Klappentext benötigt" = ja, formuliere einen mitreißenden, spoilerfreien deutschen Klappentext (3–5 Sätze). Falls ein englischer Katalog-Klappentext vorliegt, übersetze und straffe ihn originalgetreu ins Deutsche! Sonst leer lassen.
            8. "mood" (z. B. "Düster & atmosphärisch"), "pacing" (z. B. "Slow Burn" / "Rasanter Pageturner"), "themes" (2–5 deutsche Stichworte).
            9. Wenn das Buch trotz aller Hinweise unbekannt ist, setze "found": false.
        """.trimIndent()

        val catalogText = catalog.joinToString("\n") { "- ${it.name} (${it.category})" }
        val user = buildString {
            appendLine("=== Aktuelles Buch in der Bibliothek ===")
            if (title.isNotBlank()) appendLine("- Titel: $title")
            if (subtitle.isNotBlank()) appendLine("- Untertitel: $subtitle")
            if (author.isNotBlank()) appendLine("- Autor:in: $author")
            if (isbn.isNotBlank()) appendLine("- ISBN: $isbn")
            if (publisher.isNotBlank()) appendLine("- Verlag: $publisher")
            if (publishedYear != null) appendLine("- Erscheinungsjahr: $publishedYear")
            if (pageCount != null) appendLine("- Seitenzahl: $pageCount")
            if (language.isNotBlank()) appendLine("- Sprache: $language")
            if (existingGenre.isNotBlank()) appendLine("- Bisheriges Genre: $existingGenre")
            if (existingSubgenre.isNotBlank()) appendLine("- Bisheriges Subgenre: $existingSubgenre")
            if (existingSeriesName.isNotBlank()) appendLine("- Bisherige Reihe: $existingSeriesName (Band ${existingSeriesIndex ?: "?"})")
            if (existingUniverseName.isNotBlank()) appendLine("- Bisheriges Universum: $existingUniverseName")
            appendLine("- Deutscher Klappentext benötigt: ${if (needsGermanDescription) "ja" else "nein"}")
            if (existingDescription.isNotBlank()) {
                appendLine("- Vorhandene Beschreibung: ${existingDescription.take(1500)}")
            }

            if (catalogMetadata != null) {
                appendLine()
                appendLine("=== Verifizierte Katalog- & Wissensdaten (${catalogMetadata.sources.joinToString(", ").ifBlank { "Katalog" }}) ===")
                if (catalogMetadata.originalTitle.isNotBlank()) appendLine("- Originaltitel: ${catalogMetadata.originalTitle}")
                if (catalogMetadata.subtitle.isNotBlank()) appendLine("- Katalog-Untertitel: ${catalogMetadata.subtitle}")
                if (catalogMetadata.publisher.isNotBlank()) appendLine("- Katalog-Verlag: ${catalogMetadata.publisher}")
                if (catalogMetadata.publishedYear != null) appendLine("- Katalog-Jahr: ${catalogMetadata.publishedYear}")
                if (catalogMetadata.pageCount != null) appendLine("- Katalog-Seitenzahl: ${catalogMetadata.pageCount}")
                if (catalogMetadata.categories.isNotEmpty()) appendLine("- Katalog-Genres: ${catalogMetadata.categories.joinToString(", ")}")
                if (catalogMetadata.subjects.isNotEmpty()) appendLine("- Katalog-Schlagwörter/Subjects: ${catalogMetadata.subjects.take(20).joinToString(", ")}")
                if (catalogMetadata.seriesNameHint.isNotBlank() || catalogMetadata.seriesHints.isNotEmpty()) {
                    appendLine("- Katalog-Reihenhinweise: ${(listOfNotNull(catalogMetadata.seriesNameHint.takeIf { it.isNotBlank() }?.let { s -> catalogMetadata.seriesIndexHint?.let { "$s #$it" } ?: s }) + catalogMetadata.seriesHints).distinct().joinToString(" | ")}")
                }
                if (catalogMetadata.universeHint.isNotBlank()) appendLine("- Katalog-Universum: ${catalogMetadata.universeHint}")
                if (catalogMetadata.description.isNotBlank()) {
                    appendLine("- Katalog-Klappentext / Wikipedia-Zusammenfassung: ${catalogMetadata.description.take(2000)}")
                }
            }

            appendLine()
            appendLine("=== Trope-Katalog (exakte Schreibweise verwenden) ===")
            appendLine(catalogText)
        }
        return system to user
    }

    fun bookRecommendations(
        profile: ReadingProfile,
        ownedTitles: List<String> = emptyList()
    ): Pair<String, String> {
        val system = """
            Du empfiehlst Bücher anhand eines Leseprofils.
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne erklärenden Text:
            {"books": [{"title": "...", "author": "...", "reason": "..."}]}
            - maximal 8 reale, veröffentlichte Bücher.
            - "reason": ein kurzer Satz auf Deutsch, warum das Buch zum Profil passt.
            - Berücksichtige auch die unbeliebten Genres/Tropes/Autor:innen (Abbrüche, niedrige Bewertungen) und meide diese.
            - Empfiehl KEINE Bücher, die bereits in der Liste der vorhandenen Titel stehen.
        """.trimIndent()
        val ownedBlock = if (ownedTitles.isNotEmpty()) {
            "\n\nBereits in meiner Bibliothek (nicht erneut empfehlen):\n" +
                ownedTitles.take(80).joinToString(", ")
        } else ""
        val user = "Mein Leseprofil:\n${profileText(profile)}$ownedBlock"
        return system to user
    }

    fun rerankCandidates(profile: ReadingProfile, candidates: List<ScoredCandidate>): Pair<String, String> {
        val system = """
            Du ordnest Buch-Empfehlungen nach einem Leseprofil neu (bestes zuerst).
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne erklärenden Text:
            {"ranked": [{"key": "...", "score": 0-100, "reason": "..."}]}
            - "ranked" enthält ALLE übergebenen keys, bester zuerst.
            - "score": ganze Zahl 0-100, wie gut das Buch zum Profil passt (unbeliebte Genres/Tropes/Autor:innen senken den Score).
            - "reason": ein kurzer Satz auf Deutsch, begründet am Profil (z. B. "weil du X magst").
        """.trimIndent()
        val candidatesJson = buildJsonArray {
            candidates.forEach { candidate ->
                add(buildJsonObject {
                    put("key", RecommendationEngine.keyOf(candidate.metadata))
                    put("title", candidate.metadata.title)
                    put("author", candidate.metadata.author)
                    put("categories", buildJsonArray {
                        candidate.metadata.categories.forEach { add(it) }
                    })
                    put("description", candidate.metadata.description.take(300))
                    put("ruleReasons", buildJsonArray {
                        candidate.reasons.forEach { add(it) }
                    })
                })
            }
        }
        val user = "Leseprofil:\n${profileText(profile)}\n\nKandidaten:\n$candidatesJson"
        return system to user
    }

    fun semanticSearch(query: String, books: List<Book>): Pair<String, String> {
        val system = """
            Du erhältst eine Freitext-Frage und die Bücher einer Bibliothek.
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne erklärenden Text:
            {"ids": [1, 2, 3], "explanation": "..."}
            - "ids": IDs der passenden Bücher (nur IDs aus der Liste, beste zuerst, maximal 30).
            - "explanation": ein kurzer Satz auf Deutsch, warum diese Bücher zur Frage passen.
            - Bei keinem Treffer: {"ids": [], "explanation": "..."}.
        """.trimIndent()
        val capped = books.take(150)
        val booksJson = buildJsonArray {
            capped.forEach { book ->
                add(buildJsonObject {
                    put("id", book.id)
                    put("title", book.title)
                    put("author", book.author)
                    put("genre", book.genre)
                    if (book.seriesName.isNotBlank()) put("series", book.seriesName)
                    if (book.seriesIndex != null) put("band", book.seriesIndex)
                    if (book.universeName.isNotBlank()) put("universe", book.universeName)
                    if (book.pageCount != null) put("pages", book.pageCount)
                    put("tropes", buildJsonArray {
                        book.tropes.forEach { add(it.name) }
                    })
                    put("status", book.status.label)
                    put("rating", book.rating ?: 0)
                    put("spice", book.spiceLevel ?: 0)
                    put("notes", book.notes.take(200))
                    put("description", book.description.take(300))
                })
            }
        }
        val truncation = if (books.size > capped.size) {
            "\n(Hinweis: Bibliothek auf ${capped.size} von ${books.size} Büchern gekürzt)"
        } else ""
        val user = "Frage: $query\n\nBibliothek:$truncation\n$booksJson"
        return system to user
    }

    fun bookInsights(book: Book, profile: ReadingProfile): Pair<String, String> {
        val system = """
            Du analysierst ein Buch und schätzt ein, wie gut es zu einem Leseprofil passt.
            Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne erklärenden Text:
            {"summary": "...", "fitScore": 0-100, "fitReason": "..."}
            - "summary": spoilerfreie Zusammenfassung in 2-3 Sätzen auf Deutsch (Handlung + Stimmung, keine Auflösung).
            - "fitScore": ganze Zahl 0-100, Passgenauigkeit zum Profil (Abbrüche und 1-2-Sterne-Bewertungen berücksichtigen!).
            - "fitReason": ein Satz auf Deutsch mit der Begründung für den Score.
        """.trimIndent()
        val user = buildString {
            appendLine("Leseprofil:")
            appendLine(profileText(profile))
            appendLine()
            appendLine("Buch:")
            appendLine("Titel: ${book.title}")
            appendLine("Autor:in: ${book.author}")
            appendLine("Genre: ${book.genre.ifBlank { "unbekannt" }}")
            if (book.seriesName.isNotBlank()) {
                appendLine("Buchreihe: ${book.seriesName}${book.seriesIndex?.let { " (Band $it)" } ?: ""}")
            }
            if (book.universeName.isNotBlank()) {
                appendLine("Buch-Universum: ${book.universeName}")
            }
            if (book.pageCount != null) {
                appendLine("Seiten: ${book.pageCount}")
            }
            appendLine("Tropes: ${book.tropes.joinToString { it.name }.ifBlank { "keine" }}")
            appendLine("Klappentext: ${book.description.ifBlank { "keiner vorhanden" }.take(2500)}")
            appendLine("Eigenes Rating: ${book.rating ?: "-"}/5, Status: ${book.status.label}")
            appendLine("Eigene Notizen: ${book.notes.ifBlank { "-" }.take(500)}")
        }
        return system to user
    }

    private fun profileText(profile: ReadingProfile): String = buildString {
        appendLine("Anzahl Bücher: ${profile.totalBooks}")
        appendLine("Top-Genres: ${profile.topGenres.joinToString { it.first }.ifBlank { "unbekannt" }}")
        appendLine("Top-Tropes: ${profile.topTropes.joinToString { it.first }.ifBlank { "unbekannt" }}")
        appendLine("Lieblingsautor:innen: ${profile.topAuthors.joinToString { it.first }.ifBlank { "unbekannt" }}")
        appendLine("Lieblingsverlage: ${profile.topPublishers.joinToString { it.first }.ifBlank { "unbekannt" }}")
        appendLine("Durchschnittliche Bewertung: ${profile.avgRating?.let { "%.1f".format(it) } ?: "unbekannt"} / 5")
        appendLine("Durchschnittlicher Spice-Level: ${profile.avgSpice?.let { "%.1f".format(it) } ?: "unbekannt"}")
        appendLine("Abgebrochene Bücher: ${profile.abandonedCount}")
        if (profile.dislikedGenres.isNotEmpty()) {
            appendLine("Unbeliebte Genres (Abbrüche / 1-2 Sterne): ${profile.dislikedGenres.joinToString { it.first }}")
        }
        if (profile.dislikedAuthors.isNotEmpty()) {
            appendLine("Unbeliebte Autor:innen: ${profile.dislikedAuthors.joinToString { it.first }}")
        }
        if (profile.dislikedTropes.isNotEmpty()) {
            appendLine("Unbeliebte Tropes: ${profile.dislikedTropes.joinToString { it.first }}")
        }
        appendLine("Lieblingsbücher (gelesen, 4-5 Sterne):")
        if (profile.favorites.isEmpty()) appendLine("- (noch keine)")
        profile.favorites.take(10).forEach {
            appendLine("- ${it.title} von ${it.author} (${it.rating}/5, ${it.tropes.joinToString { t -> t.name }})")
        }
    }
}
