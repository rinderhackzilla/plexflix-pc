package com.plexcinema.domain.model

/** Persisted first-run progress (docs/design/07-first-run-onboarding.md §6.3). [completed] null = never written. */
data class OnboardingFlags(
    val completed: Boolean? = null,
    val welcomePassed: Boolean = false,
    val seerrDecided: Boolean = false
)

enum class OnboardingStep { WELCOME, PLEX, PROFILE, SEERR, DONE, RECONNECT_PLEX, FINISHED }

/** The single source for which first-run step shows (spec §6.2). */
object OnboardingStepPolicy {
    fun resolve(
        completed: Boolean,
        welcomePassed: Boolean,
        plexReady: Boolean,
        profileRequired: Boolean,
        seerrDecided: Boolean
    ): OnboardingStep = when {
        completed && !plexReady -> OnboardingStep.RECONNECT_PLEX
        // After setup the app's own profile gate takes over.
        completed -> OnboardingStep.FINISHED
        !welcomePassed && !plexReady -> OnboardingStep.WELCOME
        !plexReady -> OnboardingStep.PLEX
        profileRequired -> OnboardingStep.PROFILE
        !seerrDecided -> OnboardingStep.SEERR
        else -> OnboardingStep.DONE
    }

    /** Installs from before the onboarding with a working Plex setup count as set up (spec §6.2, migration). */
    fun needsMigration(flags: OnboardingFlags, plexReady: Boolean): Boolean = flags.completed == null && plexReady
}
