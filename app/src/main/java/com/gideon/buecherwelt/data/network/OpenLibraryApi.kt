package com.gideon.buecherwelt.data.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class OlBook(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<OlAuthorRef>? = null,
    val publishers: List<String>? = null,
    @SerialName("publish_date") val publishDate: String? = null,
    val covers: List<Int>? = null,
    @SerialName("cover_i") val coverId: Int? = null,
    val subjects: List<String>? = null,
    val series: List<String>? = null,
    @SerialName("number_of_pages") val numberOfPages: Int? = null,
    val works: List<OlWorkRef>? = null,
    val languages: List<OlKeyRef>? = null,
    val description: JsonElement? = null
) {
    val bestCoverId: Int?
        get() = covers?.firstOrNull { it > 0 } ?: coverId?.takeIf { it > 0 }

    val primaryWorkId: String?
        get() = works?.firstOrNull()?.key?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

    val primaryLanguage: String
        get() = languages?.firstOrNull()?.key?.substringAfterLast('/').orEmpty().let { code ->
            when (code.lowercase()) {
                "ger", "deu" -> "de"
                "eng" -> "en"
                "fre", "fra" -> "fr"
                "spa" -> "es"
                "ita" -> "it"
                else -> code
            }
        }

    fun descriptionText(): String = extractOlText(description)
}

@Serializable
data class OlAuthorRef(
    val key: String? = null
)

@Serializable
data class OlWorkRef(
    val key: String? = null
)

@Serializable
data class OlKeyRef(
    val key: String? = null
)

@Serializable
data class OlWork(
    val title: String? = null,
    val description: JsonElement? = null,
    val subjects: List<String>? = null,
    @SerialName("subject_places") val subjectPlaces: List<String>? = null,
    @SerialName("subject_times") val subjectTimes: List<String>? = null,
    @SerialName("first_publish_date") val firstPublishDate: String? = null
) {
    fun descriptionText(): String = extractOlText(description)

    fun allSubjects(): List<String> =
        (subjects.orEmpty() + subjectPlaces.orEmpty() + subjectTimes.orEmpty())
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
}

private fun extractOlText(element: JsonElement?): String = when (element) {
    is JsonPrimitive -> if (element.isString) element.content.trim() else ""
    is JsonObject -> (element["value"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty()
    else -> ""
}

@Serializable
data class OlAuthor(
    val name: String? = null
)

@Serializable
data class OlSearchResponse(
    val docs: List<OlDoc> = emptyList()
)

@Serializable
data class OlDoc(
    val key: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    @SerialName("author_name") val authorName: List<String>? = null,
    @SerialName("first_publish_year") val firstPublishYear: Int? = null,
    val publisher: List<String>? = null,
    val isbn: List<String>? = null,
    @SerialName("id_amazon") val idAmazon: List<String>? = null,
    @SerialName("cover_i") val coverId: Int? = null,
    val subjects: List<String>? = null,
    val series: List<String>? = null,
    @SerialName("number_of_pages_median") val numberOfPagesMedian: Int? = null,
    val language: List<String>? = null
) {
    val workId: String?
        get() = key?.takeIf { it.startsWith("/works/") }?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
}

interface OpenLibraryApi {

    @GET("isbn/{isbn}.json")
    suspend fun getByIsbn(@Path("isbn") isbn: String): OlBook

    @GET("works/{workId}.json")
    suspend fun getWork(@Path("workId") workId: String): OlWork

    @GET("authors/{key}.json")
    suspend fun getAuthor(@Path("key") key: String): OlAuthor

    @GET("search.json")
    suspend fun search(@Query("q") query: String, @Query("limit") limit: Int = 20): OlSearchResponse

    @GET("search.json")
    suspend fun searchByTitleAuthor(
        @Query("title") title: String,
        @Query("author") author: String? = null,
        @Query("limit") limit: Int = 10
    ): OlSearchResponse
}
