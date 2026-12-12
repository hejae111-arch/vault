package com.example.data.local

import com.example.data.model.AbuseReport
import com.example.data.model.AppReview
import com.example.data.model.AppStatus
import com.example.data.model.AppVersion
import com.example.data.model.ConnectedAccount
import com.example.data.model.DeveloperToken
import com.example.data.model.DownloadRecord
import com.example.data.model.StoreApp
import com.example.data.model.StoreNotification
import com.example.data.model.UserProfile
import com.example.data.model.WishlistItem
import com.example.util.ApkInspectorAndInstaller
import com.example.util.StudioImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class LocalVaultRepository(private val dao: VaultDao) {
    constructor(db: VaultDatabase) : this(db.vaultDao())

    companion object {
        const val LOCAL_OWNER_UID = "local_device_owner"
    }

    suspend fun ensureUserProfile(uid: String = LOCAL_OWNER_UID): Result<UserProfile> {
        return try {
            val existing = dao.getProfile(uid)
            if (existing != null) {
                return Result.success(existing.toModel())
            }
            val now = System.currentTimeMillis()
            val entity = LocalProfileEntity(
                userId = uid,
                displayName = "Mike Vault Owner",
                email = null,
                photoUrl = null,
                role = "admin",
                isBanned = false,
                aiRecommendationsEnabled = true,
                notifyNewApps = true,
                notifyAppUpdates = true,
                notifyWishlistUpdates = true,
                consentAccepted = false,
                createdAtMillis = now,
                updatedAtMillis = now,
            )
            dao.upsertProfile(entity)
            Result.success(entity.toModel())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeCurrentUserProfile(uid: String): Flow<UserProfile?> =
        dao.observeProfile(uid).map { it?.toModel() }

    suspend fun updateUserSettings(uid: String, updates: Map<String, Any>): Result<Unit> {
        return try {
            ensureUserProfile(uid)
            val current = dao.getProfile(uid) ?: return Result.failure(IllegalStateException("Profile not found"))
            val updated = current.copy(
                displayName = (updates["displayName"] as? String) ?: current.displayName,
                aiRecommendationsEnabled = (updates["aiRecommendationsEnabled"] as? Boolean) ?: current.aiRecommendationsEnabled,
                notifyNewApps = (updates["notifyNewApps"] as? Boolean) ?: current.notifyNewApps,
                notifyAppUpdates = (updates["notifyAppUpdates"] as? Boolean) ?: current.notifyAppUpdates,
                notifyWishlistUpdates = (updates["notifyWishlistUpdates"] as? Boolean) ?: current.notifyWishlistUpdates,
                consentAccepted = (updates["consentAccepted"] as? Boolean) ?: current.consentAccepted,
                updatedAtMillis = System.currentTimeMillis(),
            )
            dao.upsertProfile(updated)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeApprovedApps(): Flow<List<StoreApp>> =
        dao.observeApprovedApps().map { list -> list.map { it.toModel() } }

    fun observeDeveloperApps(developerId: String): Flow<List<StoreApp>> =
        dao.observeDeveloperApps(developerId).map { list -> list.map { it.toModel() } }

    fun observeAllAppsForAdmin(): Flow<List<StoreApp>> =
        dao.observeAllApps().map { list -> list.map { it.toModel() } }

    fun observeAppById(appId: String): Flow<StoreApp?> =
        dao.observeAppById(appId).map { it?.toModel() }

    fun observeAppVersions(appId: String, includeUnapproved: Boolean): Flow<List<AppVersion>> =
        (if (includeUnapproved) dao.observeAllVersions(appId) else dao.observeApprovedVersions(appId))
            .map { list -> list.map { it.toModel() } }

    fun observeAppReviews(appId: String): Flow<List<AppReview>> =
        dao.observeReviews(appId).map { list -> list.map { it.toModel() } }

    fun observeWishlist(uid: String): Flow<List<WishlistItem>> =
        dao.observeWishlist(uid).map { list -> list.map { it.toModel() } }

    fun observeDownloadHistory(uid: String): Flow<List<DownloadRecord>> =
        dao.observeDownloads(uid).map { list -> list.map { it.toModel() } }

    fun observeNotifications(uid: String): Flow<List<StoreNotification>> =
        dao.observeNotifications(uid).map { list -> list.map { it.toModel() } }

    fun observeDeveloperTokens(uid: String): Flow<List<DeveloperToken>> =
        dao.observeTokens(uid).map { list -> list.map { it.toModel() } }

    fun observeConnectedAccounts(uid: String): Flow<List<ConnectedAccount>> =
        dao.observeConnectedAccounts(uid).map { list -> list.map { it.toModel() } }

    fun observeReportsForAdmin(): Flow<List<AbuseReport>> =
        dao.observeReports().map { list -> list.map { it.toModel() } }

    suspend fun toggleWishlist(uid: String, app: StoreApp, currentlySaved: Boolean): Result<Unit> {
        return try {
            if (currentlySaved) {
                dao.deleteWishlist(uid, app.id)
            } else {
                dao.upsertWishlist(
                    LocalWishlistEntity(
                        userId = uid,
                        appId = app.id,
                        appName = app.name.take(120),
                        iconUrl = app.iconUrl.take(1000),
                        appType = app.appType.take(40),
                        createdAtMillis = System.currentTimeMillis(),
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordVerifiedDownload(uid: String, app: StoreApp, verifiedSha256: String): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            dao.insertDownload(
                LocalDownloadEntity(
                    id = UUID.randomUUID().toString(),
                    userId = uid,
                    appId = app.id,
                    appName = app.name.take(120),
                    packageName = app.packageName.take(200),
                    versionName = app.versionName.take(50),
                    versionCode = app.versionCode.coerceAtLeast(0L),
                    verifiedSha256 = verifiedSha256.take(128),
                    category = app.category.take(60),
                    createdAtMillis = now,
                )
            )
            dao.incrementDownloadCount(app.id, now)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitReview(
        uid: String,
        app: StoreApp,
        rating: Long,
        comment: String,
        existingReview: AppReview?,
    ): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            val reviewId = existingReview?.id ?: uid
            val existingEntity = dao.getReviewById(reviewId)
            val entity = if (existingEntity != null) {
                existingEntity.copy(
                    rating = rating.coerceIn(1L, 5L),
                    comment = comment.take(1500),
                    updatedAtMillis = now,
                )
            } else {
                LocalReviewEntity(
                    id = reviewId,
                    appId = app.id,
                    userId = uid,
                    userName = "Mike Vault Owner",
                    rating = rating.coerceIn(1L, 5L),
                    comment = comment.take(1500),
                    developerReply = "",
                    helpfulCount = 0L,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            }
            dao.upsertReview(entity)
            recomputeAppRating(app.id)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteReview(appId: String, reviewId: String): Result<Unit> {
        return try {
            dao.deleteReview(appId, reviewId)
            recomputeAppRating(appId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun replyToReview(reviewId: String, reply: String): Result<Unit> {
        return try {
            dao.updateReviewReply(reviewId, reply.take(1500), System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markReviewHelpful(reviewId: String): Result<Unit> {
        return try {
            dao.incrementReviewHelpful(reviewId, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun recomputeAppRating(appId: String) {
        val reviews = dao.getReviewsForApp(appId)
        val count = reviews.size.toLong()
        val avg = if (count > 0L) reviews.sumOf { it.rating }.toDouble() / count else 0.0
        dao.updateAppRating(appId, avg, count, System.currentTimeMillis())
    }

    suspend fun submitReport(uid: String, appId: String, appName: String, reason: String, details: String): Result<Unit> {
        return try {
            val now = System.currentTimeMillis()
            dao.upsertReport(
                LocalReportEntity(
                    id = UUID.randomUUID().toString(),
                    appId = appId,
                    appName = appName.take(120),
                    reporterId = uid,
                    reason = reason,
                    details = details.take(1500),
                    status = "open",
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createDeveloperToken(uid: String, label: String, githubRepo: String): Result<String> {
        return try {
            val rawToken = "mv_live_" + UUID.randomUUID().toString().replace("-", "")
            val hash = ApkInspectorAndInstaller.sha256Hex(rawToken)
            val prefix = rawToken.take(14)
            val now = System.currentTimeMillis()
            dao.upsertToken(
                LocalTokenEntity(
                    id = UUID.randomUUID().toString(),
                    userId = uid,
                    label = label.ifBlank { "AI Studio Publishing Key" }.take(80),
                    tokenHash = hash,
                    tokenPrefix = prefix.take(20),
                    revoked = false,
                    githubRepo = githubRepo.trim().take(300),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            )
            Result.success(rawToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeDeveloperToken(uid: String, tokenId: String): Result<Unit> {
        return try {
            dao.revokeToken(uid, tokenId, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun linkGithubRepoToToken(uid: String, tokenId: String, githubRepo: String): Result<Unit> {
        return try {
            dao.updateTokenRepo(uid, tokenId, githubRepo.trim().take(300), System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addConnectedAccount(
        uid: String,
        label: String,
        googleEmail: String,
        githubRepo: String = "",
        generateWebhookSecret: Boolean = true,
    ): Result<Pair<ConnectedAccount, String?>> {
        val cleanedLabel = label.trim()
        val cleanedEmail = googleEmail.trim()
        if (cleanedLabel.isBlank()) {
            return Result.failure(IllegalArgumentException("Account label cannot be blank."))
        }
        if (!cleanedEmail.contains("@") || cleanedEmail.length < 3) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        return try {
            val normalizedRepo = StudioImporter.parseGitHubRepoSlug(githubRepo) ?: githubRepo.trim()
            val rawSecret = if (generateWebhookSecret) "mv_whsec_" + UUID.randomUUID().toString().replace("-", "") else null
            val secretHash = rawSecret?.let { ApkInspectorAndInstaller.sha256Hex(it) }.orEmpty()
            val secretPrefix = rawSecret?.take(15).orEmpty()
            val now = System.currentTimeMillis()
            val entity = LocalAccountEntity(
                id = UUID.randomUUID().toString(),
                userId = uid,
                label = cleanedLabel.take(80),
                googleEmail = cleanedEmail.take(200),
                githubRepo = normalizedRepo.take(300),
                githubUsername = normalizedRepo.substringBefore("/", "").take(100),
                webhookSecretHash = secretHash.take(128),
                webhookSecretPrefix = secretPrefix.take(32),
                status = if (normalizedRepo.isNotBlank()) "GitHub Linked" else "Connected",
                createdAtMillis = now,
                updatedAtMillis = now,
            )
            dao.upsertConnectedAccount(entity)
            Result.success(entity.toModel() to rawSecret)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun renameConnectedAccount(uid: String, accountId: String, newLabel: String): Result<Unit> {
        val cleaned = newLabel.trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Account label cannot be blank."))
        }
        return try {
            dao.renameConnectedAccount(uid, accountId, cleaned.take(80), System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun linkGitHubToConnectedAccount(uid: String, accountId: String, rawRepo: String): Result<Unit> {
        return try {
            val normalized = StudioImporter.parseGitHubRepoSlug(rawRepo) ?: rawRepo.trim()
            dao.linkGitHubToAccount(
                uid = uid,
                accountId = accountId,
                repo = normalized.take(300),
                username = normalized.substringBefore("/", "").take(100),
                status = if (normalized.isNotBlank()) "GitHub Linked" else "Connected",
                updatedAt = System.currentTimeMillis(),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeConnectedAccount(uid: String, accountId: String): Result<Unit> {
        return try {
            dao.deleteConnectedAccount(uid, accountId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordAdminPendingNotice(uid: String, app: StoreApp): Result<Unit> {
        return try {
            val sender = app.sourceAccountLabel.ifBlank { app.developerName.ifBlank { "AI Studio" } }
            dao.upsertNotification(
                LocalNotificationEntity(
                    id = "pending_${app.id}_v${app.versionCode}",
                    userId = uid,
                    title = "Approval Waiting: ${app.name}".take(150),
                    body = "v${app.versionName} sent from $sender is waiting in the Admin queue.".take(500),
                    type = "admin_notice",
                    appId = app.id,
                    isRead = false,
                    createdAtMillis = System.currentTimeMillis(),
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitAppOrVersion(
        uid: String,
        draftApp: StoreApp,
        existingAppId: String?,
        forcePending: Boolean = true,
    ): Result<String> {
        return try {
            val appId = existingAppId ?: UUID.randomUUID().toString()
            val existing = if (existingAppId != null) dao.getAppById(existingAppId) else null
            if (existing != null && draftApp.versionCode <= existing.versionCode) {
                return Result.failure(
                    IllegalArgumentException("Version code (${draftApp.versionCode}) must be higher than current version (${existing.versionCode}).")
                )
            }
            val now = System.currentTimeMillis()
            val finalStatus = if (forcePending) AppStatus.PENDING else draftApp.status
            val toWrite = draftApp.copy(
                id = appId,
                developerId = existing?.developerId ?: uid,
                developerName = draftApp.developerName.ifBlank { "AI Studio Dev" },
                status = finalStatus,
                isFeatured = if (forcePending) false else draftApp.isFeatured,
                averageRating = existing?.averageRating ?: draftApp.averageRating,
                ratingCount = existing?.ratingCount ?: draftApp.ratingCount,
                downloadCount = existing?.downloadCount ?: draftApp.downloadCount,
                recentDownloadCount = existing?.recentDownloadCount ?: draftApp.recentDownloadCount,
            )
            dao.upsertApp(
                LocalAppEntity.fromModel(
                    app = toWrite,
                    createdAtMillis = existing?.createdAtMillis ?: now,
                    updatedAtMillis = now,
                )
            )
            dao.upsertVersion(
                LocalVersionEntity(
                    id = UUID.randomUUID().toString(),
                    appId = appId,
                    developerId = uid,
                    versionName = toWrite.versionName.take(40),
                    versionCode = toWrite.versionCode.coerceAtLeast(1L),
                    sha256Hash = toWrite.sha256Hash.take(128),
                    apkUrl = toWrite.apkUrl.take(1000),
                    webUrl = toWrite.webUrl.take(1000),
                    sizeBytes = toWrite.sizeBytes.coerceAtLeast(0L),
                    whatsNew = toWrite.whatsNew.take(1000),
                    permissionsJson = encodeStringList(toWrite.permissions.take(60).map { it.take(500) }),
                    status = finalStatus,
                    createdAtMillis = now,
                    updatedAtMillis = now,
                )
            )
            Result.success(appId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminSetAppStatus(uid: String, appId: String, newStatus: String, featured: Boolean? = null): Result<Unit> {
        return try {
            val app = dao.getAppById(appId) ?: return Result.failure(IllegalStateException("App not found"))
            val now = System.currentTimeMillis()
            dao.upsertApp(
                app.copy(
                    status = newStatus,
                    isFeatured = featured ?: app.isFeatured,
                    updatedAtMillis = now,
                )
            )
            if (newStatus == AppStatus.APPROVED || newStatus == AppStatus.REJECTED) {
                dao.updateVersionsStatus(appId, app.versionCode, newStatus, now)
            }
            if (newStatus == AppStatus.APPROVED) {
                dao.upsertNotification(
                    LocalNotificationEntity(
                        id = UUID.randomUUID().toString(),
                        userId = app.developerId.ifBlank { uid },
                        title = "${app.name} Approved".take(150),
                        body = "Version ${app.versionName} is now live in Mike Vault.".take(500),
                        type = if (app.versionCode > 1L) "app_update" else "new_app",
                        appId = appId,
                        isRead = false,
                        createdAtMillis = now,
                    )
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminBanDeveloper(userId: String, banned: Boolean): Result<Unit> {
        return try {
            dao.setProfileBanned(userId, banned, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminResolveReport(reportId: String, newStatus: String): Result<Unit> {
        return try {
            dao.updateReportStatus(reportId, newStatus, System.currentTimeMillis())
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(uid: String, notificationId: String): Result<Unit> {
        return try {
            dao.markNotificationRead(uid, notificationId)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkAndConsumeAiPlayLimit(uid: String, app: StoreApp): Result<Boolean> {
        if (!app.usesAi || app.aiPlayLimitPerUser <= 0L) return Result.success(true)
        return try {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val current = dao.getAiUsage(uid, app.id)
            val countToday = if (current != null && current.lastPlayedDay == today) current.playCountToday else 0L
            if (countToday >= app.aiPlayLimitPerUser) {
                return Result.success(false)
            }
            dao.upsertAiUsage(
                LocalAiUsageEntity(
                    userId = uid,
                    appId = app.id,
                    playCountToday = countToday + 1L,
                    lastPlayedDay = today,
                    updatedAtMillis = System.currentTimeMillis(),
                )
            )
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
