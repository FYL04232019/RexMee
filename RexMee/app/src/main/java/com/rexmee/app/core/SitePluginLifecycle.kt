package com.rexmee.app.core

/** Host-owned lifecycle policy for independently installed declarative plugins. */
object SitePluginLifecycle {
    /** Numeric semver segments, not lexicographic ordering (1.10.0 > 1.9.9). */
    fun compareVersion(a: String, b: String): Int {
        val aa = a.split('.').map { it.toInt() }
        val bb = b.split('.').map { it.toInt() }
        require(aa.size == 3 && bb.size == 3) { "插件版本格式无效" }
        for (i in 0..2) if (aa[i] != bb[i]) return aa[i].compareTo(bb[i])
        return 0
    }

    /** Updates must not silently switch sites or acquire new privileges. */
    fun requireSameIdentity(previous: SitePluginSpec, next: SitePluginSpec) {
        require(previous.id == next.id && previous.baseUrl == next.baseUrl &&
            previous.searchUrlTemplate == next.searchUrlTemplate &&
            previous.searchFormRules == next.searchFormRules) { "更新不可更换站点身份或搜索地址" }
        require(previous.capabilities == next.capabilities) { "更新不可改变原有插件权限" }
        require((previous.readRules != null) == (next.readRules != null) &&
            (previous.replyRules != null) == (next.replyRules != null)) { "更新不可撤销现有解析或回复协议" }
    }

    /** Upgrade may ADD capabilities only with an explicit, host-verified confirmation. */
    fun addedCapabilities(previous: SitePluginSpec, next: SitePluginSpec): Set<SitePluginCapability> {
        requireSameOrigin(previous, next)
        require(previous.searchUrlTemplate == null ||
            previous.searchUrlTemplate == next.searchUrlTemplate) { "不能静默更改既有搜索地址" }
        require(previous.searchFormRules == null ||
            previous.searchFormRules == next.searchFormRules) { "不能静默更改既有搜索表单" }
        require(previous.readRules == null || next.readRules != null) { "不能撤销已有解析能力" }
        require(previous.replyRules == null || next.replyRules != null) { "不能撤销已有回复能力" }
        require(next.capabilities.containsAll(previous.capabilities)) { "不能通过升级撤销已有权限" }
        return next.capabilities - previous.capabilities
    }

    fun requireSameOrigin(previous: SitePluginSpec, next: SitePluginSpec) {
        require(previous.id == next.id && previous.baseUrl == next.baseUrl) {
            "插件更新不能更换 ID 或网站来源"
        }
    }

    fun requireUpgrade(previous: SitePluginSpec, next: SitePluginSpec,
                       approvedAdditions: Set<SitePluginCapability> = emptySet()) {
        val added = addedCapabilities(previous, next)
        require(compareVersion(next.version, previous.version) > 0) {
            "新插件版本必须高于当前版本；如需恢复旧版本请使用回退" }
        require(added.isEmpty() || added == approvedAdditions) { "新增能力必须先经用户明确授权" }
    }
}
