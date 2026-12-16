package com.combinedsdk.kimotv

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.media3.ui.PlayerView
import com.combinedsdk.CombinedPlayer
import com.combinedsdk.CombinedRequest
import com.combinedsdk.CombinedResult
import com.combinedsdk.CombinedSource

class PlayerActivity : Activity() {

    private var tmdbId: Int = 0
    private var type: String = "movie"
    private var titleText: String = ""
    private var poster: String = ""
    private var year: String = ""
    private var season = 1
    private var episode = 1
    private var result: CombinedResult? = null
    private var current: CombinedSource? = null
    private lateinit var player: CombinedPlayer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        tmdbId = intent.getIntExtra("tmdb_id", 0)
        type = intent.getStringExtra("type") ?: "movie"
        titleText = intent.getStringExtra("title") ?: ""
        poster = intent.getStringExtra("poster") ?: ""
        year = intent.getStringExtra("year") ?: ""
        season = intent.getIntExtra("season", 1)
        episode = intent.getIntExtra("episode", 1)

        findViewById<TextView>(R.id.player_title).text =
            if (type == "tv") "$titleText S$season:E$episode" else titleText

        player = CombinedPlayer(this)
        player.attach(findViewById<PlayerView>(R.id.player_view))
        player.onFatalError = { runOnUiThread { showError(it.message ?: getString(R.string.error_generic)) } }

        findViewById<Button>(R.id.btn_server).setOnClickListener { showServerChooser() }
        findViewById<Button>(R.id.btn_audio).setOnClickListener {
            val langs = current?.audioTracks?.mapNotNull { it.language }?.distinct().orEmpty()
            if (langs.isEmpty()) toast("Single audio track") else showChooser("Audio", langs) { lang ->
                player.selectAudio(lang); toast("Audio: $lang")
            }
        }
        findViewById<Button>(R.id.btn_subs).setOnClickListener {
            val langs = (current?.subtitleTracks?.mapNotNull { it.language } ?: emptyList()) +
                (result?.subtitles?.mapNotNull { it.language } ?: emptyList())
            val opts = (listOf("Off") + langs.distinct())
            showChooser("Subtitles", opts) { choice ->
                val lang = if (choice == "Off") null else choice
                player.selectSubtitle(lang)
            }
        }
        findViewById<Button>(R.id.btn_player_retry).setOnClickListener { load() }
        findViewById<View>(R.id.btn_player_back).setOnClickListener { finish() }

        load()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun load() {
        if (BuildConfig.COMBINED_SECRET.isBlank()) {
            showError("Playback is not configured (missing combinedSecret). Rebuild with -PcombinedSecret=<secret>.")
            return
        }
        findViewById<View>(R.id.player_loading).visibility = View.VISIBLE
        findViewById<View>(R.id.player_error).visibility = View.GONE
        findViewById<TextView>(R.id.player_status).text = "Finding best source…"
        KimoSdk.sdk.fetchCombined(
            CombinedRequest(type = type, id = tmdbId.toString(), season = season, episode = episode, verify = true, expand = true)
        ) { res ->
            res.onSuccess { data ->
                runOnUiThread {
                    result = data
                    val best = data.best
                    if (best == null) showError("No playable source found for this title.") else {
                        findViewById<View>(R.id.player_loading).visibility = View.GONE
                        playSource(best)
                    }
                }
            }.onFailure { e -> runOnUiThread { showError(friendlyError(e)) } }
        }
    }

    private fun playSource(source: CombinedSource) {
        current = source
        player.play(source, result?.sources ?: listOf(source))
        findViewById<TextView>(R.id.player_status).text =
            "${source.provider} • ${source.label ?: source.kind} ${source.quality ?: ""}".trim()
    }

    private fun showError(message: String) {
        findViewById<View>(R.id.player_loading).visibility = View.GONE
        findViewById<View>(R.id.player_error).visibility = View.VISIBLE
        findViewById<TextView>(R.id.player_error_text).text = message
    }

    private fun friendlyError(e: Throwable): String {
        val msg = e.message ?: ""
        return when {
            msg.contains("Unable to resolve host", true) || msg.contains("timeout", true) || msg.contains("failed to connect", true) -> getString(R.string.offline)
            else -> getString(R.string.error_generic)
        }
    }

    private fun showChooser(title: String, options: List<String>, onPick: (String) -> Unit) {
        if (options.isEmpty()) { toast(getString(R.string.no_results)); return }
        AlertDialog.Builder(this).setTitle(title).setItems(options.toTypedArray()) { d, which ->
            onPick(options[which]); d.dismiss()
        }.show()
    }

    private fun showServerChooser() {
        val data = result ?: return
        val labels = data.sources.map { "${it.provider} • ${it.label ?: it.kind} ${it.quality ?: ""}".trim() }.toTypedArray()
        AlertDialog.Builder(this).setTitle(R.string.server).setItems(labels) { d, which ->
            playSource(data.sources[which]); d.dismiss()
        }.show()
    }

    override fun onPause() {
        super.onPause()
        player.player.pause()
    }

    override fun onDestroy() {
        player.release()
        super.onDestroy()
    }
}
