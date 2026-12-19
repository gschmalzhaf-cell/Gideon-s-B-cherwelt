package com.gideon.buecherwelt.domain.llm

import com.gideon.buecherwelt.data.local.TropesCatalog
import com.gideon.buecherwelt.data.network.GenreNormalizer
import com.gideon.buecherwelt.domain.analysis.SeriesUniverseDetector
import com.gideon.buecherwelt.domain.model.Trope

/**
 * Tiefgehende deterministische Buch-Attribut-Inferenz (100 % offline, Deutsch & Englisch):
 * Ergänzt die Katalog-Recherche (DNB-Schlagwörter, OpenLibrary-Subjects, Wikidata-P136/P921,
 * Google Books BISAC, Klappentext) um vollständige Trope-Erkennung für alle 72 Katalog-Tropes,
 * saubere deutsche Genre-/Subgenre-Normalisierung, Spice-Einschätzung, Stimmung & Erzähltempo.
 */
object BookAttributeInference {

    data class InferredAttributes(
        val genre: String = "",
        val subgenre: String = "",
        val genres: List<String> = emptyList(),
        val tropes: List<String> = emptyList(),
        val spice: Int? = null,
        val seriesName: String = "",
        val seriesIndex: Int? = null,
        val universeName: String = "",
        val moods: List<String> = emptyList(),
        val pacing: String = ""
    )

