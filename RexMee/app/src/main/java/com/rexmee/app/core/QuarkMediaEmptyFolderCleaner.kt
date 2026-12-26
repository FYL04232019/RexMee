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
        val writer = DriveMutationHost.session { !cancelled() && current() }
        val taskId = writer.trash(folder.fid,cookie,agent)
        writer.observe(DrivePollPurpose.CLEANUP, taskId, cookie, agent)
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
}
