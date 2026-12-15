package com.rexmee.app.core.plugins

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/** U1 read-only family probe. The original store MUST still validate the package. */
enum class PluginPackageFamily { LEGACY_SITE, LEGACY_DRIVE, SIGNED_EXTENSION }

object PluginPackageFormat {
    private const val MAX_ARCHIVE_BYTES = 16 * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 16 * 1024
    private const val MAX_INFLATED_BYTES = 4 * 1024 * 1024

    fun identifyManifest(raw: ByteArray): PluginPackageFamily {
        require(raw.isNotEmpty() && raw.size <= MAX_MANIFEST_BYTES) { "插件清单大小不合法" }
        val json = JSONObject(raw.toString(Charsets.UTF_8))
        val extension = json.has("packageType")
        val drive = json.has("kind")
        val site = json.has("schemaVersion") && !drive && !extension
        require(listOf(extension, drive, site).count { it } == 1) {
            "插件格式冲突或未识别"
        }
        require(json.has("id") && json.has("version") && json.has("capabilities")) {
            "插件清单缺少身份、版本或能力"
        }
        return when {
            extension -> {
                require(!json.has("schemaVersion") && !drive &&
                    json.getString("packageType") == "rexmee.extension" &&
                    json.getInt("formatVersion") == 1) { "扩展协议不支持" }
                PluginPackageFamily.SIGNED_EXTENSION
            }
            drive -> {
                require(json.getString("kind") == "drive" &&
                    json.getInt("schemaVersion") in 1..8) { "网盘协议不支持" }
                if (json.getInt("schemaVersion") == 8) {
                    require(json.getString("id") == "quark" &&
                        json.optString("baseUrl") == "https://pan.quark.cn/" &&
                        json.optJSONArray("capabilities")?.toString() ==
                            """["WEB_LOGIN","FOLDER_LIST","CLOUD_SEARCH","SHARE_TRANSFER","FILE_MOVE","FILE_RENAME","FOLDER_TRASH","FOLDER_MOVE","FOLDER_RENAME","FOLDER_CREATE","NFO_READ","SIDECAR_WRITE"]""") {
                        "不支持的网盘作品目录协议"
                    }
                }
                if (json.getInt("schemaVersion") == 7) {
                    require(json.getString("id") == "quark" &&
                        json.optString("baseUrl") == "https://pan.quark.cn/" &&
                        json.optJSONArray("capabilities")?.toString() ==
                            """["WEB_LOGIN","FOLDER_LIST","CLOUD_SEARCH","SHARE_TRANSFER","FILE_MOVE","FILE_RENAME","FOLDER_TRASH"]""") {
                        "不支持的网盘回收站协议"
                    }
                }
                if (json.getInt("schemaVersion") == 6) {
                    require(json.getString("id") == "quark" &&
                        json.optString("baseUrl") == "https://pan.quark.cn/" &&
                        json.optJSONArray("capabilities")?.toString() ==
                            """["WEB_LOGIN","FOLDER_LIST","CLOUD_SEARCH","SHARE_TRANSFER","FILE_MOVE","FILE_RENAME"]""") {
                        "不支持的网盘改名协议"
                    }
                }
                PluginPackageFamily.LEGACY_DRIVE
            }
            else -> {
                require(json.getInt("schemaVersion") in 1..7) { "站点协议不支持" }
                PluginPackageFamily.LEGACY_SITE
            }
        }
    }

    /**
     * Reads a bounded ZIP, does not install anything. A successful classification
     * is NEVER signature verification or approval to run a plugin.
     */
    fun detect(input: InputStream): PluginPackageFamily {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(bytes.size() + count <= MAX_ARCHIVE_BYTES) { "插件包超过识别大小限制" }
            bytes.write(buffer, 0, count)
        }
        var manifest: ByteArray? = null
        var countEntries = 0
        var totalInflated = 0
        val seen = mutableSetOf<String>()
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                countEntries++
                require(countEntries <= 64) { "插件包条目过多" }
                require(!entry.name.startsWith("/") && !entry.name.contains("\\") &&
                    entry.name.split('/').none { it == ".." || it == "." } &&
                    seen.add(entry.name)) { "插件包路径非法或条目重复" }
                val manifestEntry = entry.name == "manifest.json" && !entry.isDirectory
                val output = if (manifestEntry) ByteArrayOutputStream() else null
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    totalInflated += read
                    require(totalInflated <= MAX_INFLATED_BYTES) { "插件包解压内容超过限制" }
                    if (output != null) {
                        require(output.size() + read <= MAX_MANIFEST_BYTES) {
                            "插件清单超过限制"
                        }
                        output.write(buffer, 0, read)
                    }
                }
                if (manifestEntry) {
                    require(manifest == null) { "插件包清单重复" }
                    manifest = output!!.toByteArray()
                }
                zip.closeEntry()
            }
        }
        return identifyManifest(requireNotNull(manifest) { "插件包缺少 manifest.json" })
    }
}