    // Vollständige zweisprachige (DE + EN) Schlüsselwort-Regeln für den gesamten TropesCatalog
    private val tropeRules: List<Pair<String, List<String>>> = listOf(
        // Romance
        "Enemies to Lovers" to listOf(
            "feind", "erzfeind", "enemies to lovers", "enemies-to-lovers", "from enemies",
            "hasst ihn", "hasst sie", "rival", "gegner", "widersacher", "wortgefecht", "abneigung",
            "fourth wing", "twisted hate", "cruel prince", "elfenkrone", "powerless", "divine rivals"
        ),
        "Friends to Lovers" to listOf(
            "beste freunde", "besten freund", "friends to lovers", "friends-to-lovers",
            "mehr als freundschaft", "more than friends", "seit jahren befreundet", "best friend"
        ),
        "Grumpy x Sunshine" to listOf(
            "mürrisch", "grumpy", "sonnenschein", "sunshine", "verschlossen", "eiskalt",
            "griesgrämig", "cynical", "brooding", "the fine print", "icebreaker"
        ),
        "Second Chance" to listOf(
            "zweite chance", "second chance", "ex-freund", "ex-girlfriend", "ex-boyfriend",
            "jahre später wieder", "alte liebe", "wiedersehen", "reunited", "first love returns", "begin again"
        ),
        "Fake Relationship" to listOf(
            "scheinbeziehung", "fake dating", "fake relationship", "verlobung zum schein",
            "so tun als ob", "pretend to date", "fake boyfriend", "fake girlfriend", "the deal", "love hypothesis"
        ),
        "Marriage of Convenience" to listOf(
            "zweckehe", "arrangierte ehe", "zwangsheirat", "marriage of convenience",
            "arranged marriage", "heirat aus kalkül", "vernunftehe", "king of wrath", "brutal prince"
        ),
        "Forced Proximity" to listOf(
            "gezwungen zusammen", "unter einem dach", "gefangen", "eingesperrt", "forced proximity",
            "stuck together", "trapped together", "zusammenarbeiten", "leibwächter", "bodyguard", "mitbewohner", "roommate"
        ),
        "Slow Burn" to listOf(
            "slow burn", "slow-burn", "langsam näher", "knisternde spannung", "allmählich",
            "unerträgliche spannung", "building tension"
        ),
        "Insta Love" to listOf(
            "liebe auf den ersten blick", "love at first sight", "insta love", "sofort verfallen"
        ),
        "Forbidden Love" to listOf(
            "verbotene liebe", "forbidden love", "forbidden romance", "nicht lieben darf",
            "tabu", "unerlaubt", "verboten", "verfeindete familien", "star-crossed"
        ),
        "Love Triangle" to listOf(
            "dreiecksbeziehung", "love triangle", "zwischen zwei männern", "zwischen zwei frauen",
            "hin- und hergerissen zwischen", "two suitors"
        ),
        "Brother's Best Friend" to listOf(
            "bester freund ihres bruders", "freund meines bruders", "brother's best friend",
            "bruders bester freund", "twisted love"
        ),
        "Boss-Employee" to listOf(
            "chef", "praktikantin", "assistentin", "boss", "workplace romance", "büro-romanze",
            "vorgesezter", "vorgesetzter", "ceo"
        ),
        "Secret Identity" to listOf(
            "geheime identität", "secret identity", "doppelleben", "double life",
            "inkognito", "falsche identität", "verkleidet als", "maskiert"
        ),
        "Secret Billionaire" to listOf(
            "milliardär", "billionaire", "erbe eines imperiums", "geheimer millionär", "multimilliardär"
        ),
        "Single Parent" to listOf(
            "alleinerziehend", "single dad", "single mom", "single parent", "single father", "single mother"
        ),
        "Childhood Friends" to listOf(
            "kindheit", "sandkasten", "seit sie kinder", "childhood friends", "kindheitsfreund"
        ),
        "Marriage in Trouble" to listOf(
            "ehekrise", "scheidung", "marriage in trouble", "ehe retten", "zerrüttete ehe"
        ),
        "Touch-Starved" to listOf(
            "touch-starved", "berührungsängste", "sehnsucht nach nähe", "einsamkeit und nähe"
        ),
        "Only One Bed" to listOf(
            "nur ein bett", "only one bed", "einziges bett", "bett teilen"
        ),

        // Fantasy
        "Chosen One" to listOf(
            "auserwählt", "chosen one", "prophezeiung", "prophecy", "schicksal der welt",
            "destiny", "harry potter", "shadow and bone", "goldene flammen", "eragon"
        ),
        "Hidden Heir" to listOf(
            "verlorene erbin", "verlorener erbe", "hidden heir", "thronerbe", "thronfolger",
            "geheime prinzessin", "rechtmäßige erbin", "lost heir", "krone"
        ),
        "Secret Royal" to listOf(
            "prinz", "prinzessin", "royal", "adel", "königsfamilie", "secret royal", "twisted games", "königshaus"
        ),
        "Magic School" to listOf(
            "akademie", "zauberschule", "magische schule", "magic school", "academy",
            "internat", "basgiath", "hogwarts", "kingmakers", "maxton hall", "war college"
        ),
        "Dark Academia" to listOf(
            "dark academia", "geheimbund", "alte bibliothek", "elitäre universität",
            "elite-internat", "secret society", "oxford", "kingmakers"
        ),
        "Found Family" to listOf(
            "wahlfamilie", "found family", "außenseiter", "misfits", "crew", "gefährten",
            "lied der krähen", "six of crows", "zusammengewürfelt"
        ),
        "Mentor stirbt" to listOf(
            "tod seines mentors", "tod ihres mentors", "mentor dies", "verlust des lehrers"
        ),
        "Mentor mit Geheimnis" to listOf(
            "geheimnisvoller mentor", "dunkles geheimnis seines lehrers", "mysterious mentor", "verbirgt die wahrheit"
        ),
        "Fated Mates" to listOf(
            "fated mates", "gefährte", "gefährtin", "mate bond", "seelenband",
            "reich der sieben höfe", "court of", "blood and ash"
        ),
        "Soulmates" to listOf(
            "seelenverwandt", "soulmate", "soulmates", "füreinander bestimmt"
        ),
        "Dragons" to listOf(
            "drache", "drachen", "drachenreiter", "dragon", "dragons", "wyvern",
            "fourth wing", "iron flame", "onyx storm", "flammengeküsst", "eragon"
        ),
        "Portal Fantasy" to listOf(
            "portal", "andere welt", "parallelwelt", "another world", "zwischen den welten",
            "narnia", "tintenwelt", "portal fantasy"
        ),
        "Isekai" to listOf(
            "isekai", "wiedergeboren in einer anderen welt", "in ein spiel gezogen", "reincarnated"
        ),
        "Der Auserwählte verweigert sein Schicksal" to listOf(
            "verweigert sein schicksal", "will nicht auserwählt", "reluctant hero", "refuses destiny"
        ),
        "Ancient Evil erwacht" to listOf(
            "uralte macht", "uraltes böses", "ancient evil", "dunkle bedrohung",
            "erwacht aus dem schlaf", "dämonen", "dark lord", "sauron"
        ),
        "Quest im Fantasy-Setting" to listOf(
            "quest", "artefakt", "gefährliche mission", "suche nach dem", "magische reise", "gefährten"
        ),
        "Heist im Fantasy-Setting" to listOf(
            "unmöglicher einbruch", "raubzug", "fantasy heist", "krähen", "six of crows", "mistborn"
        ),
        "Antihero" to listOf(
            "antiheld", "antihero", "anti-hero", "verbrecher", "kriminell", "rücksichtslos"
        ),
        "Morally Grey Protagonist" to listOf(
            "moralisch fragwürdig", "morally grey", "morally gray", "dunkle vergangenheit",
            "skrupellos", "mafia", "auftragskiller", "assassin", "dieb", "ruthless"
        ),

        // Sci-Fi
        "KI wird selbstbewusst" to listOf(
            "künstliche intelligenz", "artificial intelligence", "android", "roboter", "sentient ai", "bewusstsein erlangt"
        ),
        "Zeitreise" to listOf(
            "zeitreise", "time travel", "in die vergangenheit reisen", "zeitsprung",
            "rubinrot", "saphirblau", "smaragdgrün"
        ),
        "Time Loop" to listOf(
            "zeitschleife", "time loop", "immer wieder denselben tag", "same day over and over"
        ),
        "First Contact" to listOf(
            "first contact", "erster kontakt", "ersten kontakt", "erstkontakt",
            "außerirdisch", "aliens", "extraterrestrial", "fremde spezies"
        ),
        "Dystopie" to listOf(
            "dystopie", "dystopian", "dystopia", "totalitär", "überwachungsstaat",
            "regime", "panem", "hunger games", "red rising", "unterdrückung"
        ),
        "Untergrund-Widerstand" to listOf(
            "rebellion", "rebellen", "widerstand", "resistance", "aufstand", "revolution", "untergrund"
        ),
        "Generationsschiff" to listOf(
            "generationsschiff", "generation ship", "kolonieschiff", "jahrhunderte unterwegs im all"
        ),
        "Terraforming" to listOf(
            "terraforming", "planet besiedeln", "marskolonie", "mars colony", "bewohnbar machen"
        ),
        "Klon" to listOf(
            "klon", "klone", "clone", "cloning", "genetische kopie"
        ),
        "Identitätsfrage" to listOf(
            "wer bin ich wirklich", "identität", "identity crisis", "gedächtnisverlust", "amnesie", "amnesia"
        ),
        "Postapokalypse" to listOf(
            "postapokalypse", "post-apocalyptic", "apokalypse", "nach dem untergang",
            "endzeit", "zerstörte welt", "wasteland"
        ),

        // Krimi/Thriller
        "Unzuverlässiger Erzähler" to listOf(
            "wahrheit oder lüge", "erinnerungslücken", "unreliable narrator", "unzuverlässiger erzähler",
            "traue niemandem", "trust no one", "wahn oder wirklichkeit"
        ),
        "Ermittler mit dunkler Vergangenheit" to listOf(
            "kommissar", "detektiv", "ermittler", "inspector", "detective", "dämonen der vergangenheit",
            "traumatisierter ermittler"
        ),
        "Kleine Stadt mit Geheimnissen" to listOf(
            "kleinstadt", "dorf", "idyllisch", "small town", "dunkles geheimnis", "abgelegenes dorf", "jeder kennt jeden"
        ),
        "Katzen-und-Maus" to listOf(
            "katz-und-maus", "cat and mouse", "jagd", "verfolgung", "serienkiller", "serial killer", "stalker"
        ),
        "Cold Case" to listOf(
            "cold case", "ungelöster fall", "vor jahren verschwunden", "alter mordfall", "unsolved murder", "decades ago"
        ),
        "Falsch beschuldigt" to listOf(
            "falsch beschuldigt", "unschuldig angeklagt", "falsely accused", "framed for murder", "mordverdacht"
        ),
        "Justizirrtum" to listOf(
            "justizirrtum", "fehlurteil", "wrongful conviction", "unschuldig im gefängnis", "gerichtssaal"
        ),
        "Großer Plot-Twist am Ende" to listOf(
            "nichts ist wie es scheint", "nothing is as it seems", "wendepunkt", "plot twist",
            "schockierende wahrheit", "housemaid", "fitzek"
        ),
        "Domestic Noir" to listOf(
            "domestic noir", "domestic thriller", "hinter verschlossenen türen", "behind closed doors",
            "ehemann verbirgt", "perfekte ehe", "haushälterin", "housemaid"
        ),

        // Allgemein
        "Underdog" to listOf(
            "underdog", "außenseiterin", "unterschätzt", "gegen alle widerstände", "against all odds"
        ),
        "Revenge" to listOf(
            "rache", "vergeltung", "revenge", "vengeance", "rächen"
        ),
        "Coming of Age" to listOf(
            "erwachsenwerden", "coming of age", "coming-of-age", "selbstfindung", "jugend", "erster sommer", "studium"
        ),
        "Episodisch" to listOf("episodisch", "episodic"),
        "Verbundene Kurzgeschichten" to listOf("kurzgeschichten", "short stories", "erzählungen", "anthologie"),
        "Multiple POV" to listOf("perspektiven", "beide sichten", "wechselnde sicht", "multiple pov", "dual pov"),
        "Rückblenden-Struktur" to listOf("zeitebenen", "rückblenden", "flashbacks", "zwei zeitebenen", "damals und heute"),
        "Rahmenerzählung" to listOf("rahmenerzählung", "frame story", "erzählt seine geschichte"),
        "Quest-Reise" to listOf("expedition", "abenteuerreise", "lange reise", "odyssee", "roadtrip", "road trip"),
        "Heist" to listOf("coup", "einbruch", "heist", "diebstahl", "meisterdieb", "bankraub"),
        "Survival" to listOf(
            "überleben", "wildnis", "survival", "kampf ums überleben", "tödliche prüfung",
            "deadly trials", "arena", "wettkampf auf leben und tod"
        ),
        "Cliffhanger am Ende" to listOf("cliffhanger", "auftakt", "erster band")
    )

