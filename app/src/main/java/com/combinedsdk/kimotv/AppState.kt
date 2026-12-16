package com.combinedsdk.kimotv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.combinedsdk.kimotv.api.MediaSummary

data class ServiceOption(val key: String, val name: String, val providerIds: List<Int>)

object Services {
    val INDIA = listOf(
        ServiceOption("all", "All", emptyList()),
        ServiceOption("netflix", "Netflix", listOf(8)),
        ServiceOption("prime", "Amazon Prime Video", listOf(9, 119)),
        ServiceOption("jiohotstar", "JioHotstar", listOf(337, 1222)),
        ServiceOption("sonyliv", "Sony Liv", listOf(237)),
        ServiceOption("zee5", "Zee5", listOf(232)),
        ServiceOption("appletv", "Apple TV", listOf(350, 2)),
        ServiceOption("crunchyroll", "Crunchyroll", listOf(283)),
        ServiceOption("mxplayer", "MX Player", listOf(515)),
        ServiceOption("sunnxt", "Sun NXT", listOf(309)),
        ServiceOption("aha", "aha", listOf(532)),
        ServiceOption("disneyplus", "Disney+", listOf(338)),
        ServiceOption("hbomax", "HBO Max", listOf(384, 1899)), // Max / HBO Max
        ServiceOption("paramount", "Paramount+", listOf(531, 2303)),
        ServiceOption("hulu", "Hulu", listOf(15)),
        ServiceOption("peacock", "Peacock", listOf(386, 387)),
    )
    fun byKey(key: String?): ServiceOption = INDIA.firstOrNull { it.key == key } ?: INDIA.first()
}

object AppPrefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("kimotv_app", Context.MODE_PRIVATE)
    fun country(ctx: Context) = p(ctx).getString("country", "IN") ?: "IN"
    fun serviceKey(ctx: Context) = p(ctx).getString("service", "all") ?: "all"
    fun setCountry(ctx: Context, v: String) = p(ctx).edit().putString("country", v).apply()
    fun setService(ctx: Context, v: String) = p(ctx).edit().putString("service", v).apply()
    fun service(ctx: Context) = Services.byKey(serviceKey(ctx))

    fun watchlist(ctx: Context): MutableList<MediaSummary> {
        val arr = try { JSONArray(p(ctx).getString("watchlist_json", "[]")) } catch (_: Exception) { JSONArray() }
        return MutableList(arr.length()) { i -> mediaFromJson(arr.optJSONObject(i) ?: JSONObject()) }
    }
    fun saveWatchlist(ctx: Context, list: List<MediaSummary>) {
        p(ctx).edit().putString("watchlist_json", JSONArray(list.map { mediaToJson(it) }).toString()).apply()
    }
    fun toggleWatchlist(ctx: Context, item: MediaSummary): Boolean {
        val list = watchlist(ctx)
        val exists = list.any { it.id == item.id && it.mediaType == item.mediaType }
        val next = list.filterNot { it.id == item.id && it.mediaType == item.mediaType }.toMutableList()
        if (!exists) next.add(0, item)
        saveWatchlist(ctx, next)
        return !exists
    }
    fun inWatchlist(ctx: Context, id: Int, type: String) = watchlist(ctx).any { it.id == id && it.mediaType == type }

    fun recentSearches(ctx: Context): List<String> {
        val arr = try { JSONArray(p(ctx).getString("recent_searches", "[]")) } catch (_: Exception) { JSONArray() }
        return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }
    fun addRecentSearch(ctx: Context, q: String) {
        val t = q.trim(); if (t.length < 2) return
        val list = recentSearches(ctx).filterNot { it.equals(t, true) }.toMutableList()
        list.add(0, t)
        p(ctx).edit().putString("recent_searches", JSONArray(list.take(10)).toString()).apply()
    }
    fun clearRecent(ctx: Context) = p(ctx).edit().remove("recent_searches").apply()

    private fun mediaToJson(m: MediaSummary) = JSONObject().apply {
        put("id", m.id); put("mediaType", m.mediaType); put("title", m.title); put("year", m.year)
        put("posterPath", m.posterPath ?: ""); put("backdropPath", m.backdropPath ?: ""); put("rating", m.rating); put("overview", m.overview)
    }
    private fun mediaFromJson(o: JSONObject) = MediaSummary(
        id = o.optInt("id"), mediaType = o.optString("mediaType", "movie"), title = o.optString("title"),
        year = o.optString("year"), posterPath = o.optString("posterPath").ifBlank { null },
        backdropPath = o.optString("backdropPath").ifBlank { null }, rating = o.optDouble("rating", 0.0), overview = o.optString("overview")
    )
}
