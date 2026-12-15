package com.rexmee.app.core.extensions

import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/** Parse only bounded, already fetched metadata. No URL or external entities. */
internal object SourceNfo {
    fun tmdb(bytes: ByteArray, movie: Boolean): Int? {
        require(bytes.size in 1..524288) { "NFO 为空或超限" }
        val text = bytes.toString(Charsets.UTF_8)
        require('\u0000' !in text && '\uFFFD' !in text && !text.contains("<!DOCTYPE", true)
            && !text.contains("<!ENTITY", true)) { "不支持的 NFO 编码或外部声明" }
        val builder = DocumentBuilderFactory.newInstance().apply {
            isValidating = false
            isExpandEntityReferences = false
        }.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> error("禁止外部实体") }
        val root = builder.parse(org.xml.sax.InputSource(ByteArrayInputStream(bytes)).apply { encoding = "UTF-8" }).documentElement
        require(root.tagName == if (movie) "movie" else "tvshow") { "NFO 作品类型不一致" }
        val ids = mutableSetOf<Int>()
        val nodes = root.childNodes
        for (index in 0 until nodes.length) {
            val field = nodes.item(index) as? Element ?: continue
            if (field.tagName == "tmdbid" || (field.tagName == "uniqueid" &&
                    field.getAttribute("type").equals("tmdb", true))) {
                require(field.getElementsByTagName("*").length == 0)
                ids.add(field.textContent.trim().toInt().also { require(it > 0) })
            }
        }
        require(ids.size <= 1) { "NFO 包含冲突的 TMDB ID" }
        return ids.singleOrNull()
    }
}
