package com.rexmee.app.core.plugins

import java.util.concurrent.atomic.AtomicLong

/** U3: permissions are issued by RexMee host code, never loaded from a .rxp manifest. */
enum class HostPermission {
    SITE_BROWSE, SITE_REPLY, DRIVE_WEB_LOGIN, DRIVE_FOLDER_READ, DRIVE_SEARCH_READ, DRIVE_SHARE_TRANSFER, DRIVE_FILE_MOVE, DRIVE_FILE_RENAME, DRIVE_FOLDER_TRASH, DRIVE_FOLDER_MOVE, DRIVE_FOLDER_RENAME, DRIVE_FOLDER_CREATE, DRIVE_SIDECAR_WRITE, LOCAL_CLEANUP_RULES,
    METADATA_HOST_READ, LOCAL_FILENAME_RULES, LOCAL_ORGANIZE_RULES, SELECTED_MEDIA_READ, ISOLATED_WASM
}

enum class HostDispatchError {
    NO_PROVIDER, AMBIGUOUS_PROVIDER, ABI_MISMATCH, NOT_ENABLED,
    UNSUPPORTED, PERMISSION_DENIED, UNVERIFIED, STALE, TIMEOUT, INVALID_OUTPUT,
    PROVIDER_REVIEW_REQUIRED
}

class HostDispatchException(val code: HostDispatchError, reason: String) :
    IllegalArgumentException(reason)

/**
 * Host-owned, closed route table. An extension's declaration can never create
 * a new host capability, network permission, cookie access or cloud write.
 */
object HostCapabilityPolicy {
    internal val retiredDemoIds = setOf("org.rexmee.demo-media", "org.rexmee.wasm-demo")
    internal const val RETIRED_STREAM_EXTENSION_ID = "org.rexmee.stream-intelligence"

    private val site = mapOf(
        "site.page.open" to HostPermission.SITE_BROWSE,
        "site.search.navigate" to HostPermission.SITE_BROWSE,
        "site.search.results" to HostPermission.SITE_BROWSE,
        "site.thread.inspect" to HostPermission.SITE_BROWSE,
        "site.share.extract" to HostPermission.SITE_BROWSE,
        "site.thread.reply" to HostPermission.SITE_REPLY
    )
    private val drive = mapOf(
        "drive.website.login" to HostPermission.DRIVE_WEB_LOGIN,
        "drive.folder.list" to HostPermission.DRIVE_FOLDER_READ,
        "drive.file.search" to HostPermission.DRIVE_SEARCH_READ,
        "drive.share.transfer" to HostPermission.DRIVE_SHARE_TRANSFER,
        "drive.folder.trash" to HostPermission.DRIVE_FOLDER_TRASH,
        "drive.file.rename" to HostPermission.DRIVE_FILE_RENAME,
        "drive.folder.move" to HostPermission.DRIVE_FOLDER_MOVE,
        "drive.folder.rename" to HostPermission.DRIVE_FOLDER_RENAME,
        "drive.folder.create" to HostPermission.DRIVE_FOLDER_CREATE,
        "drive.sidecar.write" to HostPermission.DRIVE_SIDECAR_WRITE,
        "drive.file.move" to HostPermission.DRIVE_FILE_MOVE
    )
    private val extension = mapOf(
        "metadata.catalog.discover" to HostPermission.METADATA_HOST_READ,
        "metadata.movie.search" to HostPermission.METADATA_HOST_READ,
        "metadata.movie.detail" to HostPermission.METADATA_HOST_READ,
        "metadata.movie.titles" to HostPermission.METADATA_HOST_READ,
        "metadata.movie.images" to HostPermission.METADATA_HOST_READ,
        "metadata.image.download" to HostPermission.METADATA_HOST_READ,
        "media.filename.parse" to HostPermission.LOCAL_FILENAME_RULES,
        "media.naming.plan" to HostPermission.LOCAL_FILENAME_RULES,
        com.rexmee.app.core.extensions.OrganizeConflictRules.CAPABILITY to HostPermission.LOCAL_ORGANIZE_RULES,
        "media.folder.cleanup" to HostPermission.LOCAL_CLEANUP_RULES,
        "organize.name.mark" to HostPermission.LOCAL_ORGANIZE_RULES,
        com.rexmee.app.core.extensions.ScrapePlanRules.CAPABILITY to HostPermission.LOCAL_ORGANIZE_RULES,
        com.rexmee.app.core.extensions.MediaOrganizerRules.CAPABILITY to HostPermission.LOCAL_ORGANIZE_RULES,
        "compute.i32.binary" to HostPermission.ISOLATED_WASM
    )

