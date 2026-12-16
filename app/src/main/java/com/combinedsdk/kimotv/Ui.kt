package com.combinedsdk.kimotv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.combinedsdk.kimotv.api.MediaSummary
import com.combinedsdk.kimotv.api.tmdbImg

object UiNav {
    fun openDetail(ctx: Context, item: MediaSummary) {
        ctx.startActivity(Intent(ctx, DetailActivity::class.java).apply {
            putExtra("tmdb_id", item.id)
            putExtra("type", item.mediaType)
            putExtra("title", item.title)
            putExtra("poster", item.posterPath ?: "")
            putExtra("backdrop", item.backdropPath ?: "")
            putExtra("overview", item.overview)
            putExtra("year", item.year)
            putExtra("rating", item.rating)
        })
        (ctx as? Activity)?.overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }

    fun openPlayer(ctx: Context, id: Int, type: String, title: String, poster: String?, year: String, season: Int = 1, episode: Int = 1) {
        ctx.startActivity(Intent(ctx, PlayerActivity::class.java).apply {
            putExtra("tmdb_id", id); putExtra("type", type); putExtra("title", title)
            putExtra("poster", poster ?: ""); putExtra("year", year)
            putExtra("season", season); putExtra("episode", episode)
        })
        (ctx as? Activity)?.overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }

    fun openTrailer(ctx: Context, title: String, youtubeKey: String?) {
        ctx.startActivity(Intent(ctx, TrailerActivity::class.java).apply {
            putExtra("title", title)
            putExtra("youtube_key", youtubeKey ?: "")
            putExtra("query", "$title official trailer")
        })
        (ctx as? Activity)?.overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }
}

fun bindPosterCard(view: View, item: MediaSummary) {
    ImageLoader.loadInto(view.findViewById(R.id.poster_image), item.posterPath.tmdbImg("w342"))
    view.findViewById<TextView>(R.id.poster_title).text = item.title
    val meta = view.findViewById<TextView>(R.id.poster_meta)
    meta.text = listOf(item.year, if (item.mediaType == "tv") "TV" else "Movie").filter { it.isNotBlank() }.joinToString(" • ")
    val badge = view.findViewById<TextView>(R.id.poster_rating)
    if (item.rating > 0.0) { badge.visibility = View.VISIBLE; badge.text = "★ ${String.format("%.1f", item.rating)}" } else badge.visibility = View.GONE
}

fun inflatePosterRow(parent: LinearLayout, item: MediaSummary, onClick: () -> Unit) {
    val view = LayoutInflater.from(parent.context).inflate(R.layout.item_poster, parent, false)
    bindPosterCard(view, item)
    view.setOnClickListener { onClick() }
    parent.addView(view)
}

fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

fun View.setVisible(v: Boolean) { visibility = if (v) View.VISIBLE else View.GONE }
