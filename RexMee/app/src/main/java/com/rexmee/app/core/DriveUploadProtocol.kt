package com.rexmee.app.core

import org.json.JSONObject
import java.net.URI

/** A closed, data-only recipe. Bindings are single-pass and can never reference
 * session credentials, arbitrary URLs, local files or additional operations. */
@ConsistentCopyVisibility
data class DriveUploadProtocol private constructor(
    val steps: List<String>, val skipIf: Map<String, String>,
    val status: String, val success: String, val requests: Map<String, Request>,
    val storage: Storage
) {
    data class Request(val url: String, val body: Map<String, Any>, val read: Map<String, String>) {
        fun payload(values: Map<String, Any>): JSONObject = JSONObject().also { result ->
            body.forEach { (key, value) ->
                if (value is String && value.startsWith("{")) {
                    val role = value.removeSurrounding("{", "}")
                    if (role != "context" || role in values) result.put(key, values.getValue(role))
                } else result.put(key, value)
            }
        }
        fun extract(json: JSONObject): Map<String, Any> = buildMap {
            read.forEach { (role, path) ->
                val value = json.optJSONObject(path.substringBefore('.'))?.opt(path.substringAfter('.'))
                if (value != null && value !== JSONObject.NULL) put(role, value)
            }
        }
    }
    data class Storage(
        val region: String, val fallback: String, val chunk: Int, val agent: String,
        val headers: Map<String, String>, val tag: String, val signed: List<String>,
        val signature: String, val writes: Map<String, Write>, val envelope: String, val row: String
    )
    data class Write(val method: String, val query: String, val mime: String, val authorize: String)

    companion object {
        // Independent allowlist only. No URL is built from these paths.
        private val allowedPaths = mapOf("prepare" to "/1/clouddrive/file/upload/pre",
            "probe" to "/1/clouddrive/file/update/hash", "sign" to "/1/clouddrive/file/upload/auth",
            "confirm" to "/1/clouddrive/file/upload/finish")
        private val inputs = mapOf(
            "prepare" to listOf("parent","name","mime","now","now","size"),
            "probe" to listOf("task","md5Hex","sha1Hex"),
            "sign" to listOf("task","signature","context"), "confirm" to listOf("task","key"))
        private val outputs = mapOf(
            "prepare" to setOf("task","upload","key","bucket","region","host","provisional","chunk","context","callback"),
            "probe" to setOf("instant"), "sign" to setOf("authorization"),
            "confirm" to setOf("accepted","identity"))
        private val field = Regex("[a-zA-Z_][a-zA-Z_0-9]{0,63}")
        private val token = Regex("\\{([a-zA-Z]+)\\}")
        internal fun render(template: String, values: Map<String, String>) =
            token.replace(template) { values.getValue(it.groupValues[1]) }

        private fun JSONObject.exact(vararg names: String) {
            require(keys().asSequence().toSet() == names.toSet())
        }
        private fun JSONObject.text(key: String) = requireNotNull(get(key) as? String)
        private fun JSONObject.strings(key: String) = getJSONObject(key).let { obj ->
            obj.keys().asSequence().associateWith { obj.text(it) }
        }
        private fun JSONObject.list(key: String) = getJSONArray(key).let { array ->
            (0 until array.length()).map { requireNotNull(array.get(it) as? String) }
        }
        private fun JSONObject.template(key: String, vararg roles: String): String = text(key).also { value ->
            require(value.length <= 512 && value.all { it == '\n' || it in ' '..'~' })
            require(token.findAll(value).map { it.groupValues[1] }.toList().sorted() == roles.sorted())
            require(token.replace(value, "").none { it == '{' || it == '}' })
        }

        fun parse(j: JSONObject): DriveUploadProtocol {
            j.exact("version","steps","skipIf","query","status","success","requests","storage")
            require(j.get("version") == 1)
            val steps = j.list("steps")
            val skip = j.strings("skipIf")
            // Check dependencies and single use before admitting any side effect.
            val writes = setOf("parts","assemble")
            val operations = (inputs.keys - "sign") + writes
            require(steps.size == operations.size && steps.toSet() == operations)
            require(skip.keys == writes && skip.values.all { it == "instant" })
            val available = mutableSetOf("parent","name","mime","size","now","md5Hex","sha1Hex")
            for (op in steps) {
                skip[op]?.let { require(it in available) }
                if (op in writes) {
                    require(available.containsAll(listOf("bucket","key","upload","task")))
                    if (op == "parts") available.add("tags") else {
                        require("tags" in available)
                        available.add("assembled")
                    }
                } else {
                    require(available.containsAll(inputs.getValue(op)))
                    if (op == "confirm") require("assembled" in available)
                    available.addAll(outputs.getValue(op))
                }
            }
            val query = j.text("query")
            require(query.matches(Regex("[A-Za-z_]+=[A-Za-z0-9_-]+(&[A-Za-z_]+=[A-Za-z0-9_-]+){0,3}")) &&
                query.length <= 128 && field.matches(j.text("status")) && j.text("success").matches(Regex("[0-9]{1,6}")))
            val calls = j.getJSONObject("requests")
            calls.exact(*allowedPaths.keys.toTypedArray())
            val requests = allowedPaths.mapValues { (op, path) ->
                val call = calls.getJSONObject(op)
                call.exact("endpoint","body","read")
                val address = call.text("endpoint")
                val uri = URI(address)
                require(uri.scheme == "https" && uri.rawAuthority == "drive-pc.quark.cn" &&
                    uri.rawPath == path && uri.rawQuery == null && uri.rawFragment == null)
                val obj = call.getJSONObject("body")
                val body = obj.keys().asSequence().associateWith { obj.get(it) }
                require(body.keys.all(field::matches))
                val bindings = body.values.filterIsInstance<String>().filter { it.isNotEmpty() }
                require(bindings.sorted() == inputs.getValue(op).map { "{$it}" }.sorted())
                require(if (op == "prepare") body.size == bindings.size + 3 &&
                    body.values.count { it == true } == 2 && body.values.count { it == "" } == 1
                    else body.size == bindings.size)
                val read = call.strings("read")
                require(read.keys == outputs.getValue(op) && read.values.distinct().size == read.size &&
                    read.values.all { it.count { ch -> ch == '.' } == 1 && it.split('.').all(field::matches) })
                Request("$address?$query", body, read)
            }
            return DriveUploadProtocol(steps, skip, j.text("status"), j.text("success"), requests,
                parseStorage(j.getJSONObject("storage")))
        }

        private fun parseStorage(s: JSONObject): Storage {
            s.exact("region","fallback","chunk","agent","headers","tag","signed","signature",
                "parts","assemble","envelope","row")
            val headers = s.strings("headers")
            require(headers.keys == setOf("authorization","mime","date","agent","digest","callback") &&
                headers.values.map { it.lowercase() }.distinct().size == headers.size)
            // Authentication must never be remapped to a cookie, proxy or routing header.
            require(headers.getValue("authorization").equals("Authorization", true) &&
                headers.getValue("mime").equals("Content-Type", true) &&
                headers.getValue("digest").equals("Content-MD5", true))
            val signed = s.list("signed")
            require(signed.size == 3 && signed.toSet() == setOf("callback","date","agent") &&
                signed.all { headers.getValue(it).matches(Regex("x-oss-[a-z-]{1,40}")) })
            val chunk = requireNotNull(s.get("chunk") as? Int)
            require(chunk in 65536..8388608 && s.text("region").matches(Regex("oss-[a-z0-9-]{2,80}")) &&
                s.text("agent").matches(Regex("[ -~]{1,180}")) && s.text("tag").equals("ETag", true))
            val writes = listOf("parts","assemble").associateWith { role ->
                val w = s.getJSONObject(role)
                w.exact("method","query","mime","authorize")
                val part = role == "parts"
                require(w.text("authorize") == "sign" && w.text("method") == (if (part) "PUT" else "POST"))
                val query = if (part) w.template("query","index","upload") else w.template("query","upload")
                require(query.split('&').size == (if (part) 2 else 1) &&
                    query.split('&').all { it.matches(Regex("[A-Za-z]{1,40}=\\{[a-z]+\\}")) })
                require(if (part) w.text("mime") == "{mime}" else w.text("mime") == "application/xml")
                Write(w.text("method"), query, w.text("mime"), w.text("authorize"))
            }
            val envelope = s.template("envelope","rows")
            val row = s.template("row","index","tag")
            require(listOf(envelope,row).none { "<!" in it || '&' in it })
            val fallback = s.template("fallback","bucket","region")
            require(fallback.matches(Regex("[a-z.{}-]+")))
            return Storage(s.text("region"), fallback, chunk, s.text("agent"), headers, s.text("tag"), signed,
                s.template("signature","method","digest","mime","date","headers","bucket","key","query"),
                writes, envelope, row)
        }
    }
}
