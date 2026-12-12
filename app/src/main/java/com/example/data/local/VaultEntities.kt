package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.AbuseReport
import com.example.data.model.AiPlayUsage
import com.example.data.model.AppReview
import com.example.data.model.AppStatus
import com.example.data.model.AppType
import com.example.data.model.AppVersion
import com.example.data.model.ConnectedAccount
import com.example.data.model.DeveloperToken
import com.example.data.model.DownloadRecord
import com.example.data.model.StoreApp
import com.example.data.model.StoreNotification
import com.example.data.model.UserProfile
import com.example.data.model.WishlistItem
import com.google.firebase.Timestamp
import org.json.JSONArray

internal fun millisToTimestamp(millis: Long): Timestamp? {
    if (millis <= 0L) return null
    val seconds = millis / 1000L
    val nanos = ((millis % 1000L) * 1_000_000L).toInt()
    return Timestamp(seconds, nanos)
}

internal fun encodeStringList(list: List<String>): String {
    val arr = JSONArray()
    list.forEach { arr.put(it) }
    return arr.toString()
}

internal fun decodeStringList(json: String): List<String> {
    if (json.isBlank()) return emptyList()
    return try {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i, "")
                if (value.isNotEmpty()) add(value)
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

@Entity(tableName = "local_profiles")
data class LocalProfileEntity(
    @PrimaryKey val userId: String,
    val displayName: String,
    val email: String?,
    val photoUrl: String?,
    val role: String,
    val isBanned: Boolean,
    val aiRecommendationsEnabled: Boolean,
    val notifyNewApps: Boolean,
    val notifyAppUpdates: Boolean,
    val notifyWishlistUpdates: Boolean,
    val consentAccepted: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): UserProfile = UserProfile(
        id = userId,
        userId = userId,
        displayName = displayName,
        email = email,
        photoUrl = photoUrl,
        role = role,
        isBanned = isBanned,
        aiRecommendationsEnabled = aiRecommendationsEnabled,
        notifyNewApps = notifyNewApps,
        notifyAppUpdates = notifyAppUpdates,
        notifyWishlistUpdates = notifyWishlistUpdates,
        consentAccepted = consentAccepted,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_apps")
data class LocalAppEntity(
    @PrimaryKey val id: String,
    val developerId: String,
    val developerName: String,
    val name: String,
    val tagline: String,
    val packageName: String,
    val appType: String,
    val isGame: Boolean,
    val category: String,
    val description: String,
    val whatsNew: String,
    val versionName: String,
    val versionCode: Long,
    val sizeBytes: Long,
    val apkUrl: String,
    val webUrl: String,
    val sha256Hash: String,
    val iconUrl: String,
    val screenshotUrlsJson: String,
    val permissionsJson: String,
    val githubRepo: String,
    val preferredOrientation: String,
    val playerMode: String,
    val controlsJson: String,
    val ageRating: String,
    val usesAi: Boolean,
    val needsInternet: Boolean,
    val aiPlayLimitPerUser: Long,
    val status: String,
    val aiSafetyRiskLabel: String,
    val aiSafetySummary: String,
    val averageRating: Double,
    val ratingCount: Long,
    val downloadCount: Long,
    val recentDownloadCount: Long,
    val isFeatured: Boolean,
    val sourceAccountId: String,
    val sourceAccountLabel: String,
    val sourceAccountEmail: String,
    val sourceLink: String,
    val embeddable: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): StoreApp = StoreApp(
        id = id,
        developerId = developerId,
        developerName = developerName,
        name = name,
        tagline = tagline,
        packageName = packageName,
        appType = appType,
        isGame = isGame,
        category = category,
        description = description,
        whatsNew = whatsNew,
        versionName = versionName,
        versionCode = versionCode,
        sizeBytes = sizeBytes,
        apkUrl = apkUrl,
        webUrl = webUrl,
        sha256Hash = sha256Hash,
        iconUrl = iconUrl,
        screenshotUrls = decodeStringList(screenshotUrlsJson),
        permissions = decodeStringList(permissionsJson),
        githubRepo = githubRepo,
        preferredOrientation = preferredOrientation,
        playerMode = playerMode,
        controls = decodeStringList(controlsJson),
        ageRating = ageRating,
        usesAi = usesAi,
        needsInternet = needsInternet,
        aiPlayLimitPerUser = aiPlayLimitPerUser,
        status = status,
        aiSafetyRiskLabel = aiSafetyRiskLabel,
        aiSafetySummary = aiSafetySummary,
        averageRating = averageRating,
        ratingCount = ratingCount,
        downloadCount = downloadCount,
        recentDownloadCount = recentDownloadCount,
        isFeatured = isFeatured,
        sourceAccountId = sourceAccountId,
        sourceAccountLabel = sourceAccountLabel,
        sourceAccountEmail = sourceAccountEmail,
        sourceLink = sourceLink,
        embeddable = embeddable,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )

    companion object {
        fun fromModel(app: StoreApp, createdAtMillis: Long, updatedAtMillis: Long): LocalAppEntity = LocalAppEntity(
            id = app.id,
            developerId = app.developerId,
            developerName = app.developerName.ifBlank { "AI Studio Dev" }.take(100),
            name = app.name.take(80),
            tagline = app.tagline.take(160),
            packageName = app.packageName.take(200),
            appType = app.appType.ifBlank { AppType.ANDROID_APK },
            isGame = app.isGame,
            category = app.category.ifBlank { "AI Tools" }.take(60),
            description = app.description.take(4000),
            whatsNew = app.whatsNew.take(1000),
            versionName = app.versionName.ifBlank { "1.0.0" }.take(40),
            versionCode = app.versionCode.coerceAtLeast(1L),
            sizeBytes = app.sizeBytes.coerceAtLeast(0L),
            apkUrl = app.apkUrl.take(1000),
            webUrl = app.webUrl.take(1000),
            sha256Hash = app.sha256Hash.take(128),
            iconUrl = app.iconUrl.take(38000),
            screenshotUrlsJson = encodeStringList(app.screenshotUrls.take(6).map { it.take(95000) }),
            permissionsJson = encodeStringList(app.permissions.take(60).map { it.take(500) }),
            githubRepo = app.githubRepo.take(300),
            preferredOrientation = app.preferredOrientation,
            playerMode = app.playerMode,
            controlsJson = encodeStringList(app.controls.take(6).map { it.take(500) }),
            ageRating = app.ageRating,
            usesAi = app.usesAi,
            needsInternet = app.needsInternet,
            aiPlayLimitPerUser = app.aiPlayLimitPerUser.coerceAtLeast(0L),
            status = app.status.ifBlank { AppStatus.PENDING },
            aiSafetyRiskLabel = app.aiSafetyRiskLabel.take(60),
            aiSafetySummary = app.aiSafetySummary.take(1000),
            averageRating = app.averageRating.coerceIn(0.0, 5.0),
            ratingCount = app.ratingCount.coerceAtLeast(0L),
            downloadCount = app.downloadCount.coerceAtLeast(0L),
            recentDownloadCount = app.recentDownloadCount.coerceAtLeast(0L),
            isFeatured = app.isFeatured,
            sourceAccountId = app.sourceAccountId.take(128),
            sourceAccountLabel = app.sourceAccountLabel.take(80),
            sourceAccountEmail = app.sourceAccountEmail.take(200),
            sourceLink = app.sourceLink.take(1000),
            embeddable = app.embeddable,
            createdAtMillis = createdAtMillis,
            updatedAtMillis = updatedAtMillis,
        )
    }
}

@Entity(tableName = "local_app_versions")
data class LocalVersionEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val developerId: String,
    val versionName: String,
    val versionCode: Long,
    val sha256Hash: String,
    val apkUrl: String,
    val webUrl: String,
    val sizeBytes: Long,
    val whatsNew: String,
    val permissionsJson: String,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): AppVersion = AppVersion(
        id = id,
        appId = appId,
        developerId = developerId,
        versionName = versionName,
        versionCode = versionCode,
        sha256Hash = sha256Hash,
        apkUrl = apkUrl,
        webUrl = webUrl,
        sizeBytes = sizeBytes,
        whatsNew = whatsNew,
        permissions = decodeStringList(permissionsJson),
        status = status,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_app_reviews")
data class LocalReviewEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val userId: String,
    val userName: String,
    val rating: Long,
    val comment: String,
    val developerReply: String,
    val helpfulCount: Long,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): AppReview = AppReview(
        id = id,
        appId = appId,
        userId = userId,
        userName = userName,
        rating = rating,
        comment = comment,
        developerReply = developerReply,
        helpfulCount = helpfulCount,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_wishlist", primaryKeys = ["userId", "appId"])
data class LocalWishlistEntity(
    val userId: String,
    val appId: String,
    val appName: String,
    val iconUrl: String,
    val appType: String,
    val createdAtMillis: Long,
) {
    fun toModel(): WishlistItem = WishlistItem(
        id = appId,
        appId = appId,
        appName = appName,
        iconUrl = iconUrl,
        appType = appType,
        createdAt = millisToTimestamp(createdAtMillis),
    )
}

@Entity(tableName = "local_downloads")
data class LocalDownloadEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val appId: String,
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val verifiedSha256: String,
    val category: String,
    val createdAtMillis: Long,
) {
    fun toModel(): DownloadRecord = DownloadRecord(
        id = id,
        appId = appId,
        appName = appName,
        packageName = packageName,
        versionName = versionName,
        versionCode = versionCode,
        verifiedSha256 = verifiedSha256,
        category = category,
        createdAt = millisToTimestamp(createdAtMillis),
    )
}

