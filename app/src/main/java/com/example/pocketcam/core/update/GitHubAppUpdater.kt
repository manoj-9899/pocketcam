package com.example.pocketcam.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val expectedSha256: String?
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

object GitHubAppUpdater {
    const val GITHUB_OWNER = "manoj-9899"
    const val GITHUB_REPO = "pocketcam"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val LATEST_RELEASE_WEB_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V")
    }

    fun parseTagFromRedirectLocation(location: String): String? {
        val clean = location.trim().substringBefore('?').substringBefore('#')
        val marker = "/releases/tag/"
        val idx = clean.indexOf(marker)
        if (idx < 0) return null
        val tag = clean.substring(idx + marker.length).trim('/')
        return tag.takeIf { it.isNotBlank() }
    }

    fun parseApkPathFromExpandedAssets(html: String, tagName: String): String? {
        val regex = Regex("""href="(/[^"]+/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
        val match = regex.find(html)?.groupValues?.getOrNull(1)
        if (!match.isNullOrBlank()) return match
        return "/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tagName/PocketCam-$tagName.apk"
    }

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val remoteCore = normalizeVersion(remoteVersion).substringBefore('-').substringBefore('+')
        val currentCore = normalizeVersion(currentVersion).substringBefore('-').substringBefore('+')
        val remoteParts = remoteCore.split('.').map { it.toIntOrNull() ?: 0 }
        val currentParts = currentCore.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    fun parseGitHubReleaseJson(jsonText: String): AppReleaseInfo? {
        val obj = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }

        if (obj.optBoolean("draft", false)) return null

        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null

        val versionName = normalizeVersion(tagName)
        val notes = obj.optString("body", "").trim()
        val assets = obj.optJSONArray("assets") ?: return null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val downloadUrl = asset.optString("browser_download_url", "")
            if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.isNotBlank()) {
                val rawDigest = asset.optString("digest", "").trim()
                val sha256 = if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                    rawDigest.substringAfter(':').lowercase()
                } else {
                    null
                }
                return AppReleaseInfo(
                    versionName = versionName,
                    tagName = tagName,
                    releaseNotes = notes,
                    apkName = name,
                    apkUrl = downloadUrl,
                    apkSizeBytes = asset.optLong("size", 0L),
                    expectedSha256 = sha256
                )
            }
        }
        return null
    }

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(LATEST_RELEASE_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PocketCam-Android/$currentVersion")
            }

            val code = connection.responseCode
            val release = when {
                code in 200..299 -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    parseGitHubReleaseJson(body)
                }
                code == HttpURLConnection.HTTP_FORBIDDEN || code == 429 || code >= 500 -> {
                    // GitHub REST API is rate-limited on shared IPs; fall back to github.com web redirect
                    fetchLatestViaWebRedirect(currentVersion)
                }
                code == HttpURLConnection.HTTP_NOT_FOUND -> {
                    return@withContext UpdateCheckResult.Error("No GitHub Releases published yet.")
                }
                else -> {
                    fetchLatestViaWebRedirect(currentVersion)
                        ?: return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code.")
                }
            } ?: return@withContext UpdateCheckResult.Error("Latest GitHub Release has no APK asset.")

            if (isNewerVersion(release.versionName, currentVersion)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate(normalizeVersion(currentVersion))
            }
        } catch (e: Exception) {
            val fallback = try {
                fetchLatestViaWebRedirect(currentVersion)
            } catch (_: Exception) {
                null
            }
            if (fallback != null) {
                if (isNewerVersion(fallback.versionName, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(fallback)
                } else {
                    UpdateCheckResult.UpToDate(normalizeVersion(currentVersion))
                }
            } else {
                UpdateCheckResult.Error("Unable to reach GitHub (${e.localizedMessage ?: "network error"}).")
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetchLatestViaWebRedirect(currentVersion: String): AppReleaseInfo? {
        var conn: HttpURLConnection? = null
        var assetsConn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_WEB_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "PocketCam-Android/$currentVersion")
            }
            val code = conn.responseCode
            if (code !in listOf(301, 302, 303, 307, 308)) return null
            val location = conn.getHeaderField("Location") ?: return null
            val tagName = parseTagFromRedirectLocation(location) ?: return null

            val expandedUrl = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/expanded_assets/$tagName"
            assetsConn = (URL(expandedUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "PocketCam-Android/$currentVersion")
            }
            val apkPath = if (assetsConn.responseCode in 200..299) {
                val html = assetsConn.inputStream.bufferedReader().use { it.readText() }
                parseApkPathFromExpandedAssets(html, tagName)
            } else {
                "/$GITHUB_OWNER/$GITHUB_REPO/releases/download/$tagName/PocketCam-$tagName.apk"
            } ?: return null

            val apkName = apkPath.substringAfterLast('/')
            return AppReleaseInfo(
                versionName = normalizeVersion(tagName),
                tagName = tagName,
                releaseNotes = "",
                apkName = apkName,
                apkUrl = "https://github.com$apkPath",
                apkSizeBytes = 0L,
                expectedSha256 = null
            )
        } finally {
            conn?.disconnect()
            assetsConn?.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old -> old.delete() }
            val outFile = File(updatesDir, "pocketcam-update.apk")

            var currentUrl = release.apkUrl
            var redirectCount = 0
            while (true) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "PocketCam-Android/${BuildConfig.VERSION_NAME}")
                }
                val code = connection.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")
                    connection.disconnect()
                    connection = null
                    if (location.isNullOrBlank() || redirectCount >= 5) {
                        return@withContext Result.failure(IllegalStateException("Too many redirects while downloading APK."))
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirectCount++
                    continue
                }
                if (code !in 200..299) {
                    return@withContext Result.failure(IllegalStateException("Download failed (HTTP $code)."))
                }
                break
            }
            val activeConn = connection

            val totalBytes = activeConn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0) {
                            onProgress((downloaded.toFloat() / totalBytes).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }

            val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = release.expectedSha256
            if (!expected.isNullOrBlank() && !actualSha256.equals(expected, ignoreCase = true)) {
                outFile.delete()
                return@withContext Result.failure(IllegalStateException("Downloaded APK checksum mismatch."))
            }

            onProgress(1f)
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!canInstallPackages(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        return true
    }
}
