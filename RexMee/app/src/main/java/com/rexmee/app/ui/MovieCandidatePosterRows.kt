package com.rexmee.app.ui

import com.rexmee.app.core.MetadataCapabilityHost

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import com.rexmee.app.core.DiscoveryCatalog
import com.rexmee.app.core.DiscoveryTitle
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.storage.DefaultMovieTitle
import org.json.JSONObject
import java.net.URL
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
    private val titlesExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var closed = false
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    fun dispose() {
        closed = true
        posterExecutor.shutdownNow()
        titlesExecutor.shutdownNow()
    }

    fun addRow(host: LinearLayout, movie: DiscoveryTitle, yearHint: Int,
               valid: () -> Boolean, onClick: (() -> Unit)? = null,
               sourcePath: String? = null,
               posterToken: String? = null,
               initialNamingTitle: String? = null,
               initialNamingLocale: String = "original",
               onNamingSelected: ((MovieTitleChoice) -> Unit)? = null,
               matchingSummary: String? = null,
               autoSelectNamingLocale: String? = null,
               onNamingLoading: (Boolean) -> Unit = {},
               selectionChecked: Boolean? = null) {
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
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = dp(10).toFloat()
            }
            clipToOutline = true
        }
        val posterParams = if (onNamingSelected != null)
            LinearLayout.LayoutParams(dp(84), dp(126))
        else LinearLayout.LayoutParams(dp(62), dp(92))
        line.addView(poster, posterParams)
        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        labels.addView(ui.text(movie.title, 14f, true))
        if (onNamingSelected == null) {
            labels.addView(ui.caption("原名：" +
                movie.originalTitle.trim().ifBlank { movie.title }))
        } else {
            val nameRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(ui.caption("片名："))
            val currentTitle = ui.caption(initialNamingTitle ?: movie.originalTitle.ifBlank {
                movie.title
            }).apply {
                setTextColor(RexMeeDialogs.palette(activity).accent)
                isClickable = true
                isFocusable = true
            }
            var locale = initialNamingLocale
            var cached: List<MovieTitleChoice>? = null
            var fetching = false
            fun rowValid() = !closed && valid() && line.parent === host
            fun select(choice: MovieTitleChoice) {
                if (!rowValid()) return
                currentTitle.text = choice.title
                locale = choice.key
                onNamingSelected(choice)
            }
            fun requestTitles(automatic: Boolean) {
                if (fetching || closed || !valid()) return
                val token = posterToken
                if (token.isNullOrBlank()) {
                    if (!automatic) Toast.makeText(activity, "TMDB 未配置", Toast.LENGTH_SHORT).show()
                    return
                }
                fetching = true
                if (automatic) {
                    currentTitle.contentDescription = "正在读取片名"
                    currentTitle.isEnabled = false
                    onNamingLoading(true)
                }
                try {
                    titlesExecutor.execute {
                        val list = try {
                            MetadataCapabilityHost.movieTitles(movie.id,
                                movie.originalTitle.ifBlank { movie.title }, token)
                        } catch (_: Exception) { null }
                        activity.runOnUiThread {
                            fetching = false
                            if (rowValid()) {
                                if (!list.isNullOrEmpty()) {
                                    cached = list
                                    if (automatic) {
                                        DefaultMovieTitle.preferred(list, requireNotNull(autoSelectNamingLocale))
                                            ?.let(::select)
                                    } else RexMeeDialogs.titleOptions(activity, list, locale, ::select)
                                } else if (!automatic) Toast.makeText(activity,
                                    "片名读取失败", Toast.LENGTH_SHORT).show()
                                if (automatic) {
                                    currentTitle.contentDescription = null
                                    currentTitle.isEnabled = true
                                    onNamingLoading(false)
                                }
                            }
                        }
                    }
                } catch (_: java.util.concurrent.RejectedExecutionException) {
                    fetching = false
                    if (automatic) {
                        currentTitle.contentDescription = null
                        currentTitle.isEnabled = true
                        onNamingLoading(false)
                    }
                }
            }
            currentTitle.setOnClickListener {
                if (!rowValid() || fetching) return@setOnClickListener
                val available = cached
                if (available != null)
                    RexMeeDialogs.titleOptions(activity, available, locale, ::select)
                else requestTitles(automatic = false)
            }
            if (autoSelectNamingLocale != null) requestTitles(automatic = true)
            nameRow.addView(currentTitle, LinearLayout.LayoutParams(0, -2, 1f))
            labels.addView(nameRow)
        }
        if (onNamingSelected != null) {
            labels.addView(ui.caption("年份：" + movie.year +
                if (movie.year != yearHint.toString()) " · 年份不同，需核实" else ""))
            labels.addView(ui.caption("TMDB ID：" + movie.id))
            if (!matchingSummary.isNullOrBlank())
                labels.addView(ui.caption(matchingSummary))
        } else {
            labels.addView(ui.caption("年份：" + movie.year + " · TMDB #" + movie.id +
                if (movie.year != yearHint.toString()) " · 年份不同，需核实" else ""))
        }
        if (!sourcePath.isNullOrBlank()) {
            labels.addView(ui.caption("文件：" + sourcePath).apply { maxLines = 4 })
        }
        line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        if (selectionChecked != null) line.addSelectionIndicator(ui.rowPalette(), selectionChecked)
        if (onClick != null) line.setOnClickListener {
            if (!closed && valid()) onClick()
        }
        line.colorKey("tmdb:" + movie.id)
        host.addView(line, ui.groupRow(line, 0, 1, role = GroupRole.CHOICE).apply {
            if (host.childCount > 0) topMargin = dp(12)
        })
        loadPoster(movie, poster, valid, posterToken)
    }

    /**
     * Previously human-bound IDs may not have a cached poster path. Fetch only
     * their image metadata by exact TMDB ID, never use it to change the binding.
     */
    private fun lookupPosterById(id: Int, token: String): URL? {
        if (id <= 0 || token.isBlank() || token.length > 4096 ||
            token.any { it == '\r' || it == '\n' }) return null
        val endpoint = URL("https://api.themoviedb.org/3/movie/" +
            id + "?language=zh-CN")
        if (endpoint.protocol != "https" ||
            endpoint.host != "api.themoviedb.org") return null
        var connection: HttpsURLConnection? = null
        return try {
            connection = (endpoint.openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 9000
                readTimeout = 9000
                useCaches = false
                setRequestProperty("Authorization", "Bearer " + token)
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode != 200) return null
            val body = connection.inputStream.use { stream ->
                val bytes = ByteArrayOutputStream()
                val data = ByteArray(4096)
                while (true) {
                    val n = stream.read(data)
                    if (n < 0) break
                    if (bytes.size() + n > 128 * 1024) return null
                    bytes.write(data, 0, n)
                }
                bytes.toString("UTF-8")
            }
            val json = JSONObject(body)
            if (json.optInt("id") != id) return null
            DiscoveryCatalog.posterUrl(json.optString("poster_path"))
        } catch (_: Exception) { null }
        finally { connection?.disconnect() }
    }

    private fun loadPoster(movie: DiscoveryTitle, target: ImageView,
                           valid: () -> Boolean, posterToken: String?) {
        if (DiscoveryCatalog.posterUrl(movie.posterPath) == null &&
            (posterToken.isNullOrBlank() || movie.id <= 0)) return
        try {
            posterExecutor.execute {
                val url = DiscoveryCatalog.posterUrl(movie.posterPath)
                    ?: lookupPosterById(movie.id, posterToken ?: return@execute)
                    ?: return@execute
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
