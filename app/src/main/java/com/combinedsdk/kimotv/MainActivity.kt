package com.combinedsdk.kimotv

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.combinedsdk.kimotv.api.MediaSummary
import com.combinedsdk.kimotv.api.PagedResult
import com.combinedsdk.kimotv.api.TmdbApi
import com.combinedsdk.kimotv.api.tmdbImg

class MainActivity : Activity() {
    private enum class Tab { HOME, MOVIES, TV, SEARCH, DISCOVER }
    private var currentTab = Tab.HOME
    private val handler = Handler(Looper.getMainLooper())
    private var searchRunnable: Runnable? = null
    private var searchScopeService = false

    private lateinit var homeRows: LinearLayout
    private lateinit var homeLoading: ProgressBar
    private lateinit var homeError: TextView
    private lateinit var homeRetry: TextView

    private lateinit var moviesGrid: RecyclerView
    private lateinit var tvGrid: RecyclerView
    private lateinit var searchGrid: RecyclerView
    private lateinit var moviesAdapter: GridAdapter
    private lateinit var tvAdapter: GridAdapter
    private lateinit var searchAdapter: GridAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        homeRows = findViewById(R.id.home_rows)
        homeLoading = findViewById(R.id.home_loading)
        homeError = findViewById(R.id.home_error)
        homeRetry = findViewById(R.id.home_retry)

        findViewById<View>(R.id.btn_header_watchlist).setOnClickListener {
            startActivity(Intent(this, WatchListActivity::class.java)); overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        }
        findViewById<View>(R.id.btn_header_settings).setOnClickListener {
            startActivity(Intent(this, TextPageActivity::class.java).putExtra("page", "settings")); overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        }
        findViewById<View>(R.id.btn_service_chip).setOnClickListener { showServicePicker() }

        setupBottomNav()
        setupGrids()
        setupSearch()
        setupDiscover()

