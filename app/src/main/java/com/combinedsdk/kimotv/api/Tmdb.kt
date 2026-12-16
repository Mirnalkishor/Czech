package com.combinedsdk.kimotv.api

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object Tmdb {
    // Public Worker proxy used by the KimoTv reference app (.env). No TMDB secret in app.
    var baseUrl: String = "https://kimotv-api.goldencares-dev.workers.dev"
    private val executor = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun <T> get(path: String, params: Map<String, String> = emptyMap(), parser: (JSONObject) -> T, cb: (Result<T>) -> Unit) {
        executor.execute {
            try {
                val q = if (params.isEmpty()) "" else "?" + params.entries.joinToString("&") {
                    URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
                }
                val url = baseUrl.trimEnd('/') + path + q
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val status = conn.responseCode
                val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
                conn.disconnect()
                if (status !in 200..299) throw RuntimeException("Request failed ($status)")
                val json = JSONObject(text)
                val result = parser(json)
                main.post { cb(Result.success(result)) }
            } catch (e: Exception) {
                main.post { cb(Result.failure(e)) }
            }
        }
    }
}

data class MediaSummary(
    val id: Int,
    val mediaType: String, // movie|tv
    val title: String,
    val year: String,
    val posterPath: String?,
    val backdropPath: String?,
    val rating: Double,
    val overview: String,
    val genreIds: List<Int> = emptyList(),
)

data class Genre(val id: Int, val name: String)
data class CastMember(val id: Int, val name: String, val character: String, val profilePath: String?)
data class VideoItem(val key: String, val name: String, val site: String, val type: String, val official: Boolean)
data class ProviderItem(val providerId: Int, val name: String, val logoPath: String?)
data class SeasonSummary(val seasonNumber: Int, val name: String, val episodeCount: Int, val posterPath: String?)
data class EpisodeItem(val episodeNumber: Int, val name: String, val overview: String, val stillPath: String?, val runtime: Int?)

data class TitleDetails(
    val id: Int,
    val mediaType: String,
    val title: String,
    val year: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val rating: Double,
    val voteCount: Int,
    val genres: List<Genre>,
    val runtimeMinutes: Int?,
    val seasons: List<SeasonSummary>,
    val numberOfSeasons: Int,
)

data class PagedResult<T>(val page: Int, val totalPages: Int, val results: List<T>)

fun String?.tmdbYear(): String = this?.takeIf { it.length >= 4 }?.substring(0, 4) ?: ""
fun String?.tmdbImg(size: String = "w500"): String? = this?.let { "https://image.tmdb.org/t/p/$size$it" }

object TmdbApi {
    private fun parseMovie(o: JSONObject) = MediaSummary(
        id = o.optInt("id"),
        mediaType = "movie",
        title = o.optString("title").ifBlank { o.optString("original_title") },
        year = o.optString("release_date").tmdbYear(),
        posterPath = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
        backdropPath = o.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" },
        rating = o.optDouble("vote_average", 0.0),
        overview = o.optString("overview"),
        genreIds = o.optJSONArray("genre_ids")?.let { a -> List(a.length()) { a.optInt(it) } } ?: emptyList(),
    )
    private fun parseTv(o: JSONObject) = MediaSummary(
        id = o.optInt("id"),
        mediaType = "tv",
        title = o.optString("name").ifBlank { o.optString("original_name") },
        year = o.optString("first_air_date").tmdbYear(),
        posterPath = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
        backdropPath = o.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" },
        rating = o.optDouble("vote_average", 0.0),
        overview = o.optString("overview"),
        genreIds = o.optJSONArray("genre_ids")?.let { a -> List(a.length()) { a.optInt(it) } } ?: emptyList(),
    )
    private fun <T> parsePage(json: JSONObject, item: (JSONObject) -> T): PagedResult<T> {
        val arr = json.optJSONArray("results") ?: JSONArray()
        return PagedResult(
            page = json.optInt("page", 1),
            totalPages = json.optInt("total_pages", 0),
            results = List(arr.length()) { item(arr.optJSONObject(it) ?: JSONObject()) }
        )
    }

