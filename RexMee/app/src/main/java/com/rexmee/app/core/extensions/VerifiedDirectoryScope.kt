package com.rexmee.app.core.extensions

/** The host write adapter can consume only the policy of the currently admitted
 * plan, on its execution thread. Never restore a stale or default recipe. */
internal object VerifiedDirectoryScope {
    private val active = ThreadLocal<DirectoryPolicy>()
    fun current(): DirectoryPolicy = requireNotNull(active.get()) { "缺少已审核的作品业务规则" }
    fun <T> run(directory: DirectoryPolicy, block: () -> T): T {
        check(active.get() == null) { "已有作品规则执行上下文" }
        active.set(directory)
        return try { block() } finally { active.remove() }
    }
}
