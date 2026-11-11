package com.rexmee.app.core.extensions

import org.json.JSONObject

/**
 * TMDB plugin ABI v1: declarative, signed capability routing.
 * The plugin selects the supported host service and claims named operations.
 * Its JSON NEVER supplies URLs, HTTP headers, arbitrary scripts or credentials.
 */
internal data class MetadataPluginRules(val locale: String)

internal object MetadataPluginPolicy {
    const val PLUGIN_ID = "org.rexmee.tmdb"
    const val BUNDLED_SHA256 = "90658af4af0f5b4e5fbf6202194e3d71e8560aa023c6107fc116d0bcf1323b8d"
    val entries: Map<String, String> = mapOf(
        "metadata.catalog.discover" to "discover",
        "metadata.movie.search" to "searchMovie",
        "metadata.movie.detail" to "movieDetail",
        "metadata.movie.titles" to "movieTitles",
        "metadata.movie.images" to "movieImages",
        "metadata.image.download" to "downloadImage"
    )

    fun parse(manifest: ExtensionManifest, json: String): MetadataPluginRules {
        require(manifest.id == PLUGIN_ID &&
            manifest.runtimeType == "declarative" &&
            manifest.rulesPath == "rules/tmdb.json") { "非 TMDB 元数据插件" }
        require(manifest.permissions.networkDomains.isEmpty() &&
            !manifest.permissions.mediaBytes && !manifest.permissions.cloudWrite) {
            "TMDB 插件仅能由宿主代执行只读接口"
        }
        val declared = manifest.capabilities.associate { capability ->
            require(capability.version == 1) { "TMDB 能力协议版本不支持" }
            capability.id to capability.entry
        }
        require(declared == entries) { "TMDB 插件能力与宿主接口不匹配" }
        require(json.length in 1..4096) { "TMDB 插件规则无效" }
        val root = JSONObject(json)
        require(root.keys().asSequence().toSet() ==
            setOf("schemaVersion", "provider", "locale")) { "TMDB 规则包含未知字段" }
        require(root.getInt("schemaVersion") == 1 &&
            root.getString("provider") == "tmdb-v3") { "TMDB 服务协议不支持" }
        val locale = root.getString("locale")
        // First host ABI deliberately matches previously accepted TMDB presentation.
        require(locale == "zh-CN") { "当前 TMDB 插件语言配置不支持" }
        return MetadataPluginRules(locale)
    }
}
