package com.combinedsdk.kimotv

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.combinedsdk.kimotv.api.CastMember
import com.combinedsdk.kimotv.api.MediaSummary
import com.combinedsdk.kimotv.api.TmdbApi
import com.combinedsdk.kimotv.api.TitleDetails
import com.combinedsdk.kimotv.api.VideoItem
import com.combinedsdk.kimotv.api.tmdbImg

class DetailActivity : Activity() {
    private var tmdbId: Int = 0
    private var type: String = "movie"
    private var titleText: String = ""
    private var posterPath: String? = null
    private var backdropPath: String? = null
    private var overviewText: String = ""
    private var yearText: String = ""
    private var ratingVal: Double = 0.0
    private var trailerKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        findViewById<ImageButton>(R.id.btn_back_detail).setOnClickListener { finishWithFade() }

        tmdbId = intent.getIntExtra("tmdb_id", 0)
        type = intent.getStringExtra("type") ?: "movie"
        titleText = intent.getStringExtra("title") ?: "Untitled"
        posterPath = intent.getStringExtra("poster").takeIf { !it.isNullOrBlank() }
        backdropPath = intent.getStringExtra("backdrop").takeIf { !it.isNullOrBlank() }
        overviewText = intent.getStringExtra("overview") ?: ""
        yearText = intent.getStringExtra("year") ?: ""
        ratingVal = intent.getDoubleExtra("rating", 0.0)

