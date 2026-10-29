package com.rexmee.app.core

/** Deliberately free of Android classes: contracts can be JVM smoke-tested. */
/** Legacy account kinds remain readable, but M2 creates website-based records. */
enum class AccountKind { RSS, WEBDAV, WEB_SOURCE, WEB_DRIVE }

/** Site address validation; all login form data remains in the website's WebView. */
object WebUrlPolicy {
    fun normalize(raw: String): String {
        val value = raw.trim()
        require(value.isNotEmpty()) { "请输入网站地址" }
        val candidate = if ("://" in value) value else "https://$value"
        val uri = try { java.net.URI(candidate) } catch (_: Exception) {
            throw IllegalArgumentException("无效的网站地址")
        }
        require(uri.scheme.equals("https", true)) { "为保护网页登录，仅允许 HTTPS" }
        require(!uri.host.isNullOrBlank()) { "网站地址缺少有效域名" }
        require(uri.userInfo == null) { "不要在网址中填写账号或密码" }
        require(uri.port in -1..65535 && uri.port != 0) { "无效的端口" }
        return uri.toASCIIString()
    }
}

enum class AuthMode { NONE, BASIC }
enum class ResourceKind { WEB_LINK, TORRENT, MAGNET, SHARE_LINK, UNKNOWN }

data class SourceQuery(val keyword: String, val limit: Int = 40) {
    init { require(keyword.isNotBlank()) { "Search keyword is required" }; require(limit in 1..200) }
}

data class ResourceHit(
    val sourceId: String,
    val id: String,
    val title: String,
    val originalUrl: String,
    val resourceKind: ResourceKind = ResourceKind.UNKNOWN,
    val description: String = ""
)

enum class DriveCapability { LIST, MKDIR, IMPORT_SHARE, MOVE, RENAME, UPLOAD, WRITE_SIDECAR, VERIFY }

/** Adding an adapter MUST NOT imply that all capabilities are available. */
data class AdapterDescriptor(
    val id: String,
    val kind: AccountKind,
    val authModes: Set<AuthMode>,
    val capabilities: Set<DriveCapability> = emptySet()
)

object EndpointPolicy {
    /** M1 accepts HTTPS only: never send Basic credentials over cleartext HTTP. */
    fun validateHttps(raw: String): String {
        val normalized = raw.trim()
        val uri = try { java.net.URI(normalized) } catch (_: Exception) { throw IllegalArgumentException("Invalid URL") }
        require(uri.scheme.equals("https", ignoreCase = true)) { "Only HTTPS is supported in M1" }
        require(!uri.host.isNullOrBlank()) { "URL must have a hostname" }
        require(uri.userInfo == null) { "Do not put credentials into the URL" }
        require(uri.fragment == null) { "URL must not contain a fragment" }
        require(uri.port in -1..65535 && uri.port != 0) { "Invalid port" }
        return uri.toASCIIString()
    }
}

enum class TaskStage {
    CREATED, PRECHECK, TRANSFERRING, VERIFYING, TRANSFERRED, ORGANIZING, COMPLETE, BLOCKED, FAILED
}

object TaskStateMachine {
    private val transitions = mapOf(
        TaskStage.CREATED to setOf(TaskStage.PRECHECK, TaskStage.BLOCKED, TaskStage.FAILED),
        TaskStage.PRECHECK to setOf(TaskStage.TRANSFERRING, TaskStage.BLOCKED, TaskStage.FAILED),
        TaskStage.TRANSFERRING to setOf(TaskStage.VERIFYING, TaskStage.BLOCKED, TaskStage.FAILED),
        TaskStage.VERIFYING to setOf(TaskStage.TRANSFERRED, TaskStage.BLOCKED, TaskStage.FAILED),
        TaskStage.TRANSFERRED to setOf(TaskStage.ORGANIZING, TaskStage.COMPLETE, TaskStage.BLOCKED),
        TaskStage.ORGANIZING to setOf(TaskStage.COMPLETE, TaskStage.BLOCKED, TaskStage.FAILED),
        TaskStage.BLOCKED to setOf(TaskStage.PRECHECK, TaskStage.FAILED),
        TaskStage.FAILED to setOf(TaskStage.PRECHECK),
        TaskStage.COMPLETE to emptySet()
    )
    fun canMove(from: TaskStage, to: TaskStage): Boolean = to in transitions.getValue(from)
    fun move(from: TaskStage, to: TaskStage): TaskStage {
        require(canMove(from, to)) { "Invalid transition: $from -> $to" }
        return to
    }
}
