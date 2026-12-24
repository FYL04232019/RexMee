package com.rexmee.app.core.plugins

import com.rexmee.app.core.extensions.ExtensionPackageInspector
import com.rexmee.app.storage.PluginVersionPolicy
import com.rexmee.app.storage.UnifiedInstallPreview
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * U4a: APK-signed, immutable official catalog snapshot.
 *
 * The app never trusts a mutable GitHub index or a network-supplied publisher
 * claim. Every archive must match the SHA-256 bound to the signed APK asset,
 * and the original site/drive/signed-extension installer then verifies it again.
 */
data class TrustedCatalogEntry(
    val id: String,
    val name: String,
    val version: String,
    val family: PluginFamily,
    val category: String,
    val path: String,
    val size: Int,
    val sha256: String,
    val publisherFingerprint: String?,
    val capabilities: List<UnifiedPluginCapability>
) {
    val registryKey: String get() = family.category + ":" + id
    val sample: Boolean get() = category == "samples"
}

enum class CatalogVersionState { NOT_INSTALLED, UPDATE_AVAILABLE, SAME_VERSION, LOCAL_NEWER }

/** Only an APK-authenticated catalog can report these updates; not live branch discovery. */
data class TrustedCatalogUpdateSummary(
    val updates: List<TrustedCatalogEntry>,
    val identityReviews: List<TrustedCatalogEntry>,
    val localNewer: List<TrustedCatalogEntry>
)

enum class TrustedCatalogPackageSource { PINNED_REMOTE, SIGNED_APK }
data class TrustedCatalogAcquisition(
    val proposal: TrustedCatalogProposal,
    val source: TrustedCatalogPackageSource
)

/** Absence of the private source or an I/O failure; never a verification bypass. */
class CatalogTransportUnavailable(message: String, cause: Throwable? = null) :
    IOException(message, cause)

class TrustedPluginCatalog private constructor(val entries: List<TrustedCatalogEntry>) {
    companion object {
        const val ASSET_PATH = "plugin_catalog/catalog-v1.json"
        const val ORIGIN = "FYL04232019/RexMee"
        // Same immutable tree as this APK's signed catalog. GitHub's mutable main
        // branch is NEVER an authority for downloading different publisher bytes.
        const val SNAPSHOT_COMMIT = "2c2b04e094ea0384e72906d95bd5ff6c3e277b5c"
        private val hash = Regex("[a-f0-9]{64}")
        private val version = Regex("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")
        private val siteId = Regex("[a-z][a-z0-9-]{2,47}")
        private val extId = Regex("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*){1,7}")
        private val relative = Regex("plugins/(sites|drives|metadata|samples)/[A-Z][A-Za-z0-9]*\\.rxp")
        private val keyNames = setOf("id", "name", "version", "family", "category", "path",
            "sha256", "size", "publisherFingerprint", "hostApi", "capabilities",
            "declaredPermissions")

        /** Caller must supply only the bytes read from the signed APK's private assets. */
        fun parse(apkAssetBytes: ByteArray): TrustedPluginCatalog {
            require(apkAssetBytes.size in 10..65536) { "可信目录大小无效" }
            val root = JSONObject(apkAssetBytes.toString(Charsets.UTF_8))
            require(root.keys().asSequence().toSet() == setOf("schemaVersion", "origin", "entries") &&
                root.getInt("schemaVersion") == 1 && root.getString("origin") == ORIGIN) {
                "插件目录来源或协议无效"
            }
            val array = root.getJSONArray("entries")
            require(array.length() in 1..64) { "插件目录数量无效" }
            val entries = (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                require(item.keys().asSequence().toSet() == keyNames) { "插件目录字段无效" }
                val family = when (item.getString("family")) {
                    "site" -> PluginFamily.SITE
                    "drive" -> PluginFamily.DRIVE
                    "extension" -> PluginFamily.EXTENSION
                    else -> throw IllegalArgumentException("插件目录分类无效")
                }
                val category = item.getString("category")
                require(when (family) {
                    PluginFamily.SITE -> category == "sites"
                    PluginFamily.DRIVE -> category == "drives"
                    PluginFamily.EXTENSION -> category == "samples" || category == "metadata"
                }) { "插件目录位置与类型不匹配" }
                val path = item.getString("path")
                require(relative.matches(path) && path.startsWith("plugins/$category/")) {
                    "目录文件路径无效"
                }
                val id = item.getString("id")
                require(if (family == PluginFamily.EXTENSION) extId.matches(id)
                    else siteId.matches(id)) { "目录插件身份无效" }
                val name = item.getString("name")
                require(name.length in 1..80 && name.none { it.isISOControl() }) {
                    "目录插件名称无效"
                }
                val pluginVersion = item.getString("version")
                require(version.matches(pluginVersion)) { "目录版本无效" }
                val sha = item.getString("sha256")
                require(hash.matches(sha)) { "目录包校验值无效" }
                val bytes = item.getInt("size")
                require(bytes in 1..(16 * 1024 * 1024)) { "目录文件大小无效" }
                val publisher = if (item.isNull("publisherFingerprint")) null else
                    item.getString("publisherFingerprint")
                require(if (family == PluginFamily.EXTENSION) {
                    publisher != null && hash.matches(publisher)
                } else publisher == null) { "目录发布者签名身份无效" }
                val host = item.getJSONObject("hostApi")
                require(host.keys().asSequence().toSet() == setOf("min", "max") &&
                    host.getInt("min") == 1 && host.getInt("max") == 1) {
                    "目录 Host API 与当前版本不兼容"
                }
                val permissions = item.getJSONObject("declaredPermissions")
                if (family == PluginFamily.EXTENSION) {
                    require(permissions.keys().asSequence().toSet() ==
                        setOf("cloudWrite", "mediaBytes", "networkDomains") &&
                        !permissions.getBoolean("cloudWrite") &&
                        !permissions.getBoolean("mediaBytes") &&
                        permissions.getJSONArray("networkDomains").length() == 0) {
                        "目录插件要求未授权权限"
                    }
                } else require(permissions.length() == 0) {
                    "旧格式插件目录不得声明额外权限"
                }
                val declared = item.getJSONArray("capabilities")
                require(declared.length() in 1..24) { "目录能力数量无效" }
                val capabilities = (0 until declared.length()).map { k ->
                    val cap = declared.getJSONObject(k)
                    require(cap.keys().asSequence().toSet() == setOf("id", "apiVersion")) {
                        "目录能力字段无效"
                    }
                    UnifiedPluginCapability(cap.getString("id"), cap.getInt("apiVersion"))
                }
                require(capabilities.distinct().size == capabilities.size &&
                    capabilities.all {
                         HostCapabilityPolicy.permission(family, it) != null ||
                             (family == PluginFamily.EXTENSION &&
                                 it.id in setOf("media.stream.inspect", "media.naming.suggest") && it.apiVersion == 1)
                     }) {
                    "目录存在重复或未支持的宿主能力"
                }
                TrustedCatalogEntry(id, name, pluginVersion, family, category,
                    path, bytes, sha, publisher, capabilities.sortedBy { it.id })
            }
            require(entries.map { it.registryKey }.distinct().size == entries.size &&
                entries.map { it.path }.distinct().size == entries.size) {
                "目录存在重复身份或重复文件"
            }
            // Validate the entire signed snapshot before projecting old feeds for use.
            return TrustedPluginCatalog(entries.filterNot {
                it.family == PluginFamily.EXTENSION && it.id in HostCapabilityPolicy.retiredDemoIds
            })
        }
    }

