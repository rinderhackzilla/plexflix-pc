package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStepPolicyTest {

    private fun step(
        completed: Boolean = false,
        welcome: Boolean = false,
        plex: Boolean = false,
        profile: Boolean = false,
        seerr: Boolean = false
    ) = OnboardingStepPolicy.resolve(completed, welcome, plex, profile, seerr)

    @Test
    fun `first start shows welcome`() = assertEquals(OnboardingStep.WELCOME, step())

    @Test
    fun `after welcome the plex step shows until plex is ready`() =
        assertEquals(OnboardingStep.PLEX, step(welcome = true))

    @Test
    fun `plex ready but profile pending shows profile`() =
        assertEquals(OnboardingStep.PROFILE, step(welcome = true, plex = true, profile = true))

    @Test
    fun `plex done shows seerr, then done`() {
        assertEquals(OnboardingStep.SEERR, step(welcome = true, plex = true))
        assertEquals(OnboardingStep.DONE, step(welcome = true, plex = true, seerr = true))
    }

    @Test
    fun `plex ready skips welcome even if it was never passed`() =
        assertEquals(OnboardingStep.SEERR, step(plex = true))

    @Test
    fun `completed setup finishes, or asks to reconnect plex`() {
        assertEquals(OnboardingStep.FINISHED, step(completed = true, plex = true, profile = true))
        assertEquals(OnboardingStep.RECONNECT_PLEX, step(completed = true))
    }

    @Test
    fun `only never-written flags with a working plex setup migrate`() {
        assertTrue(OnboardingStepPolicy.needsMigration(OnboardingFlags(completed = null), plexReady = true))
        assertFalse(OnboardingStepPolicy.needsMigration(OnboardingFlags(completed = null), plexReady = false))
        assertFalse(OnboardingStepPolicy.needsMigration(OnboardingFlags(completed = false), plexReady = true))
    }
}
