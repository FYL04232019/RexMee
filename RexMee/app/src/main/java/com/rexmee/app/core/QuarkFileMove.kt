package com.rexmee.app.core

internal class QuarkFileMoveRejected(message: String) : Exception(message)

/** Quark transport for a single confirmed file move. */
internal object QuarkFileMove {
    fun moveAndWait(fid: String, destination: String, cookie: String?, ua: String?): String {
        return try {
            val writer = DriveMutationHost.session()
            val task = writer.move(fid,destination,cookie,ua)
            writer.observe(DrivePollPurpose.MOVE, task, cookie, ua)
            ""
        } catch (error: Exception) {
            (error as? QuarkFileMoveRejected)?.message ?: (error as? IllegalStateException)?.message ?: "请求状态未知"
        }
    }

}
