package com.rexmee.app.core

internal class QuarkFileMoveRejected(message: String) : Exception(message)

/** Quark transport for a single confirmed file move. */
internal object QuarkFileMove {
    fun moveAndWait(fid: String, destination: String, cookie: String?, ua: String?): String {
        return try {
            val task = DriveMutationHost.session().move(fid,destination,cookie,ua)
            if (task != null) {
                repeat(10) {
                    val state = try { QuarkShareTransfer.task(task, cookie, ua).state }
                        catch (_: Exception) { QuarkTransferState.UNKNOWN }
                    if (state != QuarkTransferState.PENDING && state != QuarkTransferState.RUNNING) return ""
                    try {
                        Thread.sleep(700)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return ""
                    }
                }
            }
            ""
        } catch (error: Exception) {
            (error as? QuarkFileMoveRejected)?.message ?: (error as? IllegalStateException)?.message ?: "请求状态未知"
        }
    }

}