        val initialTab = when (intent.getStringExtra("tab")) {
            "movies" -> Tab.MOVIES
            "tv" -> Tab.TV
            "search" -> Tab.SEARCH
            "discover" -> Tab.DISCOVER
            else -> Tab.HOME
        }
        intent.getStringExtra("query")?.takeIf { it.isNotBlank() }?.let {
            findViewById<EditText>(R.id.search_input).setText(it)
        }
        showTab(initialTab)
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        updateServiceChip()
        // refresh discover selection highlight / subtitles when returning
        if (currentTab == Tab.DISCOVER) renderDiscover()
    }

    private fun service() = AppPrefs.service(this)
    private fun country() = AppPrefs.country(this)
    private fun allCountries() = listOf("IN", "US", "GB")
    private fun isAll() = service().key == "all"

    private fun updateServiceChip() {
        val svc = service()
        findViewById<TextView>(R.id.service_chip_text).text = svc.name
        val subtitle = if (isAll()) "Top rated in US, UK & India" else getString(R.string.available_on, svc.name)
        findViewById<TextView>(R.id.movies_subtitle).text = subtitle
        findViewById<TextView>(R.id.tv_subtitle).text = subtitle
        val scopeService = findViewById<TextView>(R.id.search_scope_service)
        scopeService.text = if (isAll()) "All services" else svc.name
    }

    private fun setupBottomNav() {
        fun bind(id: Int, tab: Tab) = findViewById<TextView>(id).setOnClickListener { showTab(tab) }
        bind(R.id.nav_home, Tab.HOME); bind(R.id.nav_movies, Tab.MOVIES); bind(R.id.nav_tv, Tab.TV)
        bind(R.id.nav_search, Tab.SEARCH); bind(R.id.nav_discover, Tab.DISCOVER)
    }

    private fun showTab(tab: Tab) {
        currentTab = tab
        listOf(R.id.tab_home, R.id.tab_movies, R.id.tab_tv, R.id.tab_search, R.id.tab_discover).forEach {
            findViewById<View>(it).visibility = View.GONE
        }
        val visible = when (tab) {
            Tab.HOME -> R.id.tab_home
            Tab.MOVIES -> R.id.tab_movies
            Tab.TV -> R.id.tab_tv
            Tab.SEARCH -> R.id.tab_search
            Tab.DISCOVER -> R.id.tab_discover
        }
        findViewById<View>(visible).visibility = View.VISIBLE
        val map = mapOf(Tab.HOME to R.id.nav_home, Tab.MOVIES to R.id.nav_movies, Tab.TV to R.id.nav_tv, Tab.SEARCH to R.id.nav_search, Tab.DISCOVER to R.id.nav_discover)
        map.forEach { (t, id) ->
            val tv = findViewById<TextView>(id)
            val active = t == tab
            tv.setTextColor(getColor(if (active) R.color.accent else R.color.text_muted))
            tv.setTypeface(null, if (active) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        if (tab == Tab.DISCOVER) renderDiscover()
        if (tab == Tab.MOVIES && moviesAdapter.itemCount == 0) loadMovies()
        if (tab == Tab.TV && tvAdapter.itemCount == 0) loadTv()
    }

    private fun setupGrids() {
        moviesGrid = findViewById(R.id.movies_grid)
        tvGrid = findViewById(R.id.tv_grid)
        searchGrid = findViewById(R.id.search_grid)
        moviesAdapter = GridAdapter { UiNav.openDetail(this, it) }
        tvAdapter = GridAdapter { UiNav.openDetail(this, it) }
        searchAdapter = GridAdapter { UiNav.openDetail(this, it) }
        fun attach(rv: RecyclerView, adapter: GridAdapter) {
            rv.layoutManager = GridLayoutManager(this, 3)
            rv.adapter = adapter
        }
        attach(moviesGrid, moviesAdapter); attach(tvGrid, tvAdapter); attach(searchGrid, searchAdapter)
    }

    private fun refreshAll() {
        updateServiceChip()
        loadHome()
        moviesAdapter.submit(emptyList()); tvAdapter.submit(emptyList())
        if (currentTab == Tab.MOVIES) loadMovies()
        if (currentTab == Tab.TV) loadTv()
        if (currentTab == Tab.SEARCH) runSearch(findViewById<EditText>(R.id.search_input).text?.toString().orEmpty())
        if (currentTab == Tab.DISCOVER) renderDiscover()
    }

    // ---------------- HOME ----------------
    private fun loadHome() {
        homeLoading.visibility = View.VISIBLE
        homeError.visibility = View.GONE
        homeRetry.visibility = View.GONE
        homeRows.removeAllViews()
        val svc = service()
        val providerIds = svc.providerIds

        // Hero: trending movie on service (or popular for All service = highest rated)
        val heroSort = if (isAll()) "vote_average.desc" else "popularity.desc"
        val onMovies: (Result<PagedResult<MediaSummary>>) -> Unit = { res ->
            homeLoading.visibility = View.GONE
            res.onSuccess { page ->
                val items = dedupe(page.results.filter { !it.backdropPath.isNullOrBlank() || !it.posterPath.isNullOrBlank() })
                val hero = items.firstOrNull()
                if (hero != null) bindHero(hero, svc.name) else bindHero(null, svc.name)
                if (items.isEmpty()) {
                    showHomeError("No titles found for ${svc.name}. Try another service.") { loadHome() }
                    return@onSuccess
                }
                val title = if (isAll()) "Top rated movies" else "Trending on ${svc.name}"
                val subtitle = if (isAll()) "Highly rated picks from US, UK & India" else "Popular movies people are watching now"
                addRow(title, subtitle, items.take(12))
                loadHomeMoreRows(svc.name)
            }.onFailure {
                showHomeError(friendlyError(it)) { loadHome() }
            }
        }
        if (isAll()) TmdbApi.discoverMoviesMulti(allCountries(), providerIds, heroSort, 1, cb = onMovies)
        else TmdbApi.discoverMovies(country(), providerIds, heroSort, 1, cb = onMovies)
    }

    private fun bindHero(item: MediaSummary?, serviceName: String) {
        val hero = findViewById<View>(R.id.hero_container)
        val title = findViewById<TextView>(R.id.hero_title)
        val meta = findViewById<TextView>(R.id.hero_meta)
        val overview = findViewById<TextView>(R.id.hero_overview)
        val rating = findViewById<TextView>(R.id.hero_rating)
        val serviceTv = findViewById<TextView>(R.id.hero_service)
        val dot = findViewById<TextView>(R.id.hero_dot)
        val play = findViewById<View>(R.id.hero_play)
        val more = findViewById<View>(R.id.hero_more)
        val img = findViewById<ImageView>(R.id.hero_image)
        if (item == null) {
            hero.visibility = View.GONE; return
        }
        hero.visibility = View.VISIBLE
        ImageLoader.loadInto(img, item.backdropPath.tmdbImg("w780") ?: item.posterPath.tmdbImg("w500"))
        title.text = item.title
        meta.text = listOf(item.year, "Movie").filter { it.isNotBlank() }.joinToString(" • ")
        overview.text = item.overview
        serviceTv.text = serviceName
        if (item.rating > 0.0) { rating.text = "★ ${String.format("%.1f", item.rating)}"; rating.visibility = View.VISIBLE; dot.visibility = View.VISIBLE }
        else { rating.visibility = View.GONE; dot.visibility = View.GONE }
        play.setOnClickListener { UiNav.openPlayer(this, item.id, item.mediaType, item.title, item.posterPath, item.year) }
        more.setOnClickListener { UiNav.openDetail(this, item) }
        hero.setOnClickListener { UiNav.openDetail(this, item) }
    }

    private fun loadHomeMoreRows(serviceName: String) {
        val providerIds = service().providerIds
        fun movies(sort: String, title: String, subtitle: String, extra: Map<String, String> = emptyMap()) {
            val cb: (Result<PagedResult<MediaSummary>>) -> Unit = { res ->
                res.onSuccess { addRow(title, subtitle, dedupe(it.results).take(12)) }
            }
            if (isAll()) TmdbApi.discoverMoviesMulti(allCountries(), providerIds, sort, 1, extra = extra, cb = cb)
            else TmdbApi.discoverMovies(country(), providerIds, sort, 1, extra = extra, cb = cb)
        }
        fun tv(sort: String, title: String, subtitle: String, extra: Map<String, String> = emptyMap()) {
            val cb: (Result<PagedResult<MediaSummary>>) -> Unit = { res ->
                res.onSuccess { addRow(title, subtitle, dedupe(it.results).take(12)) }
            }
            if (isAll()) TmdbApi.discoverTvMulti(allCountries(), providerIds, sort, 1, extra = extra, cb = cb)
            else TmdbApi.discoverTv(country(), providerIds, sort, 1, extra = extra, cb = cb)
        }
        val sourceLabel = if (isAll()) "US, UK & India" else serviceName
        tv("popularity.desc", "Popular TV Shows", "Series popular in $sourceLabel")
        movies("primary_release_date.desc", "Latest Movies", "Recently released in $sourceLabel")
        if (isAll()) {
            movies("vote_average.desc", "Top Rated TV & Film Picks", "Critically liked in $sourceLabel", mapOf("vote_count.gte" to "500"))
            tv("vote_average.desc", "Top Rated TV Shows", "Highly rated series in $sourceLabel", mapOf("vote_count.gte" to "200"))
        } else {
            movies("vote_average.desc", "Top Rated Movies", "Highly rated on $serviceName")
        }
        tv("first_air_date.desc", "Latest TV Shows", "Recently aired in $sourceLabel")
    }

    private fun dedupe(items: List<MediaSummary>): List<MediaSummary> {
        val seen = LinkedHashSet<String>()
        return items.filter { seen.add("${it.mediaType}:${it.id}") }
    }

    private fun addRow(title: String, subtitle: String, items: List<MediaSummary>) {
        if (items.isEmpty()) return
        val row = LayoutInflater.from(this).inflate(R.layout.view_home_row, homeRows, false)
        row.findViewById<TextView>(R.id.row_title).text = title
        row.findViewById<TextView>(R.id.row_subtitle).text = subtitle
        val seeAll = row.findViewById<TextView>(R.id.row_see_all)
        seeAll.setOnClickListener { showSeeAll(title, items) }
        val container = row.findViewById<LinearLayout>(R.id.row_items)
        items.forEach { item -> inflatePosterRow(container, item) { UiNav.openDetail(this, item) } }
        homeRows.addView(row)
    }

    private fun showSeeAll(title: String, items: List<MediaSummary>) {
        // Simple dialog-less inline grid screen using search grid area: switch to a lightweight activity-like view.
        // For simplicity, open a temporary screen via Discover-style full-screen dialog replaced by Grid browse.
        val intent = Intent(this, WatchListActivity::class.java) // not right
        // Instead show in a simple AlertDialog with RecyclerView is bad UX; use a dedicated browse activity.
        val browse = Intent(this, BrowseActivity::class.java)
        BrowseCache.items = items
        browse.putExtra("title", title)
        startActivity(browse)
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }

    private fun showHomeError(msg: String, retry: () -> Unit) {
        homeError.visibility = View.VISIBLE
        homeError.text = msg
        homeRetry.visibility = View.VISIBLE
        homeRetry.setOnClickListener { retry() }
    }

    // ---------------- MOVIES / TV ----------------
    private fun loadMovies() { loadGrid("movie", moviesAdapter, findViewById(R.id.movies_loading), findViewById(R.id.movies_error), findViewById(R.id.movies_retry)) { loadMovies() } }
    private fun loadTv() { loadGrid("tv", tvAdapter, findViewById(R.id.tv_loading), findViewById(R.id.tv_error), findViewById(R.id.tv_retry)) { loadTv() } }

    private fun loadGrid(type: String, adapter: GridAdapter, loading: ProgressBar, error: TextView, retry: TextView, retryFn: () -> Unit) {
        loading.visibility = View.VISIBLE; error.visibility = View.GONE; retry.visibility = View.GONE
        val svc = service()
        val sort = if (isAll()) "vote_average.desc" else "popularity.desc"
        val cb: (Result<PagedResult<MediaSummary>>) -> Unit = { res ->
            loading.visibility = View.GONE
            res.onSuccess {
                val items = dedupe(it.results)
                adapter.submit(items)
                if (items.isEmpty()) { error.visibility = View.VISIBLE; error.text = "No ${if (type=="movie") "movies" else "TV shows"} found for ${svc.name}." }
            }.onFailure { error.visibility = View.VISIBLE; error.text = friendlyError(it); retry.visibility = View.VISIBLE; retry.setOnClickListener { retryFn() } }
        }
        if (type == "movie") {
            if (isAll()) TmdbApi.discoverMoviesMulti(allCountries(), svc.providerIds, sort, 1, cb = cb)
            else TmdbApi.discoverMovies(country(), svc.providerIds, sort, 1, cb = cb)
        } else {
            if (isAll()) TmdbApi.discoverTvMulti(allCountries(), svc.providerIds, sort, 1, cb = cb)
            else TmdbApi.discoverTv(country(), svc.providerIds, sort, 1, cb = cb)
        }
    }

    // ---------------- SEARCH ----------------
    private fun setupSearch() {
        val input = findViewById<EditText>(R.id.search_input)
        val scopeAll = findViewById<TextView>(R.id.search_scope_all)
        val scopeService = findViewById<TextView>(R.id.search_scope_service)
        fun updateScopeUi() {
            scopeAll.setBackgroundResource(if (!searchScopeService) R.drawable.btn_accent_rounded else R.drawable.chip_bg)
            scopeAll.setTextColor(getColor(if (!searchScopeService) android.R.color.black else R.color.text_primary))
            scopeService.setBackgroundResource(if (searchScopeService) R.drawable.btn_accent_rounded else R.drawable.chip_bg)
            scopeService.setTextColor(getColor(if (searchScopeService) android.R.color.black else R.color.text_primary))
        }
        scopeAll.setOnClickListener { searchScopeService = false; updateScopeUi(); runSearch(input.text?.toString().orEmpty()) }
        scopeService.setOnClickListener { searchScopeService = true; updateScopeUi(); runSearch(input.text?.toString().orEmpty()) }
        updateScopeUi()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                searchRunnable?.let { handler.removeCallbacks(it) }
                val q = s?.toString().orEmpty()
                val r = Runnable { runSearch(q) }
                searchRunnable = r
                handler.postDelayed(r, 400)
            }
        })
    }

    private fun runSearch(query: String) {
        val q = query.trim()
        val loading = findViewById<ProgressBar>(R.id.search_loading)
        val msg = findViewById<TextView>(R.id.search_message)
        val retry = findViewById<TextView>(R.id.search_retry)
        retry.visibility = View.GONE
        if (q.length < 2) {
            loading.visibility = View.GONE
            msg.visibility = View.VISIBLE
            msg.text = getString(R.string.search_prompt)
            searchAdapter.submit(emptyList())
            return
        }
        loading.visibility = View.VISIBLE; msg.visibility = View.GONE
        TmdbApi.searchMulti(q, 1) { res ->
            loading.visibility = View.GONE
            res.onSuccess { page ->
                var items = page.results
                if (searchScopeService && service().providerIds.isNotEmpty()) {
                    // filter by checking local heuristic: we don't have provider info per result; do best-effort by querying discover? keep simple: show all and note.
                    // Better: keep results but also do provider checks async is expensive. We'll filter client-side by availability endpoint per result would be heavy.
                    // Pragmatic: when scope=service selected, restrict via discover-style search by using discover with query not supported; fallback to showing all results with subtitle.
                    // For correctness to spec: perform filter by checking watch/providers for first N results.
                    filterByService(items) { filtered ->
                        searchAdapter.submit(filtered)
                        msg.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
                        msg.text = if (filtered.isEmpty()) "No results on ${service().name}." else ""
                    }
                } else {
                    searchAdapter.submit(items)
                    msg.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
                    msg.text = if (items.isEmpty()) getString(R.string.no_results) else ""
                    AppPrefs.addRecentSearch(this, q)
                }
            }.onFailure {
                msg.visibility = View.VISIBLE; msg.text = friendlyError(it)
                retry.visibility = View.VISIBLE; retry.setOnClickListener { runSearch(q) }
                searchAdapter.submit(emptyList())
            }
        }
    }

    private fun filterByService(items: List<MediaSummary>, cb: (List<MediaSummary>) -> Unit) {
        val svcIds = service().providerIds.toSet()
        if (svcIds.isEmpty()) { cb(items); return }
        val out = mutableListOf<MediaSummary>()
        var pending = minOf(items.size, 20)
        if (pending == 0) { cb(emptyList()); return }
        for (item in items.take(20)) {
            TmdbApi.watchProviders(item.mediaType, item.id, country()) { res ->
                val providers = res.getOrNull().orEmpty()
                val match = providers.any { svcIds.contains(it.providerId) }
                synchronized(out) { if (match) out.add(item); pending--; if (pending == 0) cb(items.filter { cand -> out.any { it.id == cand.id && it.mediaType == cand.mediaType } }) }
            }
        }
    }

    // ---------------- DISCOVER / SERVICE ----------------
    private fun setupDiscover() { renderDiscover() }

    private fun renderDiscover() {
        val list = findViewById<LinearLayout>(R.id.service_list)
        list.removeAllViews()
        val selected = service().key
        for (svc in Services.INDIA) {
            val row = LayoutInflater.from(this).inflate(android.R.layout.simple_list_item_1, list, false) as TextView
            row.text = if (svc.key == selected) "✓  ${svc.name}" else "    ${svc.name}"
            row.setTextColor(getColor(if (svc.key == selected) R.color.accent else R.color.text_primary))
            row.textSize = 16f
            row.minHeight = dp(this, 52)
            row.gravity = android.view.Gravity.CENTER_VERTICAL
            row.setPadding(dp(this, 8), dp(this, 8), dp(this, 8), dp(this, 8))
            row.setOnClickListener {
                AppPrefs.setService(this, svc.key)
                updateServiceChip()
                renderDiscover()
                refreshAll()
                showTab(Tab.HOME)
            }
            list.addView(row)
            val div = View(this)
            div.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
            div.setBackgroundColor(getColor(R.color.border))
            list.addView(div)
        }
    }

    private fun showServicePicker() {
        val names = Services.INDIA.map { it.name }.toTypedArray()
        val current = Services.INDIA.indexOfFirst { it.key == service().key }.coerceAtLeast(0)
        AlertDialog.Builder(this).setTitle(R.string.select_service)
            .setSingleChoiceItems(names, current) { d, which ->
                AppPrefs.setService(this, Services.INDIA[which].key)
                d.dismiss()
                updateServiceChip()
                refreshAll()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun friendlyError(e: Throwable): String {
        val msg = e.message ?: ""
        return when {
            msg.contains("Unable to resolve host", true) || msg.contains("timeout", true) || msg.contains("failed to connect", true) -> getString(R.string.offline)
            else -> getString(R.string.error_generic)
        }
    }
}

class GridAdapter(private val onClick: (MediaSummary) -> Unit) : RecyclerView.Adapter<GridVH>() {
    private val items = mutableListOf<MediaSummary>()
    fun submit(list: List<MediaSummary>) { items.clear(); items.addAll(list); notifyDataSetChanged() }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GridVH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_poster_grid, parent, false)
        return GridVH(v)
    }
    override fun getItemCount() = items.size
    override fun onBindViewHolder(holder: GridVH, position: Int) = holder.bind(items[position], onClick)
}

class GridVH(view: View) : RecyclerView.ViewHolder(view) {
    private val img: ImageView = view.findViewById(R.id.poster_image)
    private val title: TextView = view.findViewById(R.id.poster_title)
    private val meta: TextView = view.findViewById(R.id.poster_meta)
    private val rating: TextView = view.findViewById(R.id.poster_rating)
    fun bind(item: MediaSummary, onClick: (MediaSummary) -> Unit) {
        ImageLoader.loadInto(img, item.posterPath.tmdbImg("w342"))
        title.text = item.title
        meta.text = listOf(item.year, if (item.mediaType == "tv") "TV" else "Movie").filter { it.isNotBlank() }.joinToString(" • ")
        if (item.rating > 0.0) { rating.visibility = View.VISIBLE; rating.text = "★ ${String.format("%.1f", item.rating)}" } else rating.visibility = View.GONE
        itemView.setOnClickListener { onClick(item) }
    }
}

object BrowseCache { var items: List<MediaSummary> = emptyList() }
