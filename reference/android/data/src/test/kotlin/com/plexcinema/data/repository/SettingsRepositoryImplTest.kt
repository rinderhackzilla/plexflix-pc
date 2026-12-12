package com.plexcinema.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.plexcinema.domain.model.VideoQualityPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `defaults are autoPlay enabled true and countdown 3 seconds`() = runTest {
        val file = File(tempFolder.root, "settings_defaults.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope) { file }
            val repo = SettingsRepositoryImpl(store)

            assertTrue(repo.autoPlayNextEpisodeEnabled.first())
            assertEquals(3, repo.autoPlayCountdownSeconds.first())
            assertEquals(VideoQualityPreference.ORIGINAL, repo.preferredVideoQuality.first())
            assertFalse(repo.autoSkipMarkersEnabled.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `PLAY-003 auto skip of intro and credits is off by default and persists when switched on`() = runTest {
        val file = File(tempFolder.root, "settings_autoskip.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo1 = SettingsRepositoryImpl(PreferenceDataStoreFactory.create(scope = scope1) { file })
            assertFalse(repo1.autoSkipMarkersEnabled.first())
            repo1.setAutoSkipMarkersEnabled(true)
            assertTrue(repo1.autoSkipMarkersEnabled.first())
        } finally {
            scope1.cancel()
        }
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo2 = SettingsRepositoryImpl(PreferenceDataStoreFactory.create(scope = scope2) { file })
            assertTrue(repo2.autoSkipMarkersEnabled.first())
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `persists autoPlay toggle and clamps countdown to 1 to 10 across restarts`() = runTest {
        val file = File(tempFolder.root, "settings_persist.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store1 = PreferenceDataStoreFactory.create(scope = scope1) { file }
            val repo1 = SettingsRepositoryImpl(store1)
            repo1.setAutoPlayNextEpisodeEnabled(false)
            repo1.setAutoPlayCountdownSeconds(0)
            assertEquals(1, repo1.autoPlayCountdownSeconds.first())

            repo1.setAutoPlayCountdownSeconds(25)
            assertEquals(10, repo1.autoPlayCountdownSeconds.first())

            repo1.setAutoPlayCountdownSeconds(7)
            assertFalse(repo1.autoPlayNextEpisodeEnabled.first())
            assertEquals(7, repo1.autoPlayCountdownSeconds.first())
        } finally {
            scope1.cancel()
        }

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store2 = PreferenceDataStoreFactory.create(scope = scope2) { file }
            val repo2 = SettingsRepositoryImpl(store2)
            assertFalse(repo2.autoPlayNextEpisodeEnabled.first())
            assertEquals(7, repo2.autoPlayCountdownSeconds.first())
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `persists preferredVideoQuality across restarts`() = runTest {
        val file = File(tempFolder.root, "settings_quality.preferences_pb")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store1 = PreferenceDataStoreFactory.create(scope = scope1) { file }
            val repo1 = SettingsRepositoryImpl(store1)
            repo1.setPreferredVideoQuality(VideoQualityPreference.P720_4M)
            assertEquals(VideoQualityPreference.P720_4M, repo1.preferredVideoQuality.first())
        } finally {
            scope1.cancel()
        }

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store2 = PreferenceDataStoreFactory.create(scope = scope2) { file }
            val repo2 = SettingsRepositoryImpl(store2)
            assertEquals(VideoQualityPreference.P720_4M, repo2.preferredVideoQuality.first())
        } finally {
            scope2.cancel()
        }
    }
}
