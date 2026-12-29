package com.rexmee.app.ui

import java.io.File
import java.security.MessageDigest
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class OfficialSymbolsTest {
    @Test fun localPathsMatchPinnedGoogleFontsImport() {
        val manifest = JSONObject(File("../licenses/material-symbols.json").readText())
        val files = File("src/main/res/drawable").listFiles()!!.filter { it.name.startsWith("ms_") }
        assertEquals(39,files.size)
        assertEquals(files.map { it.nameWithoutExtension }.toSet(),manifest.keys().asSequence().toSet())
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        for (file in files) {
            val key = file.nameWithoutExtension
            val pinned = manifest.getJSONObject(key)
            val symbol = when (key) {
                "ms_highlight_off" -> "cancel"
                "ms_error_outline" -> "error"
                "ms_check_circle_filled" -> "check_circle"
                else -> key.removePrefix("ms_")
            }
            val variant = if (key == "ms_check_circle_filled") "fill1" else "default"
            assertEquals("https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsoutlined/$symbol/$variant/24px.svg",
                pinned.getString("url"))
            assertTrue(pinned.getString("svgSHA256").matches(Regex("[a-f0-9]{64}")))
            val vector = xml.parse(file).documentElement
            for (side in listOf("Width","Height")) {
                assertEquals("24dp",vector.getAttribute("android:" + side.lowercase()))
                assertEquals(pinned.getInt("viewport"),vector.getAttribute("android:viewport$side").toFloat().toInt())
            }
            val group = vector.getElementsByTagName("group").item(0) as? Element
            assertEquals(pinned.getInt("translateY"),group?.getAttribute("android:translateY")?.toIntOrNull() ?: 0)
            assertEquals(0,group?.getAttribute("android:translateX")?.toIntOrNull() ?: 0)
            val paths = vector.getElementsByTagName("path")
            assertEquals(1,paths.length)
            val path = (paths.item(0) as Element).getAttribute("android:pathData")
            val hash = MessageDigest.getInstance("SHA-256").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
            assertEquals(key,pinned.getString("pathSHA256"),hash)
            if (key == "ms_explore") assertTrue(path.startsWith("m300-300 280-80 80-280-280 80-80 280Z"))
        }
    }
}
