package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Start states of the profile screen (M5 AP4, section 3). */
class ProfileScreenModeTest {

    @Test
    fun `profile choice, signing in and errors are separate states`() {
        assertEquals(ProfileScreenMode.LOADING_USERS, PlexHomeSessionStatus.LOADING_USERS.profileScreenMode())
        assertEquals(ProfileScreenMode.PROFILES, PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION.profileScreenMode())
        assertEquals(ProfileScreenMode.SIGNING_IN, PlexHomeSessionStatus.AUTHENTICATING.profileScreenMode())
        assertEquals(ProfileScreenMode.ERROR, PlexHomeSessionStatus.ERROR.profileScreenMode())
    }

    @Test
    fun `selection to signing in and back to profiles after a failed sign-in`() {
        val flow = listOf(
            PlexHomeSessionStatus.LOADING_USERS,
            PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
            PlexHomeSessionStatus.AUTHENTICATING,
            PlexHomeSessionStatus.NEEDS_PROFILE_SELECTION,
            PlexHomeSessionStatus.AUTHENTICATING,
            PlexHomeSessionStatus.SIGNED_IN,
        ).map { it.profileScreenMode() }
        assertEquals(
            listOf(
                ProfileScreenMode.LOADING_USERS, ProfileScreenMode.PROFILES, ProfileScreenMode.SIGNING_IN,
                ProfileScreenMode.PROFILES, ProfileScreenMode.SIGNING_IN, ProfileScreenMode.PROFILES,
            ),
            flow,
        )
    }
}
