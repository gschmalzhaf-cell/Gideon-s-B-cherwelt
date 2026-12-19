package com.gideon.buecherwelt.data.network

/**
 * Normalisiert rohe Katalog-Kategorien (BISAC, Google Books, Open Library Subjects,
 * DNB-Sachgruppen / DDC-Notationen, Apple Books, Wikidata-Genres) auf saubere,
 * einheitliche deutsche Haupt- und Subgenres.
 */
object GenreNormalizer {

    data class NormalizedGenres(
        val genre: String = "",
        val subgenre: String = "",
        val allGenres: List<String> = emptyList()
    )

    private data class GenreRule(
        val canonical: String,
        val isSubgenre: Boolean = false,
        val parentGenre: String? = null,
        val keywords: List<String>
    )

    // Subgenre-Regeln (spezifischer als Hauptgenres, liefern gleichzeitig ein passendes Hauptgenre)
    private val subgenreRules: List<GenreRule> = listOf(
        GenreRule(
            canonical = "Romantasy",
            isSubgenre = false,
            keywords = listOf(
                "romantasy", "romantic fantasy", "fantasy romance", "fae", "drachenreiter",
                "dragon rider", "fantasy / romantic", "romance / fantasy", "paranormal romance"
            )
        ),
        GenreRule(
            canonical = "Dark Romance",
            isSubgenre = false,
            keywords = listOf("dark romance", "mafia romance", "bully romance", "taboo romance", "organized crime romance")
        ),
        GenreRule(
            canonical = "High Fantasy",
            isSubgenre = true,
            parentGenre = "Fantasy",
            keywords = listOf("epic fantasy", "high fantasy", "sword & sorcery", "heroic fantasy", "epische fantasy")
        ),
        GenreRule(
            canonical = "Urban Fantasy",
            isSubgenre = true,
            parentGenre = "Fantasy",
            keywords = listOf("urban fantasy", "contemporary fantasy", "gegenwartsfantasy", "stadt-fantasy")
        ),
        GenreRule(
            canonical = "Dark Fantasy",
            isSubgenre = true,
            parentGenre = "Fantasy",
            keywords = listOf("dark fantasy", "grimdark", "düstere fantasy")
        ),
        GenreRule(
            canonical = "Dark Academia",
            isSubgenre = true,
            parentGenre = "Fantasy",
            keywords = listOf("dark academia")
        ),
        GenreRule(
            canonical = "New Adult",
            isSubgenre = true,
            parentGenre = "Romance",
            keywords = listOf("new adult", "college romance", "campus romance", "sports romance", "hockey romance")
        ),
        GenreRule(
            canonical = "Contemporary Romance",
            isSubgenre = true,
            parentGenre = "Romance",
            keywords = listOf("contemporary romance", "romantic comedy", "rom-com", "romcom", "small town romance", "zeitgenössische liebesromane")
        ),
        GenreRule(
            canonical = "Historical Romance",
            isSubgenre = true,
            parentGenre = "Romance",
            keywords = listOf("historical romance", "regency romance", "historischer liebesroman")
        ),
        GenreRule(
            canonical = "Psychothriller",
            isSubgenre = true,
            parentGenre = "Krimi & Thriller",
            keywords = listOf("psychological thriller", "psychothriller", "psychological suspense", "domestic thriller", "domestic noir")
        ),
        GenreRule(
            canonical = "Cosy Crime",
            isSubgenre = true,
            parentGenre = "Krimi & Thriller",
            keywords = listOf("cozy mystery", "cosy crime", "amateur sleuth", "wohlfühlkrimi")
        ),
        GenreRule(
            canonical = "Regionalkrimi",
            isSubgenre = true,
            parentGenre = "Krimi & Thriller",
            keywords = listOf("regionalkrimi", "alpenkrimi", "küstenkrimi", "ostfriesenkrimi")
        ),
        GenreRule(
            canonical = "Dystopie",
            isSubgenre = true,
            parentGenre = "Sci-Fi",
            keywords = listOf("dystopian", "dystopie", "dystopia", "post-apocalyptic", "postapokalypse", "totalitarian")
        ),
        GenreRule(
            canonical = "Space Opera",
            isSubgenre = true,
            parentGenre = "Sci-Fi",
            keywords = listOf("space opera", "galactic", "interstellar", "space exploration")
        ),
        GenreRule(
            canonical = "Cyberpunk",
            isSubgenre = true,
            parentGenre = "Sci-Fi",
            keywords = listOf("cyberpunk", "artificial intelligence", "künstliche intelligenz")
        ),
        GenreRule(
            canonical = "Young Adult",
            isSubgenre = true,
            parentGenre = "Jugendbuch",
            keywords = listOf("young adult", "juvenile fiction", "teen & young adult", "jugendroman", "all-age", "coming of age")
        ),
        GenreRule(
            canonical = "Mystery",
            isSubgenre = true,
            parentGenre = "Krimi & Thriller",
            keywords = listOf("mystery", "whodunit", "detective", "ermittler")
        ),
        GenreRule(
            canonical = "Abenteuer",
            isSubgenre = true,
            parentGenre = "Belletristik",
            keywords = listOf("action & adventure", "adventure", "abenteuerroman", "abenteuer")
        )
    )

