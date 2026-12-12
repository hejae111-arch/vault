package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM local_profiles WHERE userId = :uid LIMIT 1")
    fun observeProfile(uid: String): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profiles WHERE userId = :uid LIMIT 1")
    suspend fun getProfile(uid: String): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)

    @Query("UPDATE local_profiles SET isBanned = :banned, updatedAtMillis = :updatedAt WHERE userId = :uid")
    suspend fun setProfileBanned(uid: String, banned: Boolean, updatedAt: Long)

    @Query("SELECT * FROM local_apps WHERE status = 'approved'")
    fun observeApprovedApps(): Flow<List<LocalAppEntity>>

    @Query("SELECT * FROM local_apps WHERE developerId = :developerId")
    fun observeDeveloperApps(developerId: String): Flow<List<LocalAppEntity>>

    @Query("SELECT * FROM local_apps")
    fun observeAllApps(): Flow<List<LocalAppEntity>>

    @Query("SELECT * FROM local_apps WHERE id = :appId LIMIT 1")
    fun observeAppById(appId: String): Flow<LocalAppEntity?>

    @Query("SELECT * FROM local_apps WHERE id = :appId LIMIT 1")
    suspend fun getAppById(appId: String): LocalAppEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApp(app: LocalAppEntity)

    @Query("UPDATE local_apps SET downloadCount = downloadCount + 1, recentDownloadCount = recentDownloadCount + 1, updatedAtMillis = :updatedAt WHERE id = :appId")
    suspend fun incrementDownloadCount(appId: String, updatedAt: Long)

    @Query("UPDATE local_apps SET averageRating = :avg, ratingCount = :count, updatedAtMillis = :updatedAt WHERE id = :appId")
    suspend fun updateAppRating(appId: String, avg: Double, count: Long, updatedAt: Long)

    @Query("SELECT * FROM local_app_versions WHERE appId = :appId ORDER BY versionCode DESC")
    fun observeAllVersions(appId: String): Flow<List<LocalVersionEntity>>

    @Query("SELECT * FROM local_app_versions WHERE appId = :appId AND status = 'approved' ORDER BY versionCode DESC")
    fun observeApprovedVersions(appId: String): Flow<List<LocalVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVersion(version: LocalVersionEntity)

    @Query("UPDATE local_app_versions SET status = :newStatus, updatedAtMillis = :updatedAt WHERE appId = :appId AND versionCode = :versionCode")
    suspend fun updateVersionsStatus(appId: String, versionCode: Long, newStatus: String, updatedAt: Long)

    @Query("SELECT * FROM local_app_reviews WHERE appId = :appId")
    fun observeReviews(appId: String): Flow<List<LocalReviewEntity>>

    @Query("SELECT * FROM local_app_reviews WHERE appId = :appId")
    suspend fun getReviewsForApp(appId: String): List<LocalReviewEntity>

    @Query("SELECT * FROM local_app_reviews WHERE id = :reviewId LIMIT 1")
    suspend fun getReviewById(reviewId: String): LocalReviewEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReview(review: LocalReviewEntity)

    @Query("DELETE FROM local_app_reviews WHERE appId = :appId AND id = :reviewId")
    suspend fun deleteReview(appId: String, reviewId: String)

    @Query("UPDATE local_app_reviews SET helpfulCount = helpfulCount + 1, updatedAtMillis = :updatedAt WHERE id = :reviewId")
    suspend fun incrementReviewHelpful(reviewId: String, updatedAt: Long)

    @Query("UPDATE local_app_reviews SET developerReply = :reply, updatedAtMillis = :updatedAt WHERE id = :reviewId")
    suspend fun updateReviewReply(reviewId: String, reply: String, updatedAt: Long)

    @Query("SELECT * FROM local_wishlist WHERE userId = :uid")
    fun observeWishlist(uid: String): Flow<List<LocalWishlistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWishlist(item: LocalWishlistEntity)

    @Query("DELETE FROM local_wishlist WHERE userId = :uid AND appId = :appId")
    suspend fun deleteWishlist(uid: String, appId: String)

    @Query("SELECT * FROM local_downloads WHERE userId = :uid")
    fun observeDownloads(uid: String): Flow<List<LocalDownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(record: LocalDownloadEntity)

    @Query("SELECT * FROM local_notifications WHERE userId = :uid")
    fun observeNotifications(uid: String): Flow<List<LocalNotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotification(notification: LocalNotificationEntity)

    @Query("UPDATE local_notifications SET isRead = 1 WHERE userId = :uid AND id = :notificationId")
    suspend fun markNotificationRead(uid: String, notificationId: String)

    @Query("SELECT * FROM local_developer_tokens WHERE userId = :uid")
    fun observeTokens(uid: String): Flow<List<LocalTokenEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertToken(token: LocalTokenEntity)

    @Query("UPDATE local_developer_tokens SET revoked = 1, updatedAtMillis = :updatedAt WHERE userId = :uid AND id = :tokenId")
    suspend fun revokeToken(uid: String, tokenId: String, updatedAt: Long)

    @Query("UPDATE local_developer_tokens SET githubRepo = :repo, updatedAtMillis = :updatedAt WHERE userId = :uid AND id = :tokenId")
    suspend fun updateTokenRepo(uid: String, tokenId: String, repo: String, updatedAt: Long)

    @Query("SELECT * FROM local_connected_accounts WHERE userId = :uid ORDER BY createdAtMillis ASC")
    fun observeConnectedAccounts(uid: String): Flow<List<LocalAccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConnectedAccount(account: LocalAccountEntity)

    @Query("UPDATE local_connected_accounts SET label = :label, updatedAtMillis = :updatedAt WHERE userId = :uid AND id = :accountId")
    suspend fun renameConnectedAccount(uid: String, accountId: String, label: String, updatedAt: Long)

    @Query("UPDATE local_connected_accounts SET githubRepo = :repo, githubUsername = :username, status = :status, updatedAtMillis = :updatedAt WHERE userId = :uid AND id = :accountId")
    suspend fun linkGitHubToAccount(uid: String, accountId: String, repo: String, username: String, status: String, updatedAt: Long)

    @Query("DELETE FROM local_connected_accounts WHERE userId = :uid AND id = :accountId")
    suspend fun deleteConnectedAccount(uid: String, accountId: String)

    @Query("SELECT * FROM local_ai_usage WHERE userId = :uid AND appId = :appId LIMIT 1")
    suspend fun getAiUsage(uid: String, appId: String): LocalAiUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAiUsage(usage: LocalAiUsageEntity)

    @Query("SELECT * FROM local_reports")
    fun observeReports(): Flow<List<LocalReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReport(report: LocalReportEntity)

    @Query("UPDATE local_reports SET status = :status, updatedAtMillis = :updatedAt WHERE id = :reportId")
    suspend fun updateReportStatus(reportId: String, status: String, updatedAt: Long)
}
