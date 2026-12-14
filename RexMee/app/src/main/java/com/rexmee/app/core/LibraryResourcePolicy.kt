package com.rexmee.app.core

import android.content.Context
import com.rexmee.app.core.extensions.MediaOrganizerRules
import com.rexmee.app.storage.ExtensionPackageStore

enum class LibraryCareState { NORMAL, PROTECTED, RESTRICTED }
data class LibraryCareInfo(val state: LibraryCareState, val reason: String, val origin: String = "")
internal class LibraryCareBlocked(val detail: String) : Exception(detail)

/** Read the enabled signed recipe. Never infer permission from a stored file status. */
internal object LibraryResourcePolicy {
    @Volatile var store: ExtensionPackageStore? = null
    @Suppress("UNUSED_PARAMETER")
    fun rules(ctx: Context): MediaOrganizerRules = try {
        requireNotNull(store).markRules()
    } catch (_: Exception) {
        throw LibraryCareBlocked("请从官方目录更新并启用 Media Organizer 1.1.0")
    }
    fun inspect(ctx: Context, file: ScannedCloudItem) = rules(ctx).effective(file.path)
    fun guard(ctx: Context, vararg paths: String) {
        val rules = rules(ctx)
        paths.forEach { rules.guardPath(it) }
    }
    fun requirePublishable(ctx: Context, file: ScannedCloudItem) = guard(ctx, file.path)
    fun requireRenameSafe(ctx: Context, file: ScannedCloudItem) = guard(ctx, file.path)
    fun publicationBlockReason(ctx: Context, file: ScannedCloudItem): String? = try {
        requirePublishable(ctx, file)
        null
    } catch (e: LibraryCareBlocked) { e.detail }
    fun canPublish(ctx: Context, file: ScannedCloudItem) = publicationBlockReason(ctx, file) == null
}
