package com.plexcinema.domain.usecase

import com.plexcinema.domain.model.Episode
import com.plexcinema.domain.model.Season
import com.plexcinema.domain.model.SeasonCompletionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonCompletionPolicyTest {

    private fun watchedEp(num: Int, viewCount: Int = 1) = Episode(
        number = num,
        title = "E$num",
        durationMinutes = 45,
        watched = true,
        viewCount = viewCount,
        ratingKey = "ep-$num"
    )

    private fun unwatchedEp(num: Int, viewCount: Int? = 0, progressPercent: Int = 0) = Episode(
        number = num,
        title = "E$num",
        durationMinutes = 45,
        watched = false,
        viewCount = viewCount,
        ratingKey = "ep-$num",
        progressPercent = progressPercent
    )

    @Test
    fun `1 all regular episodes watched marks season completed`() {
        val season = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1, viewCount = 1), watchedEp(2, viewCount = 3))
        )
        assertEquals(SeasonCompletionStatus.COMPLETED, season.completionStatus)
    }

    @Test
    fun `2 single unwatched episode prevents completed`() {
        val season = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), unwatchedEp(2), watchedEp(3))
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, season.completionStatus)
    }

    @Test
    fun `3 multiple unwatched episodes prevent completed`() {
        val season = Season(
            seasonNumber = 2,
            title = "Staffel 2",
            episodes = listOf(unwatchedEp(1), watchedEp(2), unwatchedEp(3))
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, season.completionStatus)
    }

    @Test
    fun `4 episode with viewCount 0 is not watched even when progressPercent is 100`() {
        val season = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(
                watchedEp(1),
                Episode(
                    number = 2,
                    title = "E2",
                    durationMinutes = 45,
                    watched = true,
                    viewCount = 0,
                    progressPercent = 100,
                    ratingKey = "ep-2"
                )
            )
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, season.completionStatus)
    }

    @Test
    fun `5 missing or invalid playback status prevents completed`() {
        val missingStatus = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), unwatchedEp(2, viewCount = null, progressPercent = 95))
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, missingStatus.completionStatus)

        val negativeStatus = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), Episode(2, "E2", 45, watched = false, viewCount = -1))
        )
        assertEquals(SeasonCompletionStatus.UNKNOWN, negativeStatus.completionStatus)
    }

    @Test
    fun `6 empty episode list is not completed`() {
        val emptySeason = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = emptyList()
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, emptySeason.completionStatus)
    }

    @Test
    fun `7 incomplete episode data returns unknown and never completed`() {
        val partialFlag = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), watchedEp(2)),
            episodesComplete = false
        )
        assertEquals(SeasonCompletionStatus.UNKNOWN, partialFlag.completionStatus)

        val countMismatch = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), watchedEp(2)),
            episodesComplete = true,
            expectedEpisodeCount = 8
        )
        assertEquals(SeasonCompletionStatus.UNKNOWN, countMismatch.completionStatus)
    }

    @Test
    fun `8 and 9 specials season 0 never gets completed check and does not affect regular seasons`() {
        val specialsWatched = Season(
            seasonNumber = 0,
            title = "Specials",
            episodes = listOf(watchedEp(1), watchedEp(2))
        )
        val specialsUnwatched = Season(
            seasonNumber = 0,
            title = "Specials",
            episodes = listOf(unwatchedEp(1))
        )
        val regularCompleted = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), watchedEp(2))
        )

        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, specialsWatched.completionStatus)
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, specialsUnwatched.completionStatus)
        assertEquals(SeasonCompletionStatus.COMPLETED, regularCompleted.completionStatus)
    }

    @Test
    fun `13 playback status update recalculates season completion status`() {
        val before = Season(
            seasonNumber = 1,
            title = "Staffel 1",
            episodes = listOf(watchedEp(1), unwatchedEp(2, viewCount = 0))
        )
        assertEquals(SeasonCompletionStatus.NOT_COMPLETED, before.completionStatus)

        val afterReload = before.copy(
            episodes = listOf(watchedEp(1), watchedEp(2, viewCount = 1))
        )
        assertEquals(SeasonCompletionStatus.COMPLETED, afterReload.completionStatus)
    }

    @Test
    fun `ui indicator spec shows mint check only for completed regular seasons`() {
        val completed = Season(1, "Staffel 1", listOf(watchedEp(1)))
        val notCompleted = Season(2, "Staffel 2", listOf(unwatchedEp(1)))
        val unknown = Season(3, "Staffel 3", listOf(watchedEp(1)), episodesComplete = false)
        val specials = Season(0, "Specials", listOf(watchedEp(1)))

        val completedSpec = SeasonCompletionPolicy.resolveIndicator(completed)
        assertTrue(completedSpec.showCompletedCheck)
        assertEquals(0xFF34D399L, completedSpec.colorHex)
        assertEquals(18, completedSpec.sizeDp)

        assertFalse(SeasonCompletionPolicy.resolveIndicator(notCompleted).showCompletedCheck)
        assertFalse(SeasonCompletionPolicy.resolveIndicator(unknown).showCompletedCheck)
        assertFalse(SeasonCompletionPolicy.resolveIndicator(specials).showCompletedCheck)
    }
}
