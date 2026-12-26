package com.rexmee.app.core.plugins

import com.rexmee.app.core.*
import com.rexmee.app.core.extensions.CleanupResult
import com.rexmee.app.storage.ExtensionPackageStore

internal class MediaCleanupProvider(
    private val store: ExtensionPackageStore,
    private val dispatcher: HostCapabilityDispatcher,
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage,
    private val submit: ((String) -> Unit)? = null
) {
    fun clean(area: String, cookie: String?, agent: String?, sameSession: () -> Boolean,
              cancelled: () -> Boolean, progress: (ExecutionStage) -> Unit): CleanupResult {
        fun stop(message: String) = CleanupResult(0, 0, message)
        synchronized(QuarkMoveGate.monitor) {
            if (QuarkMoveGate.active) return stop("已有网盘操作正在执行")
            QuarkMoveGate.active = true
        }
        val tickets = mutableListOf<HostInvocationTicket>()
        fun begin(id: String, key: String, permission: HostPermission) =
            dispatcher.begin(HostCapabilityRequest(UnifiedPluginCapability(id), key,
                setOf(permission), userInitiated = true, timeoutMillis = 600_000L)).also { tickets.add(it) }
        try {
            val plugin = begin("media.folder.cleanup", "extensions:org.rexmee.media-cleanup",
                HostPermission.LOCAL_CLEANUP_RULES)
            val rules = store.cleanupRules(requireNotNull(plugin.packageEvidence))
            val marks = store.markRules()
            begin("drive.folder.list", "drives:quark", HostPermission.DRIVE_FOLDER_READ)
            begin("drive.folder.trash", "drives:quark", HostPermission.DRIVE_FOLDER_TRASH)
            fun current() = sameSession() && tickets.all(dispatcher::isCurrent) &&
                store.markRules().packageHash == marks.packageHash
            val drive = QuarkCleanupDrive(cookie, agent, reader, ::current, cancelled, submit)
            return rules.cleanFolders(area, drive,
                { marks.effective(it).state == LibraryCareState.NORMAL }, cancelled, progress)
        } catch (_: Exception) {
            return stop("请从官方目录安装并启用 Media Cleanup、Media Organizer 和夸克网盘 1.6.0 或更新版本")
        } finally {
            tickets.forEach(dispatcher::cancel)
            synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active = false }
        }
    }
}
