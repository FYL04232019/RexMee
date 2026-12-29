package com.rexmee.app.core

import com.rexmee.app.storage.ExtensionPackageStore
import com.rexmee.app.core.plugins.HostCapabilityDispatcher
import com.rexmee.app.core.plugins.HostCapabilityRequest
import com.rexmee.app.core.plugins.HostCapabilityInput
import com.rexmee.app.core.plugins.HostPermission
import com.rexmee.app.core.plugins.UnifiedPluginCapability

/**
 * Host-side metadata capability contract. App entry points request capabilities,
 * not a particular TMDB screen or an independent cloud-file picker.
 *
 * Stage A registers the existing trusted in-process TMDB implementation.
 * No imported .rxp receives network permissions, credentials, or cloud access.
 */
internal data class MetadataCapability(val id: String, val version: Int = 1)

internal object MetadataCapabilityIds {
    val CATALOG = MetadataCapability("metadata.catalog.discover")
    val SEARCH = MetadataCapability("metadata.movie.search")
    val DETAIL = MetadataCapability("metadata.movie.detail")
    val TITLES = MetadataCapability("metadata.movie.titles")
    val IMAGES = MetadataCapability("metadata.movie.images")
    val IMAGE_DOWNLOAD = MetadataCapability("metadata.image.download")
    val ALL = setOf(CATALOG, SEARCH, DETAIL, TITLES, IMAGES, IMAGE_DOWNLOAD)
}

internal data class MetadataProviderDescriptor(
    val id: String,
    val capabilities: Set<MetadataCapability>
)

internal interface MetadataCapabilityProvider {
    val descriptor: MetadataProviderDescriptor

    fun discover(category: DiscoveryCategory, page: Int, token: String): DiscoveryResult
    fun searchTitles(keyword: String, page: Int, token: String): DiscoveryResult
    fun searchMovie(identity: MovieIdentity, token: String): List<DiscoveryTitle>
    fun movieDetail(movieId: Int, token: String): TmdbMovieMetadata
    fun movieTitles(movieId: Int, fallbackOriginal: String, token: String): List<MovieTitleChoice>
    fun movieImages(movieId: Int, token: String): TmdbArtworkGallery
    fun downloadImage(url: String): ByteArray
}

/** Host-only TMDB provider, preserving original endpoints and response parsing. */
internal object BuiltinTmdbMetadataProvider : MetadataCapabilityProvider {
    override val descriptor = MetadataProviderDescriptor("builtin.tmdb", MetadataCapabilityIds.ALL)
    fun discoveryDetail(key: DiscoveryKey, token: String) = DiscoveryCatalog.detail(key, token)
    override fun discover(category: DiscoveryCategory, page: Int, token: String) =
        DiscoveryCatalog.load(category, page, token)
    override fun searchTitles(keyword: String, page: Int, token: String) =
        DiscoveryCatalog.searchTitles(keyword, page, token)
    override fun searchMovie(identity: MovieIdentity, token: String) =
        TmdbMovieLookup.search(identity, token)
    override fun movieDetail(movieId: Int, token: String) =
        TmdbMovieScraper.load(movieId, token)
    override fun movieTitles(movieId: Int, fallbackOriginal: String, token: String) =
        TmdbMovieTitles.load(movieId, fallbackOriginal, token)
    override fun movieImages(movieId: Int, token: String) =
        TmdbArtworkGallery.load(movieId, token)
    override fun downloadImage(url: String) = TmdbMovieScraper.downloadImage(url)
}

/** Imported TMDB .rxp remains declarative; host executes only known TMDB APIs. */
/**
 * Single host authority. Multiple providers never silently use last-installed-wins.
 * Tokens stay within the trusted app and are not passed to imported extensions.
 * Only the explicitly verified TMDB declarative .rxp can select this adapter;
 * imported packages never receive tokens, network access or HTTP response bytes.
 */
internal object MetadataCapabilityHost {
    @Volatile private var installed: ExtensionPackageStore? = null
    @Volatile private var hostDispatcher: HostCapabilityDispatcher? = null

    /** One process-wide host registry, never an external plugin token bridge. */
    fun bind(store: ExtensionPackageStore, dispatcher: HostCapabilityDispatcher? = null) {
        installed = store
        hostDispatcher = dispatcher
    }

