package com.example.data.remote

import com.example.BuildConfig
import com.example.data.model.AppUpdateInfo
import com.example.data.model.ReleaseApkAsset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class AppUpdateCheckResult {
    data class Success(val info: AppUpdateInfo) : AppUpdateCheckResult()
    data class Error(val message: String) : AppUpdateCheckResult()
}

sealed class ApkDownloadResult {
    data class Success(val file: File, val bytesDownloaded: Long) : ApkDownloadResult()
    data class Error(val message: String) : ApkDownloadResult()
}

data class RemoteCatalogManifest(
    val version: String,
    val dbUrl: String,
    val notes: String,
    val sha256: String? = null,
)

class AppUpdaterClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkLatestRelease(
        githubRepo: String,
        isInstalledDebuggable: Boolean = BuildConfig.DEBUG,
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val repo = githubRepo.trim().removePrefix("https://github.com/").trim('/')
        if (!repo.contains('/')) {
            return@withContext AppUpdateCheckResult.Error("Invalid GitHub repository format (expected owner/repo).")
        }

        val currentVersion = BuildConfig.VERSION_NAME
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext checkReleasesList(repo, currentVersion, isInstalledDebuggable)
                }
                if (!response.isSuccessful) {
                    return@withContext AppUpdateCheckResult.Error("GitHub API returned HTTP ${response.code}.")
                }
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                parseReleaseJson(json, currentVersion, isInstalledDebuggable)
            }
        }.getOrElse { err ->
            AppUpdateCheckResult.Error(err.message ?: "Unable to reach GitHub Releases.")
        }
    }

    private fun checkReleasesList(
        repo: String,
        currentVersion: String,
        isInstalledDebuggable: Boolean,
    ): AppUpdateCheckResult {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases?per_page=3")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return AppUpdateCheckResult.Error("No published GitHub releases found yet (HTTP ${response.code}).")
                }
                val arr = JSONArray(response.body?.string().orEmpty())
                if (arr.length() == 0) {
                    return AppUpdateCheckResult.Error("No GitHub releases published yet for $repo.")
                }
                parseReleaseJson(arr.getJSONObject(0), currentVersion, isInstalledDebuggable)
            }
        }.getOrElse { err ->
            AppUpdateCheckResult.Error(err.message ?: "Unable to check releases.")
        }
    }

    private fun parseReleaseJson(
        json: JSONObject,
        currentVersion: String,
        isInstalledDebuggable: Boolean,
    ): AppUpdateCheckResult {
        val tagName = json.optString("tag_name").ifBlank { json.optString("name") }
        val releaseName = json.optString("name").ifBlank { tagName }
        val htmlUrl = json.optString("html_url")
        val body = json.optString("body").take(1200)

        val assets = json.optJSONArray("assets")
        val apkAssets = ArrayList<ReleaseApkAsset>()
        var sha256SumsUrl: String? = null

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name").trim()
                val dl = asset.optString("browser_download_url").trim()
                val size = asset.optLong("size", 0L)
                if (assetName.isBlank() || dl.isBlank()) continue

                if (assetName.equals("SHA256SUMS.txt", ignoreCase = true) ||
                    assetName.endsWith("sha256sums.txt", ignoreCase = true)
                ) {
                    sha256SumsUrl = dl
                } else if (assetName.endsWith(".apk", ignoreCase = true)) {
                    val isRelease = assetName.contains("-release", ignoreCase = true) ||
                        assetName.contains("_release", ignoreCase = true)
                    apkAssets.add(
                        ReleaseApkAsset(
                            name = assetName,
                            downloadUrl = dl,
                            sizeBytes = size,
                            isReleaseBuild = isRelease,
                        ),
                    )
                }
            }
        }

        val selectedAsset = selectBestApkAsset(
            assets = apkAssets,
            isInstalledDebuggable = isInstalledDebuggable,
        )
        val isNewer = isNewerSemanticVersion(currentVersion, tagName)

        return AppUpdateCheckResult.Success(
            AppUpdateInfo(
                currentVersion = currentVersion,
                latestTag = tagName,
                releaseName = releaseName,
                releaseNotes = body,
                downloadUrl = selectedAsset?.downloadUrl ?: htmlUrl,
                htmlUrl = htmlUrl,
                hasUpdate = isNewer,
                sha256SumsUrl = sha256SumsUrl,
                apkAssets = apkAssets,
                selectedAssetName = selectedAsset?.name,
                selectedAssetSizeBytes = selectedAsset?.sizeBytes ?: 0L,
                isDirectApk = selectedAsset != null,
                isReleaseAsset = selectedAsset?.isReleaseBuild ?: false,
            ),
        )
    }

    suspend fun fetchSha256Sums(url: String): Map<String, String> = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext emptyMap()
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext emptyMap()
                parseSha256Sums(res.body?.string().orEmpty())
            }
        }.getOrDefault(emptyMap())
    }

    suspend fun downloadApkWithProgress(
        url: String,
        destFile: File,
        expectedSizeHint: Long = 0L,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()

        val partFile = File(destFile.parentFile, "${destFile.name}.part")
        destFile.parentFile?.mkdirs()
        if (partFile.exists()) partFile.delete()

        val call = httpClient.newCall(req)
        try {
            val response = call.awaitResponse()
            response.use { res ->
                if (!res.isSuccessful) {
                    return@withContext ApkDownloadResult.Error("Download failed (HTTP ${res.code}).")
                }
                val body = res.body ?: return@withContext ApkDownloadResult.Error("Empty APK download response.")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: expectedSizeHint.coerceAtLeast(0L)
                var downloaded = 0L
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitTime = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded < 100_000L) {
                    partFile.delete()
                    return@withContext ApkDownloadResult.Error("Downloaded file is too small to be a valid APK.")
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded)
                ApkDownloadResult.Success(destFile, downloaded)
            }
        } catch (ce: CancellationException) {
            call.cancel()
            partFile.delete()
            throw ce
        } catch (err: Exception) {
            partFile.delete()
            ApkDownloadResult.Error(err.message ?: "APK download failed.")
        }
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    response.close()
                }
            }
        })
    }

    /**
     * Checks GitHub repository raw catalog_manifest.json for an updated SQLite catalog.
     * Returns null when no remote catalog update is published (safe no-op fallback).
     */
    suspend fun checkCatalogManifest(githubRepo: String): RemoteCatalogManifest? = withContext(Dispatchers.IO) {
        val repo = githubRepo.trim().removePrefix("https://github.com/").trim('/')
        if (!repo.contains('/')) return@withContext null

        val manifestUrl = "https://raw.githubusercontent.com/$repo/main/catalog_manifest.json"
        val req = Request.Builder()
            .url(manifestUrl)
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val json = JSONObject(res.body?.string().orEmpty())
                val version = json.optString("version").trim()
                val dbUrl = json.optString("db_url").trim()
                val notes = json.optString("notes").trim()
                val sha256 = json.optString("sha256").trim()
                    .takeIf { it.matches(Regex("^[a-fA-F0-9]{64}$")) }
                    ?.lowercase(Locale.ROOT)
                if (version.isBlank() || !dbUrl.startsWith("https://")) return@withContext null
                RemoteCatalogManifest(version = version, dbUrl = dbUrl, notes = notes, sha256 = sha256)
            }
        }.getOrNull()
    }

    suspend fun downloadCatalogToTempFile(url: String, destFile: File): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", "MediDesk-Android/${BuildConfig.VERSION_NAME}")
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext false
                val body = res.body ?: return@withContext false
                destFile.parentFile?.mkdirs()
                if (destFile.exists()) destFile.delete()
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { out ->
                        input.copyTo(out)
                        out.flush()
                    }
                }
                destFile.exists() && destFile.length() > 1_000_000L
            }
        }.getOrDefault(false)
    }

    companion object {
        internal fun selectBestApkAsset(
            assets: List<ReleaseApkAsset>,
            isInstalledDebuggable: Boolean,
        ): ReleaseApkAsset? {
            if (assets.isEmpty()) return null
            if (assets.size == 1) return assets.first()
            // Match the installed build variant to prevent debug <-> release signature conflicts!
            return if (isInstalledDebuggable) {
                assets.firstOrNull { !it.isReleaseBuild } ?: assets.first()
            } else {
                assets.firstOrNull { it.isReleaseBuild } ?: assets.first()
            }
        }

        internal fun parseSha256Sums(content: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            val lineRegex = Regex("""^([a-fA-F0-9]{64})\s+\*?(.+)$""")
            content.lineSequence().forEach { line ->
                val trimmed = line.trim()
                val match = lineRegex.find(trimmed) ?: return@forEach
                val hash = match.groupValues[1].lowercase(Locale.ROOT)
                val fileName = match.groupValues[2].trim().substringAfterLast('/')
                if (fileName.isNotBlank()) {
                    out[fileName] = hash
                }
            }
            return out
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                val kb = bytes / 1024.0
                String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
            }
        }

        internal fun isNewerSemanticVersion(current: String, candidateTag: String): Boolean {
            if (candidateTag.equals("latest", ignoreCase = true)) return false
            val curParts = parseVersionParts(current)
            val newParts = parseVersionParts(candidateTag)
            if (curParts.isEmpty() || newParts.isEmpty()) return false
            val maxLen = maxOf(curParts.size, newParts.size)
            for (i in 0 until maxLen) {
                val c = curParts.getOrElse(i) { 0 }
                val n = newParts.getOrElse(i) { 0 }
                if (n > c) return true
                if (n < c) return false
            }
            return false
        }

        private fun parseVersionParts(v: String): List<Int> {
            val cleaned = v.trim().removePrefix("v").removePrefix("V")
            return Regex("\\d+").findAll(cleaned).mapNotNull { it.value.toIntOrNull() }.take(3).toList()
        }
    }
}