    fun permission(family: PluginFamily, capability: UnifiedPluginCapability): HostPermission? {
        if (capability.apiVersion != 1 || capability.id == "media.stream.inspect") return null
        return when (family) {
            PluginFamily.SITE -> site[capability.id]
            PluginFamily.DRIVE -> drive[capability.id]
            PluginFamily.EXTENSION -> extension[capability.id]
        }
    }

    /** Every network login, post or Wasm execution needs a gesture. */
    fun requiresGesture(permission: HostPermission): Boolean = permission in setOf(
        HostPermission.SITE_REPLY, HostPermission.DRIVE_WEB_LOGIN, HostPermission.DRIVE_SHARE_TRANSFER,
        HostPermission.DRIVE_FILE_MOVE, HostPermission.DRIVE_FILE_RENAME, HostPermission.DRIVE_FOLDER_TRASH,
        HostPermission.DRIVE_FOLDER_MOVE, HostPermission.DRIVE_FOLDER_RENAME, HostPermission.DRIVE_FOLDER_CREATE, HostPermission.DRIVE_SIDECAR_WRITE,
        HostPermission.LOCAL_CLEANUP_RULES, HostPermission.SELECTED_MEDIA_READ, HostPermission.ISOLATED_WASM
    )
}

data class HostCapabilityRequest(
    val capability: UnifiedPluginCapability,
    /** Explicit ID is required whenever more than one enabled provider exists. */
    val providerKey: String? = null,
    /** Granted by the trusted call site, not by plugin manifest permissions. */
    val hostPermissions: Set<HostPermission> = emptySet(),
    val userInitiated: Boolean = false,
    val timeoutMillis: Long = 120_000L
)

data class HostInvocationTicket(
    val requestId: Long,
    val capability: UnifiedPluginCapability,
    val providerKey: String,
    val version: String,
    val publisherFingerprint: String?,
    val packageEvidence: String?,
    val permission: HostPermission,
    val epoch: Long,
    val startNanos: Long,
    val timeoutNanos: Long
)

data class HostCapabilityState(
    val declared: Boolean,
    val supported: Boolean,
    val enabled: Boolean,
    val callable: Boolean
)

/**
 * One admission / completion gate around existing trusted adapters.
 * It NEVER executes data from a plugin itself. SitePluginRuntime/WebView,
 * Drive website and directory adapters, TMDB host delegation, declarative media and
 * isolated Wasm keep their own narrower validation and cancellation logic.
 */
