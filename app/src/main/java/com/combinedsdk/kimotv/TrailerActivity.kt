package com.combinedsdk.kimotv

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.TextView

class TrailerActivity : Activity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trailer)
        findViewById<ImageButton>(R.id.btn_back_trailer).setOnClickListener { finishWithFade() }
        val title = intent.getStringExtra("title") ?: "Trailer"
        val key = intent.getStringExtra("youtube_key").orEmpty()
        val query = intent.getStringExtra("query") ?: "$title official trailer"
        findViewById<TextView>(R.id.trailer_title).text = title

        val web = findViewById<WebView>(R.id.trailer_webview)
        val msg = findViewById<TextView>(R.id.trailer_message)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.cacheMode = WebSettings.LOAD_DEFAULT
        web.webChromeClient = WebChromeClient()
        web.webViewClient = WebViewClient()

        if (key.isNotBlank()) {
            // Embed keeps YouTube controls/logo visible (no forced hiding). Plays inside app.
            val html = """
                <html><head><meta name='viewport' content='width=device-width, initial-scale=1'/>
                <style>body{margin:0;background:#000;display:flex;align-items:center;justify-content:center;height:100vh;} iframe{width:100%;height:100%;border:0;}</style></head>
                <body>
                <iframe src="https://www.youtube.com/embed/$key?autoplay=1&playsinline=1&rel=0&modestbranding=0&controls=1"
                  allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen></iframe>
                </body></html>
            """.trimIndent()
            web.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
            msg.visibility = View.GONE
        } else {
            web.visibility = View.GONE
            msg.visibility = View.VISIBLE
            msg.text = getString(R.string.no_trailer)
        }
    }

    override fun onPause() {
        super.onPause()
        findViewById<WebView>(R.id.trailer_webview).onPause()
    }

    override fun onDestroy() {
        val web = findViewById<WebView>(R.id.trailer_webview)
        web.loadUrl("about:blank")
        web.stopLoading()
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishWithFade() }
}
