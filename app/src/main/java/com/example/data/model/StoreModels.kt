package com.example.data.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Commander",
    val email: String? = null,
    val photoUrl: String? = null,
    val role: String = "user",
    val isBanned: Boolean = false,
    val aiRecommendationsEnabled: Boolean = true,
    val notifyNewApps: Boolean = true,
    val notifyAppUpdates: Boolean = true,
    val notifyWishlistUpdates: Boolean = true,
    val consentAccepted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isAdmin(): Boolean = role == "admin" || email.equals("hejae111@gmail.com", ignoreCase = true)
    fun isDeveloper(): Boolean = role == "developer" || isAdmin()

    fun toCreateMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "userId" to userId,
            "displayName" to displayName.ifBlank { "Explorer" }.take(100),
            "role" to role,
            "isBanned" to isBanned,
            "aiRecommendationsEnabled" to aiRecommendationsEnabled,
            "notifyNewApps" to notifyNewApps,
            "notifyAppUpdates" to notifyAppUpdates,
            "notifyWishlistUpdates" to notifyWishlistUpdates,
            "consentAccepted" to consentAccepted,
            "createdAt" to (createdAt ?: FieldValue.serverTimestamp()),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        email?.let { map["email"] = it.take(200) }
        photoUrl?.let { map["photoUrl"] = it.take(500) }
        return map
    }
}

object AppType {
    const val ANDROID_APK = "android_apk"
    const val WEB_URL = "web_url"
    const val ANDROID_GAME_APK = "android_game_apk"
    const val WEB_GAME_URL = "web_game_url"

    fun isWeb(type: String): Boolean = type == WEB_URL || type == WEB_GAME_URL
    fun isGameType(type: String): Boolean = type == ANDROID_GAME_APK || type == WEB_GAME_URL
}

object AppStatus {
    const val PENDING = "pending"
    const val APPROVED = "approved"
    const val REJECTED = "rejected"
    const val BROKEN_HIDDEN = "broken_hidden"
    const val REMOVED = "removed"
}

