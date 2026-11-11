package com.rexmee.app.core.extensions

import org.json.JSONObject
import java.util.Locale

/**
 * Extension-defined comparison of host-extracted track headers with filename
 * inferences. The host owns media access; the signed declarative .rxp owns
 * MIME -> label mappings. Raw MIME is always preserved as evidence.
 */
data class MediaStreamComparison(
    val field: String,
    val filenameClaim: String?,
    val streamValue: String?,
    val streamMime: String?,
    val status: String
)

data class MediaStreamReport(
    val pluginId: String,
    val pluginVersion: String,
    val packageHash: String,
    val facts: MediaStreamFacts,
    val comparisons: List<MediaStreamComparison>,
    val suggestedFilename: String?
)

object MediaStreamComparisonEngine {
    const val INSPECT = "media.stream.inspect"
    private val mappingFields = setOf("videoCodec", "audio")
    private val mimePattern = Regex("[a-z0-9!#$&^_.+-]+/[a-z0-9!#$&^_.+-]+")

    private fun streamMaps(rulesJson: String): Map<String, Map<String, String>> {
        require(rulesJson.length <= 256 * 1024) { "媒体插件规则过大" }
        val root = JSONObject(rulesJson)
        val objectMaps = root.optJSONObject("streamMappings")
            ?: throw IllegalArgumentException("插件缺少轨道字段映射")
        require(objectMaps.keys().asSequence().toSet() == mappingFields) {
            "插件轨道映射字段无效"
        }
        return mappingFields.associateWith { field ->
            val map = objectMaps.getJSONObject(field)
            val names = map.keys().asSequence().toList()
            require(names.size in 1..32) { "轨道映射数量无效" }
            names.associateWith { mime ->
                require(mimePattern.matches(mime)) { "媒体 MIME 映射键无效" }
                val value = map.getString(mime)
                require(value.length in 1..40 &&
                    value.none { it.isISOControl() || it == '/' || it == '\\' }) {
                    "媒体 MIME 映射值无效"
                }
                value
            }
        }
    }

    private fun canonical(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[\\s._-]+"), "")

    fun inspect(
        facts: MediaStreamFacts,
        rulesJson: String,
        pluginId: String,
        pluginVersion: String,
        packageHash: String
    ): MediaStreamReport {
        require(facts.tracks.size in 1..64 && facts.fileName.length in 1..1024) {
            "不支持的媒体轨道摘要"
        }
        val maps = streamMaps(rulesJson)
        val parsed = ExtensionMediaEngine.run(
            facts.fileName, rulesJson, pluginId, pluginVersion, ExtensionMediaEngine.PARSE)
        val claims = parsed.fields()
        val video = facts.tracks.firstOrNull { it.kind == "video" }
        val audio = facts.tracks.firstOrNull { it.kind == "audio" }
        // A coded frame size reported by MediaExtractor is not guaranteed to
        // equal the display size after rotation/cropping.
        val resolution = video?.height?.let { "${it}p" }
        val actual = mapOf(
            "resolution" to resolution,
            "videoCodec" to video?.mime?.let { maps.getValue("videoCodec")[it] },
            "audio" to audio?.mime?.let { maps.getValue("audio")[it] }
        )
        val mimes = mapOf(
            "resolution" to video?.mime,
            "videoCodec" to video?.mime,
            "audio" to audio?.mime
        )
        val rows = listOf("resolution", "videoCodec", "audio").map { field ->
            val claim = claims[field]
            val measured = actual[field]
            val mime = mimes[field]
            val status = when {
                mime == null -> "无轨道证据"
                measured == null && field == "resolution" -> "轨道缺少编码高度"
                measured == null -> "插件没有该 MIME 映射"
                claim == null -> "文件名未声明"
                canonical(claim) == canonical(measured) -> "一致"
                else -> "不一致"
            }
            MediaStreamComparison(field, claim, measured, mime, status)
        }
        // A suggestion only replaces recognized mismatched filename tokens.
        // Unknown suffixes/source/edition/group and the extension remain intact.
        val replacements = rows.filter { it.status == "不一致" && it.streamValue != null }
            .associate { it.field to requireNotNull(it.streamValue) }
        val suggested = if (parsed.year == null || replacements.isEmpty()) null else {
            val replaceable = parsed.tags.filter { it.field in replacements }
            if (replaceable.isEmpty()) null else buildString {
                var pos = 0
                for (tag in replaceable.sortedBy { it.start }) {
                    if (tag.start < pos || tag.endExclusive > facts.fileName.length) continue
                    append(facts.fileName.substring(pos, tag.start))
                    append(replacements.getValue(tag.field))
                    pos = tag.endExclusive
                }
                append(facts.fileName.substring(pos))
            }.takeIf { it != facts.fileName }
        }
        return MediaStreamReport(pluginId, pluginVersion, packageHash, facts, rows, suggested)
    }
}
