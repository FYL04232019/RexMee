package com.rexmee.app.ui

import android.app.Activity
import android.graphics.BitmapFactory
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import com.rexmee.app.core.DiscoveryCatalog
import com.rexmee.app.core.DiscoveryTitle
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

/**
 * Same native TMDB poster/identity row for manual matching and automatic
 * batch approval. A failed poster GET never changes the selected identity.
 */
internal class MovieCandidatePosterRows(
    private val activity: Activity,
    private val ui: HubWidgets
) {
    private val posterExecutor = Executors.newFixedThreadPool(2)
    @Volatile private var closed = false
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    fun dispose() {
        closed = true
        posterExecutor.shutdownNow()
    }

    fun addRow(host: LinearLayout, movie: DiscoveryTitle, yearHint: Int,
               valid: () -> Boolean, onClick: (() -> Unit)? = null,
               sourcePath: String? = null) {
        if (closed) return
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(7), dp(4), dp(7))
            isClickable = onClick != null
            isFocusable = onClick != null
        }
        val poster = ImageView(activity).apply {
            setImageResource(com.rexmee.app.R.drawable.ms_image)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "TMDB 海报：" + movie.title
        }
        line.addView(poster, LinearLayout.LayoutParams(dp(62), dp(92)))
        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        labels.addView(ui.text(movie.title, 14f, true))
        labels.addView(ui.caption("原名：" +
            movie.originalTitle.trim().ifBlank { movie.title }))
        labels.addView(ui.caption("年份：" + movie.year + " · TMDB #" + movie.id +
            if (movie.year != yearHint.toString()) " · 年份不同，需核实" else ""))
        if (!sourcePath.isNullOrBlank()) {
            labels.addView(ui.caption("文件：" + sourcePath).apply { maxLines = 4 })
        }
        line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        if (onClick != null) line.setOnClickListener {
            if (!closed && valid()) onClick()
        }
        host.addView(line, LinearLayout.LayoutParams(-1, -2))
        host.addView(ui.divider(), LinearLayout.LayoutParams(-1, dp(1)))
        loadPoster(movie, poster, valid)
    }

    private fun loadPoster(movie: DiscoveryTitle, target: ImageView,
                           valid: () -> Boolean) {
        val url = DiscoveryCatalog.posterUrl(movie.posterPath) ?: return
        try {
            posterExecutor.execute {
                var connection: HttpsURLConnection? = null
                try {
                    connection = (url.openConnection() as HttpsURLConnection).apply {
                        requestMethod = "GET"
                        instanceFollowRedirects = false
                        connectTimeout = 9000
                        readTimeout = 9000
                        useCaches = false
                    }
                    if (connection.responseCode != 200) return@execute
                    val bitmap = connection.inputStream.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (true) {
                            val count = stream.read(buffer)
                            if (count < 0) break
                            if (out.size() + count > 1024 * 1024) return@execute
                            out.write(buffer, 0, count)
                        }
                        BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
                    }
                    if (bitmap != null) activity.runOnUiThread {
                        if (!closed && !activity.isDestroyed && !activity.isFinishing &&
                            valid()) target.setImageBitmap(bitmap)
                    }
                } catch (_: Exception) {
                    // Poster availability is visual feedback only, not write authority.
                } finally { connection?.disconnect() }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // A disposed panel cannot schedule more poster work.
        }
    }
}