    private val mainGenreRules: List<GenreRule> = listOf(
        GenreRule(
            canonical = "Romantasy",
            keywords = listOf("romantasy", "romantic fantasy", "fantasy romance")
        ),
        GenreRule(
            canonical = "Dark Romance",
            keywords = listOf("dark romance", "mafia romance")
        ),
        GenreRule(
            canonical = "Fantasy",
            keywords = listOf(
                "fantasy", "fantastik", "phantastik", "magic", "magie", "dragons", "drachen",
                "wizards", "zauberer", "mythology", "mythologie", "fairy tales", "märchen", "elfen", "vampire", "werwolf"
            )
        ),
        GenreRule(
            canonical = "Romance",
            keywords = listOf(
                "romance", "liebesroman", "liebesgeschichte", "love stories", "love story",
                "erotic", "erotik", "romantik"
            )
        ),
        GenreRule(
            canonical = "Krimi & Thriller",
            keywords = listOf(
                "thriller", "krimi", "kriminalroman", "crime", "mystery", "suspense",
                "detective", "murder", "mord", "spannung", "spionage", "espionage", "noir"
            )
        ),
        GenreRule(
            canonical = "Sci-Fi",
            keywords = listOf(
                "science fiction", "sci-fi", "scifi", "sf", "dystop", "weltraum", "raumfahrt",
                "time travel", "zeitreise", "speculative fiction", "utopie", "aliens", "futuristic"
            )
        ),
        GenreRule(
            canonical = "Horror",
            keywords = listOf("horror", "ghost stories", "geister", "grusel", "occult", "supernatural horror", "gothic")
        ),
        GenreRule(
            canonical = "Historischer Roman",
            keywords = listOf("historical fiction", "historischer roman", "historisch", "mittelalter", "antike", "geschichte / roman")
        ),
        GenreRule(
            canonical = "Jugendbuch",
            keywords = listOf("young adult", "jugendbuch", "jugendliteratur", "juvenile", "kinder- und jugendliteratur", "kinderbuch", "teen")
        ),
        GenreRule(
            canonical = "Biografie & Memoiren",
            keywords = listOf("biography", "autobiography", "memoir", "biografie", "biographie", "autobiografie", "erinnerungen")
        ),
        GenreRule(
            canonical = "Manga & Graphic Novel",
            keywords = listOf("manga", "comics", "graphic novel", "comic")
        ),
        GenreRule(
            canonical = "Humor & Satire",
            keywords = listOf("humor", "humour", "satire", "comedy", "komödie", "lustig")
        ),
        GenreRule(
            canonical = "Klassiker",
            keywords = listOf("classics", "klassiker", "weltliteratur", "literary classics")
        ),
        GenreRule(
            canonical = "Lyrik",
            keywords = listOf("poetry", "lyrik", "gedichte")
        ),
        GenreRule(
            canonical = "Sachbuch",
            keywords = listOf(
                "nonfiction", "non-fiction", "sachbuch", "ratgeber", "self-help", "psychology", "psychologie",
                "philosophy", "philosophie", "history", "geschichte", "science", "wissenschaft",
                "business", "wirtschaft", "politics", "politik", "cooking", "kochen", "travel", "reise",
                "health", "gesundheit", "nature", "natur", "education", "pädagogik", "art", "kunst"
            )
        ),
        GenreRule(
            canonical = "Gegenwartsliteratur",
            keywords = listOf("literary fiction", "contemporary fiction", "gegenwartsliteratur", "familienroman", "gesellschaftsroman", "bildungsroman", "drama")
        )
    )

