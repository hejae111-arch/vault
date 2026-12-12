package com.example.util

import com.example.data.model.AppType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class StudioImporterTest {

    @Test
    fun detectLinkType_recognizesCloudRunAndGitHubRepos() {
        assertEquals(
            DetectedSourceType.WEB_CLOUD_RUN,
            StudioImporter.detectLinkType("https://my-puzzle-123.europe-west1.run.app")
        )
        assertEquals(
            DetectedSourceType.GITHUB_REPO,
            StudioImporter.detectLinkType("https://github.com/mike/neon-runner")
        )
        assertEquals(
            DetectedSourceType.GITHUB_REPO,
            StudioImporter.detectLinkType("mike/neon-runner")
        )
        assertEquals(
            DetectedSourceType.DIRECT_APK_URL,
            StudioImporter.detectLinkType("https://cdn.example.com/builds/space-runner-v2.apk")
        )
        assertEquals(
            DetectedSourceType.DIRECT_APK_URL,
            StudioImporter.detectLinkType("https://github.com/mike/neon-runner/releases/download/v1.0/app-release.apk")
        )
        assertEquals(
            DetectedSourceType.UNKNOWN,
            StudioImporter.detectLinkType("http://insecure.example.com")
        )
    }

    @Test
    fun parseHtmlMetadata_extractsTitleDescriptionIconAndEmbeddable() {
        val html = """
            <html>
              <head>
                <title>Cyber Puzzle Arena</title>
                <meta name="description" content="Solve glowing Gemini AI circuit puzzles in real time." />
                <link rel="icon" href="/icons/game.png" />
              </head>
              <body><p>Welcome</p></body>
            </html>
        """.trimIndent()

        val draft = StudioImporter.parseHtmlMetadata(
            baseUrl = "https://cyber-puzzle.run.app",
            html = html,
            embeddable = true,
            httpStatus = 200,
        )

        assertEquals(AppType.WEB_GAME_URL, draft.appType)
        assertEquals("Cyber Puzzle Arena", draft.name)
        assertTrue(draft.description.contains("Gemini AI circuit puzzles"))
        assertEquals("Puzzle", draft.category)
        assertEquals("https://cyber-puzzle.run.app/icons/game.png", draft.iconUrl)
        assertTrue(draft.embeddable)
        assertTrue(draft.usesAi)
    }

    @Test
    fun parseGitHubJsonMetadata_extractsRepoNameReadmeAndApkRelease() {
        val repoJson = """
            {
              "name": "neon-drift-android",
              "description": "Fast retro arcade racer built in Google AI Studio",
              "owner": { "avatar_url": "https://avatars.githubusercontent.com/u/1?v=4" },
              "topics": ["racing", "android", "gemini"]
            }
        """.trimIndent()
        val releaseJson = """
            {
              "tag_name": "v1.2.0",
              "body": "Added drift turbo and controller support",
              "assets": [
                {
                  "name": "neon-drift-release.apk",
                  "browser_download_url": "https://github.com/mike/neon-drift-android/releases/download/v1.2.0/neon-drift-release.apk",
                  "size": 4500000
                }
              ]
            }
        """.trimIndent()

        val draft = StudioImporter.parseGitHubJsonMetadata(
            repoSlug = "mike/neon-drift-android",
            repoJsonStr = repoJson,
            readmeText = "# Neon Drift\nRace across cyber tracks.",
            releaseJsonStr = releaseJson,
        )

        assertEquals(AppType.ANDROID_GAME_APK, draft.appType)
        assertEquals("Neon Drift Android", draft.name)
        assertEquals("Racing", draft.category)
        assertEquals("1.2.0", draft.versionName)
        assertEquals(10200L, draft.versionCode)
        assertEquals("Added drift turbo and controller support", draft.whatsNew)
        assertFalse(draft.apkUrl.isBlank())
        assertTrue(draft.usesAi)
    }

    @Test
    fun parseGitHubJsonMetadata_withoutApk_fallsBackToHttpsHomepageIfPresent() {
        val repoJson = """
            {
              "name": "jarvis-app",
              "description": "JARVIS web assistant",
              "homepage": "https://jarvis-app-123.europe-west1.run.app",
              "owner": { "avatar_url": "https://avatars.githubusercontent.com/u/1?v=4" }
            }
        """.trimIndent()

        val draft = StudioImporter.parseGitHubJsonMetadata(
            repoSlug = "hejae13-sudo/jarvis-app",
            repoJsonStr = repoJson,
            readmeText = "# Jarvis App",
            releaseJsonStr = null,
        )

        assertEquals(AppType.WEB_GAME_URL, draft.appType)
        assertEquals("https://jarvis-app-123.europe-west1.run.app", draft.webUrl)
        assertEquals("", draft.apkUrl)
        assertTrue(draft.embeddable)
    }

    @Test
    fun isAuthenticatedAiStudioDevUrl_flagsOnlyPrivateDevHosts() {
        assertTrue(StudioImporter.isAuthenticatedAiStudioDevUrl("https://ais-dev-abc123-456.us-west1.run.app"))
        assertFalse(StudioImporter.isAuthenticatedAiStudioDevUrl("https://ais-pre-abc123-456.us-west1.run.app"))
        assertFalse(StudioImporter.isAuthenticatedAiStudioDevUrl("https://my-game-456.run.app"))
        assertFalse(StudioImporter.isAuthenticatedAiStudioDevUrl("not-a-url"))
    }

    @Test
    fun extractLocalHtmlInfo_usesTitleMetaOrFileNameFallback() {
        val withTitle = """
            <!doctype html>
            <html>
              <head>
                <title>Orbit Drift 3000</title>
                <meta name="description" content="Arcade racing powered by Gemini AI bots." />
              </head>
              <body><canvas></canvas></body>
            </html>
        """.trimIndent()
        val parsed = StudioImporter.extractLocalHtmlInfo(withTitle, "index.html")
        assertEquals("Orbit Drift 3000", parsed.title)
        assertEquals("Racing", parsed.category)
        assertTrue(parsed.usesAi)
        assertTrue(parsed.packageName.startsWith("com.mikevault.local."))

        val fallback = StudioImporter.extractLocalHtmlInfo("<canvas id='c'></canvas>", "pixel_knight_standalone.html")
        assertEquals("Pixel Knight", fallback.title)
        assertFalse(fallback.usesAi)
    }

    @Test
    fun extractNormalizedLink_stripsSurroundingShareText() {
        val shared = "Check out my new game draft: https://ais-pre-xyz789-123.us-west1.run.app/play?v=1 — let me know what you think!"
        assertEquals(
            "https://ais-pre-xyz789-123.us-west1.run.app/play?v=1",
            StudioImporter.extractNormalizedLink(shared),
        )
        assertEquals(
            "https://aistudio.google.com/apps/drive/abc123",
            StudioImporter.extractNormalizedLink("(https://aistudio.google.com/apps/drive/abc123)."),
        )
        assertEquals(
            "mike/space-shooter",
            StudioImporter.extractNormalizedLink("  mike/space-shooter  "),
        )
    }

    @Test
    fun classifyAiStudioLink_distinguishesDevSharedEditorAndStandardUrls() {
        assertEquals(
            AiStudioLinkKind.DEV_PREVIEW,
            StudioImporter.classifyAiStudioLink("https://ais-dev-abc123-456.us-west1.run.app"),
        )
        assertEquals(
            AiStudioLinkKind.SHARED_PREVIEW,
            StudioImporter.classifyAiStudioLink("https://ais-pre-abc123-456.us-west1.run.app"),
        )
        assertEquals(
            AiStudioLinkKind.SHARED_PREVIEW,
            StudioImporter.classifyAiStudioLink("https://preview123.scf.usercontent.goog"),
        )
        assertEquals(
            AiStudioLinkKind.STUDIO_EDITOR,
            StudioImporter.classifyAiStudioLink("https://aistudio.google.com/apps/drive/1AbCdEf"),
        )
        assertEquals(
            AiStudioLinkKind.NONE,
            StudioImporter.classifyAiStudioLink("https://my-public-game.example.com"),
        )
        assertTrue(StudioImporter.isAiStudioPreviewUrl("https://ais-pre-abc123-456.us-west1.run.app"))
        assertFalse(StudioImporter.isAiStudioPreviewUrl("https://my-public-game.example.com"))
    }

    @Test
    fun buildUnpublishedAiStudioDraft_returnsEditableWebGameDraftWithoutFailing() {
        val url = "https://ais-dev-demo-999.us-west1.run.app"
        val draft = StudioImporter.buildUnpublishedAiStudioDraft(url, AiStudioLinkKind.DEV_PREVIEW)
        assertEquals(AppType.WEB_GAME_URL, draft.appType)
        assertEquals(url, draft.webUrl)
        assertEquals(url, draft.sourceLink)
        assertTrue(draft.name.isNotBlank())
        assertTrue(draft.statusNote.isNotBlank())
        assertTrue(draft.usesAi)
        assertTrue(draft.needsInternet)
    }
}