@IgnoreExtraProperties
data class StoreApp(
    @DocumentId val id: String = "",
    val developerId: String = "",
    val developerName: String = "",
    val name: String = "",
    val tagline: String = "",
    val packageName: String = "",
    val appType: String = AppType.ANDROID_APK,
    val isGame: Boolean = false,
    val category: String = "AI Tools",
    val description: String = "",
    val whatsNew: String = "",
    val versionName: String = "1.0.0",
    val versionCode: Long = 1L,
    val sizeBytes: Long = 0L,
    val apkUrl: String = "",
    val webUrl: String = "",
    val sha256Hash: String = "",
    val iconUrl: String = "",
    val screenshotUrls: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    val githubRepo: String = "",
    val preferredOrientation: String = "auto",
    val playerMode: String = "none",
    val controls: List<String> = emptyList(),
    val ageRating: String = "Everyone",
    val usesAi: Boolean = false,
    val needsInternet: Boolean = true,
    val aiPlayLimitPerUser: Long = 0L,
    val status: String = AppStatus.PENDING,
    val aiSafetyRiskLabel: String = "Unscanned",
    val aiSafetySummary: String = "",
    val averageRating: Double = 0.0,
    val ratingCount: Long = 0L,
    val downloadCount: Long = 0L,
    val recentDownloadCount: Long = 0L,
    val isFeatured: Boolean = false,
    val sourceAccountId: String = "",
    val sourceAccountLabel: String = "",
    val sourceAccountEmail: String = "",
    val sourceLink: String = "",
    val embeddable: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun isWebApp(): Boolean = AppType.isWeb(appType)
    fun isApproved(): Boolean = status == AppStatus.APPROVED

    fun toWriteMap(isNew: Boolean): Map<String, Any> = mapOf(
        "developerId" to developerId,
        "developerName" to developerName.ifBlank { "AI Studio Dev" }.take(100),
        "name" to name.take(80),
        "tagline" to tagline.take(160),
        "packageName" to packageName.take(200),
        "appType" to appType,
        "isGame" to isGame,
        "category" to category.take(60),
        "description" to description.take(4000),
        "whatsNew" to whatsNew.take(1000),
        "versionName" to versionName.take(40),
        "versionCode" to versionCode.coerceAtLeast(1L),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "apkUrl" to apkUrl.take(1000),
        "webUrl" to webUrl.take(1000),
        "sha256Hash" to sha256Hash.take(128),
        "iconUrl" to iconUrl.take(38000),
        "screenshotUrls" to screenshotUrls.take(6).map { it.take(95000) },
        "permissions" to permissions.take(60).map { it.take(500) },
        "githubRepo" to githubRepo.take(300),
        "preferredOrientation" to preferredOrientation,
        "playerMode" to playerMode,
        "controls" to controls.take(6).map { it.take(500) },
        "ageRating" to ageRating,
        "usesAi" to usesAi,
        "needsInternet" to needsInternet,
        "aiPlayLimitPerUser" to aiPlayLimitPerUser.coerceAtLeast(0L),
        "status" to status,
        "aiSafetyRiskLabel" to aiSafetyRiskLabel.take(60),
        "aiSafetySummary" to aiSafetySummary.take(1000),
        "averageRating" to averageRating.coerceIn(0.0, 5.0),
        "ratingCount" to ratingCount.coerceAtLeast(0L),
        "downloadCount" to downloadCount.coerceAtLeast(0L),
        "recentDownloadCount" to recentDownloadCount.coerceAtLeast(0L),
        "isFeatured" to isFeatured,
        "sourceAccountId" to sourceAccountId.take(128),
        "sourceAccountLabel" to sourceAccountLabel.take(80),
        "sourceAccountEmail" to sourceAccountEmail.take(200),
        "sourceLink" to sourceLink.take(1000),
        "embeddable" to embeddable,
        "createdAt" to (if (isNew || createdAt == null) FieldValue.serverTimestamp() else createdAt),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    fun toDeveloperUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.take(80),
        "tagline" to tagline.take(160),
        "packageName" to packageName.take(200),
        "appType" to appType,
        "isGame" to isGame,
        "category" to category.take(60),
        "description" to description.take(4000),
        "whatsNew" to whatsNew.take(1000),
        "versionName" to versionName.take(40),
        "versionCode" to versionCode.coerceAtLeast(1L),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "apkUrl" to apkUrl.take(1000),
        "webUrl" to webUrl.take(1000),
        "sha256Hash" to sha256Hash.take(128),
        "iconUrl" to iconUrl.take(38000),
        "screenshotUrls" to screenshotUrls.take(6).map { it.take(95000) },
        "permissions" to permissions.take(60).map { it.take(500) },
        "githubRepo" to githubRepo.take(300),
        "preferredOrientation" to preferredOrientation,
        "playerMode" to playerMode,
        "controls" to controls.take(6).map { it.take(500) },
        "ageRating" to ageRating,
        "usesAi" to usesAi,
        "needsInternet" to needsInternet,
        "aiPlayLimitPerUser" to aiPlayLimitPerUser.coerceAtLeast(0L),
        "status" to status,
        "aiSafetyRiskLabel" to aiSafetyRiskLabel.take(60),
        "aiSafetySummary" to aiSafetySummary.take(1000),
        "sourceAccountId" to sourceAccountId.take(128),
        "sourceAccountLabel" to sourceAccountLabel.take(80),
        "sourceAccountEmail" to sourceAccountEmail.take(200),
        "sourceLink" to sourceLink.take(1000),
        "embeddable" to embeddable,
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class AppVersion(
    @DocumentId val id: String = "",
    val appId: String = "",
    val developerId: String = "",
    val versionName: String = "1.0.0",
    val versionCode: Long = 1L,
    val sha256Hash: String = "",
    val apkUrl: String = "",
    val webUrl: String = "",
    val sizeBytes: Long = 0L,
    val whatsNew: String = "",
    val permissions: List<String> = emptyList(),
    val status: String = AppStatus.PENDING,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "developerId" to developerId,
        "versionName" to versionName.take(40),
        "versionCode" to versionCode.coerceAtLeast(1L),
        "sha256Hash" to sha256Hash.take(128),
        "apkUrl" to apkUrl.take(1000),
        "webUrl" to webUrl.take(1000),
        "sizeBytes" to sizeBytes.coerceAtLeast(0L),
        "whatsNew" to whatsNew.take(1000),
        "permissions" to permissions.take(60).map { it.take(500) },
        "status" to status,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class AppReview(
    @DocumentId val id: String = "",
    val appId: String = "",
    val userId: String = "",
    val userName: String = "",
    val rating: Long = 5L,
    val comment: String = "",
    val developerReply: String = "",
    val helpfulCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "userId" to userId,
        "userName" to userName.ifBlank { "Vault User" }.take(100),
        "rating" to rating.coerceIn(1L, 5L),
        "comment" to comment.take(1500),
        "developerReply" to developerReply.take(1500),
        "helpfulCount" to 0L,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class WishlistItem(
    @DocumentId val id: String = "",
    val appId: String = "",
    val appName: String = "",
    val iconUrl: String = "",
    val appType: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "appName" to appName.take(120),
        "iconUrl" to iconUrl.take(1000),
        "appType" to appType.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class DownloadRecord(
    @DocumentId val id: String = "",
    val appId: String = "",
    val appName: String = "",
    val packageName: String = "",
    val versionName: String = "",
    val versionCode: Long = 0L,
    val verifiedSha256: String = "",
    val category: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "appName" to appName.take(120),
        "packageName" to packageName.take(200),
        "versionName" to versionName.take(50),
        "versionCode" to versionCode.coerceAtLeast(0L),
        "verifiedSha256" to verifiedSha256.take(128),
        "category" to category.take(60),
        "createdAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class StoreNotification(
    @DocumentId val id: String = "",
    val title: String = "",
    val body: String = "",
    val type: String = "new_app",
    val appId: String = "",
    val isRead: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "title" to title.take(150),
        "body" to body.take(500),
        "type" to type,
        "appId" to appId.take(128),
        "isRead" to isRead,
        "createdAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class DeveloperToken(
    @DocumentId val id: String = "",
    val label: String = "",
    val tokenHash: String = "",
    val tokenPrefix: String = "",
    val revoked: Boolean = false,
    val githubRepo: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "label" to label.take(80),
        "tokenHash" to tokenHash,
        "tokenPrefix" to tokenPrefix.take(20),
        "revoked" to revoked,
        "githubRepo" to githubRepo.take(300),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class ConnectedAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val googleEmail: String = "",
    val githubRepo: String = "",
    val githubUsername: String = "",
    val webhookSecretHash: String = "",
    val webhookSecretPrefix: String = "",
    val status: String = "Connected",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun hasGitHub(): Boolean = githubRepo.isNotBlank()

    fun toCreateMap(): Map<String, Any> = mapOf(
        "userId" to userId,
        "label" to label.trim().take(80),
        "googleEmail" to googleEmail.trim().take(200),
        "githubRepo" to githubRepo.trim().take(300),
        "githubUsername" to githubUsername.trim().take(100),
        "webhookSecretHash" to webhookSecretHash.take(128),
        "webhookSecretPrefix" to webhookSecretPrefix.take(32),
        "status" to status.ifBlank { if (githubRepo.isNotBlank()) "GitHub Linked" else "Connected" }.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class AiPlayUsage(
    @DocumentId val id: String = "",
    val appId: String = "",
    val playCountToday: Long = 0L,
    val lastPlayedDay: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toWriteMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "playCountToday" to playCountToday.coerceAtLeast(0L),
        "lastPlayedDay" to lastPlayedDay.take(20),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

@IgnoreExtraProperties
data class AbuseReport(
    @DocumentId val id: String = "",
    val appId: String = "",
    val appName: String = "",
    val reporterId: String = "",
    val reason: String = "other",
    val details: String = "",
    val status: String = "open",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = mapOf(
        "appId" to appId,
        "appName" to appName.take(120),
        "reporterId" to reporterId,
        "reason" to reason,
        "details" to details.take(1500),
        "status" to "open",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )
}

data class AiRecommendationItem(
    val appId: String,
    val appName: String,
    val reason: String,
)

data class AiListingDraft(
    val tagline: String,
    val description: String,
    val suggestedCategory: String,
)

data class InstalledStoreAppInfo(
    val app: StoreApp,
    val installedVersionCode: Long,
    val installedVersionName: String,
    val hasUpdate: Boolean,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
