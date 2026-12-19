package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.MovieTitleChoice

/** App-wide review preference, independent of individual TMDB choices and Discovery. */
internal class DefaultMovieTitle(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("movie_title_preference", Context.MODE_PRIVATE)

    companion object {
        val languages = linkedMapOf(
            "zh-CN" to "简体中文",
            "original" to "原名",
            "en" to "英文",
            "zh-TW" to "繁体中文（台湾）",
            "zh-HK" to "繁体中文（香港）"
        )
        fun preferred(choices: List<MovieTitleChoice>, key: String): MovieTitleChoice? =
            choices.singleOrNull { it.key == key }
    }

    fun key(): String = prefs.getString("default_language", "zh-CN")
        ?.takeIf { it in languages } ?: "zh-CN"

    fun set(key: String) {
        require(key in languages)
        prefs.edit().putString("default_language", key).apply()
    }
}
