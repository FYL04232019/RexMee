package com.rexmee.app.core.extensions

import com.rexmee.app.storage.ExtensionPackageStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExtensionWasmM6101DTest {
    private lateinit var folder: java.io.File
    private lateinit var publisher: KeyPair
    private val pluginId = "org.rexmee.test-wasm"
    private val wasmPrefix =
        "0061736d0100000001070160027f7f017f030201000707010361646400000a0901070020002001"

    @Before fun setup() {
        folder = Files.createTempDirectory("rexmee-m6101d-").toFile()
        publisher = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
    }

    @After fun cleanup() { folder.deleteRecursively() }

    private fun module(opcode: String): ByteArray =
        (wasmPrefix + opcode + "0b").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { out ->
            entries.forEach { (path, bytes) ->
                out.putNextEntry(ZipEntry(path))
                out.write(bytes)
                out.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    private fun signed(version: String = "1.0.0", opcode: String = "6a"): ByteArray {
        val pub = publisher.public.encoded
        val manifest = JSONObject()
            .put("packageType", "rexmee.extension")
            .put("formatVersion", 1)
            .put("id", pluginId)
            .put("name", "Wasm Algorithm Demo")
            .put("version", version)
            .put("publisherKeyId", ExtensionPackageInspector.sha256(pub))
            .put("hostApi", JSONObject().put("min", 1).put("max", 1))
            .put("runtime", JSONObject().put("type", "wasm")
                .put("modulePath", "modules/main.wasm"))
            .put("capabilities", JSONArray().put(JSONObject()
                .put("id", "compute.i32.binary").put("version", 1).put("entry", "add")))
            .put("permissions", JSONObject().put("networkDomains", JSONArray())
                .put("mediaBytes", false).put("cloudWrite", false))
            .toString().toByteArray(Charsets.UTF_8)
        val wasm = module(opcode)
        val checksums = JSONObject()
            .put("manifest.json", ExtensionPackageInspector.sha256(manifest))
            .put("modules/main.wasm", ExtensionPackageInspector.sha256(wasm))
            .toString().toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("SHA256withECDSA").apply {
            initSign(publisher.private)
            update(checksums)
        }
        return zip(listOf(
            "manifest.json" to manifest,
            "modules/main.wasm" to wasm,
            "checksums.json" to checksums,
            "signatures/publisher.spki" to pub,
            "signatures/package.ecdsa" to signer.sign()
        ))
    }

    @Test fun signatureVerifiedWasmCanBeInstalledAndSnapshottedOnlyWhenEnabled() {
        val storage = ExtensionPackageStore(folder)
        val first = storage.preview(ByteArrayInputStream(signed()))
        val installed = storage.install(first, approvePublisher = true)
        assertEquals("wasm", installed.manifest.runtimeType)
        assertEquals("modules/main.wasm", installed.manifest.modulePath)
        assertFalse(installed.enabled)
        try {
            storage.wasmSnapshot(pluginId)
            fail("disabled plugin must not yield executable bytes")
        } catch (_: IllegalArgumentException) { }
        storage.setEnabled(pluginId, true)
        val snapshot = storage.wasmSnapshot(pluginId)
        assertArrayEquals(module("6a"), snapshot.module)
        assertEquals(installed.packageHash, snapshot.packageHash)
        val next = storage.preview(ByteArrayInputStream(signed("1.1.0", "6b")))
        storage.install(next, approvePublisher = false)
        assertArrayEquals(module("6b"), storage.wasmSnapshot(pluginId).module)
        assertTrue(runCatching { storage.install(first, approvePublisher = true) }.isFailure)
        assertArrayEquals(module("6b"), storage.wasmSnapshot(pluginId).module)
        storage.setEnabled(pluginId, false)
        assertTrue(storage.capabilityIndex().providersFor("compute.i32.binary", 1).isEmpty())
    }

    @Test fun rejectsMalformedWasmAndUnprivilegedRuntimeEscalation() {
        val good = signed()
        val tampered = java.util.zip.ZipInputStream(ByteArrayInputStream(good)).use { zin ->
            val files = mutableListOf<Pair<String, ByteArray>>()
            while (true) {
                val item = zin.nextEntry ?: break
                files += item.name to zin.readBytes()
                zin.closeEntry()
            }
            zip(files.map { (name, bytes) ->
                if (name == "modules/main.wasm") name to byteArrayOf(1, 2, 3)
                else name to bytes
            })
        }
        try {
            ExtensionPackageInspector.inspect(ByteArrayInputStream(tampered))
            fail("tampered module must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(ExtensionWasmProtocol.INVALID_INPUT,
            ExtensionWasmProtocol.validate("request_1", 1,
                ExtensionWasmProtocol.CAPABILITY, ByteArray(0)))
        assertEquals(ExtensionWasmProtocol.UNSUPPORTED_ABI,
            ExtensionWasmProtocol.validate("request_2", 99,
                ExtensionWasmProtocol.CAPABILITY, module("6a")))
    }
}
