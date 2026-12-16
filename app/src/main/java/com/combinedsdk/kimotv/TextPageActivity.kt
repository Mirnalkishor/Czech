package com.combinedsdk.kimotv

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class TextPageActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_text_page)
        findViewById<ImageButton>(R.id.btn_back_text).setOnClickListener { finishWithFade() }

        val page = intent.getStringExtra("page") ?: "about"
        val title = findViewById<TextView>(R.id.text_title)
        val body = findViewById<TextView>(R.id.text_body)
        val content = findViewById<LinearLayout>(R.id.text_content)
        val aboutBlock = findViewById<LinearLayout>(R.id.about_block)
        val settingsBlock = findViewById<LinearLayout>(R.id.settings_block)

        when (page) {
            "settings" -> {
                title.text = getString(R.string.settings)
                body.visibility = View.GONE
                aboutBlock.visibility = View.GONE
                settingsBlock.visibility = View.VISIBLE
                findViewById<View>(R.id.row_privacy).setOnClickListener {
                    startActivity(Intent(this, TextPageActivity::class.java).putExtra("page", "privacy"))
                    overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
                }
                findViewById<View>(R.id.row_about).setOnClickListener {
                    startActivity(Intent(this, TextPageActivity::class.java).putExtra("page", "about"))
                    overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
                }
                findViewById<TextView>(R.id.settings_disclaimer).text = getString(R.string.disclaimer_body)
            }
            "privacy" -> {
                title.text = getString(R.string.privacy)
                settingsBlock.visibility = View.GONE
                aboutBlock.visibility = View.GONE
                body.visibility = View.VISIBLE
                body.text = PRIVACY_POLICY.trimIndent()
            }
            else -> {
                title.text = getString(R.string.about)
                settingsBlock.visibility = View.GONE
                body.visibility = View.GONE
                aboutBlock.visibility = View.VISIBLE
                findViewById<TextView>(R.id.about_disclaimer).text = getString(R.string.disclaimer_body)
                findViewById<View>(R.id.tmdb_link).setOnClickListener {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.themoviedb.org/")))
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { finishWithFade() }

    companion object {
        private const val PRIVACY_POLICY = """
Privacy Policy

Last updated: 2026-03-17

kimoTv is designed to help you discover movies and TV shows and see where they are available to watch.

Information we handle
- The app stores your selected service and watchlist locally on your device.
- When you search or browse, the app requests movie and TV information from our data service.
- Playback may connect to third-party streaming sources to play the content you choose.
- The app does not require you to create an account.

Third-party services
- Movie and TV metadata may be provided by TMDB.
- Streaming availability data may be provided by JustWatch via TMDB.
- Trailers may play using YouTube.

Your choices
- You can clear the app's local data by uninstalling the app or clearing app storage from Android settings.

Disclaimer
kimoTv does not own any rights to the titles, images, or videos shown. All content belongs to its respective owners and is provided through third-party services. kimoTv is not affiliated with any streaming service.

Contact
For privacy questions, contact the app publisher through the store listing where you downloaded the app.
"""
    }
}
