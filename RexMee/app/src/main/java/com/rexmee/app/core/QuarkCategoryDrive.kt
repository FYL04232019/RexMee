package com.rexmee.app.core

import com.rexmee.app.core.extensions.CategoryInventory
import com.rexmee.app.core.extensions.CategoryPlan

/** Quark adapter: metadata listings, one create submission and identity verification.
 * It does not choose any category names or decide to create a directory. */
internal class QuarkCategoryDrive(
    private val cookie: String?, private val agent: String?,
    private val reader: (String, Int, String?, String?) -> QuarkDrivePage,
    private val current: () -> Boolean,
    private val submit: (String, String, String?, String?) -> Unit
) {
    private fun list(id: String): List<QuarkDriveEntry> =
        try { QuarkDualLibraryScanner.cleanupListing(id,cookie,agent,{ !current() },reader) }
        catch (e: Exception) { throw IllegalArgumentException("目录清单不完整、身份异常或重复项目",e) }

    fun read(area: String): CategoryInventory {
        check(current()) { "插件授权已变化或操作已取消" }
        fun rootOf(rows: List<QuarkDriveEntry>): QuarkDriveEntry =
            rows.filter { it.name.equals(area,ignoreCase = true) }
                .singleOrNull()?.takeIf { it.name == area && it.isDirectory }
                ?: error("未找到唯一完整的 $area 根目录")
        val roots = list("0")
        val root = rootOf(roots)
        val rows = list(root.fid)
        val rootIds = roots.map { it.fid }.toSet()
        require(rows.map { it.fid }.toSet().size == rows.size &&
            rows.none { it.fid in rootIds }) { "目录身份不唯一" }
        require(rootOf(list("0")) == root) { "读取期间根目录已变化，请重新审核" }
        check(current()) { "插件授权已变化或操作已取消" }
        return CategoryInventory(root,rows.toSet())
    }

    fun create(plan: CategoryPlan) {
        check(current()) { "插件授权已变化或操作已取消" }
        submit(plan.before.root.fid,plan.name,cookie,agent)
    }

    fun verify(area: String, plan: CategoryPlan): Boolean {
        val after = read(area)
        val before = plan.before
        val created = after.children.filter { it.name.equals(plan.name,ignoreCase = true) }.singleOrNull()
            ?: return false
        return after.root.fid == before.root.fid && after.root.parentFid == before.root.parentFid &&
            created.isDirectory && created.name == plan.name && created.parentFid == before.root.fid &&
            before.children.none { it.fid == created.fid } &&
            after.children - created == before.children
    }
}
