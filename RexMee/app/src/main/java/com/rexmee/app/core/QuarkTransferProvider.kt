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
    private val ticket: HostInvocationTicket,
    private val pinned: DrivePluginSpec
) : AutoCloseable {
    fun checkCurrent() {
        if (!dispatcher.isCurrent(ticket) || QuarkShareTransfer.currentSpec() != pinned) {
            throw HostDispatchException(HostDispatchError.STALE,
                "夸克插件已停用、变更或预览已过期，请重新打开转存")
        }
    }

    private fun current(): DrivePluginSpec {
        checkCurrent()
        return pinned
    }

    private fun session() = DriveTransferSession(current(), current = ::current)

    val web = requireNotNull(pinned.webSession)
    val transfer = requireNotNull(pinned.shareTransfer)
    fun parseLink(raw: String): QuarkShareRef {
        checkCurrent()
        return web.parseLink(raw)
    }

    fun awaitTask(taskId: String, cookie: String?, ua: String?, cancelled: () -> Boolean) =
        session().awaitTask(DrivePollPurpose.TRANSFER, taskId, cookie, ua, cancelled)

    fun verify(target: String, name: String, ids: List<String>, cookie: String?, ua: String?): Boolean {
        checkCurrent()
        return QuarkShareTransfer.verify(target, name, ids) { page -> folder(target, page, cookie, ua) }
    }
    fun verifyBatch(target: String, count: Int, ids: List<String>, cookie: String?, ua: String?): Boolean {
        checkCurrent()
        return QuarkShareTransfer.verifyBatch(target, count, ids, transfer.maxBatch) { page ->
            folder(target, page, cookie, ua)
        }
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
        return QuarkDriveBrowser.executePage(pinned, parent, page, cookie, ua, current = ::current)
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
            val ticket = dispatcher.begin(request)
            val spec = QuarkShareTransfer.currentSpec()
            if (spec == null || spec.version != ticket.version || !dispatcher.isCurrent(ticket)) {
                dispatcher.cancel(ticket)
                throw HostDispatchException(HostDispatchError.UNSUPPORTED, QuarkShareTransfer.PLUGIN_REQUIRED)
            }
            return QuarkTransferProvider(dispatcher, ticket, spec)
        }
    }
}
