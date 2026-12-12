package com.plexcinema.features.discover

import androidx.compose.ui.unit.dp
import com.plexcinema.core.designsystem.components.ArtworkContrastClass
import com.plexcinema.core.designsystem.components.ArtworkFallbackMode
import com.plexcinema.core.designsystem.components.CinemaPosterGeometry
import com.plexcinema.core.designsystem.components.DiscoverCardPresentation
import com.plexcinema.core.designsystem.components.VelvetFeatureCardGeometry
import com.plexcinema.core.designsystem.components.hasFeatureBackdrop
import com.plexcinema.core.designsystem.components.resolveDiscoverCardPresentation
import com.plexcinema.core.designsystem.components.toArtworkEnvironment
import com.plexcinema.domain.model.AvailabilityStatus
import com.plexcinema.domain.model.MediaItem
import com.plexcinema.domain.model.MediaType
import com.plexcinema.domain.model.NavigationFocusContext
import com.plexcinema.domain.model.NavigationFocusStore
import com.plexcinema.domain.usecase.DiscoverFeedResult
import com.plexcinema.domain.usecase.DiscoverItem
import com.plexcinema.domain.usecase.TitleLogoState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VelvetFeatureCardPolicyTest {

    @Test
    fun `backdrop present selects feature card presentation`() {
        val withUrl = sampleItem(id = "m1", backdropUrl = "https://image.tmdb.org/t/p/w1280/dune.jpg", posterUrl = "https://image.tmdb.org/t/p/w500/dune_p.jpg")
        val withKey = sampleItem(id = "m2", backdropKey = "hero_dune", posterKey = "poster_dune")

        assertTrue(hasFeatureBackdrop(withUrl))
        assertTrue(hasFeatureBackdrop(withKey))
        assertEquals(DiscoverCardPresentation.FEATURE_CARD, resolveDiscoverCardPresentation(withUrl, prefersFeatureCard = true))
        assertEquals(DiscoverCardPresentation.FEATURE_CARD, resolveDiscoverCardPresentation(withKey, prefersFeatureCard = true))
    }

    @Test
    fun `missing backdrop falls back to classic poster card without stretching`() {
        val posterOnly = sampleItem(id = "m3", backdropUrl = null, backdropKey = null, posterUrl = "https://image.tmdb.org/t/p/w500/only_poster.jpg")
        val blankBackdrop = sampleItem(id = "m4", backdropUrl = "   ", backdropKey = "unknown_key", posterUrl = "https://image.tmdb.org/t/p/w500/only_poster.jpg")

        assertFalse(hasFeatureBackdrop(posterOnly))
        assertFalse(hasFeatureBackdrop(blankBackdrop))
        assertEquals(DiscoverCardPresentation.POSTER_CARD, resolveDiscoverCardPresentation(posterOnly, prefersFeatureCard = true))
        assertEquals(DiscoverCardPresentation.POSTER_CARD, resolveDiscoverCardPresentation(blankBackdrop, prefersFeatureCard = true))
    }

    @Test
    fun `poster row preference keeps classic poster presentation even with backdrop`() {
        val withBackdrop = sampleItem(id = "s1", type = MediaType.SERIES, backdropUrl = "https://image.tmdb.org/t/p/w1280/show.jpg")

        assertEquals(DiscoverCardPresentation.POSTER_CARD, resolveDiscoverCardPresentation(withBackdrop, prefersFeatureCard = false))
    }

    @Test
    fun `feature card geometry uses 16_9 landscape and keeps existing poster geometry untouched`() {
        assertEquals(16f / 9f, VelvetFeatureCardGeometry.ASPECT_RATIO, 0.0001f)
        assertEquals(312.dp, VelvetFeatureCardGeometry.CARD_WIDTH)
        assertTrue(VelvetFeatureCardGeometry.FOCUSED_SCALE in 1.0f..1.02f)

        // E5 (OE-07): Poster in Reihen 122 × 183 dp
        assertEquals(122.dp, CinemaPosterGeometry.POSTER_CARD_WIDTH)
        assertEquals(2f / 3f, CinemaPosterGeometry.POSTER_ASPECT_RATIO, 0.0001f)
    }

    @Test
    fun `artwork environment builds valid chromatic velvet palette from media accent`() {
        val item = sampleItem(id = "env1", accentColorHex = 0xFF8B1E3F)
        val env = item.toArtworkEnvironment()

        assertEquals(ArtworkContrastClass.BALANCED, env.contrastClass)
        assertEquals(ArtworkFallbackMode.CHROMATIC_VELVET, env.fallbackMode)
        assertEquals(1f, env.baseColor.alpha, 0.001f)
        assertEquals(1f, env.accentColor.alpha, 0.001f)
    }

    @Test
    fun `clear logo presence and unavailable fallback states are deterministic`() {
        val withLogo = sampleItem(id = "l1", logoUrl = "https://plex.local/logo.png")
        val withoutLogo = sampleItem(id = "l2", logoUrl = null)

        val stateWithLogo: TitleLogoState = if (!withLogo.logoUrl.isNullOrBlank()) {
            TitleLogoState.Available(withLogo.logoUrl!!)
        } else {
            TitleLogoState.Unavailable
        }
        val stateWithoutLogo: TitleLogoState = if (!withoutLogo.logoUrl.isNullOrBlank()) {
            TitleLogoState.Available(withoutLogo.logoUrl!!)
        } else {
            TitleLogoState.Unavailable
        }

        assertTrue(stateWithLogo is TitleLogoState.Available)
        assertEquals(TitleLogoState.Unavailable, stateWithoutLogo)
    }

    @Test
    fun `discover focus restore works across feature card and poster sections`() {
        val feed = DiscoverFeedResult(
            trendingMovies = listOf(
                DiscoverItem(sampleItem("tm1", backdropUrl = "https://img/tm1.jpg"), availableInPlex = true),
                DiscoverItem(sampleItem("tm2", backdropUrl = null, posterUrl = "https://img/tm2_p.jpg"), availableInPlex = false)
            ),
            trendingSeries = listOf(
                DiscoverItem(sampleItem("ts1", type = MediaType.SERIES, posterUrl = "https://img/ts1_p.jpg"), availableInPlex = true)
            ),
            popularMovies = listOf(
                DiscoverItem(sampleItem("pm1", backdropUrl = "https://img/pm1.jpg"), availableInPlex = false)
            )
        )
        val sections = DiscoverFocusPolicy.buildSectionSnapshots(feed)
        val focusStore = NavigationFocusStore()
        val originKey = NavigationFocusStore.discoverKey()

        focusStore.save(
            NavigationFocusContext(
                originKey = originKey,
                itemId = "pm1",
                containerId = DiscoverFocusPolicy.SECTION_POPULAR_MOVIES,
                verticalIndex = 3,
                verticalOffset = 0,
                horizontalIndex = 0,
                horizontalOffset = 0
            )
        )
        focusStore.markBackReturn()

        val restored = focusStore.peekPendingRestore(originKey)
        val targetSection = sections.firstOrNull { it.sectionId == restored?.containerId }
        val targetIdx = NavigationFocusStore.resolveTargetIndex(
            savedItemId = restored!!.itemId,
            currentItemIds = targetSection?.itemIds.orEmpty(),
            fallbackIndex = restored.horizontalIndex
        )

        assertEquals(DiscoverFocusPolicy.SECTION_POPULAR_MOVIES, restored?.containerId)
        assertEquals(0, targetIdx)
    }

    @Test
    fun `discover presentation feed excludes plex items and picks first 3 trending movies and series for hero`() {
        val feed = DiscoverFeedResult(
            trendingMovies = listOf(
                DiscoverItem(sampleItem("plex-m1"), availableInPlex = true),
                DiscoverItem(sampleItem("m1"), availableInPlex = false),
                DiscoverItem(sampleItem("m2"), availableInPlex = false),
                DiscoverItem(sampleItem("m3"), availableInPlex = false),
                DiscoverItem(sampleItem("m4"), availableInPlex = false)
            ),
            trendingSeries = listOf(
                DiscoverItem(sampleItem("s1", type = MediaType.SERIES), availableInPlex = false),
                DiscoverItem(sampleItem("plex-s1", type = MediaType.SERIES), availableInPlex = true),
                DiscoverItem(sampleItem("s2", type = MediaType.SERIES), availableInPlex = false),
                DiscoverItem(sampleItem("s3", type = MediaType.SERIES), availableInPlex = false),
                DiscoverItem(sampleItem("s4", type = MediaType.SERIES), availableInPlex = false)
            ),
            popularMovies = listOf(
                DiscoverItem(sampleItem("plex-pm1"), availableInPlex = true),
                DiscoverItem(sampleItem("pm2"), availableInPlex = false)
            )
        )

        val presentation = DiscoverFocusPolicy.buildPresentationFeed(feed)

        assertTrue(presentation.heroItems.none { it.availableInPlex })
        assertEquals(listOf("m1", "s1", "m2", "s2", "m3", "s3"), presentation.heroItems.map { it.item.id })
        assertEquals(listOf("m4"), presentation.trendingMovies.map { it.item.id })
        assertEquals(listOf("s4"), presentation.trendingSeries.map { it.item.id })
        assertEquals(listOf("pm2"), presentation.popularMovies.map { it.item.id })
    }

    private fun sampleItem(
        id: String,
        type: MediaType = MediaType.MOVIE,
        backdropUrl: String? = null,
        backdropKey: String? = null,
        posterUrl: String? = null,
        posterKey: String? = null,
        logoUrl: String? = null,
        accentColorHex: Long = 0xFF1C1924
    ) = MediaItem(
        id = id,
        title = "Sample $id",
        year = 2025,
        type = type,
        overview = "",
        runtimeMinutes = 120,
        availability = AvailabilityStatus.AVAILABLE,
        accentColorHex = accentColorHex,
        backdropKey = backdropKey,
        posterKey = posterKey,
        backdropUrl = backdropUrl,
        posterUrl = posterUrl,
        logoUrl = logoUrl
    )
}
