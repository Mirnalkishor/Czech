package com.combinedsdk.kimotv

import android.app.Activity
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BrowseActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_browse)
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finishWithFade() }
        val title = intent.getStringExtra("title") ?: getString(R.string.see_all)
        findViewById<TextView>(R.id.browse_title).text = title
        val grid = findViewById<RecyclerView>(R.id.browse_grid)
        val adapter = GridAdapter { UiNav.openDetail(this, it) }
        grid.layoutManager = GridLayoutManager(this, 3)
        grid.adapter = adapter
        adapter.submit(BrowseCache.items)
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishWithFade() }
}