    internal fun clearForTests() {
        installed = null
        hostDispatcher = null
    }

    fun providersFor(capability: MetadataCapability): List<MetadataProviderDescriptor> {
        require(capability in MetadataCapabilityIds.ALL) { "未知的元数据能力" }
        val store = installed ?: return emptyList()
        val snapshot = runCatching { store.metadataSnapshot() }.getOrNull() ?: return emptyList()
        return if (capability.id in snapshot.capabilities)
            listOf(MetadataProviderDescriptor(snapshot.pluginId, MetadataCapabilityIds.ALL))
        else emptyList()
    }

    private fun <T> run(
        capability: MetadataCapability,
        operation: (com.rexmee.app.storage.MetadataPluginSnapshot) -> T
    ): T {
        val store = installed ?: throw IllegalStateException("TMDB 插件尚未初始化")
        val before = store.metadataSnapshot()
        require(capability.id in before.capabilities) { "TMDB 插件未提供该能力" }
        // This host call retains the token in trusted RexMee code: the generic
        // dispatcher receives only an ID/version, never credentials or payload.
        val gate = hostDispatcher
        val result = if (gate == null) operation(before) else gate.executeTypedRead(
            HostCapabilityRequest(UnifiedPluginCapability(capability.id, capability.version),
                providerKey = "extensions:" + before.pluginId,
                hostPermissions = setOf(HostPermission.METADATA_HOST_READ)),
            HostCapabilityInput.MetadataRead(capability.id),
            { operation(before) }
        )
        val after = store.metadataSnapshot()
        check(after.packageHash == before.packageHash) { "TMDB 插件在请求期间已变更" }
        return result
    }

    fun discoveryDetail(key: DiscoveryKey, token: String) = run(MetadataCapabilityIds.CATALOG) {
        BuiltinTmdbMetadataProvider.discoveryDetail(key, token)
    }

    fun discover(category: DiscoveryCategory, page: Int, token: String): DiscoveryResult =
        run(MetadataCapabilityIds.CATALOG) {
            BuiltinTmdbMetadataProvider.discover(category, page, token)
        }

    fun searchTitles(keyword: String, page: Int, token: String): DiscoveryResult =
        run(MetadataCapabilityIds.SEARCH) {
            BuiltinTmdbMetadataProvider.searchTitles(keyword, page, token)
        }

    private fun lookup(snapshot: com.rexmee.app.storage.MetadataPluginSnapshot) =
        com.rexmee.app.core.extensions.CatalogLookup(org.json.JSONObject(requireNotNull(installed)
            .operationData(snapshot.pluginId,MetadataCapabilityIds.CATALOG.id,"discover",snapshot.packageHash,"hierarchy")))

    fun findMovie(external: String, token: String): Int = run(MetadataCapabilityIds.CATALOG) { snapshot ->
        lookup(snapshot).resolve("movie",external,snapshot.rules.locale) { DiscoveryCatalog.readRelative(it,token) }
    }

    fun searchMovie(identity: MovieIdentity, token: String): List<DiscoveryTitle> =
        run(MetadataCapabilityIds.SEARCH) { snapshot ->
            TmdbMovieLookup.search(identity,token,lookup(snapshot).year("movie",identity.year))
        }

    fun movieDetail(movieId: Int, token: String): TmdbMovieMetadata =
        run(MetadataCapabilityIds.DETAIL) {
            BuiltinTmdbMetadataProvider.movieDetail(movieId, token)
        }

    fun movieTitles(movieId: Int, fallbackOriginal: String, token: String): List<MovieTitleChoice> =
        run(MetadataCapabilityIds.TITLES) {
            BuiltinTmdbMetadataProvider.movieTitles(movieId, fallbackOriginal, token)
        }

    fun movieImages(movieId: Int, token: String): TmdbArtworkGallery =
        run(MetadataCapabilityIds.IMAGES) {
            BuiltinTmdbMetadataProvider.movieImages(movieId, token)
        }

    fun downloadImage(url: String): ByteArray =
        run(MetadataCapabilityIds.IMAGE_DOWNLOAD) {
            BuiltinTmdbMetadataProvider.downloadImage(url)
        }
}
