package com.rexmee.app.core

import com.rexmee.app.core.extensions.CleanupDrive

/** Quark adapter scoped to one authorized cleanup session. No public arbitrary-file delete. */
internal class QuarkCleanupDrive(
    private val cookie: String?,
    private val agent: String?,
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage,
    private val current: () -> Boolean,
    private val cancelled: () -> Boolean,
    private val submit: ((String) -> Unit)? = null
) : CleanupDrive {
    override fun list(id: String) = QuarkDualLibraryScanner.cleanupListing(id, cookie, agent,
        { cancelled() || !current() }, reader)

    override fun trash(folder: QuarkDriveEntry) {
        check(synchronized(QuarkMoveGate.monitor) { QuarkMoveGate.active })
        require(folder.isDirectory && folder.parentFid != "0" && folder.fid != "0" &&
            QuarkDriveBrowser.validFolderId(folder.fid) && !cancelled() && current())
        submit?.let { it(folder.fid); return }
        val taskId = sendOnce(folder.fid, cookie, agent)
        if (taskId != null) awaitDeleteTask(taskId, cookie, agent) { cancelled() || !current() }
    }

    override fun absent(folder: QuarkDriveEntry): Boolean {
        val parent = requireNotNull(folder.parentFid)
        for (attempt in 0..5) {
            if (list(parent).none { it.fid == folder.fid || it.name == folder.name }) return true
            if (submit != null || cancelled() || !current()) break
            if (attempt < 5) Thread.sleep(1000)
        }
        return false
    }

    private fun sendOnce(fid: String, cookie: String?, agent: String?): String? =
        DriveMutationHost.session { !cancelled() && current() }.trash(fid,cookie,agent)

    /** Read-only polling of the accepted deletion task. Never a second POST. */
    private fun awaitDeleteTask(taskId: String, cookie: String?, agent: String?,
                                cancelled: () -> Boolean): QuarkTransferState {
        var state = QuarkTransferState.UNKNOWN
        for (attempt in 0 until 18) {
            if (cancelled()) return state
            state = try { QuarkShareTransfer.task(taskId, cookie, agent).state }
                catch (_: Exception) { QuarkTransferState.UNKNOWN }
            if (state == QuarkTransferState.DONE ||
                state == QuarkTransferState.FAILED) return state
            if (attempt < 17) try { Thread.sleep(1000) }
            catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return state
            }
        }
        return state
    }

}