    val availableEntries: List<TrustedCatalogEntry>
        get() = entries.filterNot {
            it.family == PluginFamily.EXTENSION && it.id == HostCapabilityPolicy.RETIRED_STREAM_EXTENSION_ID
        }

    fun find(family: PluginFamily, id: String): TrustedCatalogEntry? =
        entries.find { it.family == family && it.id == id }

    fun versionState(entry: TrustedCatalogEntry, installedVersion: String?): CatalogVersionState {
        require(find(entry.family, entry.id) == entry) { "目录条目不属于可信快照" }
        if (installedVersion == null) return CatalogVersionState.NOT_INSTALLED
        val compare = PluginVersionPolicy.compare(entry.version, installedVersion)
        return when {
            compare > 0 -> CatalogVersionState.UPDATE_AVAILABLE
            compare == 0 -> CatalogVersionState.SAME_VERSION
            else -> CatalogVersionState.LOCAL_NEWER
        }
    }

    /**
     * Updates refer only to this signed APK's pinned snapshot, NOT arbitrary
     * online versions. A same-version extension with different bytes must
     * require explicit identity review, never silently overwrite.
     */
    fun updateSummary(
        installed: UnifiedPluginRegistry,
        extensionPackageHash: (String) -> String?
    ): TrustedCatalogUpdateSummary {
        val updates = mutableListOf<TrustedCatalogEntry>()
        val reviews = mutableListOf<TrustedCatalogEntry>()
        val newer = mutableListOf<TrustedCatalogEntry>()
        availableEntries.forEach { item ->
            val active = installed.find(item.family, item.id) ?: return@forEach
            when (versionState(item, active.version)) {
                CatalogVersionState.UPDATE_AVAILABLE -> updates += item
                CatalogVersionState.LOCAL_NEWER -> newer += item
                CatalogVersionState.SAME_VERSION -> {
                    if (item.family == PluginFamily.EXTENSION &&
                        extensionPackageHash(item.id) != item.sha256) {
                        reviews += item
                    }
                }
                CatalogVersionState.NOT_INSTALLED -> Unit
            }
        }
        return TrustedCatalogUpdateSummary(updates, reviews, newer)
    }

    fun downloadUrl(item: TrustedCatalogEntry): String {
        require(find(item.family, item.id) == item) { "只能下载已固定的可信目录包" }
        return "https://raw.githubusercontent.com/FYL04232019/RexMee/$SNAPSHOT_COMMIT/" +
            item.path
    }
}

/** Small bounded HTTPS client: strict host, path and no redirects to other domains. */
fun interface CatalogPackageTransport {
    fun fetch(url: String, maxBytes: Int): ByteArray
}