@Entity(tableName = "local_notifications")
data class LocalNotificationEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val title: String,
    val body: String,
    val type: String,
    val appId: String,
    val isRead: Boolean,
    val createdAtMillis: Long,
) {
    fun toModel(): StoreNotification = StoreNotification(
        id = id,
        title = title,
        body = body,
        type = type,
        appId = appId,
        isRead = isRead,
        createdAt = millisToTimestamp(createdAtMillis),
    )
}

@Entity(tableName = "local_developer_tokens")
data class LocalTokenEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val label: String,
    val tokenHash: String,
    val tokenPrefix: String,
    val revoked: Boolean,
    val githubRepo: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): DeveloperToken = DeveloperToken(
        id = id,
        label = label,
        tokenHash = tokenHash,
        tokenPrefix = tokenPrefix,
        revoked = revoked,
        githubRepo = githubRepo,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_connected_accounts")
data class LocalAccountEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val label: String,
    val googleEmail: String,
    val githubRepo: String,
    val githubUsername: String,
    val webhookSecretHash: String,
    val webhookSecretPrefix: String,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): ConnectedAccount = ConnectedAccount(
        id = id,
        userId = userId,
        label = label,
        googleEmail = googleEmail,
        githubRepo = githubRepo,
        githubUsername = githubUsername,
        webhookSecretHash = webhookSecretHash,
        webhookSecretPrefix = webhookSecretPrefix,
        status = status,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_ai_usage", primaryKeys = ["userId", "appId"])
data class LocalAiUsageEntity(
    val userId: String,
    val appId: String,
    val playCountToday: Long,
    val lastPlayedDay: String,
    val updatedAtMillis: Long,
) {
    fun toModel(): AiPlayUsage = AiPlayUsage(
        id = appId,
        appId = appId,
        playCountToday = playCountToday,
        lastPlayedDay = lastPlayedDay,
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}

@Entity(tableName = "local_reports")
data class LocalReportEntity(
    @PrimaryKey val id: String,
    val appId: String,
    val appName: String,
    val reporterId: String,
    val reason: String,
    val details: String,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun toModel(): AbuseReport = AbuseReport(
        id = id,
        appId = appId,
        appName = appName,
        reporterId = reporterId,
        reason = reason,
        details = details,
        status = status,
        createdAt = millisToTimestamp(createdAtMillis),
        updatedAt = millisToTimestamp(updatedAtMillis),
    )
}