class HostCapabilityDispatcher(
    private val registry: () -> UnifiedPluginRegistry,
    private val verifiedEvidence: (UnifiedPluginEntry) -> String? = { null },
    private val clock: () -> Long = System::nanoTime,
    private val selectedProvider: (UnifiedPluginCapability) -> HostProviderSelection = {
        HostProviderSelection(HostProviderSelectionStatus.NONE)
    }
) {
    private val sequence = AtomicLong()
    private val epochs = mutableMapOf<String, Long>()
    // Exact ticket binding prevents caller-created tickets from extending the
    // timeout, replacing a provider or prematurely consuming a live result.
    private val pending = mutableMapOf<Long, HostInvocationTicket>()
    private val typedInputs = mutableMapOf<Long, HostCapabilityInput>()
    private val hexHash = Regex("[a-f0-9]{64}")

    /** An enabled declaration is not sufficient; host support and proof are independent. */
    fun state(providerKey: String, capability: UnifiedPluginCapability): HostCapabilityState {
        val entry = registry().all().find { it.registryKey == providerKey }
            ?: return HostCapabilityState(false, false, false, false)
        val declared = capability in entry.capabilities
        val supported = declared && HostCapabilityPolicy.permission(entry.family, capability) != null
        val enabled = supported && entry.enabled
        val verified = entry.family != PluginFamily.EXTENSION ||
            verifiedEvidence(entry)?.matches(hexHash) == true
        return HostCapabilityState(declared, supported, enabled, enabled && verified)
    }

    /** Only an existing, verified provider can authorize a known host adapter route. */
    fun authorize(request: HostCapabilityRequest): UnifiedPluginEntry {
        require(request.timeoutMillis in 100L..600_000L) { "插件调用超时范围无效" }
        val values = registry()
        val declared = values.declaredProviders(request.capability.id, request.capability.apiVersion)
        if (declared.isEmpty()) {
            val otherVersion = values.all().any { entry -> entry.capabilities.any {
                it.id == request.capability.id
            } }
            fail(if (otherVersion) HostDispatchError.ABI_MISMATCH else HostDispatchError.NO_PROVIDER,
                if (otherVersion) "插件能力协议版本不匹配" else "没有提供此能力的插件")
        }
        // User-owned saved choices are identity-pinned. A changed signer,
        // version or package requires review, never fallback to the first provider.
        val saved = if (request.providerKey == null) selectedProvider(request.capability)
            else HostProviderSelection(HostProviderSelectionStatus.NONE)
        if (saved.status == HostProviderSelectionStatus.REVIEW_REQUIRED) {
            fail(HostDispatchError.PROVIDER_REVIEW_REQUIRED, "原能力提供者已变化，请重新选择")
        }
        val chosen = request.providerKey ?: saved.registryKey
        val entry = if (chosen != null) {
            declared.find { it.registryKey == chosen }
                ?: fail(HostDispatchError.NO_PROVIDER, "指定插件未声明该能力")
        } else {
            val enabled = declared.filter { it.enabled }
            if (enabled.size != 1) fail(
                if (enabled.size > 1) HostDispatchError.AMBIGUOUS_PROVIDER else HostDispatchError.NOT_ENABLED,
                if (enabled.size > 1) "需要明确选择能力提供者" else "没有已启用的能力提供者"
            )
            enabled.single()
        }
        if (request.capability.id in setOf("drive.folder.list", "drive.file.search", "drive.share.transfer", "drive.file.move", "drive.file.rename", "drive.folder.trash",
                "drive.folder.create", "drive.folder.move", "drive.folder.rename", "drive.sidecar.write") &&
            entry.registryKey != "drives:quark") {
            fail(HostDispatchError.UNVERIFIED, "网盘能力提供者未验证")
        }
        if (!entry.enabled) fail(HostDispatchError.NOT_ENABLED, "插件未启用")
        val permission = HostCapabilityPolicy.permission(entry.family, request.capability)
            ?: fail(HostDispatchError.UNSUPPORTED, "宿主不支持该插件能力")
        if (permission !in request.hostPermissions ||
            HostCapabilityPolicy.requiresGesture(permission) && !request.userInitiated) {
            fail(HostDispatchError.PERMISSION_DENIED, "该插件操作缺少宿主授权或用户操作")
        }
        if (entry.family == PluginFamily.EXTENSION &&
            verifiedEvidence(entry)?.matches(hexHash) != true) {
            fail(HostDispatchError.UNVERIFIED, "扩展插件签名快照不可验证")
        }
        return entry
    }

    @Synchronized fun begin(request: HostCapabilityRequest): HostInvocationTicket {
        val entry = authorize(request)
        val id = sequence.incrementAndGet()
        val ticket = HostInvocationTicket(id, request.capability, entry.registryKey, entry.version,
            entry.publisherFingerprint, verifiedEvidence(entry),
            requireNotNull(HostCapabilityPolicy.permission(entry.family, request.capability)),
            epochs[entry.registryKey] ?: 0L, clock(), request.timeoutMillis * 1_000_000L)
        pending[id] = ticket
        return ticket
    }

    /** Typed, ABI-v1 preflight in addition to the original host permission check. */
    fun authorizeTyped(request: HostCapabilityRequest, input: HostCapabilityInput):
        UnifiedPluginEntry {
        if (!HostCapabilityContracts.inputValid(request.capability, input)) {
            fail(HostDispatchError.INVALID_OUTPUT, "插件输入不符合宿主能力协议")
        }
        return authorize(request)
    }

    @Synchronized fun beginTyped(request: HostCapabilityRequest,
                                 input: HostCapabilityInput): HostTypedTicket {
        if (!HostCapabilityContracts.inputValid(request.capability, input)) {
            fail(HostDispatchError.INVALID_OUTPUT, "插件输入不符合宿主能力协议")
        }
        val ticket = begin(request)
        typedInputs[ticket.requestId] = input
        return HostTypedTicket(ticket, input)
    }

    @Synchronized fun completeTyped(ticket: HostTypedTicket,
                                    output: HostCapabilityOutput): HostCapabilityOutput {
        val activeInput = typedInputs[ticket.invocation.requestId]
        if (activeInput != ticket.input || pending[ticket.invocation.requestId] != ticket.invocation) {
            fail(HostDispatchError.STALE, "插件请求或输入已变化")
        }
        return complete(ticket.invocation, output) {
            HostCapabilityContracts.outputValid(ticket.invocation.capability,
                activeInput, it, ticket.invocation)
        }
    }

    /** On disable, upgrade, rollback, delete or context switch invalidate outstanding results. */
    @Synchronized fun invalidate(providerKey: String) {
        epochs[providerKey] = (epochs[providerKey] ?: 0L) + 1L
        // A no-longer-current provider must not retain old in-flight tickets
        // or typed inputs until an abandoned WebView/worker eventually replies.
        // Completion/cancellation of the old ticket now returns STALE.
        val obsolete = pending.values.filter { it.providerKey == providerKey }
            .map { it.requestId }
        obsolete.forEach { id ->
            pending.remove(id)
            typedInputs.remove(id)
        }
    }

    @Synchronized fun cancel(ticket: HostInvocationTicket) {
        if (pending[ticket.requestId] == ticket) {
            pending.remove(ticket.requestId)
            typedInputs.remove(ticket.requestId)
        }
    }

    @Synchronized fun cancelTyped(ticket: HostTypedTicket) {
        if (typedInputs[ticket.invocation.requestId] == ticket.input) {
            cancel(ticket.invocation)
        }
    }

    fun isCurrent(ticket: HostInvocationTicket): Boolean = areCurrent(listOf(ticket))

    // A single fresh registry and one proof per provider per check. Nothing is
    // cached across calls, including individual directory reads and writes.
    @Synchronized internal fun areCurrent(tickets: List<HostInvocationTicket>): Boolean {
        if (tickets.isEmpty()) return false
        for (ticket in tickets) {
            if (pending[ticket.requestId] != ticket) return false
            if (clock() - ticket.startNanos > ticket.timeoutNanos) return false
        }
        val entries = registry().all().associateBy { it.registryKey }
        return tickets.groupBy { it.providerKey }.all { (key,group) ->
            val entry = entries[key] ?: return false
            val evidence = verifiedEvidence(entry)
            entry.enabled && group.all { ticket ->
                clock() - ticket.startNanos <= ticket.timeoutNanos &&
                    ticket.capability in entry.capabilities &&
                    HostCapabilityPolicy.permission(entry.family,ticket.capability) == ticket.permission &&
                    entry.version == ticket.version && entry.publisherFingerprint == ticket.publisherFingerprint &&
                    evidence == ticket.packageEvidence && ticket.epoch == (epochs[key] ?: 0L)
            }
        }
    }

    @Synchronized fun <T> complete(ticket: HostInvocationTicket, output: T,
                                   outputValid: (T) -> Boolean = { true }): T {
        if (pending[ticket.requestId] != ticket)
            fail(HostDispatchError.STALE, "插件请求身份不匹配或已取消")
        pending.remove(ticket.requestId)
        typedInputs.remove(ticket.requestId)
        // Recheck all identity fields AFTER the adapter's work and BEFORE publishing UI data.
        val entry = registry().all().find { it.registryKey == ticket.providerKey }
        if (entry == null || !entry.enabled || ticket.capability !in entry.capabilities ||
            HostCapabilityPolicy.permission(entry.family, ticket.capability) != ticket.permission ||
            entry.version != ticket.version ||
            entry.publisherFingerprint != ticket.publisherFingerprint ||
            verifiedEvidence(entry) != ticket.packageEvidence ||
            ticket.epoch != (epochs[ticket.providerKey] ?: 0L)) {
            fail(HostDispatchError.STALE, "插件版本或状态已变化，本次结果已废止")
        }
        if (clock() - ticket.startNanos > ticket.timeoutNanos)
            fail(HostDispatchError.TIMEOUT, "插件执行超时，本次结果已废止")
        if (!outputValid(output)) fail(HostDispatchError.INVALID_OUTPUT, "插件输出不符合能力协议")
        return output
    }

    /**
     * Trusted native/metadata adapters return their established Kotlin model.
     * The typed receipt proves the requested operation completed against the
     * same signer and state, NOT that the plugin receives a server response.
     */
    fun <T> executeTypedRead(request: HostCapabilityRequest, input: HostCapabilityInput,
                             adapter: () -> T): T {
        val typed = beginTyped(request, input)
        try {
            val value = adapter()
            completeTyped(typed, HostCapabilityOutput.Acknowledged(request.capability.id))
            return value
        } finally {
            cancelTyped(typed)
        }
    }

    /** Host may supply an existing adapter implementation; no untrusted plugin code runs here. */
    fun <T> execute(request: HostCapabilityRequest, adapter: () -> T,
                    outputValid: (T) -> Boolean = { true }): T {
        val ticket = begin(request)
        try {
            val result = adapter()
            return complete(ticket, result, outputValid)
        } finally {
            cancel(ticket)
        }
    }

    private fun fail(code: HostDispatchError, message: String): Nothing =
        throw HostDispatchException(code, message)
}
