package com.rexmee.app.core

import com.rexmee.app.core.plugins.HostCapabilityDispatcher
import com.rexmee.app.core.plugins.HostCapabilityRequest
import com.rexmee.app.core.plugins.HostDispatchError
import com.rexmee.app.core.plugins.HostDispatchException
import com.rexmee.app.core.plugins.HostInvocationTicket
import com.rexmee.app.core.plugins.HostPermission
import com.rexmee.app.core.plugins.UnifiedPluginCapability

/** A preview is tied to the enabled official provider that opened it. */
internal class QuarkTransferProvider private constructor(
    private val dispatcher: HostCapabilityDispatcher,
    private val ticket: HostInvocationTicket
) : AutoCloseable {
    fun checkCurrent() {
        if (!dispatcher.isCurrent(ticket)) {
            throw HostDispatchException(HostDispatchError.STALE,
                "夸克插件已停用、变更或预览已过期，请重新打开转存")
        }
    }

    private fun session(): DriveTransferSession {
        checkCurrent()
        val spec = QuarkShareTransfer.currentSpec()?.takeIf { it.version == ticket.version }
            ?: throw HostDispatchException(HostDispatchError.UNSUPPORTED, QuarkShareTransfer.PLUGIN_REQUIRED)
        return DriveTransferSession(spec, current = {
            checkCurrent()
            QuarkShareTransfer.currentSpec()
        })
    }

    fun task(taskId: String, cookie: String?, ua: String?): QuarkTransferTask = session().task(taskId, cookie, ua)

    fun verify(target: String, name: String, ids: List<String>, cookie: String?, ua: String?): Boolean {
        session()
        return QuarkShareTransfer.verify(target, name, ids, cookie, ua, ::checkCurrent)
    }
    fun verifyBatch(target: String, count: Int, ids: List<String>, cookie: String?, ua: String?): Boolean {
        session()
        return QuarkShareTransfer.verifyBatch(target, count, ids, cookie, ua, ::checkCurrent)
    }

    fun token(ref: QuarkShareRef, cookie: String?, ua: String?): String {
        checkCurrent()
        return session().token(ref, cookie, ua)
    }

    fun list(ref: QuarkShareRef, token: String, parent: String, page: Int,
             cookie: String?, ua: String?): QuarkSharePage {
        checkCurrent()
        return session().list(ref, token, parent, page, cookie, ua)
    }

    fun folder(parent: String, page: Int, cookie: String?, ua: String?): QuarkDrivePage {
        checkCurrent()
        return QuarkDriveBrowser.listFolder(parent, page, cookie, ua)
    }

    fun save(ref: QuarkShareRef, token: String, parent: String, entry: QuarkShareEntry,
             target: String, cookie: String?, ua: String?, onSubmitting: () -> Unit): String {
        checkCurrent()
        return session().save(ref, token, parent, listOf(entry), target, cookie, ua, batch = false) {
            checkCurrent()
            onSubmitting()
        }
    }

    fun saveBatch(ref: QuarkShareRef, token: String, entries: List<QuarkShareEntry>,
                  target: String, cookie: String?, ua: String?, onSubmitting: () -> Unit): String {
        checkCurrent()
        return session().save(ref, token, "0", entries, target, cookie, ua, batch = true) {
            checkCurrent()
            onSubmitting()
        }
    }

    override fun close() = dispatcher.cancel(ticket)

    companion object {
        val capability = UnifiedPluginCapability("drive.share.transfer")

        fun begin(dispatcher: HostCapabilityDispatcher): QuarkTransferProvider {
            val request = HostCapabilityRequest(capability, "drives:quark",
                setOf(HostPermission.DRIVE_SHARE_TRANSFER), userInitiated = true, timeoutMillis = 600_000L)
            return QuarkTransferProvider(dispatcher, dispatcher.begin(request))
        }
    }
}
