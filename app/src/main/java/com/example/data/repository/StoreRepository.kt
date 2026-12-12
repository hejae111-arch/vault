package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.local.LocalVaultRepository
import com.example.data.local.VaultDatabase
import com.example.data.model.AbuseReport
import com.example.data.model.AiPlayUsage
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
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.util.ApkInspectorAndInstaller
import com.example.util.StudioImporter
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class StoreRepository(
    private val db: FirebaseFirestore,
    private val localStore: LocalVaultRepository? = null,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        localStore = LocalVaultRepository(VaultDatabase.getInstance(context.applicationContext)),
    )

    private val auth = Firebase.auth

    private fun useLocal(): Boolean = auth.currentUser == null && localStore != null

    private fun localUidOr(uid: String? = null): String =
        uid?.takeIf { it.isNotBlank() } ?: LocalVaultRepository.LOCAL_OWNER_UID

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Mike Vault.")
    }

    private fun <T> safeSnapshotFlow(
        path: String,
        flowProvider: () -> Flow<T>
    ): Flow<T> = flow {
        val uid = auth.currentUser?.uid
        emitAll(
            flowProvider().catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val toLog = firestoreError ?: (error as? Exception)
                if (toLog != null && uid != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(toLog, OperationType.LIST, path)
                }
                throw error
            }
        )
    }

    suspend fun ensureUserProfile(): Result<UserProfile> {
        if (useLocal()) {
            return localStore!!.ensureUserProfile(LocalVaultRepository.LOCAL_OWNER_UID)
        }
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Not authenticated"))
        val docRef = db.collection("users").document(user.uid)
        return try {
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (existing != null) return Result.success(existing)
            }
            val isAdminBootstrapped = user.email.equals("hejae111@gmail.com", ignoreCase = true)
            val newProfile = UserProfile(
                userId = user.uid,
                displayName = user.displayName ?: "Vault Explorer",
                email = user.email,
                photoUrl = user.photoUrl?.toString(),
                role = if (isAdminBootstrapped) "admin" else "user",
                isBanned = false,
                consentAccepted = false,
            )
            docRef.set(newProfile.toCreateMap()).await()
            val created = docRef.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: newProfile.copy(id = user.uid)
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeCurrentUserProfile(uid: String): Flow<UserProfile?> =
        if (useLocal()) {
            localStore!!.observeCurrentUserProfile(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid") {
                db.collection("users").document(uid)
                    .snapshots()
                    .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            }
        }

    suspend fun updateUserSettings(updates: Map<String, Any>): Result<Unit> {
        if (useLocal()) {
            return localStore!!.updateUserSettings(LocalVaultRepository.LOCAL_OWNER_UID, updates)
        }
        val uid = requireUserId()
        val docRef = db.collection("users").document(uid)
        return try {
            val payload = updates.toMutableMap().apply {
                this["updatedAt"] = FieldValue.serverTimestamp()
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeApprovedApps(): Flow<List<StoreApp>> =
        if (useLocal()) {
            localStore!!.observeApprovedApps()
        } else {
            safeSnapshotFlow("apps") {
                db.collection("apps")
                    .whereEqualTo("status", AppStatus.APPROVED)
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(StoreApp::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeDeveloperApps(developerId: String): Flow<List<StoreApp>> =
        if (useLocal()) {
            localStore!!.observeDeveloperApps(localUidOr(developerId))
        } else {
            safeSnapshotFlow("apps") {
                db.collection("apps")
                    .whereEqualTo("developerId", developerId)
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(StoreApp::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeAllAppsForAdmin(): Flow<List<StoreApp>> =
        if (useLocal()) {
            localStore!!.observeAllAppsForAdmin()
        } else {
            safeSnapshotFlow("apps") {
                db.collection("apps")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(StoreApp::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeAppById(appId: String): Flow<StoreApp?> =
        if (useLocal()) {
            localStore!!.observeAppById(appId)
        } else {
            safeSnapshotFlow("apps/$appId") {
                db.collection("apps").document(appId)
                    .snapshots()
                    .map { it.toObject(StoreApp::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            }
        }

    fun observeAppVersions(appId: String, includeUnapproved: Boolean): Flow<List<AppVersion>> =
        if (useLocal()) {
            localStore!!.observeAppVersions(appId, includeUnapproved)
        } else {
            safeSnapshotFlow("apps/$appId/versions") {
                val baseQuery: Query = db.collection("apps").document(appId).collection("versions")
                val query = if (includeUnapproved) baseQuery else baseQuery.whereEqualTo("status", AppStatus.APPROVED)
                query.snapshots().map { snap ->
                    snap.toObjects(AppVersion::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.versionCode }
                }
            }
        }

    fun observeAppReviews(appId: String): Flow<List<AppReview>> =
        if (useLocal()) {
            localStore!!.observeAppReviews(appId)
        } else {
            safeSnapshotFlow("apps/$appId/reviews") {
                db.collection("apps").document(appId).collection("reviews")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(AppReview::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeWishlist(uid: String): Flow<List<WishlistItem>> =
        if (useLocal()) {
            localStore!!.observeWishlist(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid/wishlist") {
                db.collection("users").document(uid).collection("wishlist")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(WishlistItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeDownloadHistory(uid: String): Flow<List<DownloadRecord>> =
        if (useLocal()) {
            localStore!!.observeDownloadHistory(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid/downloads") {
                db.collection("users").document(uid).collection("downloads")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(DownloadRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeNotifications(uid: String): Flow<List<StoreNotification>> =
        if (useLocal()) {
            localStore!!.observeNotifications(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid/notifications") {
                db.collection("users").document(uid).collection("notifications")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(StoreNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeDeveloperTokens(uid: String): Flow<List<DeveloperToken>> =
        if (useLocal()) {
            localStore!!.observeDeveloperTokens(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid/developer_tokens") {
                db.collection("users").document(uid).collection("developer_tokens")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(DeveloperToken::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    fun observeConnectedAccounts(uid: String): Flow<List<ConnectedAccount>> =
        if (useLocal()) {
            localStore!!.observeConnectedAccounts(localUidOr(uid))
        } else {
            safeSnapshotFlow("users/$uid/connected_accounts") {
                db.collection("users").document(uid).collection("connected_accounts")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(ConnectedAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                    }
            }
        }

    fun observeReportsForAdmin(): Flow<List<AbuseReport>> =
        if (useLocal()) {
            localStore!!.observeReportsForAdmin()
        } else {
            safeSnapshotFlow("reports") {
                db.collection("reports")
                    .snapshots()
                    .map { snap ->
                        snap.toObjects(AbuseReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
            }
        }

    suspend fun toggleWishlist(app: StoreApp, currentlySaved: Boolean): Result<Unit> {
        if (useLocal()) {
            return localStore!!.toggleWishlist(LocalVaultRepository.LOCAL_OWNER_UID, app, currentlySaved)
        }
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("wishlist").document(app.id)
        return try {
            if (currentlySaved) {
                ref.delete().await()
            } else {
                val item = WishlistItem(
                    appId = app.id,
                    appName = app.name,
                    iconUrl = app.iconUrl,
                    appType = app.appType,
                )
                ref.set(item.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun recordVerifiedDownload(app: StoreApp, verifiedSha256: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.recordVerifiedDownload(LocalVaultRepository.LOCAL_OWNER_UID, app, verifiedSha256)
        }
        val uid = requireUserId()
        val recordRef = db.collection("users").document(uid).collection("downloads").document()
        val appRef = db.collection("apps").document(app.id)
        return try {
            val batch = db.batch()
            val record = DownloadRecord(
                appId = app.id,
                appName = app.name,
                packageName = app.packageName,
                versionName = app.versionName,
                versionCode = app.versionCode,
                verifiedSha256 = verifiedSha256,
                category = app.category,
            )
            batch.set(recordRef, record.toCreateMap())
            batch.update(
                appRef,
                mapOf(
                    "downloadCount" to FieldValue.increment(1L),
                    "recentDownloadCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, recordRef.path)
            Result.failure(e)
        }
    }

    suspend fun submitReview(
        app: StoreApp,
        rating: Long,
        comment: String,
        existingReview: AppReview?,
    ): Result<Unit> {
        if (useLocal()) {
            return localStore!!.submitReview(LocalVaultRepository.LOCAL_OWNER_UID, app, rating, comment, existingReview)
        }
        val uid = requireUserId()
        val userName = auth.currentUser?.displayName ?: "Vault User"
        val reviewsRef = db.collection("apps").document(app.id).collection("reviews")
        val targetRef = if (existingReview != null) reviewsRef.document(existingReview.id) else reviewsRef.document(uid)
        val appRef = db.collection("apps").document(app.id)

        return try {
            if (existingReview != null) {
                targetRef.update(
                    mapOf(
                        "rating" to rating.coerceIn(1L, 5L),
                        "comment" to comment.take(1500),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                val review = AppReview(
                    appId = app.id,
                    userId = uid,
                    userName = userName,
                    rating = rating,
                    comment = comment,
                )
                targetRef.set(review.toCreateMap()).await()
            }
            recomputeAppRating(appRef, reviewsRef)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, targetRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteReview(appId: String, reviewId: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.deleteReview(appId, reviewId)
        }
        requireUserId()
        val reviewsRef = db.collection("apps").document(appId).collection("reviews")
        val targetRef = reviewsRef.document(reviewId)
        val appRef = db.collection("apps").document(appId)
        return try {
            targetRef.delete().await()
            recomputeAppRating(appRef, reviewsRef)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, targetRef.path)
            Result.failure(e)
        }
    }

    suspend fun replyToReview(appId: String, reviewId: String, reply: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.replyToReview(reviewId, reply)
        }
        requireUserId()
        val targetRef = db.collection("apps").document(appId).collection("reviews").document(reviewId)
        return try {
            targetRef.update(
                mapOf(
                    "developerReply" to reply.take(1500),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetRef.path)
            Result.failure(e)
        }
    }

    suspend fun markReviewHelpful(appId: String, reviewId: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.markReviewHelpful(reviewId)
        }
        requireUserId()
        val targetRef = db.collection("apps").document(appId).collection("reviews").document(reviewId)
        return try {
            targetRef.update(
                mapOf(
                    "helpfulCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, targetRef.path)
            Result.failure(e)
        }
    }

    private suspend fun recomputeAppRating(
        appRef: com.google.firebase.firestore.DocumentReference,
        reviewsRef: com.google.firebase.firestore.CollectionReference,
    ) {
        val snap = reviewsRef.get().await()
        val reviews = snap.toObjects(AppReview::class.java)
        val count = reviews.size.toLong()
        val avg = if (count > 0) reviews.sumOf { it.rating }.toDouble() / count else 0.0
        appRef.update(
            mapOf(
                "averageRating" to avg,
                "ratingCount" to count,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun submitReport(appId: String, appName: String, reason: String, details: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.submitReport(LocalVaultRepository.LOCAL_OWNER_UID, appId, appName, reason, details)
        }
        val uid = requireUserId()
        val ref = db.collection("reports").document()
        return try {
            val report = AbuseReport(
                appId = appId,
                appName = appName,
                reporterId = uid,
                reason = reason,
                details = details,
            )
            ref.set(report.toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    // Returns the raw token ONCE for display while storing ONLY its SHA-256 hash
    suspend fun createDeveloperToken(label: String, githubRepo: String): Result<String> {
        if (useLocal()) {
            return localStore!!.createDeveloperToken(LocalVaultRepository.LOCAL_OWNER_UID, label, githubRepo)
        }
        val uid = requireUserId()
        val rawToken = "mv_live_" + UUID.randomUUID().toString().replace("-", "")
        val hash = ApkInspectorAndInstaller.sha256Hex(rawToken)
        val prefix = rawToken.take(14)
        val ref = db.collection("users").document(uid).collection("developer_tokens").document()
        return try {
            val token = DeveloperToken(
                label = label.ifBlank { "AI Studio Publishing Key" },
                tokenHash = hash,
                tokenPrefix = prefix,
                revoked = false,
                githubRepo = githubRepo.trim(),
            )
            ref.set(token.toCreateMap()).await()
            Result.success(rawToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun revokeDeveloperToken(tokenId: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.revokeDeveloperToken(LocalVaultRepository.LOCAL_OWNER_UID, tokenId)
        }
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("developer_tokens").document(tokenId)
        return try {
            ref.update(
                mapOf(
                    "revoked" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun linkGithubRepoToToken(tokenId: String, githubRepo: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.linkGithubRepoToToken(LocalVaultRepository.LOCAL_OWNER_UID, tokenId, githubRepo)
        }
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("developer_tokens").document(tokenId)
        return try {
            ref.update(
                mapOf(
                    "githubRepo" to githubRepo.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun addConnectedAccount(
        label: String,
        googleEmail: String,
        githubRepo: String = "",
        generateWebhookSecret: Boolean = true,
    ): Result<Pair<ConnectedAccount, String?>> {
        if (useLocal()) {
            return localStore!!.addConnectedAccount(
                uid = LocalVaultRepository.LOCAL_OWNER_UID,
                label = label,
                googleEmail = googleEmail,
                githubRepo = githubRepo,
                generateWebhookSecret = generateWebhookSecret,
            )
        }
        val uid = requireUserId()
        val cleanedLabel = label.trim()
        val cleanedEmail = googleEmail.trim()
        if (cleanedLabel.isBlank()) {
            return Result.failure(IllegalArgumentException("Account label cannot be blank."))
        }
        if (!cleanedEmail.contains("@") || cleanedEmail.length < 3) {
            return Result.failure(IllegalArgumentException("Enter a valid Google email address."))
        }
        val normalizedRepo = StudioImporter.parseGitHubRepoSlug(githubRepo) ?: githubRepo.trim()
        val rawSecret = if (generateWebhookSecret) "mv_whsec_" + UUID.randomUUID().toString().replace("-", "") else null
        val secretHash = rawSecret?.let { ApkInspectorAndInstaller.sha256Hex(it) }.orEmpty()
        val secretPrefix = rawSecret?.take(15).orEmpty()

        val ref = db.collection("users").document(uid).collection("connected_accounts").document()
        return try {
            val account = ConnectedAccount(
                id = ref.id,
                userId = uid,
                label = cleanedLabel,
                googleEmail = cleanedEmail,
                githubRepo = normalizedRepo,
                githubUsername = normalizedRepo.substringBefore("/", ""),
                webhookSecretHash = secretHash,
                webhookSecretPrefix = secretPrefix,
                status = if (normalizedRepo.isNotBlank()) "GitHub Linked" else "Connected",
            )
            ref.set(account.toCreateMap()).await()
            Result.success(account to rawSecret)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun renameConnectedAccount(accountId: String, newLabel: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.renameConnectedAccount(LocalVaultRepository.LOCAL_OWNER_UID, accountId, newLabel)
        }
        val uid = requireUserId()
        val cleaned = newLabel.trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Account label cannot be blank."))
        }
        val ref = db.collection("users").document(uid).collection("connected_accounts").document(accountId)
        return try {
            ref.update(
                mapOf(
                    "label" to cleaned.take(80),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun linkGitHubToConnectedAccount(accountId: String, rawRepo: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.linkGitHubToConnectedAccount(LocalVaultRepository.LOCAL_OWNER_UID, accountId, rawRepo)
        }
        val uid = requireUserId()
        val normalized = StudioImporter.parseGitHubRepoSlug(rawRepo) ?: rawRepo.trim()
        val ref = db.collection("users").document(uid).collection("connected_accounts").document(accountId)
        return try {
            ref.update(
                mapOf(
                    "githubRepo" to normalized.take(300),
                    "githubUsername" to normalized.substringBefore("/", "").take(100),
                    "status" to if (normalized.isNotBlank()) "GitHub Linked" else "Connected",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun removeConnectedAccount(accountId: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.removeConnectedAccount(LocalVaultRepository.LOCAL_OWNER_UID, accountId)
        }
        val uid = requireUserId()
        // Note: Intentionally removes ONLY the connected account record; published /apps remain intact.
        val ref = db.collection("users").document(uid).collection("connected_accounts").document(accountId)
        return try {
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun recordAdminPendingNotice(app: StoreApp): Result<Unit> {
        if (useLocal()) {
            return localStore!!.recordAdminPendingNotice(LocalVaultRepository.LOCAL_OWNER_UID, app)
        }
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("notifications").document("pending_${app.id}_v${app.versionCode}")
        return try {
            val sender = app.sourceAccountLabel.ifBlank { app.developerName.ifBlank { "AI Studio" } }
            ref.set(
                StoreNotification(
                    title = "Approval Waiting: ${app.name}",
                    body = "v${app.versionName} sent from $sender is waiting in the Admin queue.",
                    type = "admin_notice",
                    appId = app.id,
                    isRead = false,
                ).toCreateMap()
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitAppOrVersion(
        draftApp: StoreApp,
        existingAppId: String?,
        forcePending: Boolean = true,
    ): Result<String> {
        if (useLocal()) {
            return localStore!!.submitAppOrVersion(
                uid = LocalVaultRepository.LOCAL_OWNER_UID,
                draftApp = draftApp,
                existingAppId = existingAppId,
                forcePending = forcePending,
            )
        }
        val uid = requireUserId()
        val devName = auth.currentUser?.displayName ?: draftApp.developerName.ifBlank { "AI Studio Dev" }
        val appId = existingAppId ?: db.collection("apps").document().id
        val appRef = db.collection("apps").document(appId)
        val versionRef = appRef.collection("versions").document()

        return try {
            val existingSnap = if (existingAppId != null) appRef.get().await() else null
            val existing = existingSnap?.toObject(StoreApp::class.java)
            if (existing != null && draftApp.versionCode <= existing.versionCode) {
                return Result.failure(
                    IllegalArgumentException("Version code (${draftApp.versionCode}) must be higher than current version (${existing.versionCode}).")
                )
            }

            val finalStatus = if (forcePending) AppStatus.PENDING else draftApp.status
            val toWrite = draftApp.copy(
                id = appId,
                developerId = existing?.developerId ?: uid,
                developerName = devName,
                status = finalStatus,
                isFeatured = if (forcePending) false else draftApp.isFeatured,
            )

            if (existing != null) {
                appRef.update(toWrite.toDeveloperUpdateMap()).await()
            } else {
                appRef.set(toWrite.toWriteMap(isNew = true)).await()
            }
            val version = AppVersion(
                appId = appId,
                developerId = uid,
                versionName = toWrite.versionName,
                versionCode = toWrite.versionCode,
                sha256Hash = toWrite.sha256Hash,
                apkUrl = toWrite.apkUrl,
                webUrl = toWrite.webUrl,
                sizeBytes = toWrite.sizeBytes,
                whatsNew = toWrite.whatsNew,
                permissions = toWrite.permissions,
                status = finalStatus,
            )
            versionRef.set(version.toCreateMap()).await()
            Result.success(appId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, appRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminSetAppStatus(appId: String, newStatus: String, featured: Boolean? = null): Result<Unit> {
        if (useLocal()) {
            return localStore!!.adminSetAppStatus(LocalVaultRepository.LOCAL_OWNER_UID, appId, newStatus, featured)
        }
        val uid = requireUserId()
        val appRef = db.collection("apps").document(appId)
        return try {
            val appSnap = appRef.get().await()
            val app = appSnap.toObject(StoreApp::class.java)
                ?: return Result.failure(IllegalStateException("App not found"))
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (featured != null) updates["isFeatured"] = featured

            val batch = db.batch()
            batch.update(appRef, updates)

            // Sync latest pending version to approved/rejected if approving/rejecting
            val versionsSnap = appRef.collection("versions")
                .whereEqualTo("versionCode", app.versionCode)
                .get()
                .await()
            for (doc in versionsSnap.documents) {
                if (newStatus == AppStatus.APPROVED || newStatus == AppStatus.REJECTED) {
                    batch.update(
                        doc.reference,
                        mapOf("status" to newStatus, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }

            // Send notification to developer/user on approval
            if (newStatus == AppStatus.APPROVED) {
                val notifRef = db.collection("users").document(app.developerId).collection("notifications").document()
                batch.set(
                    notifRef,
                    StoreNotification(
                        title = "${app.name} Approved",
                        body = "Version ${app.versionName} is now live in Mike Vault.",
                        type = if (app.versionCode > 1L) "app_update" else "new_app",
                        appId = appId,
                        isRead = false,
                    ).toCreateMap()
                )
                if (app.developerId != uid) {
                    val selfNotif = db.collection("users").document(uid).collection("notifications").document()
                    batch.set(
                        selfNotif,
                        StoreNotification(
                            title = "Catalog Updated: ${app.name}",
                            body = "Approved v${app.versionName} for Mike Vault.",
                            type = "admin_notice",
                            appId = appId,
                            isRead = false,
                        ).toCreateMap()
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, appRef.path)
            Result.failure(e)
        }
    }

    suspend fun adminBanDeveloper(userId: String, banned: Boolean): Result<Unit> {
        if (useLocal()) {
            return localStore!!.adminBanDeveloper(userId, banned)
        }
        requireUserId()
        val ref = db.collection("users").document(userId)
        return try {
            ref.update(
                mapOf(
                    "isBanned" to banned,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun adminResolveReport(reportId: String, newStatus: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.adminResolveReport(reportId, newStatus)
        }
        requireUserId()
        val ref = db.collection("reports").document(reportId)
        return try {
            ref.update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        if (useLocal()) {
            return localStore!!.markNotificationRead(LocalVaultRepository.LOCAL_OWNER_UID, notificationId)
        }
        val uid = requireUserId()
        val ref = db.collection("users").document(uid).collection("notifications").document(notificationId)
        return try {
            ref.update("isRead", true).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun checkAndConsumeAiPlayLimit(app: StoreApp): Result<Boolean> {
        if (!app.usesAi || app.aiPlayLimitPerUser <= 0L) return Result.success(true)
        if (useLocal()) {
            return localStore!!.checkAndConsumeAiPlayLimit(LocalVaultRepository.LOCAL_OWNER_UID, app)
        }
        val uid = requireUserId()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val ref = db.collection("users").document(uid).collection("ai_play_usage").document(app.id)
        return try {
            val snap = ref.get().await()
            val current = snap.toObject(AiPlayUsage::class.java)
            val countToday = if (current != null && current.lastPlayedDay == today) current.playCountToday else 0L
            if (countToday >= app.aiPlayLimitPerUser) {
                return Result.success(false)
            }
            val updated = AiPlayUsage(
                appId = app.id,
                playCountToday = countToday + 1L,
                lastPlayedDay = today,
            )
            ref.set(updated.toWriteMap()).await()
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }
}
