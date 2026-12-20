package com.example.data.remote

import com.example.BuildConfig
import com.example.data.model.AppUpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed class AppUpdateCheckResult {
    data class Success(val info: AppUpdateInfo) : AppUpdateCheckResult()
    data class Error(val message: String) : AppUpdateCheckResult()
}

data class RemoteCatalogManifest(
    val version: String,
    val dbUrl: String,
    val notes: String,
)

class AppUpdaterClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun checkLatestRelease(githubRepo: String): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val repo = githubRepo.trim().removePrefix("https://github.com/").trim('/')
        if (!repo.contains('/')) {
            return@withContext AppUpdateCheckResult.Error("Invalid GitHub repository format (expected owner/repo).")
        }

        val currentVersion = BuildConfig.VERSION_NAME
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "MediDeskBD-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    // Fallback to releases list (e.g., if only pre-release or rolling 'latest' exists)
                    return@withContext checkReleasesList(repo, currentVersion)
                }
                if (!response.isSuccessful) {
                    return@withContext AppUpdateCheckResult.Error("GitHub API returned HTTP ${response.code}.")
                }
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                parseReleaseJson(json, currentVersion)
            }
        }.getOrElse { err ->
            AppUpdateCheckResult.Error(err.message ?: "Unable to reach GitHub Releases.")
        }
    }

    private fun checkReleasesList(repo: String, currentVersion: String): AppUpdateCheckResult {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases?per_page=3")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "MediDeskBD-Android/${BuildConfig.VERSION_NAME}")
            .build()
        return runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return AppUpdateCheckResult.Error("No published GitHub releases found yet (HTTP ${response.code}).")
                }
                val arr = org.json.JSONArray(response.body?.string().orEmpty())
                if (arr.length() == 0) {
                    return AppUpdateCheckResult.Error("No GitHub releases published yet for $repo.")
                }
                parseReleaseJson(arr.getJSONObject(0), currentVersion)
            }
        }.getOrElse { err ->
            AppUpdateCheckResult.Error(err.message ?: "Unable to check releases.")
        }
    }

    private fun parseReleaseJson(json: JSONObject, currentVersion: String): AppUpdateCheckResult {
        val tagName = json.optString("tag_name").ifBlank { json.optString("name") }
        val releaseName = json.optString("name").ifBlank { tagName }
        val htmlUrl = json.optString("html_url")
        val body = json.optString("body").take(360)

        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val assetName = asset.optString("name")
                if (assetName.endsWith(".apk", ignoreCase = true)) {
                    val dl = asset.optString("browser_download_url")
                    if (assetName.contains("release", ignoreCase = true) || apkUrl.isEmpty()) {
                        apkUrl = dl
                    }
                }
            }
        }

        val isNewer = isNewerSemanticVersion(currentVersion, tagName)
        return AppUpdateCheckResult.Success(
            AppUpdateInfo(
                currentVersion = currentVersion,
                latestTag = tagName,
                releaseName = releaseName,
                releaseNotes = body,
                downloadUrl = apkUrl.ifBlank { htmlUrl },
                htmlUrl = htmlUrl,
                hasUpdate = isNewer,
            ),
        )
    }

    /**
     * Checks GitHub repository release assets or raw catalog_manifest.json for an updated SQLite catalog.
     * Returns null when no remote catalog update is published (safe no-op fallback).
     */
    suspend fun checkCatalogManifest(githubRepo: String): RemoteCatalogManifest? = withContext(Dispatchers.IO) {
        val repo = githubRepo.trim().removePrefix("https://github.com/").trim('/')
        if (!repo.contains('/')) return@withContext null

        val manifestUrl = "https://raw.githubusercontent.com/$repo/main/catalog_manifest.json"
        val req = Request.Builder()
            .url(manifestUrl)
            .addHeader("User-Agent", "MediDeskBD-Android/${BuildConfig.VERSION_NAME}")
            .build()

        runCatching {
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val json = JSONObject(res.body?.string().orEmpty())
                val version = json.optString("version")
                val dbUrl = json.optString("db_url")
                val notes = json.optString("notes")
                if (version.isBlank() || dbUrl.isBlank()) return@withContext null
                RemoteCatalogManifest(version = version, dbUrl = dbUrl, notes = notes)
            }
        }.getOrNull()
    }

    suspend fun downloadCatalogToTempFile(url: String, destFile: File): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .addHeader("User-Agent", "MediDeskBD-Android/${BuildConfig.VERSION_NAME}")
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
