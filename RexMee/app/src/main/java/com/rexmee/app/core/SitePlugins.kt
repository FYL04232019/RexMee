package com.rexmee.app.core

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/** M5-01: data-only plugin ABI. No native code or arbitrary JS is loaded from external packages. */
enum class SitePluginCapability {
    OPEN, SEARCH_NAVIGATION, SEARCH_RESULTS, THREAD_INSPECT, QUICK_REPLY, SHARE_EXTRACT
}

data class SitePluginSpec(
    val id: String,
    val name: String,
    val version: String,
    val baseUrl: String,
    val searchUrlTemplate: String?,
    val capabilities: Set<SitePluginCapability>,
    val builtin: Boolean = false,
    val readRules: SiteReadRules? = null,
    val replyRules: SiteReplyRules? = null,
    val searchFormRules: SiteSearchFormRules? = null,
    val tabbedShares: SiteTabbedShares? = null,
    val replacesPluginIds: Set<String> = emptySet()
) {
    init {
        require(id.matches(Regex("[a-z][a-z0-9-]{2,47}"))) { "插件 ID 格式无效" }
        require(name.isNotBlank() && name.length <= 60 && name.none { it.isISOControl() }) { "插件名称无效" }
        require(version.matches(Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"))) { "插件版本无效" }
        val origin = validHttps(baseUrl)
        require(origin.rawQuery == null && origin.rawFragment == null &&
            (origin.rawPath.isNullOrEmpty() || origin.rawPath == "/")) { "插件首页必须是 HTTPS 站点根地址" }
        require(replacesPluginIds.size <= 3 && replacesPluginIds.none { it == id } &&
            replacesPluginIds.all { it.matches(Regex("[a-z][a-z0-9-]{2,47}")) }) {
            "被替换插件 ID 无效"
        }
        require(!builtin || replacesPluginIds.isEmpty()) { "内置插件不允许合并外部插件" }
        require(SitePluginCapability.OPEN in capabilities) { "站点插件必须支持打开网站" }
        if (tabbedShares != null) require(readRules != null &&
            SitePluginCapability.SHARE_EXTRACT in capabilities &&
            SitePluginCapability.THREAD_INSPECT in capabilities) { "网盘标签提取必须依赖只读资源检查能力" }
        if (!builtin) {
            require(capabilities.all { it in EXTERNAL_CAPABILITIES }) { "第三方插件申请了尚未支持的能力" }
            if (readRules != null) {
                require(SitePluginCapability.SEARCH_RESULTS in capabilities &&
                    SitePluginCapability.THREAD_INSPECT in capabilities &&
                    SitePluginCapability.SHARE_EXTRACT in capabilities &&
                    SitePluginCapability.SEARCH_NAVIGATION in capabilities) { "声明解析规则必须同时声明只读解析能力" }
            } else require(capabilities.none { it in READ_CAPABILITIES }) { "缺少只读解析规则" }
            if (replyRules != null) require(readRules != null && SitePluginCapability.QUICK_REPLY in capabilities) {
                "回复规则必须依附可用原帖解析能力并声明 QUICK_REPLY"
            } else require(SitePluginCapability.QUICK_REPLY !in capabilities) { "未提供受限回复规则" }
        }
        if (SitePluginCapability.SEARCH_NAVIGATION in capabilities) {
            require((searchUrlTemplate == null) != (searchFormRules == null)) {
                "必须且只能声明网址模板或受限搜索表单"
            }
            if (searchUrlTemplate != null) {
                require(searchUrlTemplate.countToken("{query}") == 1) {
                    "搜索插件必须包含唯一的 {query} 参数" }
                val sample = validHttps(searchUrlTemplate.replace("{query}", "rexmee-test"))
                require(sample.host.equals(origin.host, true) && sample.port == -1 && sample.userInfo == null) {
                    "搜索地址必须与插件网站同域" }
                require(searchUrlTemplate.indexOf("{query}") > searchUrlTemplate.indexOf('?')) {
                    "搜索占位符只能位于查询参数中" }
            } else require(readRules != null && searchFormRules!!.pagePath == readRules.searchPath) {
                "受限搜索表单必须匹配已声明的搜索解析页面" }
        } else require(searchUrlTemplate == null && searchFormRules == null) {
            "未声明搜索能力不能定义搜索地址或表单" }
    }

    fun searchUrl(keyword: String): String {
        require(SitePluginCapability.SEARCH_NAVIGATION in capabilities) { "站点不支持网页搜索" }
        val clean = keyword.trim()
        require(clean.isNotEmpty() && clean.length <= 80 && clean.none { it.isISOControl() }) { "请输入 1–80 字的关键词" }
        val result = searchUrlTemplate?.replace("{query}", URLEncoder.encode(clean, StandardCharsets.UTF_8.name()))
            ?: (baseUrl.trimEnd('/') + requireNotNull(searchFormRules).pagePath)
        require(validHttps(result).host.equals(validHttps(baseUrl).host, true)) { "搜索地址域名发生变化" }
        return result
    }

    companion object {
        val READ_CAPABILITIES = setOf(SitePluginCapability.SEARCH_RESULTS,
            SitePluginCapability.THREAD_INSPECT, SitePluginCapability.SHARE_EXTRACT)
        val EXTERNAL_CAPABILITIES = setOf(SitePluginCapability.OPEN,
            SitePluginCapability.SEARCH_NAVIGATION, SitePluginCapability.QUICK_REPLY) + READ_CAPABILITIES

        fun validHttps(value: String): URI {
            val uri = try { URI(value) } catch (_: Exception) { throw IllegalArgumentException("插件网址无效") }
            val host = uri.host.orEmpty().lowercase()
            require(uri.scheme.equals("https", true) && host.isNotBlank() &&
                host.contains('.') && !host.endsWith('.') &&
                host != "localhost" && !host.endsWith(".localhost") &&
                !host.matches(Regex("[0-9.]+")) && !host.contains(':') &&
                uri.userInfo == null && uri.port == -1 && uri.fragment == null &&
                host.all { it.code in 33..126 }) {
                "插件仅可访问指定 HTTPS 站点（无认证信息、端口或片段）"
            }
            return uri
        }
    }
}

private fun String.countToken(token: String): Int = this.split(token).size - 1

/** Registry of declared plugin specifications; the host has no site-specific Kotlin adapter. */
class SitePluginRegistry(
    installed: List<SitePluginSpec> = emptyList(),
    private val enabledIds: Set<String> = emptySet(),
    private val builtins: List<SitePluginSpec> = emptyList()
) {
    private val entries: List<SitePluginSpec>
    init {
        require(installed.none { it.builtin }) { "外部插件不能声明为内置" }
        require(builtins.all { it.builtin }) { "内置站点必须来自宿主可信资源包" }
        val combined = builtins + installed
        require(combined.map { it.id }.distinct().size == combined.size) { "插件 ID 冲突" }
        entries = combined.sortedWith(compareByDescending<SitePluginSpec> { it.builtin }.thenBy { it.id })
    }
    fun all(): List<SitePluginSpec> = entries
    fun isEnabled(id: String): Boolean = entries.any { it.id == id && (it.builtin || it.id in enabledIds) }
    fun enabled(): List<SitePluginSpec> = entries.filter { isEnabled(it.id) }
    fun find(id: String): SitePluginSpec? = entries.find { it.id == id }
    fun searchUrl(id: String, keyword: String): String {
        require(isEnabled(id)) { "站点插件未启用" }
        return requireNotNull(find(id)).searchUrl(keyword)
    }
}
