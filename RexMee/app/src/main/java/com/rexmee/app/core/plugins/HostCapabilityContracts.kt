package com.rexmee.app.core.plugins

import java.net.URI

/**
 * U3c: closed host-owned input/output envelope for ABI v1.
 *
 * The envelope never contains credentials, cloud URLs, raw media bytes or a
 * mutable plugin-defined class. Existing adapters retain their own deeper
 * validation for page rules, media headers and TMDB server responses.
 */
sealed interface HostCapabilityInput {
    data class Site(val siteId: String, val operationId: String) : HostCapabilityInput
    data class DriveWebsite(val officialUrl: String) : HostCapabilityInput
    data class DriveFolder(val folderId: String, val page: Int) : HostCapabilityInput
    data class DriveSearch(val query: String, val page: Int) : HostCapabilityInput
    data class DriveSearchPath(val folderId: String) : HostCapabilityInput
    data class MetadataRead(val operationId: String) : HostCapabilityInput
    data class Filename(val name: String) : HostCapabilityInput
    data class MovieNaming(val name: String, val title: String, val year: Int, val tmdbId: Int) : HostCapabilityInput
    data class SelectedMedia(val fileId: String, val name: String) : HostCapabilityInput
    data class I32Binary(val left: Int, val right: Int) : HostCapabilityInput
}

sealed interface HostCapabilityOutput {
    /** Host confirmation, not proof of login or permission to post on a website. */
    data class Acknowledged(val operationId: String) : HostCapabilityOutput
    data class FilenameResult(
        val pluginId: String,
        val pluginVersion: String,
        val capabilityId: String,
        val originalName: String,
        val tagCount: Int,
        val suggestedName: String?
    ) : HostCapabilityOutput
    data class MovieNamingResult(
        val request: HostCapabilityInput.MovieNaming,
        val folder: String,
        val filename: String,
        val packageHash: String
    ) : HostCapabilityOutput
    data class StreamResult(
        val pluginId: String,
        val pluginVersion: String,
        val packageHash: String,
        val fileName: String,
        val trackCount: Int,
        val comparisonCount: Int,
        val suggestedName: String?
    ) : HostCapabilityOutput
    data class I32Result(
        val value: Int,
        val isolatedPid: Int,
        val isolatedUid: Int
    ) : HostCapabilityOutput
}

data class HostTypedTicket(
    val invocation: HostInvocationTicket,
    val input: HostCapabilityInput
)

object HostCapabilityContracts {
    private val fileIdPattern = Regex("[A-Za-z0-9_-]{1,128}")
    private val hashPattern = Regex("[a-f0-9]{64}")

    private fun safeFileName(name: String): Boolean =
        name.length in 1..1024 && name.none {
            it == '/' || it == '\\' || it == '\n' || it == '\r' || it == '\u0000' ||
                it.isISOControl()
        }

    private fun validHttpsWebsite(url: String): Boolean = try {
        val uri = URI(url)
        uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.host!!.contains('.') && uri.port == -1 && uri.userInfo == null
    } catch (_: Exception) { false }

    fun inputValid(capability: UnifiedPluginCapability, input: HostCapabilityInput): Boolean {
        if (capability.apiVersion != 1) return false
        return when (capability.id) {
            "site.page.open", "site.search.navigate", "site.search.results",
            "site.thread.inspect", "site.share.extract", "site.thread.reply" ->
                input is HostCapabilityInput.Site &&
                    input.siteId.matches(Regex("[a-z][a-z0-9-]{2,47}")) &&
                    input.operationId == capability.id
            "drive.website.login" ->
                input is HostCapabilityInput.DriveWebsite && validHttpsWebsite(input.officialUrl)
            "drive.folder.list" ->
                input is HostCapabilityInput.DriveFolder &&
                    input.folderId.matches(fileIdPattern) && input.page in 1..1000
            "drive.file.search" -> when (input) {
                is HostCapabilityInput.DriveSearch -> input.query.trim().length in 1..120 &&
                    input.query.trim().none { it.code < 32 } && input.page in 1..1000
                is HostCapabilityInput.DriveSearchPath -> input.folderId.matches(fileIdPattern)
                else -> false
            }
            "metadata.catalog.discover", "metadata.movie.search", "metadata.movie.detail",
            "metadata.movie.titles", "metadata.movie.images", "metadata.image.download" ->
                input is HostCapabilityInput.MetadataRead && input.operationId == capability.id
            "media.filename.parse", "media.naming.suggest" ->
                input is HostCapabilityInput.Filename && safeFileName(input.name)
            "media.naming.plan" -> input is HostCapabilityInput.MovieNaming &&
                safeFileName(input.name) && safeFileName(input.title) &&
                input.year in 1900..2099 && input.tmdbId > 0
            "media.stream.inspect" -> false
            "compute.i32.binary" -> input is HostCapabilityInput.I32Binary
            else -> false
        }
    }

    fun outputValid(
        capability: UnifiedPluginCapability,
        input: HostCapabilityInput,
        output: HostCapabilityOutput,
        ticket: HostInvocationTicket
    ): Boolean {
        if (!inputValid(capability, input) || capability != ticket.capability) return false
        return when (input) {
            is HostCapabilityInput.Site ->
                output is HostCapabilityOutput.Acknowledged &&
                    output.operationId == input.operationId &&
                    ticket.providerKey == "sites:" + input.siteId
            is HostCapabilityInput.DriveFolder, is HostCapabilityInput.DriveSearch,
            is HostCapabilityInput.DriveSearchPath ->
                output is HostCapabilityOutput.Acknowledged &&
                    output.operationId == capability.id && ticket.providerKey == "drives:quark"
            is HostCapabilityInput.DriveWebsite, is HostCapabilityInput.MetadataRead ->
                output is HostCapabilityOutput.Acknowledged &&
                    output.operationId == capability.id
            is HostCapabilityInput.Filename ->
                output is HostCapabilityOutput.FilenameResult &&
                    output.pluginId == ticket.providerKey.removePrefix("extensions:") &&
                    ticket.providerKey.startsWith("extensions:") &&
                    output.pluginVersion == ticket.version &&
                    output.capabilityId == capability.id &&
                    output.originalName == input.name &&
                    output.tagCount in 0..512 &&
                    (output.suggestedName == null || safeFileName(output.suggestedName))
            is HostCapabilityInput.MovieNaming ->
                output is HostCapabilityOutput.MovieNamingResult && output.request == input &&
                    ticket.providerKey == "extensions:org.rexmee.media-intelligence" &&
                    output.packageHash == ticket.packageEvidence &&
                    safeFileName(output.folder) && safeFileName(output.filename)
            is HostCapabilityInput.SelectedMedia -> false
            is HostCapabilityInput.I32Binary ->
                output is HostCapabilityOutput.I32Result &&
                    ticket.providerKey.startsWith("extensions:") &&
                    ticket.packageEvidence?.matches(hashPattern) == true &&
                    output.isolatedPid > 0 && output.isolatedUid > 0
        }
    }
}
