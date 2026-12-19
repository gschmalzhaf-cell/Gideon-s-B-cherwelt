package com.gideon.buecherwelt.domain.recommendation

import com.gideon.buecherwelt.data.network.BookMetadata
import com.gideon.buecherwelt.data.network.BookMetadataFetcher
import com.gideon.buecherwelt.data.network.GenreNormalizer
import com.gideon.buecherwelt.data.network.MetadataFusion
import com.gideon.buecherwelt.domain.analysis.ReadingProfile
import com.gideon.buecherwelt.domain.analysis.SmartLibraryEngine
import com.gideon.buecherwelt.domain.llm.BookAttributeInference
import com.gideon.buecherwelt.domain.model.Book

data class ScoredCandidate(
    val metadata: BookMetadata,
    val score: Int,
    val reasons: List<String>
)

class RecommendationEngine(
    private val fetcher: BookMetadataFetcher
) {

    private val spamKeywords = listOf(
        "summary of", "study guide", "workbook", "trivia", "analysis of",
        "lektürehilfe", "zusammenfassung", "coloring book", "malbuch", "notizbuch"
    )

    suspend fun candidatesForProfile(
        profile: ReadingProfile,
        excludeKeys: Set<String>,
        limit: Int = 24
    ): List<ScoredCandidate> {
        val queries = buildList {
            profile.topGenres.take(3).forEach { (g, _) ->
                add("subject:${mapGenreToQueryTerm(g)}")
            }
            profile.topAuthors.take(3).forEach { (a, _) ->
                if (a.isNotBlank()) add("inauthor:\"$a\"")
            }
            profile.topTropes.take(4).forEach { (t, _) ->
                if (t.isNotBlank()) add("\"$t\"")
            }
            if (isEmpty()) add("subject:Fiction")
        }.distinct()

        val seen = mutableSetOf<String>()
        val out = mutableListOf<ScoredCandidate>()
        for (query in queries) {
            for (metadata in fetcher.search(query, 10)) {
                if (isSpamCandidate(metadata)) continue
                val key = keyOf(metadata)
                if (key in excludeKeys || !seen.add(key)) continue
                val (score, reasons) = scoreAgainstProfile(metadata, profile)
                if (score > 0) out.add(ScoredCandidate(metadata, score, reasons))
            }
        }
        return applyDiversity(out, limit)
    }

    suspend fun similarTo(
        book: Book,
        excludeKeys: Set<String>,
        limit: Int = 12
    ): List<ScoredCandidate> {
        val queries = buildList {
            if (book.seriesName.isNotBlank()) add("\"${book.seriesName}\" ${book.author}".trim())
            if (book.author.isNotBlank()) add("inauthor:\"${book.author}\"")
            if (book.genre.isNotBlank()) add("subject:${mapGenreToQueryTerm(book.genre)}")
            book.tropes.take(3).forEach { add("\"${it.name}\"") }
            if (book.title.isNotBlank()) add("intitle:\"${BookMetadataFetcher.stripSeriesFromTitle(book.title)}\"")
        }.distinct()

        val seen = mutableSetOf<String>()
        val out = mutableListOf<ScoredCandidate>()
        for (query in queries) {
            for (metadata in fetcher.search(query, 10)) {
                if (isSpamCandidate(metadata)) continue
                val key = keyOf(metadata)
                if (key in excludeKeys || !seen.add(key)) continue
                val (score, reasons) = scoreAgainstBook(metadata, book)
                if (score > 0) out.add(ScoredCandidate(metadata, score, reasons))
            }
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    /**
     * Sucht gezielt nach fehlenden Bänden in laufenden Buchreihen (Lücken-Erkennung -> konkrete Vorschläge).
     */
    suspend fun missingSeriesVolumeCandidates(
        books: List<Book>,
        excludeKeys: Set<String>,
        limit: Int = 6
    ): List<ScoredCandidate> {
        val gaps = SmartLibraryEngine.analyzeSeriesProgress(books)
            .filter { it.missingIndices.isNotEmpty() }
            .take(4)
        if (gaps.isEmpty()) return emptyList()

        val seen = mutableSetOf<String>()
        val out = mutableListOf<ScoredCandidate>()
        for (sp in gaps) {
            for (missingIdx in sp.missingIndices.take(2)) {
                if (out.size >= limit) break
                val q = "${sp.seriesName} Band $missingIdx ${sp.author}".trim()
                val hit = fetcher.search(q, 5).firstOrNull { cand ->
                    !isSpamCandidate(cand) && keyOf(cand) !in excludeKeys && seen.add(keyOf(cand))
                }
                if (hit != null) {
                    out += ScoredCandidate(
                        metadata = hit,
                        score = 95,
                        reasons = listOf("Fehlender Band $missingIdx deiner Reihe „${sp.seriesName}“")
                    )
                }
            }
        }
        return out
    }

    internal fun scoreAgainstProfile(metadata: BookMetadata, profile: ReadingProfile): Pair<Int, List<String>> {
        var score = 0
        val reasons = mutableListOf<String>()
        val normalized = GenreNormalizer.normalize(metadata.categories, metadata.subjects, "${metadata.title} ${metadata.description}")
        val categories = (metadata.categories + normalized.allGenres).map { it.lowercase() }.distinct()
        val descLower = metadata.description.take(1500).lowercase()
        val inferred = BookAttributeInference.analyze(
            title = metadata.title,
            subtitle = metadata.subtitle,
            author = metadata.author,
            description = metadata.description.take(1500),
            categories = metadata.categories,
            subjects = metadata.subjects
        )
        val inferredGenresLower = inferred.genres.map { it.lowercase() }
        val inferredTropesLower = inferred.tropes.map { it.lowercase() }

        profile.topAuthors.forEachIndexed { idx, (author, _) ->
            if (author.equals(metadata.author, ignoreCase = true) ||
                metadata.author.contains(author, ignoreCase = true)
            ) {
                score += if (idx == 0) 6 else 4
                reasons.add("Autor:in aus deinen Favoriten: $author")
            }
        }
        profile.topGenres.forEachIndexed { idx, (genre, _) ->
            val gLower = genre.lowercase()
            if (categories.any { it.contains(gLower) || gLower.contains(it) } ||
                inferredGenresLower.any { it.contains(gLower) || gLower.contains(it) } ||
                genre.equals(metadata.genreHint(), ignoreCase = true)
            ) {
                score += if (idx == 0) 4 else 3
                reasons.add("Genre passt zu deinen Top-Genres: $genre")
            }
        }
        val matchedTropes = profile.topTropes.map { it.first }.filter { trope ->
            val tLower = trope.lowercase()
            metadata.title.contains(trope, ignoreCase = true) ||
                categories.any { it.contains(tLower) } ||
                inferredTropesLower.any { it == tLower } ||
                descLower.contains(tLower)
        }
        if (matchedTropes.isNotEmpty()) {
            score += (matchedTropes.size * 2).coerceAtMost(8)
            reasons.add("Passt zu deinen Top-Tropes: ${matchedTropes.take(2).joinToString(", ")}")
        }
        profile.topPublishers.forEach { (publisher, _) ->
            if (publisher.equals(metadata.publisher, ignoreCase = true)) {
                score += 1
                reasons.add("Verlag aus deinen Favoriten: $publisher")
            }
        }
        if (profile.avgSpice != null && inferred.spice != null && inferred.spice > 0) {
            val diff = kotlin.math.abs(profile.avgSpice - inferred.spice)
            if (diff <= 1.0) score += 2
            else if (diff >= 2.8) score -= 2
        }
        // Qualitäts-Bonus für vollständige, deutschsprachige Katalogtreffer
        if (!metadata.coverUrl.isNullOrBlank()) score += 1
        if (MetadataFusion.isLikelyGerman(metadata.description) || metadata.language.equals("de", ignoreCase = true)) {
            score += 2
        }

        // Negative Präferenzen (Abbrüche & 1–2★)
        profile.dislikedAuthors.forEach { (author, _) ->
            if (author.equals(metadata.author, ignoreCase = true) ||
                metadata.author.contains(author, ignoreCase = true)
            ) {
                score -= 5
            }
        }
        profile.dislikedGenres.forEach { (genre, _) ->
            val gLower = genre.lowercase()
            if (categories.any { it.contains(gLower) } ||
                inferredGenresLower.any { it.contains(gLower) } ||
                genre.equals(metadata.genreHint(), ignoreCase = true)
            ) {
                score -= 3
            }
        }
        val dislikedOverlap = profile.dislikedTropes.count { (trope, _) ->
            val tLower = trope.lowercase()
            metadata.title.contains(trope, ignoreCase = true) ||
                categories.any { it.contains(tLower) } ||
                inferredTropesLower.any { it == tLower } ||
                descLower.contains(tLower)
        }
        score -= 2 * dislikedOverlap
        return score to reasons.distinct()
    }

    internal fun scoreAgainstBook(metadata: BookMetadata, book: Book): Pair<Int, List<String>> {
        var score = 0
        val reasons = mutableListOf<String>()
        val descLower = metadata.description.take(1500).lowercase()
        val inferred = BookAttributeInference.analyze(
            title = metadata.title,
            subtitle = metadata.subtitle,
            author = metadata.author,
            description = metadata.description.take(1500),
            categories = metadata.categories,
            subjects = metadata.subjects
        )
        val inferredGenresLower = inferred.genres.map { it.lowercase() }
        val inferredTropesLower = inferred.tropes.map { it.lowercase() }

        if (book.seriesName.isNotBlank() && (
                metadata.seriesNameHint.equals(book.seriesName, ignoreCase = true) ||
                    metadata.title.contains(book.seriesName, ignoreCase = true) ||
                    metadata.seriesHints.any { it.contains(book.seriesName, ignoreCase = true) }
                )
        ) {
            score += 6
            reasons.add("Gleiche Buchreihe: ${book.seriesName}")
        }
        if (book.author.isNotBlank() && metadata.author.contains(book.author, ignoreCase = true)) {
            score += 4
            reasons.add("Gleiche Autor:in: ${book.author}")
        }
        val categories = metadata.categories.map { it.lowercase() }
        if (book.genre.isNotBlank()) {
            val gLower = book.genre.lowercase()
            if (categories.any { it.contains(gLower) || gLower.contains(it) } ||
                inferredGenresLower.any { it.contains(gLower) || gLower.contains(it) }
            ) {
                score += 3
                reasons.add("Genre: ${book.genre}")
            }
        }
        val matchedTropes = book.tropes.map { it.name }.filter { tName ->
            val tLower = tName.lowercase()
            metadata.title.contains(tName, ignoreCase = true) ||
                categories.any { it.contains(tLower) } ||
                inferredTropesLower.any { it == tLower } ||
                descLower.contains(tLower)
        }
        if (matchedTropes.isNotEmpty()) {
            score += (2 * matchedTropes.size).coerceAtMost(8)
            reasons.add("Ähnliche Tropes: ${matchedTropes.take(2).joinToString(", ")}")
        }
        if (book.publisher.isNotBlank() && book.publisher.equals(metadata.publisher, ignoreCase = true)) {
            score += 2
            reasons.add("Gleicher Verlag: ${book.publisher}")
        }
        if (book.publishedYear != null && metadata.publishedYear != null &&
            kotlin.math.abs(book.publishedYear - metadata.publishedYear) <= 5
        ) {
            score += 1
        }
        if (!metadata.coverUrl.isNullOrBlank()) score += 1
        return score to reasons.distinct()
    }

    private fun isSpamCandidate(metadata: BookMetadata): Boolean {
        val l = metadata.title.lowercase()
        return metadata.title.isBlank() || spamKeywords.any { l.contains(it) }
    }

    private fun mapGenreToQueryTerm(genre: String): String = when (genre.trim().lowercase()) {
        "krimi & thriller" -> "Thriller"
        "historischer roman" -> "Historical Fiction"
        "biografie & memoiren" -> "Biography"
        "gegenwartsliteratur" -> "Fiction"
        "jugendbuch" -> "Young Adult"
        "romantasy" -> "Fantasy Romance"
        else -> genre.trim()
    }

    private fun applyDiversity(candidates: List<ScoredCandidate>, limit: Int): List<ScoredCandidate> {
        val perAuthor = mutableMapOf<String, Int>()
        val perGenre = mutableMapOf<String, Int>()
        val out = mutableListOf<ScoredCandidate>()
        for (candidate in candidates.sortedByDescending { it.score }) {
            if (out.size >= limit) break
            val authorKey = candidate.metadata.author.lowercase()
            val genreKey = candidate.metadata.genreHint().lowercase()
            if (authorKey.isNotBlank() && (perAuthor[authorKey] ?: 0) >= 3) continue
            if (genreKey.isNotBlank() && (perGenre[genreKey] ?: 0) >= 4) continue
            if (authorKey.isNotBlank()) perAuthor[authorKey] = (perAuthor[authorKey] ?: 0) + 1
            if (genreKey.isNotBlank()) perGenre[genreKey] = (perGenre[genreKey] ?: 0) + 1
            out.add(candidate)
        }
        return out
    }

    companion object {
        fun keyOf(metadata: BookMetadata): String =
            (metadata.isbn ?: "${metadata.title.lowercase()}|${metadata.author.lowercase()}")
    }
}

private fun BookMetadata.genreHint(): String = categories.firstOrNull().orEmpty()
