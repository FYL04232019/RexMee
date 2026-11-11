package com.rexmee.app.core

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
    fun searchMovie(identity: MovieIdentity, token: String): List<DiscoveryTitle>
    fun movieDetail(movieId: Int, token: String): TmdbMovieMetadata
    fun movieTitles(movieId: Int, fallbackOriginal: String, token: String): List<MovieTitleChoice>
    fun movieImages(movieId: Int, token: String): TmdbArtworkGallery
    fun downloadImage(url: String): ByteArray
}

/** Host-only TMDB provider, preserving original endpoints and response parsing. */
internal object BuiltinTmdbMetadataProvider : MetadataCapabilityProvider {
    override val descriptor = MetadataProviderDescriptor("builtin.tmdb", MetadataCapabilityIds.ALL)
    override fun discover(category: DiscoveryCategory, page: Int, token: String) =
        DiscoveryCatalog.load(category, page, token)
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

/**
 * Single host authority. Multiple providers never silently use last-installed-wins.
 * Tokens stay within the trusted app and are not passed to imported extensions.
 * Signed .rxp network/host-call support is NOT implied by this adapter.
 */
internal object MetadataCapabilityHost {
    private val providers: List<MetadataCapabilityProvider> = listOf(BuiltinTmdbMetadataProvider)

    fun providersFor(capability: MetadataCapability): List<MetadataProviderDescriptor> {
        require(capability in MetadataCapabilityIds.ALL) { "未知的元数据能力" }
        return providers.filter { capability in it.descriptor.capabilities }
            .map { it.descriptor }
    }

    private fun provider(capability: MetadataCapability): MetadataCapabilityProvider =
        providers.filter { capability in it.descriptor.capabilities }
            .singleOrNull() ?: throw IllegalStateException("元数据能力未启用或存在多个提供方")

    fun discover(category: DiscoveryCategory, page: Int, token: String): DiscoveryResult =
        provider(MetadataCapabilityIds.CATALOG).discover(category, page, token)
    fun searchMovie(identity: MovieIdentity, token: String): List<DiscoveryTitle> =
        provider(MetadataCapabilityIds.SEARCH).searchMovie(identity, token)
    fun movieDetail(movieId: Int, token: String): TmdbMovieMetadata =
        provider(MetadataCapabilityIds.DETAIL).movieDetail(movieId, token)
    fun movieTitles(movieId: Int, fallbackOriginal: String, token: String): List<MovieTitleChoice> =
        provider(MetadataCapabilityIds.TITLES).movieTitles(movieId, fallbackOriginal, token)
    fun movieImages(movieId: Int, token: String): TmdbArtworkGallery =
        provider(MetadataCapabilityIds.IMAGES).movieImages(movieId, token)
    fun downloadImage(url: String): ByteArray =
        provider(MetadataCapabilityIds.IMAGE_DOWNLOAD).downloadImage(url)
}
