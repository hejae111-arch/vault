package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.model.AiListingDraft
import com.example.data.model.AiRecommendationItem
import com.example.data.model.StoreApp
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "VaultAiRepo"
private const val PRIMARY_TEXT_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_TEXT_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_IMAGE_MODEL = "gemini-nano-banana-2.1"
private const val FALLBACK_IMAGE_MODEL = "gemini-3.1-flash-lite-image"

private const val PRIMARY_TEXT_TIMEOUT_MS = 25_000L
private const val FALLBACK_TEXT_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class VoiceSearchResult(
    val matchedAppIds: List<String>,
    val spokenReply: String,
)

enum class AiArtworkStyle(val label: String, val directive: String) {
    AUTO(
        label = "AI Auto-Pick",
        directive = "Automatically pick the strongest studio visual style matching the game's genre and description",
    ),
    ARCADE_3D(
        label = "3D Arcade",
        directive = "Stylized glossy 3D game render, bold silhouette, vibrant studio rim lighting, clean centered focal object",
    ),
    NEON_HUD(
        label = "Neon Cyber",
        directive = "Dark obsidian futuristic HUD emblem, crisp luminous cyan and electric amber energy accents, sleek geometry",
    ),
    MINIMAL_LOGO(
        label = "Vector Logo",
        directive = "Modern flat-vector esports/indie game brand logo, bold minimalist symbol, crisp contrast, clean edges",
    ),
    PIXEL_RETRO(
        label = "Pixel Art",
        directive = "High-craft crisp modern 16-bit/32-bit indie pixel art emblem, bold dark pixel outlines, rich palette",
    ),
    FANTASY_CREST(
        label = "Fantasy Crest",
        directive = "Hand-painted stylized adventure crest and emblem, metallic bevels, heroic lighting, rich color depth",
    ),
}

enum class AiAssetKind(val label: String) {
    APP_ICON("App Icon"),
    GAME_LOGO("Logo Mark"),
    STORE_BANNER("Feature Banner"),
}

data class AiArtConcept(
    val id: String,
    val title: String,
    val kind: AiAssetKind,
    val artDirection: String,
    val imagePrompt: String,
    val colorPaletteHint: String,
)

data class AiArtBriefResult(
    val recommendedStyleLabel: String,
    val rationale: String,
    val concepts: List<AiArtConcept>,
)

data class GeneratedAiAsset(
    val id: String,
    val kind: AiAssetKind,
    val style: AiArtworkStyle,
    val title: String,
    val promptUsed: String,
    val bitmap: Bitmap,
    val dataUrl: String,
)

class VaultAiRepository {
    private val safetySchema = Schema.obj(
        properties = mapOf(
            "riskLabel" to Schema.enumeration(
                values = listOf("Low Risk", "Review Recommended", "High Risk"),
                description = "Advisory risk label for the admin reviewer"
            ),
            "summary" to Schema.string(description = "Concise 1-2 sentence safety assessment"),
        )
    )

    private val listingDraftSchema = Schema.obj(
        properties = mapOf(
            "tagline" to Schema.string(description = "Punchy 1-line tagline under 80 chars"),
            "description" to Schema.string(description = "Polished store description in 2-3 short paragraphs"),
            "suggestedCategory" to Schema.enumeration(
                values = listOf("AI Tools", "Productivity", "Utilities", "Action", "Puzzle", "Racing", "Strategy", "Simulation", "Arcade"),
                description = "Best matching category or game genre"
            ),
        )
    )