        bindBasic()
        wireActions()
        loadFull()
    }

    private fun currentSummary() = MediaSummary(tmdbId, type, titleText, yearText, posterPath, backdropPath, ratingVal, overviewText)

    private fun bindBasic() {
        ImageLoader.loadInto(findViewById(R.id.detail_backdrop), backdropPath.tmdbImg("w780") ?: posterPath.tmdbImg("w500"))
        ImageLoader.loadInto(findViewById(R.id.detail_poster), posterPath.tmdbImg("w500"))
        findViewById<TextView>(R.id.detail_title).text = titleText
        val rating = findViewById<TextView>(R.id.detail_rating)
        if (ratingVal > 0.0) { rating.visibility = View.VISIBLE; rating.text = "★ ${String.format("%.1f", ratingVal)}" } else rating.visibility = View.GONE
        findViewById<TextView>(R.id.detail_meta).text = listOf(yearText, if (type == "tv") "TV Series" else "Movie").filter { it.isNotBlank() }.joinToString(" • ")
        findViewById<TextView>(R.id.detail_overview).text = overviewText.ifBlank { "No overview available." }
        updateWatchlistButton()
    }

    private fun wireActions() {
        findViewById<View>(R.id.btn_play).setOnClickListener {
            UiNav.openPlayer(this, tmdbId, type, titleText, posterPath, yearText)
        }
        findViewById<View>(R.id.btn_trailer).setOnClickListener {
            UiNav.openTrailer(this, titleText, trailerKey)
        }
        findViewById<View>(R.id.btn_watchlist).setOnClickListener {
            AppPrefs.toggleWatchlist(this, currentSummary())
            updateWatchlistButton()
        }
    }

    private fun updateWatchlistButton() {
        val saved = AppPrefs.inWatchlist(this, tmdbId, type)
        findViewById<TextView>(R.id.btn_watchlist).text = if (saved) getString(R.string.added) else getString(R.string.watchlist)
    }

    private fun loadFull() {
        val loading = findViewById<ProgressBar>(R.id.detail_loading)
        val error = findViewById<TextView>(R.id.detail_error)
        loading.visibility = View.VISIBLE; error.visibility = View.GONE
        TmdbApi.details(type, tmdbId) { res ->
            loading.visibility = View.GONE
            res.onSuccess { d ->
                bindDetails(d)
                loadCredits()
                loadVideos()
                loadProviders()
                loadSimilar()
                if (type == "tv") loadSeasons(d)
            }.onFailure {
                error.visibility = View.VISIBLE
                error.text = friendlyError(it)
                // still try secondary loads
                loadCredits(); loadVideos(); loadProviders(); loadSimilar()
            }
        }
    }

    private fun bindDetails(d: TitleDetails) {
        titleText = d.title; yearText = d.year; overviewText = d.overview; posterPath = d.posterPath ?: posterPath; backdropPath = d.backdropPath ?: backdropPath; ratingVal = d.rating
        ImageLoader.loadInto(findViewById(R.id.detail_backdrop), d.backdropPath.tmdbImg("w780") ?: d.posterPath.tmdbImg("w500"))
        ImageLoader.loadInto(findViewById(R.id.detail_poster), d.posterPath.tmdbImg("w500"))
        findViewById<TextView>(R.id.detail_title).text = d.title
        val rating = findViewById<TextView>(R.id.detail_rating)
        if (d.rating > 0.0) { rating.visibility = View.VISIBLE; rating.text = "★ ${String.format("%.1f", d.rating)}" } else rating.visibility = View.GONE
        val parts = mutableListOf<String>()
        if (d.year.isNotBlank()) parts.add(d.year)
        if (type == "movie") d.runtimeMinutes?.let { parts.add("${it / 60}h ${it % 60}m") } else if (d.numberOfSeasons > 0) parts.add("${d.numberOfSeasons} season${if (d.numberOfSeasons == 1) "" else "s"}")
        parts.add(if (type == "tv") "TV Series" else "Movie")
        findViewById<TextView>(R.id.detail_meta).text = parts.joinToString(" • ")
        if (d.overview.isNotBlank()) findViewById<TextView>(R.id.detail_overview).text = d.overview
        val genresRow = findViewById<LinearLayout>(R.id.detail_genres)
        genresRow.removeAllViews()
        d.genres.take(4).forEach { g ->
            val chip = LayoutInflater.from(this).inflate(R.layout.view_chip, genresRow, false) as TextView
            chip.text = g.name
            genresRow.addView(chip)
        }
    }

    private fun loadCredits() {
        TmdbApi.credits(type, tmdbId) { res ->
            val cast = res.getOrNull().orEmpty()
            val section = findViewById<View>(R.id.section_cast)
            val row = findViewById<LinearLayout>(R.id.cast_row)
            row.removeAllViews()
            if (cast.isEmpty()) { section.visibility = View.GONE; return@credits }
            section.visibility = View.VISIBLE
            cast.forEach { c -> addCast(row, c) }
        }
    }

    private fun addCast(container: LinearLayout, c: CastMember) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_cast, container, false)
        ImageLoader.loadInto(v.findViewById(R.id.cast_image), c.profilePath.tmdbImg("w185"))
        v.findViewById<TextView>(R.id.cast_name).text = c.name
        v.findViewById<TextView>(R.id.cast_role).text = c.character
        container.addView(v)
    }

    private fun loadVideos() {
        TmdbApi.videos(type, tmdbId) { res ->
            val videos = res.getOrNull().orEmpty()
            val trailer = videos.firstOrNull { it.type == "Trailer" } ?: videos.firstOrNull()
            trailerKey = trailer?.key
            val btn = findViewById<View>(R.id.btn_trailer)
            btn.alpha = if (trailerKey == null) 0.5f else 1f
        }
    }

    private fun loadProviders() {
        TmdbApi.watchProviders(type, tmdbId, "IN") { res ->
            val providers = res.getOrNull().orEmpty()
            val section = findViewById<View>(R.id.section_providers)
            val row = findViewById<LinearLayout>(R.id.providers_row)
            row.removeAllViews()
            if (providers.isEmpty()) { section.visibility = View.GONE; return@watchProviders }
            section.visibility = View.VISIBLE
            providers.take(8).forEach { p ->
                val chip = LayoutInflater.from(this).inflate(R.layout.view_chip, row, false) as TextView
                chip.text = p.name
                row.addView(chip)
            }
        }
    }

    private fun loadSimilar() {
        TmdbApi.similar(type, tmdbId) { res ->
            val items = res.getOrNull().orEmpty()
            val section = findViewById<View>(R.id.section_similar)
            val row = findViewById<LinearLayout>(R.id.similar_row)
            row.removeAllViews()
            if (items.isEmpty()) { section.visibility = View.GONE; return@similar }
            section.visibility = View.VISIBLE
            items.forEach { item -> inflatePosterRow(row, item) { UiNav.openDetail(this, item) } }
        }
    }

    private fun loadSeasons(d: TitleDetails) {
        val section = findViewById<View>(R.id.section_seasons)
        val container = findViewById<LinearLayout>(R.id.seasons_container)
        container.removeAllViews()
        val seasons = d.seasons.filter { it.seasonNumber > 0 }
        if (seasons.isEmpty()) { section.visibility = View.GONE; return }
        section.visibility = View.VISIBLE
        for (s in seasons.take(10)) {
            val row = LayoutInflater.from(this).inflate(android.R.layout.simple_list_item_1, container, false) as TextView
            row.text = "${s.name}  •  ${s.episodeCount} episodes"
            row.setTextColor(getColor(R.color.text_primary))
            row.textSize = 14f
            row.minHeight = dp(this, 48)
            row.setPadding(dp(this, 4), dp(this, 8), dp(this, 4), dp(this, 8))
            row.setOnClickListener { showEpisodes(s.seasonNumber, s.name) }
            container.addView(row)
            val div = View(this); div.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1); div.setBackgroundColor(getColor(R.color.border)); container.addView(div)
        }
    }

    private fun showEpisodes(seasonNumber: Int, seasonName: String) {
        val container = findViewById<LinearLayout>(R.id.seasons_container)
        // append episodes below selected season
        TmdbApi.season(tmdbId, seasonNumber) { res ->
            res.onSuccess { eps ->
                val dialog = android.app.AlertDialog.Builder(this)
                    .setTitle(seasonName)
                    .setItems(eps.map { "E${it.episodeNumber}  ${it.name}" }.toTypedArray()) { d, which ->
                        val ep = eps[which]
                        UiNav.openPlayer(this, tmdbId, type, titleText, posterPath, yearText, seasonNumber, ep.episodeNumber)
                        d.dismiss()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
                dialog.show()
            }.onFailure {
                android.widget.Toast.makeText(this, friendlyError(it), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun friendlyError(e: Throwable): String {
        val msg = e.message ?: ""
        return when {
            msg.contains("Unable to resolve host", true) || msg.contains("timeout", true) || msg.contains("failed to connect", true) -> getString(R.string.offline)
            else -> getString(R.string.error_generic)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishWithFade() }
}
