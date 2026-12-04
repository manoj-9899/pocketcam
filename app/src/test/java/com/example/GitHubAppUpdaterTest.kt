package com.example

import com.example.pocketcam.core.update.GitHubAppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubAppUpdaterTest {

    @Test
    fun versionComparisonDetectsNewerReleasesCorrectly() {
        assertTrue(GitHubAppUpdater.isNewerVersion("1.1.0", "1.0"))
        assertTrue(GitHubAppUpdater.isNewerVersion("v1.0.1", "1.0"))
        assertTrue(GitHubAppUpdater.isNewerVersion("2.0", "1.9.9"))
        assertFalse(GitHubAppUpdater.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(GitHubAppUpdater.isNewerVersion("0.9.5", "1.0"))
    }

    @Test
    fun parseGitHubReleaseJsonSelectsApkAssetAndDigest() {
        val sampleJson = """
            {
              "tag_name": "v1.2.0",
              "draft": false,
              "body": "Improved USB stability and dark theme",
              "assets": [
                {
                  "name": "pocketcam_desktop.py",
                  "size": 12000,
                  "browser_download_url": "https://example.com/pocketcam_desktop.py"
                },
                {
                  "name": "PocketCam-v1.2.0.apk",
                  "size": 15728640,
                  "digest": "sha256:ABCDEF123456",
                  "browser_download_url": "https://example.com/PocketCam-v1.2.0.apk"
                }
              ]
            }
        """.trimIndent()

        val release = GitHubAppUpdater.parseGitHubReleaseJson(sampleJson)
        assertNotNull(release)
        assertEquals("1.2.0", release!!.versionName)
        assertEquals("v1.2.0", release.tagName)
        assertEquals("PocketCam-v1.2.0.apk", release.apkName)
        assertEquals(15728640L, release.apkSizeBytes)
        assertEquals("abcdef123456", release.expectedSha256)
        assertEquals("https://example.com/PocketCam-v1.2.0.apk", release.apkUrl)
    }

    @Test
    fun parseGitHubReleaseJsonIgnoresDraftOrMissingApk() {
        val draftJson = """{"tag_name": "v2.0.0", "draft": true, "assets": []}"""
        assertNull(GitHubAppUpdater.parseGitHubReleaseJson(draftJson))

        val noApkJson = """
            {
              "tag_name": "v2.0.0",
              "draft": false,
              "assets": [{"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt"}]
            }
        """.trimIndent()
        assertNull(GitHubAppUpdater.parseGitHubReleaseJson(noApkJson))
    }

    @Test
    fun webRedirectFallbackParsesTagAndApkAssetPath() {
        val tag = GitHubAppUpdater.parseTagFromRedirectLocation(
            "https://github.com/manoj-9899/pocketcam/releases/tag/v1.2.1"
        )
        assertEquals("v1.2.1", tag)

        val html = """
            <ul>
              <li><a href="/manoj-9899/pocketcam/releases/download/v1.2.1/PocketCam-v1.2.1.apk">PocketCam-v1.2.1.apk</a></li>
            </ul>
        """.trimIndent()
        assertEquals(
            "/manoj-9899/pocketcam/releases/download/v1.2.1/PocketCam-v1.2.1.apk",
            GitHubAppUpdater.parseApkPathFromExpandedAssets(html, "v1.2.1")
        )
    }
}
