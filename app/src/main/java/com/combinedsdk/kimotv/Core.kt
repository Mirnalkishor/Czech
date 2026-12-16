package com.combinedsdk.kimotv

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object ImageLoader {
    private val executor = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    fun loadInto(imageView: ImageView, url: String?) {
        if (url.isNullOrBlank()) { imageView.setImageBitmap(null); imageView.tag = null; return }
        imageView.tag = url
        cache.get(url)?.let { imageView.setImageBitmap(it); imageView.alpha = 1f; return }
        imageView.alpha = 0f
        executor.execute {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("User-Agent", "KimoTvNative/1.0")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                conn.disconnect()
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@execute
                cache.put(url, bmp)
                main.post {
                    if (imageView.tag == url) {
                        imageView.setImageBitmap(bmp)
                        imageView.animate().alpha(1f).setDuration(180).start()
                    }
                }
            } catch (_: Exception) { }
        }
    }
}

fun Activity.finishWithFade() {
    finish()
    @Suppress("DEPRECATION")
    overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
}
