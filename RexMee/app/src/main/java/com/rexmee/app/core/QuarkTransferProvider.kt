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

    fun token(ref: QuarkShareRef, cookie: String?, ua: String?): String {
        checkCurrent()
        return QuarkShareTransfer.token(ref, cookie, ua)
    }

    fun list(ref: QuarkShareRef, token: String, parent: String, page: Int,
             cookie: String?, ua: String?): QuarkSharePage {
        checkCurrent()
        return QuarkShareTransfer.list(ref, token, parent, page, cookie, ua)
    }

    fun folder(parent: String, page: Int, cookie: String?, ua: String?): QuarkDrivePage {
        checkCurrent()
        return QuarkDriveBrowser.listFolder(parent, page, cookie, ua)
    }

    fun save(ref: QuarkShareRef, token: String, parent: String, entry: QuarkShareEntry,
             target: String, cookie: String?, ua: String?, onSubmitting: () -> Unit): String {
        checkCurrent()
        return QuarkShareTransfer.save(ref, token, parent, entry, target, cookie, ua) {
            checkCurrent()
            onSubmitting()
        }
    }

    fun saveBatch(ref: QuarkShareRef, token: String, entries: List<QuarkShareEntry>,
                  target: String, cookie: String?, ua: String?, onSubmitting: () -> Unit): String {
        checkCurrent()
        return QuarkShareTransfer.saveBatch(ref, token, "0", entries, target, cookie, ua) {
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
