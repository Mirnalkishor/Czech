package com.combinedsdk.kimotv

import android.app.Activity
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class WatchListActivity : Activity() {
    private lateinit var adapter: GridAdapter
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_watchlist)
        findViewById<ImageButton>(R.id.btn_back_watchlist).setOnClickListener { finishWithFade() }
        val grid = findViewById<RecyclerView>(R.id.watchlist_grid)
        adapter = GridAdapter { UiNav.openDetail(this, it) }
        grid.layoutManager = GridLayoutManager(this, 3)
        grid.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        val items = AppPrefs.watchlist(this)
        adapter.submit(items)
        findViewById<TextView>(R.id.watchlist_empty).visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishWithFade() }
}
