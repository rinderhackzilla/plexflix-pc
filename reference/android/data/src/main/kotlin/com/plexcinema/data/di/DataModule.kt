package com.plexcinema.data.di

import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppLogger
import com.plexcinema.data.network.HttpClientFactory
import com.plexcinema.data.repository.DataStorePlexMetadataStore
import com.plexcinema.data.repository.ExternalTrendingRepositoryImpl
import com.plexcinema.data.repository.SeerrRepositoryImpl
import com.plexcinema.data.repository.PlexAuthRepositoryImpl
import com.plexcinema.data.repository.PlexMediaRepositoryImpl
import com.plexcinema.data.repository.PlexMetadataStore
import com.plexcinema.data.repository.PlexPlaybackBackendImpl
import com.plexcinema.data.repository.SettingsRepositoryImpl
import com.plexcinema.data.security.SecureStore
import com.plexcinema.domain.repository.ExternalTrendingRepository
import com.plexcinema.domain.repository.MediaRepository
import com.plexcinema.domain.repository.PlaybackBackend
import com.plexcinema.domain.repository.PlexAuthRepository
import com.plexcinema.domain.repository.SecretStorage
import com.plexcinema.domain.repository.SeerrRepository
import com.plexcinema.domain.repository.SettingsRepository
import com.plexcinema.domain.usecase.ActorDetailUseCase
import com.plexcinema.domain.usecase.DetailEnrichmentUseCase
import com.plexcinema.domain.usecase.DiscoverFeedUseCase
import com.plexcinema.domain.usecase.HomeHeroUseCase
import com.plexcinema.domain.usecase.PersonalRecommendationsUseCase
import com.plexcinema.domain.usecase.UnifiedSearchUseCase
import com.plexcinema.integrations.plex.PlexApiClient
import com.plexcinema.integrations.plex.PlexClientConfig
import com.plexcinema.integrations.plex.PlexJwtSigner
import com.plexcinema.integrations.plex.PlexMediaApi
import com.plexcinema.integrations.plex.PlexPlaybackApi
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindModule {
    @Binds
    abstract fun bindMediaRepository(impl: PlexMediaRepositoryImpl): MediaRepository

    @Binds
    abstract fun bindSeerrRepository(impl: SeerrRepositoryImpl): SeerrRepository

    @Binds
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    abstract fun bindSecretStorage(impl: SecureStore): SecretStorage

    @Binds
    abstract fun bindPlexMetadataStore(impl: DataStorePlexMetadataStore): PlexMetadataStore

    @Binds
    abstract fun bindPlexAuthRepository(impl: PlexAuthRepositoryImpl): PlexAuthRepository

    @Binds
    abstract fun bindPlaybackBackend(impl: PlexPlaybackBackendImpl): PlaybackBackend

    @Binds
    abstract fun bindExternalTrendingRepository(impl: ExternalTrendingRepositoryImpl): ExternalTrendingRepository
}

@Module
@InstallIn(SingletonComponent::class)
object DataProvideModule {
    @Provides
    @Singleton
    fun provideAppLogger(): AppLogger = AppLogger(capacity = 200)

    @Provides
    @Singleton
    fun provideAppDispatchers(): AppDispatchers = AppDispatchers()

    @Provides
    @Singleton
    fun provideSharedOkHttpClient(factory: HttpClientFactory): OkHttpClient = factory.create()

    @Provides
    @Singleton
    fun providePlexJwtSigner(secretStorage: SecretStorage): PlexJwtSigner =
        PlexJwtSigner(secretStorage = secretStorage)

    @Provides
    @Singleton
    fun providePlexApiClient(
        httpClient: OkHttpClient,
        dispatchers: AppDispatchers,
        logger: AppLogger
    ): PlexApiClient = PlexApiClient(
        httpClient = httpClient,
        dispatchers = dispatchers,
        logger = logger,
        config = PlexClientConfig(
            device = android.os.Build.MODEL ?: "Android TV"
        )
    )

    @Provides
    @Singleton
    fun providePlexMediaApi(
        httpClient: OkHttpClient,
        dispatchers: AppDispatchers,
        logger: AppLogger
    ): PlexMediaApi = PlexMediaApi(
        httpClient = httpClient,
        dispatchers = dispatchers,
        logger = logger,
        config = PlexClientConfig(
            device = android.os.Build.MODEL ?: "Android TV"
        )
    )

    @Provides
    @Singleton
    fun providePlexPlaybackApi(
        httpClient: OkHttpClient,
        dispatchers: AppDispatchers,
        logger: AppLogger
    ): PlexPlaybackApi = PlexPlaybackApi(
        httpClient = httpClient,
        dispatchers = dispatchers,
        logger = logger,
        config = PlexClientConfig(
            device = android.os.Build.MODEL ?: "Android TV"
        )
    )

    @Provides
    fun provideUnifiedSearchUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): UnifiedSearchUseCase = UnifiedSearchUseCase(mediaRepository, seerrRepository, catalogLoader)

    @Provides
    fun provideDiscoverFeedUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): DiscoverFeedUseCase = DiscoverFeedUseCase(mediaRepository, seerrRepository, catalogLoader)

    /** A6 (S3): the one Plex catalog loader for availability decisions (Discover, Requests pages, request guard). */
    @Provides
    fun providePlexCatalogLoader(mediaRepository: MediaRepository): com.plexcinema.domain.usecase.PlexCatalogLoader =
        com.plexcinema.domain.usecase.PlexCatalogLoader(mediaRepository)

    @Provides
    fun provideHomeHeroUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        externalTrendingRepository: ExternalTrendingRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): HomeHeroUseCase = HomeHeroUseCase(mediaRepository, seerrRepository, externalTrendingRepository, catalogLoader)

    @Provides
    fun provideRequestsTitleLogoResolver(
        seerrRepository: SeerrRepository,
        externalTrendingRepository: ExternalTrendingRepository
    ): com.plexcinema.domain.usecase.RequestsTitleLogoResolver =
        com.plexcinema.domain.usecase.RequestsTitleLogoResolver(seerrRepository, externalTrendingRepository)

    @Provides
    @Singleton
    fun provideCardTitleLogos(
        enrichment: DetailEnrichmentUseCase,
        requestsLogos: com.plexcinema.domain.usecase.RequestsTitleLogoResolver
    ): com.plexcinema.domain.usecase.CardTitleLogos = com.plexcinema.domain.usecase.CardTitleLogos(enrichment, requestsLogos)

    @Provides
    fun provideDetailEnrichmentUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): DetailEnrichmentUseCase = DetailEnrichmentUseCase(mediaRepository, seerrRepository, catalogLoader)

    @Provides
    @Singleton
    fun providePersonalRecommendationsUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): PersonalRecommendationsUseCase = PersonalRecommendationsUseCase(mediaRepository, seerrRepository, catalogLoader = catalogLoader)

    @Provides
    fun provideActorDetailUseCase(
        mediaRepository: MediaRepository,
        seerrRepository: SeerrRepository,
        catalogLoader: com.plexcinema.domain.usecase.PlexCatalogLoader
    ): ActorDetailUseCase = ActorDetailUseCase(mediaRepository, seerrRepository, catalogLoader)
}