object PinnedGithubCatalogTransport : CatalogPackageTransport {
    override fun fetch(url: String, maxBytes: Int): ByteArray {
        require(url.startsWith(
            "https://raw.githubusercontent.com/FYL04232019/RexMee/" +
                TrustedPluginCatalog.SNAPSHOT_COMMIT + "/plugins/")) {
            "目录来源不可信"
        }
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 20_000
        connection.requestMethod = "GET"
        connection.useCaches = false
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED ||
                status == HttpURLConnection.HTTP_FORBIDDEN ||
                status == HttpURLConnection.HTTP_NOT_FOUND ||
                status == 429 || status in 500..599) {
                throw CatalogTransportUnavailable("官方插件仓库当前不可公开读取")
            }
            require(status == HttpURLConnection.HTTP_OK) {
                "目录来源返回了不受支持的响应"
            }
            require(connection.contentLengthLong in -1L..maxBytes.toLong()) {
                "下载包超过目录大小"
            }
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= maxBytes) { "下载包超过大小限制" }
                    out.write(buffer, 0, n)
                }
            }
            return out.toByteArray()
        } catch (e: CatalogTransportUnavailable) {
            throw e
        } catch (e: IOException) {
            throw CatalogTransportUnavailable("插件仓库暂不可用", e)
        } finally { connection.disconnect() }
    }
}

data class TrustedCatalogProposal(
    val item: TrustedCatalogEntry,
    val packageSha256: String,
    val preview: UnifiedInstallPreview
)

/**
 * No private store writes happen during download, hash check or preview.
 * Reuse U2 stores for all package verification, consent, rollback and install.
 */
class TrustedCatalogInstaller(
    private val catalog: TrustedPluginCatalog,
    private val transport: CatalogPackageTransport = PinnedGithubCatalogTransport
) {
    fun verifyAndPreview(
        item: TrustedCatalogEntry,
        bytes: ByteArray,
        previewer: (InputStream) -> UnifiedInstallPreview
    ): TrustedCatalogProposal {
        require(catalog.find(item.family, item.id) == item) { "目录条目身份不匹配" }
        require(bytes.size == item.size && bytes.isNotEmpty()) { "目录插件大小不匹配" }
        val sha = ExtensionPackageInspector.sha256(bytes)
        require(sha == item.sha256) { "插件 SHA-256 与可信目录不一致" }
        val proposal = previewer(ByteArrayInputStream(bytes))
        require(proposal.family == item.family && proposal.id == item.id &&
            proposal.version == item.version && proposal.name == item.name) {
            "下载插件清单与可信目录不匹配"
        }
        val capabilities = when (proposal) {
            is UnifiedInstallPreview.Site -> proposal.preview.plugin.capabilities.map {
                LegacyPluginCapabilities.site(it.name)
            }
            is UnifiedInstallPreview.Drive -> proposal.spec.capabilities.map {
                LegacyPluginCapabilities.drive(it.name)
            }
            is UnifiedInstallPreview.Extension -> proposal.preview.inspected.manifest.capabilities.map {
                UnifiedPluginCapability(it.id, it.version)
            }
        }
        require(capabilities.toSet() == item.capabilities.toSet()) { "目录能力与插件包不一致" }
        if (proposal is UnifiedInstallPreview.Extension) {
            val inspected = proposal.preview.inspected
            require(inspected.publisherSignatureVerified &&
                inspected.publisherFingerprint == item.publisherFingerprint &&
                inspected.packageSha256 == item.sha256) {
                "目录发布者或签名验证失败"
            }
        }
        return TrustedCatalogProposal(item, sha, proposal)
    }

    /**
     * Use an immutable SHA-256-pinned HTTPS archive when anonymously
     * accessible. GitHub private repositories return 404: in that case use
     * byte-identical APK data. NEVER fall back after a hash, signature,
     * permission or manifest mismatch: these are verification failures.
     */
    fun acquire(
        item: TrustedCatalogEntry,
        embeddedBytes: () -> ByteArray,
        previewer: (InputStream) -> UnifiedInstallPreview,
        allowRemote: Boolean = true
    ): TrustedCatalogAcquisition {
        val url = catalog.downloadUrl(item)
        if (allowRemote) {
            val remote: ByteArray? = try {
                transport.fetch(url, item.size)
            } catch (_: CatalogTransportUnavailable) {
                null
            }
            if (remote != null) {
                return TrustedCatalogAcquisition(
                    verifyAndPreview(item, remote, previewer),
                    TrustedCatalogPackageSource.PINNED_REMOTE)
            }
        }
        return TrustedCatalogAcquisition(
            verifyAndPreview(item, embeddedBytes(), previewer),
            TrustedCatalogPackageSource.SIGNED_APK)
    }

    fun downloadAndPreview(
        item: TrustedCatalogEntry,
        previewer: (InputStream) -> UnifiedInstallPreview
    ): TrustedCatalogProposal {
        val url = catalog.downloadUrl(item)
        // The exact-size bounded download is a pure read, never a file operation.
        val bytes = transport.fetch(url, item.size)
        return verifyAndPreview(item, bytes, previewer)
    }
}