    fun analyze(
        title: String,
        subtitle: String = "",
        author: String = "",
        description: String = "",
        categories: List<String> = emptyList(),
        subjects: List<String> = emptyList(),
        seriesHints: List<String> = emptyList(),
        catalog: List<Trope> = emptyList(),
        existingSeries: List<String> = emptyList(),
        existingUniverses: List<String> = emptyList()
    ): InferredAttributes {
        val detectedSU = SeriesUniverseDetector.detect(
            title = title,
            subtitle = subtitle,
            author = author,
            description = description,
            apiSeries = seriesHints,
            existingSeries = existingSeries,
            existingUniverses = existingUniverses
        )

        val fullContext = listOf(
            title, subtitle, author, description,
            categories.joinToString(" "),
            subjects.joinToString(" "),
            detectedSU.seriesName,
            detectedSU.universeName
        ).joinToString(" ").lowercase()

        val normalizedGenres = GenreNormalizer.normalize(
            rawCategories = categories,
            rawSubjects = subjects,
            titleAndDescription = "$title $subtitle $description $author ${detectedSU.seriesName}"
        )

        val catalogNames = catalog.map { it.name }.toSet().ifEmpty {
            TropesCatalog.entries.map { it.first }.toSet()
        }

        // Bewertete Trope-Erkennung (mehrfache Keyword-Treffer -> höheres Ranking!)
        val tropeScores = linkedMapOf<String, Int>()

        // 1. Direkter Match im Katalog
        catalogNames.forEach { name ->
            if (name.length >= 4 && fullContext.contains(name.lowercase())) {
                tropeScores[name] = (tropeScores[name] ?: 0) + 3
            }
        }

        // 2. Zweisprachige Regel-Treffer
        for ((tropeName, keywords) in tropeRules) {
            if (tropeName !in catalogNames) continue
            val hits = keywords.count { kw -> fullContext.contains(kw) }
            if (hits > 0) {
                tropeScores[tropeName] = (tropeScores[tropeName] ?: 0) + hits * 2
            }
        }

        val rankedTropes = tropeScores.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .take(8)

        // Spice-Schätzung (nur setzen, wenn klare Signale vorhanden)
        val spice: Int? = when {
            listOf("erotica", "dark romance", "explizit", "open door", "smut", "brutal birthright", "kingmakers", "twisted", "kings of sin", "haunting adeline", "mafia romance")
                .any { fullContext.contains(it) } -> 4
            listOf("leidenschaft", "sinnlich", "verführung", "knistern", "begehren", "romantasy", "steamy", "fourth wing", "iron flame", "onyx storm", "silbernes feuer", "off-campus", "briar u", "icebreaker", "dreamland", "blood and ash", "chestnut springs")
                .any { fullContext.contains(it) } -> 3
            listOf("romantik", "liebesgeschichte", "liebesroman", "kuss", "verliebt", "romance", "new adult", "maxton hall", "again-reihe", "powerless", "contemporary romance")
                .any { fullContext.contains(it) } -> 2
            listOf("jugendbuch", "young adult", "rubinrot", "caraval", "elfenkrone", "divine rivals")
                .any { fullContext.contains(it) } -> 1
            listOf("sachbuch", "krimi", "thriller", "psychothriller", "horror", "kinderbuch", "biografie")
                .any { normalizedGenres.genre.contains(it, ignoreCase = true) } -> 0
            else -> null
        }

        // Stimmung & Erzähltempo
        val moods = mutableListOf<String>()
        if (listOf("magie", "magic", "drache", "dragon", "fantasy", "fae", "zauber", "elfen").any { fullContext.contains(it) }) {
            moods += "Magisch & Episch"
        }
        if (listOf("düster", "dunkel", "dark", "schatten", "geheimnis", "mafia", "blut", "fluch", "abgrund", "assassin").any { fullContext.contains(it) }) {
            moods += "Düster & Geheimnisvoll"
        }
        if (listOf("liebe", "love", "herz", "romantisch", "romance", "leidenschaft", "kuss").any { fullContext.contains(it) }) {
            moods += "Emotional & Romantisch"
        }
        if (listOf("thriller", "krimi", "mord", "murder", "spannung", "jagd", "überleben", "survival", "twist").any { fullContext.contains(it) }) {
            moods += "Spannend & Nervenaufreibend"
        }
        if (listOf("humor", "warmherzig", "cozy", "freundschaft", "sommer", "wohlfühl", "charming").any { fullContext.contains(it) }) {
            moods += "Warmherzig & Charakterstark"
        }

        val pacing = when {
            "Slow Burn" in rankedTropes || fullContext.contains("slow burn") -> "Slow Burn"
            listOf("thriller", "heist", "survival", "pageturner", "atemlos").any { fullContext.contains(it) } -> "Rasanter Pageturner"
            listOf("episch", "chronik", "trilogie", "high fantasy").any { fullContext.contains(it) } -> "Episch & Weltbildend"
            else -> "Ausgewogen"
        }

        return InferredAttributes(
            genre = normalizedGenres.genre,
            subgenre = normalizedGenres.subgenre,
            genres = normalizedGenres.allGenres,
            tropes = rankedTropes,
            spice = spice,
            seriesName = detectedSU.seriesName,
            seriesIndex = detectedSU.seriesIndex,
            universeName = detectedSU.universeName,
            moods = moods.take(3),
            pacing = pacing
        )
    }
}