    private val recommendationsSchema = Schema.obj(
        properties = mapOf(
            "recommendations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "appId" to Schema.string(),
                        "reason" to Schema.string(description = "Short 1-sentence reason why this matches the user"),
                    )
                ),
                description = "Up to 4 recommended app IDs from the provided catalog"
            )
        )
    )

    private val voiceSearchSchema = Schema.obj(
        properties = mapOf(
            "matchedAppIds" to Schema.array(
                items = Schema.string(),
                description = "IDs of matching apps from the provided catalog"
            ),
            "spokenReply" to Schema.string(
                description = "Short JARVIS-style spoken reply in the same language as the user query"
            )
        )
    )

    private val artBriefSchema = Schema.obj(
        properties = mapOf(
            "recommendedStyleLabel" to Schema.string(
                description = "Concise visual direction name (e.g. Neon Cyber Arcade or Painted Fantasy Crest)"
            ),
            "rationale" to Schema.string(
                description = "1 concise sentence explaining why this visual direction suits the game description"
            ),
            "concepts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short 2-4 word concept title"),
                        "assetType" to Schema.enumeration(
                            values = listOf("app_icon", "game_logo", "store_banner"),
                            description = "Which store visual asset this concept represents"
                        ),
                        "artDirection" to Schema.string(description = "1-line visual direction summary"),
                        "imagePrompt" to Schema.string(
                            description = "Detailed, clean visual prompt for an image model describing subject, composition, lighting, colors, and zero text clutter"
                        ),
                        "colorPaletteHint" to Schema.string(description = "2-3 key colors e.g. Cyan, Obsidian, Amber"),
                    )
                ),
                description = "Exactly 3 tailored visual concepts: 1 app_icon, 1 game_logo, and 1 store_banner"
            )
        )
    )

    private fun structuredTextConfig(schema: Schema, level: ThinkingLevel, maxTokens: Int = 4096) =
        generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }

    private val safetyPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = structuredTextConfig(safetySchema, ThinkingLevel.LOW),
        )
    }
    private val safetyFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = structuredTextConfig(safetySchema, ThinkingLevel.MINIMAL),
        )
    }

    private val draftPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = structuredTextConfig(listingDraftSchema, ThinkingLevel.LOW),
        )
    }
    private val draftFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = structuredTextConfig(listingDraftSchema, ThinkingLevel.MINIMAL),
        )
    }

    private val recommendPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = structuredTextConfig(recommendationsSchema, ThinkingLevel.LOW),
        )
    }
    private val recommendFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = structuredTextConfig(recommendationsSchema, ThinkingLevel.MINIMAL),
        )
    }

    private val voicePrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = structuredTextConfig(voiceSearchSchema, ThinkingLevel.LOW),
        )
    }
    private val voiceFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = structuredTextConfig(voiceSearchSchema, ThinkingLevel.MINIMAL),
        )
    }

    private val artBriefPrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_TEXT_MODEL,
            generationConfig = structuredTextConfig(artBriefSchema, ThinkingLevel.LOW),
        )
    }
    private val artBriefFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_TEXT_MODEL,
            generationConfig = structuredTextConfig(artBriefSchema, ThinkingLevel.MINIMAL),
        )
    }

    private val squareImagePrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }
    private val squareImageFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private val bannerImagePrimary by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.LANDSCAPE_16x9)
                    .build()
            }
        )
    }
    private val bannerImageFallback by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_IMAGE_MODEL,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.LANDSCAPE_16x9)
                    .build()
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String,
    ): String {
        suspend fun collectStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        return try {
            withTimeout(PRIMARY_TEXT_TIMEOUT_MS) { collectStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary text model timed out after ${PRIMARY_TEXT_TIMEOUT_MS}ms; failing over", e)
            withTimeout(FALLBACK_TEXT_TIMEOUT_MS) { collectStream(fallback) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary text model hit transient error; failing over", e)
            withTimeout(FALLBACK_TEXT_TIMEOUT_MS) { collectStream(fallback) }
        }
    }

    suspend fun suggestIconAndLogoConcepts(
        name: String,
        category: String,
        isGame: Boolean,
        description: String,
        preferredStyle: AiArtworkStyle = AiArtworkStyle.AUTO,
    ): Result<AiArtBriefResult> {
        return try {
            val cleanName = name.trim().ifBlank { if (isGame) "Untitled Game" else "Untitled App" }
            val cleanCategory = category.trim().ifBlank { if (isGame) "Arcade" else "AI Tools" }
            val cleanDesc = description.trim().ifBlank { "$cleanName — a $cleanCategory ${if (isGame) "game" else "app"} built in Google AI Studio" }
            val prompt = """
                You are an elite Android app store Art Director designing store icons, logos, and banners for Mike Vault.
                Analyze this submission and pick the highest-impact visual identity and 3 bespoke visual concepts:
                - Title: $cleanName
                - Type: ${if (isGame) "Game" else "App"}
                - Genre/Category: $cleanCategory
                - Preferred Style Directive: ${preferredStyle.label} (${preferredStyle.directive})
                - Game/App Description:
                $cleanDesc

                Rules for the 3 concepts:
                1. First concept MUST have assetType = "app_icon": a square 1:1 Android store icon with ONE iconic centered hero emblem/character/object, clean rounded-square safe framing, high contrast, NO small unreadable text or watermarks.
                2. Second concept MUST have assetType = "game_logo": a crisp studio badge/logo emblem representing the title's theme, bold recognizable silhouette on a clean contrasting backdrop.
                3. Third concept MUST have assetType = "store_banner": a wide 16:9 promotional hero scene showcasing the atmosphere, world, or gameplay action described.
            """.trimIndent()

            val jsonString = streamJsonWithFallback(artBriefPrimary, artBriefFallback, prompt)
            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI art director returned an empty response."))
            }
            val json = JSONObject(jsonString)
            val arr = json.optJSONArray("concepts")
            val concepts = mutableListOf<AiArtConcept>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val kind = when (obj.optString("assetType", "app_icon")) {
                        "game_logo" -> AiAssetKind.GAME_LOGO
                        "store_banner" -> AiAssetKind.STORE_BANNER
                        else -> AiAssetKind.APP_ICON
                    }
                    val imagePrompt = obj.optString("imagePrompt").trim()
                    if (imagePrompt.isNotBlank()) {
                        concepts.add(
                            AiArtConcept(
                                id = "${kind.name.lowercase()}_$i",
                                title = obj.optString("title", kind.label).take(48),
                                kind = kind,
                                artDirection = obj.optString("artDirection", ""),
                                imagePrompt = imagePrompt,
                                colorPaletteHint = obj.optString("colorPaletteHint", ""),
                            )
                        )
                    }
                }
            }
            if (concepts.isEmpty()) {
                return Result.failure(IllegalStateException("AI art director did not produce visual concepts."))
            }
            Result.success(
                AiArtBriefResult(
                    recommendedStyleLabel = json.optString("recommendedStyleLabel", preferredStyle.label),
                    rationale = json.optString("rationale", "Visual direction matched to your description."),
                    concepts = concepts,
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI art direction timed out", e)
            Result.failure(IllegalStateException("AI art direction timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI art direction failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateIconOrLogoImage(
        kind: AiAssetKind,
        style: AiArtworkStyle,
        gameName: String,
        category: String,
        gameDescription: String,
        conceptPrompt: String? = null,
        extraNote: String? = null,
        baseBitmap: Bitmap? = null,
    ): Result<Bitmap> {
        return try {
            val cleanName = gameName.trim().ifBlank { "Arcade Game" }
            val cleanCategory = category.trim().ifBlank { "Arcade" }
            val cleanDesc = gameDescription.trim().ifBlank { "$cleanName ($cleanCategory)" }
            val customAddOn = extraNote?.trim()?.takeIf { it.isNotBlank() }?.let { "\nAdditional visual note: $it" }.orEmpty()

            val finalPrompt = if (baseBitmap != null) {
                val tweak = extraNote?.trim()?.takeIf { it.isNotBlank() }
                    ?: "Enhance contrast, polish lighting, and apply a ${style.label} (${style.directive}) finish."
                """
                    Refine this ${kind.label} for the $cleanCategory app/game "$cleanName".
                    Keep it centered, high quality, clean silhouette, no watermarks or tiny text.
                    Requested refinement: $tweak
                """.trimIndent()
            } else {
                val baseConcept = conceptPrompt?.takeIf { it.isNotBlank() }
                    ?: when (kind) {
                        AiAssetKind.APP_ICON ->
                            "High-craft mobile app store square icon featuring a single bold, iconic emblem for \"$cleanName\" ($cleanCategory). Game concept: $cleanDesc. Clean background framing safe for rounded-square cropping, crisp studio lighting, zero text, zero UI chrome."
                        AiAssetKind.GAME_LOGO ->
                            "Polished stylized game emblem and brand logo mark for \"$cleanName\" ($cleanCategory). Game concept: $cleanDesc. Bold symmetrical badge silhouette, striking color contrast, crisp edges, no cluttered micro-text."
                        AiAssetKind.STORE_BANNER ->
                            "Cinematic wide 16:9 key art feature banner illustrating the world and action of \"$cleanName\" ($cleanCategory). Description: $cleanDesc. Dramatic lighting, rich depth, zero UI overlay or watermarks."
                    }
                """
                    $baseConcept
                    Art style: ${style.directive}.
                    Quality bar: award-winning app store featured artwork, crisp detail, clean edges.$customAddOn
                """.trimIndent()
            }

            val primary = if (kind == AiAssetKind.STORE_BANNER) bannerImagePrimary else squareImagePrimary
            val fallback = if (kind == AiAssetKind.STORE_BANNER) bannerImageFallback else squareImageFallback

            suspend fun callModel(model: GenerativeModel): Bitmap? {
                val response = if (baseBitmap != null) {
                    model.generateContent(
                        content {
                            image(baseBitmap)
                            text(finalPrompt)
                        }
                    )
                } else {
                    model.generateContent(finalPrompt)
                }
                return response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }

            val bitmap = try {
                withTimeout(IMAGE_TIMEOUT_MS) { callModel(primary) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary image model timed out; failing over to $FALLBACK_IMAGE_MODEL", e)
                withTimeout(IMAGE_TIMEOUT_MS) { callModel(fallback) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary image model hit transient error; failing over to $FALLBACK_IMAGE_MODEL", e)
                withTimeout(IMAGE_TIMEOUT_MS) { callModel(fallback) }
            }

            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("Gemini image model returned no image."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI image generation timed out", e)
            Result.failure(IllegalStateException("Image generation timed out after 60s. Please try again."))
        } catch (e: QuotaExceededException) {
            Log.e(TAG, "AI image quota exceeded", e)
            Result.failure(IllegalStateException("AI image generation quota/billing limit reached. Ensure Firebase Blaze plan & quota are active."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI image generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun analyzeAppSafety(
        name: String,
        packageName: String,
        appType: String,
        permissions: List<String>,
        description: String,
        webUrl: String,
    ): Result<Pair<String, String>> {
        return try {
            val prompt = """
                You are an Android app store trust & safety reviewer.
                Evaluate this submission for excessive permissions, impersonation, or suspicious patterns.
                App Name: $name
                Package: $packageName
                Type: $appType
                Web URL: $webUrl
                Permissions: ${permissions.joinToString(", ").ifBlank { "None" }}
                Description: $description
            """.trimIndent()

            val jsonString = streamJsonWithFallback(safetyPrimary, safetyFallback, prompt)
            if (jsonString.isBlank()) throw IllegalStateException("Empty AI response")
            val json = JSONObject(jsonString)
            val riskLabel = json.optString("riskLabel", "Review Recommended")
            val summary = json.optString("summary", "Automated scan completed.")
            Result.success(riskLabel to summary)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Safety scan timed out", e)
            Result.failure(IllegalStateException("AI safety scan timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Safety scan failed", e)
            Result.failure(e)
        }
    }

    suspend fun draftAppListing(
        name: String,
        packageName: String,
        appType: String,
        isGame: Boolean,
        permissions: List<String>,
        notes: String,
    ): Result<AiListingDraft> {
        return try {
            val prompt = """
                Draft a compelling app store listing for Mike Vault (a Google AI Studio app store).
                Name: $name
                Package: $packageName
                Type: $appType (isGame=$isGame)
                Permissions: ${permissions.joinToString(", ").ifBlank { "None" }}
                Developer Notes: $notes
            """.trimIndent()

            val jsonString = streamJsonWithFallback(draftPrimary, draftFallback, prompt)
            if (jsonString.isBlank()) throw IllegalStateException("Empty AI response")
            val json = JSONObject(jsonString)
            Result.success(
                AiListingDraft(
                    tagline = json.optString("tagline", ""),
                    description = json.optString("description", ""),
                    suggestedCategory = json.optString("suggestedCategory", if (isGame) "Arcade" else "AI Tools")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("AI listing helper timed out. Please retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Draft listing failed", e)
            Result.failure(e)
        }
    }

    suspend fun recommendApps(
        catalog: List<StoreApp>,
        downloadedCategories: List<String>,
        wishlistedNames: List<String>,
    ): Result<List<AiRecommendationItem>> {
        if (catalog.isEmpty()) return Result.success(emptyList())
        return try {
            val catalogSummary = catalog.take(25).joinToString("\n") {
                "- id=${it.id}, name=${it.name}, category=${it.category}, isGame=${it.isGame}, tagline=${it.tagline}"
            }
            val prompt = """
                Recommend up to 4 apps from this approved catalog for the user.
                User's downloaded categories: ${downloadedCategories.joinToString(", ").ifBlank { "None yet" }}
                User's wishlist: ${wishlistedNames.joinToString(", ").ifBlank { "None yet" }}
                Catalog:
                $catalogSummary
            """.trimIndent()

            val jsonString = streamJsonWithFallback(recommendPrimary, recommendFallback, prompt)
            if (jsonString.isBlank()) throw IllegalStateException("Empty AI response")
            val json = JSONObject(jsonString)
            val arr = json.optJSONArray("recommendations")
            val byId = catalog.associateBy { it.id }
            val items = mutableListOf<AiRecommendationItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("appId")
                    val app = byId[id] ?: continue
                    items.add(
                        AiRecommendationItem(
                            appId = app.id,
                            appName = app.name,
                            reason = obj.optString("reason", "Matches your vault profile")
                        )
                    )
                }
            }
            Result.success(items)
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("AI recommendations timed out."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Recommendations failed", e)
            Result.failure(e)
        }
    }

    suspend fun interpretVoiceQuery(
        spokenQuery: String,
        catalog: List<StoreApp>,
    ): Result<VoiceSearchResult> {
        return try {
            val catalogSummary = catalog.take(30).joinToString("\n") {
                "- id=${it.id}, name=${it.name}, category=${it.category}, type=${it.appType}, isGame=${it.isGame}, desc=${it.tagline}"
            }
            val prompt = """
                You are JARVIS inside the Mike Vault app store.
                The user spoke this request (possibly in any world language): "$spokenQuery"
                Match relevant apps from the catalog below and reply in the SAME language as the user's spoken request in 1 concise, helpful sentence.
                Catalog:
                $catalogSummary
            """.trimIndent()

            val jsonString = streamJsonWithFallback(voicePrimary, voiceFallback, prompt)
            if (jsonString.isBlank()) throw IllegalStateException("Empty AI response")
            val json = JSONObject(jsonString)
            val idsArr = json.optJSONArray("matchedAppIds")
            val ids = mutableListOf<String>()
            if (idsArr != null) {
                for (i in 0 until idsArr.length()) {
                    ids.add(idsArr.getString(i))
                }
            }
            Result.success(
                VoiceSearchResult(
                    matchedAppIds = ids,
                    spokenReply = json.optString("spokenReply", "Scan complete.")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Voice intelligence timed out."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Voice search AI failed", e)
            Result.failure(e)
        }
    }
}
