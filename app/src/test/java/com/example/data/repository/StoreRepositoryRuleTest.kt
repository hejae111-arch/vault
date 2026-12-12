package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.AppStatus
import com.example.data.model.AppType
import com.example.data.model.StoreApp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class StoreRepositoryRuleTest : FirestoreEmulatorTestBase() {

    @Test
    fun ensureUserProfile_authenticatedUser_createsProfile() = runBlocking {
        val uid = signInTestUser("dev_${UUID.randomUUID()}@test.com")
        val repo = StoreRepository(firestore)

        val result = withTimeout(TIMEOUT_MS) { repo.ensureUserProfile() }
        assertTrue(result.isSuccess)
        assertEquals(uid, result.getOrThrow().userId)
    }

    @Test
    fun submitApp_pendingStatus_hiddenFromOtherUsersButVisibleToDeveloper() = runBlocking {
        val devUid = signInTestUser("dev1_${UUID.randomUUID()}@test.com")
        val repo = StoreRepository(firestore)
        withTimeout(TIMEOUT_MS) { repo.ensureUserProfile() }

        val app = StoreApp(
            name = "AI Studio Test App",
            tagline = "Fast HUD assistant",
            packageName = "com.aistudio.testapp.${UUID.randomUUID().toString().take(6)}",
            appType = AppType.WEB_GAME_URL,
            isGame = true,
            category = "Puzzle",
            description = "Test game deployed on Cloud Run",
            whatsNew = "Initial v1.0",
            versionName = "1.0.0",
            versionCode = 1L,
            webUrl = "https://example.run.app",
        )
        val appId = withTimeout(TIMEOUT_MS) {
            repo.submitAppOrVersion(app, existingAppId = null, forcePending = true).getOrThrow()
        }
        assertTrue(appId.isNotEmpty())

        val devApps = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeDeveloperApps(devUid).first { list -> list.any { it.id == appId } }
        }
        assertEquals(AppStatus.PENDING, devApps.first { it.id == appId }.status)

        // Another normal user cannot see the pending app in approved catalog
        signInTestUser("user2_${UUID.randomUUID()}@test.com")
        val approvedApps = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeApprovedApps().first()
        }
        assertTrue(approvedApps.none { it.id == appId })
    }

    @Test
    fun createDeveloperToken_storesHashedTokenAndIsolatesPerUser() = runBlocking {
        val devUid = signInTestUser("tokdev_${UUID.randomUUID()}@test.com")
        val repo = StoreRepository(firestore)

        val rawToken = withTimeout(TIMEOUT_MS) {
            repo.createDeveloperToken("CI Key", "mike/repo").getOrThrow()
        }
        assertTrue(rawToken.startsWith("mv_live_"))

        val tokens = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeDeveloperTokens(devUid).first { it.isNotEmpty() }
        }
        assertEquals(1, tokens.size)
        assertEquals(64, tokens.first().tokenHash.length)

        // Cross-user read fails
        signInTestUser("other_${UUID.randomUUID()}@test.com")
        var failed = false
        try {
            withTimeout(FLOW_TIMEOUT_MS) { repo.observeDeveloperTokens(devUid).first() }
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull(fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun observeApprovedApps_unauthenticatedUser_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repo = StoreRepository(firestore)

        var failed = false
        try {
            withTimeout(FLOW_TIMEOUT_MS) { repo.observeApprovedApps().first() }
        } catch (e: Exception) {
            val fsEx = e.unwrapFirestoreException()
            assertNotNull("Expected FirestoreException but got $e", fsEx)
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, fsEx?.code)
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun connectedAccounts_addThreeRenameOneRemoveOne_keepsPublishedGamesIntact() = runBlocking {
        val devUid = signInTestUser("multiacc_${UUID.randomUUID()}@test.com")
        val repo = StoreRepository(firestore)
        val profileRes = withTimeout(TIMEOUT_MS) { repo.ensureUserProfile() }
        assertTrue("ensureUserProfile failed: ${profileRes.exceptionOrNull()}", profileRes.isSuccess)

        val acc1Res = withTimeout(TIMEOUT_MS) {
            repo.addConnectedAccount("Main account", "main@gmail.com")
        }
        assertTrue("addConnectedAccount 1 failed: ${acc1Res.exceptionOrNull()}", acc1Res.isSuccess)
        val acc1 = acc1Res.getOrThrow().first

        val acc2Res = withTimeout(TIMEOUT_MS) {
            repo.addConnectedAccount("Games account 2", "games2@gmail.com", "mike/arcade-game")
        }
        assertTrue("addConnectedAccount 2 failed: ${acc2Res.exceptionOrNull()}", acc2Res.isSuccess)
        val acc2 = acc2Res.getOrThrow().first

        val acc3Res = withTimeout(TIMEOUT_MS) {
            repo.addConnectedAccount("Studio 3", "studio3@gmail.com")
        }
        assertTrue("addConnectedAccount 3 failed: ${acc3Res.exceptionOrNull()}", acc3Res.isSuccess)
        val acc3 = acc3Res.getOrThrow().first

        val initialAccounts = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeConnectedAccounts(devUid).first { it.size == 3 }
        }
        assertEquals(3, initialAccounts.size)
        assertTrue(acc2.hasGitHub())

        val renameRes = withTimeout(TIMEOUT_MS) {
            repo.renameConnectedAccount(acc1.id, "Primary AI Studio")
        }
        assertTrue("renameConnectedAccount failed: ${renameRes.exceptionOrNull()}", renameRes.isSuccess)
        val renamed = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeConnectedAccounts(devUid).first { list ->
                list.any { it.id == acc1.id && it.label == "Primary AI Studio" }
            }
        }
        assertEquals(3, renamed.size)

        // Submit game from acc3, update with v2 (same appId), then delete acc3
        val app1Res = withTimeout(TIMEOUT_MS) {
            repo.submitAppOrVersion(
                StoreApp(
                    name = "Orbit Runner",
                    packageName = "com.aistudio.orbit.${UUID.randomUUID().toString().take(5)}",
                    appType = AppType.WEB_GAME_URL,
                    isGame = true,
                    category = "Arcade",
                    webUrl = "https://orbit.run.app",
                    sourceAccountId = acc3.id,
                    sourceAccountLabel = acc3.label,
                    sourceAccountEmail = acc3.googleEmail,
                    sourceLink = "https://orbit.run.app",
                    versionName = "1.0.0",
                    versionCode = 1L,
                ),
                existingAppId = null,
                forcePending = true,
            )
        }
        assertTrue("submitApp v1 failed: ${app1Res.exceptionOrNull()}", app1Res.isSuccess)
        val appId = app1Res.getOrThrow()

        val app2Res = withTimeout(TIMEOUT_MS) {
            repo.submitAppOrVersion(
                StoreApp(
                    name = "Orbit Runner",
                    packageName = "com.aistudio.orbit",
                    appType = AppType.WEB_GAME_URL,
                    isGame = true,
                    category = "Arcade",
                    webUrl = "https://orbit.run.app",
                    whatsNew = "Added turbo boost",
                    sourceAccountId = acc3.id,
                    sourceAccountLabel = acc3.label,
                    sourceAccountEmail = acc3.googleEmail,
                    sourceLink = "https://orbit.run.app",
                    versionName = "1.1.0",
                    versionCode = 2L,
                ),
                existingAppId = appId,
                forcePending = true,
            )
        }
        assertTrue("submitApp v2 failed: ${app2Res.exceptionOrNull()}", app2Res.isSuccess)
        val secondId = app2Res.getOrThrow()
        assertEquals(appId, secondId)

        val removeRes = withTimeout(TIMEOUT_MS) { repo.removeConnectedAccount(acc3.id) }
        assertTrue("removeConnectedAccount failed: ${removeRes.exceptionOrNull()}", removeRes.isSuccess)
        val remainingAccounts = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeConnectedAccounts(devUid).first { it.size == 2 }
        }
        assertEquals(2, remainingAccounts.size)

        val devApps = withTimeout(FLOW_TIMEOUT_MS) {
            repo.observeDeveloperApps(devUid).first { list -> list.any { it.id == appId && it.versionCode == 2L } }
        }
        assertEquals("Studio 3", devApps.first { it.id == appId }.sourceAccountLabel)
    }

    private companion object {
        const val TIMEOUT_MS = 8000L
        const val FLOW_TIMEOUT_MS = 5000L
    }
}