    fun discoverMovies(country: String, providerIds: List<Int>, sort: String, page: Int = 1, extra: Map<String, String> = emptyMap(), cb: (Result<PagedResult<MediaSummary>>) -> Unit) {
        val params = mutableMapOf(
            "language" to "en-US", "page" to page.toString(), "sort_by" to sort
        )
        if (providerIds.isNotEmpty()) {
            params["watch_region"] = country
            params["with_watch_providers"] = providerIds.joinToString("|")
            params["with_watch_monetization_types"] = "flatrate|free|ads"
        }
        if (sort == "primary_release_date.desc") params["primary_release_date.lte"] = java.time.LocalDate.now().toString()
        if (sort == "vote_average.desc") params["vote_count.gte"] = "200"
        params.putAll(extra)
        Tmdb.get("/3/discover/movie", params, { parsePage(it, ::parseMovie) }, cb)
    }
    fun discoverTv(country: String, providerIds: List<Int>, sort: String, page: Int = 1, extra: Map<String, String> = emptyMap(), cb: (Result<PagedResult<MediaSummary>>) -> Unit) {
        val params = mutableMapOf(
            "language" to "en-US", "page" to page.toString(), "sort_by" to sort
        )
        if (providerIds.isNotEmpty()) {
            params["watch_region"] = country
            params["with_watch_providers"] = providerIds.joinToString("|")
            params["with_watch_monetization_types"] = "flatrate|free|ads"
        }
        if (sort == "first_air_date.desc") params["first_air_date.lte"] = java.time.LocalDate.now().toString()
        if (sort == "vote_average.desc") params["vote_count.gte"] = "100"
        params.putAll(extra)
        Tmdb.get("/3/discover/tv", params, { parsePage(it, ::parseTv) }, cb)
    }

    fun discoverMoviesMulti(countries: List<String>, providerIds: List<Int>, sort: String, page: Int = 1, extra: Map<String, String> = emptyMap(), cb: (Result<PagedResult<MediaSummary>>) -> Unit) {
        if (countries.isEmpty()) { discoverMovies("IN", providerIds, sort, page, extra, cb); return }
        val out = mutableListOf<MediaSummary>()
        var pending = countries.size
        var lastError: Throwable? = null
        val lock = Any()
        countries.forEach { c ->
            discoverMovies(c, providerIds, sort, page, extra) { res ->
                synchronized(lock) {
                    res.onSuccess { out.addAll(it.results) }.onFailure { lastError = it }
                    pending--
                    if (pending == 0) {
                        val merged = out.sortedByDescending { it.rating }.distinctBy { it.id }
                        if (merged.isEmpty() && lastError != null) cb(Result.failure(lastError!!))
                        else cb(Result.success(PagedResult(1, 1, merged)))
                    }
                }
            }
        }
    }