    /** DNB / DDC Sachgruppen-Code -> sauberes deutsches Genre. */
    fun mapDnbSachgruppe(code: String): String? {
        val c = code.trim().uppercase()
        return when {
            c == "B" || c == "830" || c == "810" || c == "820" || c == "840" || c == "800" -> "Belletristik"
            c == "K" -> "Jugendbuch"
            c == "741.5" -> "Manga & Graphic Novel"
            c.startsWith("15") -> "Sachbuch" // Psychologie
            c.startsWith("10") || c.startsWith("11") || c.startsWith("12") -> "Sachbuch" // Philosophie
            c.startsWith("30") || c.startsWith("32") || c.startsWith("33") -> "Sachbuch" // Sozialwissenschaft/Politik/Wirtschaft
            c.startsWith("50") || c.startsWith("52") || c.startsWith("53") || c.startsWith("57") -> "Sachbuch" // Naturwissenschaften
            c.startsWith("61") || c.startsWith("64") -> "Sachbuch" // Medizin / Ratgeber / Kochen
            c.startsWith("90") || c.startsWith("93") || c.startsWith("94") -> "Sachbuch" // Geschichte
            c == "920" -> "Biografie & Memoiren"
            else -> null
        }
    }

    /**
     * Erzeugt aus rohen Katalog-Kategorien, Schlagwörtern und optionalem Text (Titel + Klappentext)
     * ein sauberes deutsches Hauptgenre und Subgenre.
     */
    fun normalize(
        rawCategories: List<String>,
        rawSubjects: List<String> = emptyList(),
        titleAndDescription: String = ""
    ): NormalizedGenres {
        val allRaw = (rawCategories + rawSubjects)
            .flatMap { it.split("/", ";", "|", "—", "--") }
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()

        val rawPreservedLower = (rawCategories + rawSubjects).joinToString(" | ").lowercase()
        val combinedCatalogLower = "$rawPreservedLower | ${allRaw.joinToString(" | ").lowercase()}"
        val fullTextLower = "$combinedCatalogLower ${titleAndDescription.lowercase()}"

        val matchedMains = LinkedHashSet<String>()
        val matchedSubs = LinkedHashSet<String>()

        // 1. Subgenres & Spezialgenres aus Katalog-Tags erkennen (hohe Präzision)
        for (rule in subgenreRules) {
            if (rule.keywords.any { kw -> combinedCatalogLower.contains(kw) }) {
                if (rule.isSubgenre) {
                    matchedSubs += rule.canonical
                    rule.parentGenre?.let { matchedMains += it }
                } else {
                    matchedMains += rule.canonical
                }
            }
        }

        // 2. Hauptgenres aus Katalog-Tags erkennen
        for (rule in mainGenreRules) {
            if (rule.keywords.any { kw -> combinedCatalogLower.contains(kw) }) {
                matchedMains += rule.canonical
            }
        }

        // 3. Kombination Fantasy + Romance/Romantic => Romantasy promoten!
        val hasRomanticTag = "Romance" in matchedMains || allRaw.any { it.equals("romantic", ignoreCase = true) || it.equals("romantik", ignoreCase = true) }
        if ("Fantasy" in matchedMains && hasRomanticTag && "Romantasy" !in matchedMains) {
            val promoted = LinkedHashSet<String>()
            promoted += "Romantasy"
            promoted += matchedMains
            matchedMains.clear()
            matchedMains.addAll(promoted)
        }

        // 4. Falls aus Katalog-Tags noch zu wenig (oder nur generisches "Fiction"/"Belletristik"), Text heranziehen
        val onlyGeneric = matchedMains.isEmpty() || matchedMains.all { it == "Belletristik" || it == "Jugendbuch" }
        if (onlyGeneric && titleAndDescription.isNotBlank()) {
            for (rule in subgenreRules) {
                if (rule.keywords.any { kw -> fullTextLower.contains(kw) }) {
                    if (rule.isSubgenre) {
                        matchedSubs += rule.canonical
                        rule.parentGenre?.let { matchedMains += it }
                    } else {
                        matchedMains += rule.canonical
                    }
                }
            }
            for (rule in mainGenreRules) {
                if (rule.keywords.any { kw -> fullTextLower.contains(kw) }) {
                    matchedMains += rule.canonical
                }
            }
        }

        // Generisches "Belletristik" nach hinten sortieren, wenn ein spezifischeres Genre gefunden wurde
        val orderedMains = matchedMains.toList().sortedBy { if (it == "Belletristik") 1 else 0 }

        var primary = orderedMains.firstOrNull().orEmpty()
        var secondary = matchedSubs.firstOrNull { !it.equals(primary, ignoreCase = true) }
            ?: orderedMains.getOrNull(1).orEmpty()

        // Sonderfall: Jugendbuch + Fantasy => Genre "Fantasy", Subgenre "Young Adult" (oder "Jugendfantasy")
        if (primary == "Jugendbuch" && orderedMains.size > 1) {
            primary = orderedMains[1]
            if (secondary.isBlank() || secondary.equals(primary, ignoreCase = true)) {
                secondary = "Young Adult"
            }
        }

        // Wenn gar keine Regel griff, aber eine lesbare deutsche Kategorie vorliegt (kein generisches "Fiction"/"Books")
        if (primary.isBlank()) {
            val genericNoise = setOf(
                "fiction", "books", "bücher", "general", "literatur", "literature",
                "roman", "novels", "novel", "german", "deutsch", "english", "ebook", "e-books"
            )
            val fallback = allRaw.firstOrNull { it.lowercase() !in genericNoise && it.length in 3..35 }
            if (fallback != null) {
                primary = fallback
            } else if (allRaw.any { it.equals("fiction", ignoreCase = true) || it.equals("belletristik", ignoreCase = true) }) {
                primary = "Belletristik"
            }
        }

        val combined = buildList {
            if (primary.isNotBlank()) add(primary)
            if (secondary.isNotBlank() && !secondary.equals(primary, ignoreCase = true)) add(secondary)
            orderedMains.forEach { if (it !in this && size < 4) add(it) }
            matchedSubs.forEach { if (it !in this && size < 4) add(it) }
        }

        return NormalizedGenres(
            genre = primary,
            subgenre = secondary,
            allGenres = combined
        )
    }

    /** Prüft, ob ein vorhandener Genre-Wert bloß ein roher englischer BISAC-/Stub-String ist. */
    fun isRawOrGenericGenre(value: String): Boolean {
        val v = value.trim().lowercase()
        return v.isBlank() || v in setOf(
            "fiction", "juvenile fiction", "young adult fiction", "books", "bücher",
            "general", "literary", "fiction / general", "belletristik", "sonstiges", "other"
        ) || v.contains(" / ")
    }
}
