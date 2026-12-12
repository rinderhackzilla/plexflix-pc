package com.plexcinema.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexHomeAutoLoginPolicyTest {

    private val adminUser = PlexHomeUser(
        id = 1L,
        uuid = "uuid-admin",
        title = "Joe Admin",
        username = "joe",
        isAdmin = true,
        isProtected = true
    )

    private val kidsUser = PlexHomeUser(
        id = 2L,
        uuid = "uuid-kids",
        title = "Kids",
        isRestricted = true,
        isProtected = false
    )

    @Test
    fun `shows profile selection when no auto-login user is configured`() {
        val decision = PlexHomeAutoLoginPolicy.resolveStartup(
            users = listOf(adminUser, kidsUser),
            autoLoginUserUuid = null,
            verifiedActiveUserUuid = adminUser.uuid
        )
        assertTrue(decision is PlexHomeStartupDecision.ShowProfileSelection)
    }

    @Test
    fun `auto-switches unprotected preferred user when no active session exists`() {
        val decision = PlexHomeAutoLoginPolicy.resolveStartup(
            users = listOf(adminUser, kidsUser),
            autoLoginUserUuid = kidsUser.uuid,
            verifiedActiveUserUuid = null
        )
        assertEquals(PlexHomeStartupDecision.AutoSwitchUnprotected(kidsUser), decision)
    }

    @Test
    fun `reuses verified session for pin-protected preferred user without storing pin`() {
        val decision = PlexHomeAutoLoginPolicy.resolveStartup(
            users = listOf(adminUser, kidsUser),
            autoLoginUserUuid = adminUser.uuid,
            verifiedActiveUserUuid = adminUser.uuid
        )
        assertEquals(PlexHomeStartupDecision.ReuseVerifiedSession(adminUser), decision)
    }

    @Test
    fun `requires profile selection for pin-protected user when session expired`() {
        val decision = PlexHomeAutoLoginPolicy.resolveStartup(
            users = listOf(adminUser, kidsUser),
            autoLoginUserUuid = adminUser.uuid,
            verifiedActiveUserUuid = null
        )
        assertEquals(
            PlexHomeStartupDecision.ShowProfileSelection(preselectedUserUuid = adminUser.uuid),
            decision
        )
    }

    @Test
    fun `falls back cleanly when preferred user no longer exists`() {
        val decision = PlexHomeAutoLoginPolicy.resolveStartup(
            users = listOf(adminUser, kidsUser),
            autoLoginUserUuid = "uuid-removed",
            verifiedActiveUserUuid = null
        )
        assertEquals(PlexHomeStartupDecision.ShowProfileSelection(null), decision)
    }

    @Test
    fun `computes clean initials for multi-word and single-word names`() {
        assertEquals("JA", adminUser.initials)
        assertEquals("KI", kidsUser.initials)
    }
}
