package com.rexmee.app.core

import java.net.URI

/** Data-only drive manifest. Login, directory listing and cloud search are declared separately. */
enum class DrivePluginCapability { WEB_LOGIN, FOLDER_LIST, CLOUD_SEARCH, SHARE_TRANSFER, FILE_MOVE, FILE_RENAME, FOLDER_TRASH, FOLDER_MOVE, FOLDER_RENAME, FOLDER_CREATE, SIDECAR_WRITE }

data class DrivePluginSpec(
    val id: String,
    val name: String,
    val version: String,
    val baseUrl: String,
    val capabilities: Set<DrivePluginCapability>,
    val folderPageSize: Int? = null,
    val searchPageSize: Int? = null,
    val folderListing: DriveFolderProtocol? = null,
    val cloudSearch: DriveSearchProtocol? = null,
    val shareTransfer: DriveTransferProtocol? = null,
    val mutations: DriveMutationProtocol? = null,
    val upload: DriveUploadProtocol? = null,
    val webSession: DriveWebSessionProtocol? = null
) {
    init {
        require(id.matches(Regex("[a-z][a-z0-9-]{2,47}"))) { "网盘插件 ID 无效" }
        require(name.isNotBlank() && name.length <= 60 && name.none { it.isISOControl() }) { "网盘插件名称无效" }
        require(version.matches(Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"))) { "网盘插件版本无效" }
        val uri = try { URI(baseUrl) } catch (_: Exception) { throw IllegalArgumentException("网盘地址无效") }
        val host = uri.host.orEmpty().lowercase()
        require(uri.scheme == "https" && host.contains('.') &&
            !host.endsWith('.') && !host.endsWith(".localhost") &&
            !host.matches(Regex("[0-9.]+")) && uri.userInfo == null &&
            uri.port == -1 && (uri.path.isNullOrEmpty() || uri.path == "/") &&
            uri.query == null && uri.fragment == null) { "网盘插件仅允许 HTTPS 官方站点根地址" }
        if (folderPageSize == null) {
            require(searchPageSize == null && capabilities == setOf(DrivePluginCapability.WEB_LOGIN)) { "旧版网盘插件仅支持网页登录" }
        } else {
            val allowed = setOf(DrivePluginCapability.WEB_LOGIN, DrivePluginCapability.FOLDER_LIST)
            val expected = if (searchPageSize == null) allowed else allowed + DrivePluginCapability.CLOUD_SEARCH
            require(id == "quark" && baseUrl == "https://pan.quark.cn/" &&
                folderPageSize in 1..50 && (searchPageSize == null || searchPageSize in 1..50) &&
                (capabilities == expected || searchPageSize != null &&
                    (capabilities == expected + DrivePluginCapability.SHARE_TRANSFER ||
                    capabilities == expected + setOf(DrivePluginCapability.SHARE_TRANSFER,
                        DrivePluginCapability.FILE_MOVE) || capabilities == expected + (upgradableCapabilities - DrivePluginCapability.FOLDER_TRASH) ||
                    capabilities == expected + upgradableCapabilities ||
                    capabilities == expected + upgradableCapabilities + workCapabilities))) {
                "网盘目录规则不受支持"
            }
        }
        require(folderListing == null || (id == "quark" && folderPageSize != null &&
            searchPageSize != null && folderListing.probePageSize <= folderPageSize &&
            DrivePluginCapability.FOLDER_LIST in capabilities)) { "网盘目录协议无效" }
        require(cloudSearch == null || (folderListing != null && searchPageSize != null &&
            cloudSearch.maxPage <= folderListing.maxPage && DrivePluginCapability.CLOUD_SEARCH in capabilities)) {
            "网盘搜索协议无效"
        }
        require(shareTransfer == null || (cloudSearch != null && folderListing != null &&
            DrivePluginCapability.SHARE_TRANSFER in capabilities &&
            shareTransfer.passwordCodes.intersect(folderListing.loginCodes + folderListing.successCode).isEmpty() &&
            shareTransfer.expiredCodes.intersect(folderListing.loginCodes + folderListing.successCode).isEmpty())) {
            "网盘转存协议无效"
        }
        require(mutations == null || (shareTransfer != null && folderListing != null &&
            capabilities.containsAll(setOf(DrivePluginCapability.FOLDER_CREATE, DrivePluginCapability.FILE_MOVE,
                DrivePluginCapability.FOLDER_MOVE, DrivePluginCapability.FILE_RENAME,
                DrivePluginCapability.FOLDER_RENAME, DrivePluginCapability.FOLDER_TRASH)))) { "网盘写入协议无效" }
        require(upload == null || (mutations != null && DrivePluginCapability.SIDECAR_WRITE in capabilities)) { "网盘上传协议无效" }
        require(webSession == null || (upload != null && webSession.loginUrl == baseUrl &&
            DrivePluginCapability.WEB_LOGIN in capabilities)) { "网盘会话协议无效" }
    }
    fun versionNumbers() = version.split('.').map { it.toInt() }
    fun sameIdentity(other: DrivePluginSpec) = id == other.id && baseUrl == other.baseUrl && capabilities == other.capabilities

    /** Official Quark updates can add sharing and moving while retaining its installed identity. */
    fun canReplace(other: DrivePluginSpec): Boolean = sameIdentity(other) ||
        id == "quark" && other.id == id && baseUrl == other.baseUrl &&
        searchPageSize != null && other.searchPageSize != null &&
        capabilities.minus(upgradableCapabilities + workCapabilities) == other.capabilities.minus(upgradableCapabilities + workCapabilities)

    private companion object {
        val workCapabilities = setOf(DrivePluginCapability.FOLDER_MOVE, DrivePluginCapability.FOLDER_RENAME, DrivePluginCapability.FOLDER_CREATE, DrivePluginCapability.SIDECAR_WRITE)
        val upgradableCapabilities =
            setOf(DrivePluginCapability.SHARE_TRANSFER, DrivePluginCapability.FILE_MOVE, DrivePluginCapability.FILE_RENAME, DrivePluginCapability.FOLDER_TRASH)
    }
}

/** User-reported website usability; not a server authentication proof. */
enum class DriveSessionStage { NOT_STARTED, WEB_REPORTED }

object DriveLoginGuard {
    fun webReported(@Suppress("UNUSED_PARAMETER") stage: DriveSessionStage) = DriveSessionStage.WEB_REPORTED
    fun restart(@Suppress("UNUSED_PARAMETER") stage: DriveSessionStage) = DriveSessionStage.NOT_STARTED

    /** Compatibility with M6-01 preferences: legacy device checks never gate WebView access. */
    fun legacyStage(raw: String?): DriveSessionStage = when (raw) {
        "WEB_REPORTED", "DEVICES_CONFIRMED" -> DriveSessionStage.WEB_REPORTED
        else -> DriveSessionStage.NOT_STARTED // Legacy PAUSED is intentionally not preserved.
    }
}
