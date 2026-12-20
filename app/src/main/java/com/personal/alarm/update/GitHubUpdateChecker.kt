package com.personal.alarm.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.personal.alarm.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256DownloadUrl: String?,
    val htmlUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val downloadUrl: String = "",
)

object GitHubUpdateChecker {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(
        repo: String = BuildConfig.GITHUB_REPO,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Result<ReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://api.github.com/repos/$repo/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Lucid-Android/$currentVersion")
            }
            try {
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    // No published releases yet
                    return@runCatching null
                }
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val dto = json.decodeFromString<GitHubReleaseDto>(body)
                if (dto.draft || dto.prerelease) return@runCatching null
                if (!VersionComparator.isNewerVersion(dto.tagName, currentVersion)) {
                    return@runCatching null
                }
                val apkAsset = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?: return@runCatching null
                val shaAsset = dto.assets.firstOrNull { it.name.endsWith(".sha256", ignoreCase = true) }

                ReleaseInfo(
                    tagName = dto.tagName,
                    versionName = dto.tagName.removePrefix("v").removePrefix("V"),
                    releaseNotes = dto.body?.trim().orEmpty(),
                    apkDownloadUrl = apkAsset.downloadUrl,
                    apkSizeBytes = apkAsset.size,
                    sha256DownloadUrl = shaAsset?.downloadUrl,
                    htmlUrl = dto.htmlUrl,
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean up older cached APKs
            updatesDir.listFiles()?.forEach { it.delete() }

            val targetFile = File(updatesDir, "lucid-${release.versionName}.apk")
            val conn = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Lucid-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode !in 200..299) {
                    error("HTTP ${conn.responseCode}")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSizeBytes
                var downloaded = 0L
                val digest = MessageDigest.getInstance("SHA-256")

                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                onProgress((downloaded.toFloat() / totalBytes).coerceIn(0f, 1f))
                            }
                        }
                    }
                }

                // Verify SHA-256 checksum if the release provides one
                if (!release.sha256DownloadUrl.isNullOrBlank()) {
                    val expectedHash = fetchExpectedSha256(release.sha256DownloadUrl)
                    if (expectedHash != null) {
                        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                            targetFile.delete()
                            error("SHA-256 mismatch")
                        }
                    }
                }

                onProgress(1f)
                targetFile
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun fetchExpectedSha256(urlString: String): String? {
        return runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "Lucid-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                val text = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                text.split(Regex("\\s+")).firstOrNull()?.takeIf { it.length == 64 }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallUnknownAppsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!canInstallPackages(context)) {
            openInstallUnknownAppsSettings(context)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
