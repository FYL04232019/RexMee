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
import com.rexmee.app.core.MediaAutoItem
import com.rexmee.app.core.MovieTitleChoice
import com.rexmee.app.storage.DefaultMovieTitle
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal fun MediaAutoItem.cardTitle() = candidate ?: DiscoveryTitle(tmdbId,title,originalTitle,"",
    year.toString(),null,(selectedPosterUrl ?: scrape?.posterUrl)?.substringAfterLast('/')?.let { "/$it" },"movie")

internal data class CandidateCard(
    val movie: DiscoveryTitle, val yearHint: Int, val namingTitle: String, val namingLocale: String,
    val titles: List<MovieTitleChoice>?, val matchingSummary: String?, val selected: Boolean?
)

/**
 * Same native TMDB poster/identity row for manual matching and automatic
 * batch approval. A failed poster GET never changes the selected identity.
 */
internal class MovieCandidatePosterRows(
    private val activity: Activity,
    private val ui: HubWidgets
) {
    private val posterExecutor = Executors.newFixedThreadPool(2)
    private var titleCache = mutableMapOf<Int,List<MovieTitleChoice>>()
    fun beginReview() { titleCache = mutableMapOf() }

    private val titlesExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var closed = false
    private fun dp(value: Int) = activity.rexDp(value.toFloat()).toInt()

    fun dispose() {
        closed = true
        posterExecutor.shutdownNow()
        titlesExecutor.shutdownNow()
    }

    fun result(host: LinearLayout, movie: DiscoveryTitle, details: LinearLayout, status: String, namingTitle: String = movie.title,
               enter: (() -> Unit)? = null) {
        host.tag = "organize_result_work"
        details.tag = "organize_result_details"
        val controls = ReviewCardControls(details,onSelect={},enabled=false,result=true,enter=enter)
        addRow(host,movie,0,{ !activity.isFinishing && !activity.isDestroyed && host.isAttachedToWindow },
            initialNamingTitle=namingTitle,matchingSummary=status,controls=controls)
        if (enter == null) ui.addSection(host,details)
    }

    fun confirmed(host: LinearLayout, item: MediaAutoItem, valid: () -> Boolean,
                  token: String? = null, summary: String? = null,
                  controls: ReviewCardControls? = null,
                  change: ((MovieTitleChoice) -> Unit)? = null) {
        val movie = item.candidate ?: DiscoveryTitle(item.tmdbId,item.scrape?.title ?: item.title,
            item.originalTitle,"",item.year.toString(),null,
            item.scrape?.posterUrl?.substringAfterLast('/')?.let { "/$it" },"movie")
        addRow(host,movie,item.year,valid,posterToken=token,initialNamingTitle=item.title,
            initialNamingLocale=item.selectedLocale,onNamingSelected=change,matchingSummary=summary,
            selectionChecked=true,controls=controls)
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
               selectionChecked: Boolean? = null,
               titles: List<MovieTitleChoice>? = null,
               controls: ReviewCardControls? = null) {
        val card = CandidateCard(movie, yearHint, initialNamingTitle ?: movie.originalTitle.ifBlank { movie.title },
            initialNamingLocale, titles, matchingSummary, selectionChecked)
        render(host,card,valid,onClick,sourcePath,posterToken.takeIf { movie.mediaType == "movie" },
            onNamingSelected,autoSelectNamingLocale,onNamingLoading,controls)
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun render(host: LinearLayout, card: CandidateCard, valid: () -> Boolean,
                       onClick: (() -> Unit)?, sourcePath: String?, posterToken: String?,
                       onNamingSelected: ((MovieTitleChoice) -> Unit)?, autoSelectNamingLocale: String?,
                       onNamingLoading: (Boolean) -> Unit, controls: ReviewCardControls?) {
        val (movie, yearHint, namingTitle, namingLocale, titles, matchingSummary, selectionChecked) = card
        if (closed) return
        val line = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            applyCardGeometry()
            isClickable = onClick != null || controls?.enabled == true
            isFocusable = isClickable
        }
        controls?.bindLeading(line,ui.rowPalette())
        val poster = RexMeeArtworkView(activity).apply {
            setImageResource(com.rexmee.app.R.drawable.ms_image)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "TMDB 海报：" + movie.title

        }
        controls?.onPoster?.let { action ->
            poster.isClickable = true
            poster.isFocusable = true
            poster.contentDescription = "选择海报与背景图：" + movie.title
            poster.setOnClickListener { if (!closed && valid()) action() }
        }
        val posterParams = LinearLayout.LayoutParams(dp(84), dp(126))
        line.addView(poster, posterParams)
        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        labels.addView(ui.text(movie.title, 14f, true))
        val nameRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        nameRow.addView(ui.caption("片名："))
        val currentTitle = ui.caption(namingTitle)
        val canChoose = !titles.isNullOrEmpty() || (movie.mediaType == "movie" && !posterToken.isNullOrBlank())
        if (onNamingSelected != null && canChoose) {
            currentTitle.apply {
                setTextColor(RexMeeDialogs.palette(activity).accent)
                PageTextRoles.markBareBlueAction(this)
                isClickable = true
                isFocusable = true
            }
            var locale = namingLocale
            val task = titleCache
            var cached = titles?.takeIf { it.isNotEmpty() }
            var fetching = false
            fun rowValid() = !closed && valid() && line.parent === host
            fun select(choice: MovieTitleChoice) {
                if (!rowValid()) return
                currentTitle.text = choice.title
                locale = choice.key
                onNamingSelected(choice)
            }
            fun finishAutomatic() {
                currentTitle.contentDescription = null
                currentTitle.isEnabled = true
                onNamingLoading(false)
            }
            fun requestTitles(automatic: Boolean) {
                if (fetching || closed || !valid() || movie.mediaType != "movie") {
                    if (automatic) finishAutomatic()
                    return
                }
                val token = posterToken
                if (token.isNullOrBlank()) {
                    if (!automatic) Toast.makeText(activity, "TMDB 未配置", Toast.LENGTH_SHORT).show()
                    else finishAutomatic()
                    return
                }
                fetching = true
                try {
                    titlesExecutor.execute {
                        val list = try {
                            task.getOrPut(movie.id) {
                                MetadataCapabilityHost.movieTitles(movie.id,
                                    movie.originalTitle.ifBlank { movie.title }, token)
                            }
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
                            }
                            if (automatic) finishAutomatic()
                        }
                    }
                } catch (_: java.util.concurrent.RejectedExecutionException) {
                    fetching = false
                    if (automatic) finishAutomatic()
                }
            }
            currentTitle.setOnClickListener {
                if (!rowValid() || fetching || !currentTitle.isEnabled) return@setOnClickListener
                val available = cached
                if (available != null)
                    RexMeeDialogs.titleOptions(activity, available, locale, ::select)
                else requestTitles(automatic = false)
            }
            if (titles == null && autoSelectNamingLocale != null) {
                // Mark pending before the review can confirm. The main-loop
                // dispatch runs after the dialog/row is assembled, even for an
                // unattached review controller.
                currentTitle.contentDescription = "正在读取片名"
                currentTitle.isEnabled = false
                onNamingLoading(true)
                android.os.Handler(android.os.Looper.getMainLooper()).post { requestTitles(automatic = true) }
            }
        }
        nameRow.addView(currentTitle, LinearLayout.LayoutParams(0, -2, 1f))
        labels.addView(nameRow)
        if (movie.year.isNotBlank()) labels.addView(ui.caption("年份：" + movie.year +
            if (yearHint > 0 && movie.year != yearHint.toString()) " · 年份不同，需核实" else ""))
        if (movie.id > 0) labels.addView(ui.caption("TMDB ID：" + movie.id))
        if (!matchingSummary.isNullOrBlank()) labels.addView(ui.caption(matchingSummary))
        if (!sourcePath.isNullOrBlank()) {
            labels.addView(ui.caption("文件：" + sourcePath).apply { maxLines = 4 })
        }
        line.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        if (controls != null) {
            controls.bindTrailing(line,ui.rowPalette().text)
            controls.refresh(if (selectionChecked == true) ReviewChoice.ALL else ReviewChoice.NONE)
            if (controls.enabled) line.setOnClickListener {
                if (!closed && valid() && line.parent === host) controls.onSelect()
            }
        } else if (selectionChecked != null) line.addSelectionIndicator(ui.rowPalette(), selectionChecked)
        if (onClick != null && controls == null) line.setOnClickListener {
            if (!closed && valid() && line.parent === host) onClick()
        }
        line.colorKey("tmdb:" + movie.mediaType + ":" + movie.id)
        host.addView(line, ui.groupRow(line, 0, 1, current = selectionChecked == true, role = GroupRole.CHOICE).apply {
            if (host.childCount > 0) topMargin = dp(12)
        })
        if (currentTitle.isClickable) {
            // Only the interactive name line must end before the independent
            // arrow hit region. Other metadata keeps the full column width.
            val arrow = line.getChildAt(line.childCount-1) as? OpticalFoldIndicator
            val reserved = if (arrow == null) 0 else CardGeometry.px(activity,48)
            val tail = line.paddingRight + (labels.layoutParams as LinearLayout.LayoutParams).rightMargin +
                (arrow?.layoutParams?.width ?: 0)
            (nameRow.layoutParams as LinearLayout.LayoutParams).rightMargin = (reserved-tail).coerceAtLeast(0)
            currentTitle.expandIndependentTouch(line,reserved)
        }
        loadPoster(movie, poster, valid)
    }

    private fun loadPoster(movie: DiscoveryTitle, target: ImageView, valid: () -> Boolean) {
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