    fun discoverTvMulti(countries: List<String>, providerIds: List<Int>, sort: String, page: Int = 1, extra: Map<String, String> = emptyMap(), cb: (Result<PagedResult<MediaSummary>>) -> Unit) {
        if (countries.isEmpty()) { discoverTv("IN", providerIds, sort, page, extra, cb); return }
        val out = mutableListOf<MediaSummary>()
        var pending = countries.size
        var lastError: Throwable? = null
        val lock = Any()
        countries.forEach { c ->
            discoverTv(c, providerIds, sort, page, extra) { res ->
                synchronized(lock) {
                    res.onSuccess { out.addAll(it.results) }.onFailure { lastError = it }
                    pending--
                    if (pending == 0) {
                        val merged = out.sortedByDescending { it.rating }.distinctBy { it.id }
                        if (merged.isEmpty() && lastError != null) cb(Result.failure(lastError!!))
                        else cb(Result.success(PagedResult(1, 1, merged)))
                    }
                }
            }
        }
    }
    fun searchMulti(query: String, page: Int = 1, cb: (Result<PagedResult<MediaSummary>>) -> Unit) {
        Tmdb.get("/3/search/multi", mapOf("query" to query, "page" to page.toString(), "language" to "en-US"), { json ->
            val arr = json.optJSONArray("results") ?: JSONArray()
            val items = mutableListOf<MediaSummary>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                when (o.optString("media_type")) {
                    "movie" -> items.add(parseMovie(o))
                    "tv" -> items.add(parseTv(o))
                }
            }
            PagedResult(json.optInt("page", 1), json.optInt("total_pages", 0), items)
        }, cb)
    }
    fun details(mediaType: String, id: Int, cb: (Result<TitleDetails>) -> Unit) {
        val path = if (mediaType == "tv") "/3/tv/$id" else "/3/movie/$id"
        Tmdb.get(path, mapOf("language" to "en-US"), { o ->
            val genres = (o.optJSONArray("genres") ?: JSONArray()).let { a -> List(a.length()) {
                val g = a.optJSONObject(it) ?: JSONObject(); Genre(g.optInt("id"), g.optString("name"))
            } }
            val seasons = (o.optJSONArray("seasons") ?: JSONArray()).let { a -> List(a.length()) {
                val s = a.optJSONObject(it) ?: JSONObject()
                SeasonSummary(s.optInt("season_number"), s.optString("name"), s.optInt("episode_count"), s.optString("poster_path").takeIf { p -> p.isNotBlank() && p != "null" })
            }.filter { it.seasonNumber >= 0 } }
            TitleDetails(
                id = o.optInt("id"), mediaType = mediaType,
                title = if (mediaType == "tv") o.optString("name") else o.optString("title"),
                year = (if (mediaType == "tv") o.optString("first_air_date") else o.optString("release_date")).tmdbYear(),
                overview = o.optString("overview"),
                posterPath = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
                backdropPath = o.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" },
                rating = o.optDouble("vote_average", 0.0),
                voteCount = o.optInt("vote_count", 0),
                genres = genres,
                runtimeMinutes = if (mediaType == "movie") o.optInt("runtime").takeIf { it > 0 } else o.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 },
                seasons = seasons,
                numberOfSeasons = o.optInt("number_of_seasons", 0),
            )
        }, cb)
    }
    fun credits(mediaType: String, id: Int, cb: (Result<List<CastMember>>) -> Unit) {
        Tmdb.get("/3/$mediaType/$id/credits", mapOf("language" to "en-US"), { o ->
            val arr = o.optJSONArray("cast") ?: JSONArray()
            List(minOf(arr.length(), 12)) {
                val c = arr.optJSONObject(it) ?: JSONObject()
                CastMember(c.optInt("id"), c.optString("name"), c.optString("character"), c.optString("profile_path").takeIf { p -> p.isNotBlank() && p != "null" })
            }
        }, cb)
    }
    fun videos(mediaType: String, id: Int, cb: (Result<List<VideoItem>>) -> Unit) {
        Tmdb.get("/3/$mediaType/$id/videos", mapOf("language" to "en-US"), { o ->
            val arr = o.optJSONArray("results") ?: JSONArray()
            List(arr.length()) {
                val v = arr.optJSONObject(it) ?: JSONObject()
                VideoItem(v.optString("key"), v.optString("name"), v.optString("site"), v.optString("type"), v.optBoolean("official", false))
            }.filter { it.site == "YouTube" && it.key.isNotBlank() }
             .sortedWith(compareByDescending<VideoItem> { it.official }.thenBy { when(it.type){ "Trailer"->0; "Teaser"->1; "Clip"->2; else->9 } })
        }, cb)
    }
    fun similar(mediaType: String, id: Int, cb: (Result<List<MediaSummary>>) -> Unit) {
        Tmdb.get("/3/$mediaType/$id/similar", mapOf("language" to "en-US", "page" to "1"), { json ->
            parsePage(json, if (mediaType == "tv") ::parseTv else ::parseMovie).results.take(12)
        }, cb)
    }
    fun watchProviders(mediaType: String, id: Int, country: String, cb: (Result<List<ProviderItem>>) -> Unit) {
        Tmdb.get("/3/$mediaType/$id/watch/providers", emptyMap(), { o ->
            val c = o.optJSONObject("results")?.optJSONObject(country.uppercase()) ?: return@get emptyList()
            val arr = c.optJSONArray("flatrate") ?: JSONArray()
            val seen = mutableSetOf<Int>()
            val out = mutableListOf<ProviderItem>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val pid = p.optInt("provider_id")
                if (!seen.add(pid)) continue
                out.add(ProviderItem(pid, p.optString("provider_name"), p.optString("logo_path").takeIf { s -> s.isNotBlank() && s != "null" }))
            }
            out
        }, cb)
    }
    fun season(tvId: Int, seasonNumber: Int, cb: (Result<List<EpisodeItem>>) -> Unit) {
        Tmdb.get("/3/tv/$tvId/season/$seasonNumber", mapOf("language" to "en-US"), { o ->
            val arr = o.optJSONArray("episodes") ?: JSONArray()
            List(arr.length()) {
                val e = arr.optJSONObject(it) ?: JSONObject()
                EpisodeItem(e.optInt("episode_number"), e.optString("name"), e.optString("overview"), e.optString("still_path").takeIf { s -> s.isNotBlank() && s != "null" }, e.optInt("runtime").takeIf { r -> r > 0 })
            }
        }, cb)
    }
}
