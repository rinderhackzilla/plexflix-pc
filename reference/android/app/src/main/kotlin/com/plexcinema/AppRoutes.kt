package com.plexcinema

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import com.plexcinema.domain.model.AppNavigationPolicy
import com.plexcinema.domain.model.CastMember
import com.plexcinema.domain.model.TopLevelRoutes
import com.plexcinema.domain.model.PlexCollection
import com.plexcinema.core.designsystem.environment.LocalEnvironmentOwner

/** Routes drawn over the Chromatic Environment (M5 AP2 route rules). Player: room hidden, state kept. */
internal val ENVIRONMENT_ROUTES = setOf(Routes.HOME, Routes.DISCOVER, Routes.SEARCH, Routes.LIBRARY_SECTION, Routes.MOVIE, Routes.SERIES, Routes.SEERR_MOVIE, Routes.SEERR_SERIES, Routes.COLLECTION_DETAIL, Routes.ACTOR)

/** Composes one navigation page as its own environment owner (its back stack entry id). */
@Composable
internal fun EnvironmentPage(entryId: String, content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalEnvironmentOwner provides entryId, content = content)
}

internal object Routes {
    const val HOME = TopLevelRoutes.HOME
    const val LIBRARY = TopLevelRoutes.LIBRARY
    const val LIBRARY_SECTION = TopLevelRoutes.LIBRARY_SECTION
    const val COLLECTION_DETAIL = "collection/{sectionId}/{collectionId}?title={title}&summary={summary}"
    const val DISCOVER = TopLevelRoutes.DISCOVER
    const val SEARCH = TopLevelRoutes.SEARCH
    const val SETTINGS = TopLevelRoutes.SETTINGS
    const val PLEX_CONNECT = "plex_connect"
    const val DEV_DIAGNOSTICS = "dev_diagnostics"
    const val PLAYER = "player/{ratingKey}?fromStart={fromStart}"

    /** „Von Anfang“: `fromStart = true` startet bei 0 statt am Plex-Fortschritt. */
    fun player(ratingKey: String, fromStart: Boolean = false): String =
        if (fromStart) "player/$ratingKey?fromStart=true" else "player/$ratingKey"
    const val MOVIE = "movie/{id}"
    const val SERIES = "series/{id}?season={season}"
    const val ACTOR = "actor?name={name}&personId={personId}&profileUrl={profileUrl}"
    /** M5 SE2d: Seerr movie detail; the seed is stored under `seerr:<tmdbId>`. */
    const val SEERR_MOVIE = "seerr/movie/{tmdbId}"

    fun seerrMovieRoute(tmdbId: Long): String = "seerr/movie/$tmdbId"

    /** M5 SE3: Seerr series detail; the seed is stored under `seerr-tv:<tmdbId>`. */
    const val SEERR_SERIES = "seerr/tv/{tmdbId}"

    fun seerrSeriesRoute(tmdbId: Long): String = "seerr/tv/$tmdbId"

    fun movieRoute(id: String): String = "movie/$id"

    fun seriesRoute(id: String, seasonNumber: Int? = null): String =
        if (seasonNumber != null && seasonNumber >= 0) "series/$id?season=$seasonNumber" else "series/$id"

    fun actorRoute(member: CastMember): String {
        val encodedName = android.net.Uri.encode(member.name)
        val personId = member.tmdbPersonId?.toString().orEmpty()
        val encodedProfile = android.net.Uri.encode(member.profileUrl.orEmpty())
        return "actor?name=$encodedName&personId=$personId&profileUrl=$encodedProfile"
    }

    fun collectionDetailRoute(sectionId: String, collection: PlexCollection): String {
        val encodedTitle = android.net.Uri.encode(collection.title)
        val encodedSummary = android.net.Uri.encode(collection.summary)
        return "collection/$sectionId/${collection.id}?title=$encodedTitle&summary=$encodedSummary"
    }
}

internal fun navigateHome(navController: NavHostController) {
    // M5 K3: without saveState the pop dropped Discover (scroll, feed); navigateTopLevel's restoreState found nothing.
    val popped = navController.popBackStack(
        Routes.HOME,
        inclusive = false,
        saveState = AppNavigationPolicy.keepsStateWhenGoingHome(navController.currentDestination?.route)
    )
    if (!popped) {
        navController.navigate(Routes.HOME) {
            popUpTo(navController.graph.findStartDestination().id) {
                inclusive = true
            }
            launchSingleTop = true
        }
    }
}

internal fun navigateTopLevel(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Frische Navigation für parametrisierte Plex-Mediatheken (`library_section/{sectionId}`, D1):
 * Kein `restoreState` und kein `launchSingleTop`, damit der Wechsel zwischen zwei Mediatheken
 * niemals den gespeicherten Zustand einer zuvor geöffneten Mediathek wiederherstellt.
 */
internal fun navigateToLibrarySection(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = false
        }
        launchSingleTop = false
        restoreState = false
    }
}
