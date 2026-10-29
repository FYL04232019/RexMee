package com.rexmee.app.storage

import android.content.Context
import com.rexmee.app.core.NavigationConfig
import com.rexmee.app.core.NavigationPolicy

/** UI-only preferences. Does not touch account, AI, website cookie or credential stores. */
class NavigationPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("rexmee_ui_navigation_v1", Context.MODE_PRIVATE)

    fun load(): NavigationConfig = NavigationPolicy.restore(
        prefs.getString("order", null), prefs.getString("visible", null),
        prefs.getString("start", null), prefs.getString("theme", null)
    )

    fun save(config: NavigationConfig) {
        require(config.visible.size >= 3 && config.startTab in config.visible)
        prefs.edit()
            .putString("order", config.order.joinToString(","))
            .putString("visible", config.order.filter { it in config.visible }.joinToString(","))
            .putString("start", config.startTab.toString())
            .putString("theme", config.theme.name)
            .apply()
    }
}
