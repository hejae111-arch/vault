package com.example.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppStatus
import com.example.data.model.AppType
import com.example.data.model.StoreApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LocalVaultRepositoryTest {

    private lateinit var db: VaultDatabase
    private lateinit var repo: LocalVaultRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, VaultDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = LocalVaultRepository(db)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `ensureUserProfile creates local admin owner without sign-in`() = runBlocking {
        val profile = repo.ensureUserProfile().getOrThrow()
        assertEquals(LocalVaultRepository.LOCAL_OWNER_UID, profile.userId)
        assertEquals("admin", profile.role)
        assertTrue(profile.isAdmin())
        assertFalse(profile.isBanned)

        repo.updateUserSettings(LocalVaultRepository.LOCAL_OWNER_UID, mapOf("consentAccepted" to true)).getOrThrow()
        val updated = repo.observeCurrentUserProfile(LocalVaultRepository.LOCAL_OWNER_UID).first()
        assertEquals(true, updated?.consentAccepted)
    }

    @Test
    fun `submit approve download wishlist and review flow works locally`() = runBlocking {
        repo.ensureUserProfile().getOrThrow()

        val draft = StoreApp(
            name = "Cosmic Dash",
            packageName = "com.local.cosmicdash",
            appType = AppType.WEB_GAME_URL,
            isGame = true,
            category = "Arcade",
            description = "Space runner",
            versionName = "1.0.0",
            versionCode = 1L,
            webUrl = "https://example.run.app/",
        )
        val appId = repo.submitAppOrVersion(
            uid = LocalVaultRepository.LOCAL_OWNER_UID,
            draftApp = draft,
            existingAppId = null,
            forcePending = true,
        ).getOrThrow()

        assertTrue(repo.observeApprovedApps().first().isEmpty())
        assertEquals(1, repo.observeAllAppsForAdmin().first().size)

        repo.adminSetAppStatus(LocalVaultRepository.LOCAL_OWNER_UID, appId, AppStatus.APPROVED, featured = true).getOrThrow()
        val approved = repo.observeApprovedApps().first()
        assertEquals(1, approved.size)
        val liveApp = approved.first()
        assertEquals("Cosmic Dash", liveApp.name)
        assertTrue(liveApp.isFeatured)

        repo.toggleWishlist(LocalVaultRepository.LOCAL_OWNER_UID, liveApp, currentlySaved = false).getOrThrow()
        assertEquals(1, repo.observeWishlist(LocalVaultRepository.LOCAL_OWNER_UID).first().size)

        repo.recordVerifiedDownload(LocalVaultRepository.LOCAL_OWNER_UID, liveApp, "abc123").getOrThrow()
        assertEquals(1, repo.observeDownloadHistory(LocalVaultRepository.LOCAL_OWNER_UID).first().size)
        assertEquals(1L, repo.observeAppById(appId).first()?.downloadCount)

        repo.submitReview(LocalVaultRepository.LOCAL_OWNER_UID, liveApp, 5L, "Awesome!", null).getOrThrow()
        val reviews = repo.observeAppReviews(appId).first()
        assertEquals(1, reviews.size)
        assertEquals(5.0, repo.observeAppById(appId).first()?.averageRating ?: 0.0, 0.01)
    }
}
