package com.plexcinema.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.plexcinema.domain.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class SettingsLanguagePersistenceTest {

    @Test
    fun `selected app language persists across repository instances in DataStore`() = runBlocking {
        val tempDir = Files.createTempDirectory("plexflix-lang-test").toFile()
        val storeFile = File(tempDir, "settings.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { storeFile }
            val repo1 = SettingsRepositoryImpl(dataStore)

            // Default is German
            assertEquals(AppLanguage.DE, repo1.appLanguage.first())

            // Switch to English and verify persistence on a fresh repository wrapper
            repo1.setAppLanguage(AppLanguage.EN)
            val repo2 = SettingsRepositoryImpl(dataStore)
            assertEquals(AppLanguage.EN, repo2.appLanguage.first())

            // Switch back to German
            repo2.setAppLanguage(AppLanguage.DE)
            assertEquals(AppLanguage.DE, repo1.appLanguage.first())
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `central DE and EN string resources have 100 percent key parity and non-empty translations`() {
        val rootDir = locateRepoRoot()
        val enFile = File(rootDir, "core/designsystem/src/main/res/values/strings.xml")
        val deFile = File(rootDir, "core/designsystem/src/main/res/values-de/strings.xml")
        assertTrue("English strings.xml must exist", enFile.exists())
        assertTrue("German strings.xml must exist", deFile.exists())

        val enStrings = parseStringResources(enFile)
        val deStrings = parseStringResources(deFile)

        assertTrue("Expected comprehensive resource set (>= 120 keys)", enStrings.size >= 120)
        assertEquals("DE and EN strings.xml must define the exact same keys", enStrings.keys, deStrings.keys)

        enStrings.forEach { (k, v) -> assertFalse("EN string '$k' must not be blank", v.isBlank()) }
        deStrings.forEach { (k, v) -> assertFalse("DE string '$k' must not be blank", v.isBlank()) }

        // Spot-check key screens (Navigation, Settings, Discover, Seerr Dialog, Player)
        assertEquals("Discover", enStrings["nav_discover"])
        assertEquals("Entdecken", deStrings["nav_discover"])
        assertEquals("Settings", enStrings["settings_title"])
        assertEquals("Einstellungen", deStrings["settings_title"])
        assertEquals("Request Movie", enStrings["seerr_action_request_movie"])
        assertEquals("Film anfragen", deStrings["seerr_action_request_movie"])
        assertEquals("PLAYBACK ENDED", enStrings["player_ended_title"])
        assertEquals("WIEDERGABE BEENDET", deStrings["player_ended_title"])
    }

    private fun locateRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "core/designsystem/src/main/res/values/strings.xml").exists()) {
                return dir
            }
            dir = dir.parentFile
        }
        error("Could not locate repository root from user.dir=${System.getProperty("user.dir")}")
    }

    private fun parseStringResources(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
            result[name] = node.textContent.orEmpty()
        }
        return result
    }
}
