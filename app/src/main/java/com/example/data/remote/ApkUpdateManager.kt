package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.UpdateConflictReason
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class PackageArchiveSummary(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val signingCertSha256s: Set<String>,
    val isDebuggable: Boolean = false,
)

object ApkUpdateManager {

    private const val UPDATE_CACHE_DIR = "apk_updates"

    fun getUpdatesCacheDir(context: Context): File {
        val dir = File(context.cacheDir, UPDATE_CACHE_DIR)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun cleanupOldApks(context: Context, keepFile: File? = null) {
        val dir = File(context.cacheDir, UPDATE_CACHE_DIR)
        if (!dir.exists()) return
        val keepPath = keepFile?.absolutePath
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.absolutePath != keepPath) {
                runCatching { file.delete() }
            }
        }
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("""[^a-zA-Z0-9._-]"""), "_")
            .take(120)
        return when {
            cleaned.isBlank() -> "MediDesk-update.apk"
            cleaned.endsWith(".apk", ignoreCase = true) -> cleaned
            else -> "$cleaned.apk"
        }
    }

    fun isInstalledDebuggable(context: Context): Boolean {
        return (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    @Suppress("DEPRECATION")
    fun getInstalledPackageSummary(context: Context): PackageArchiveSummary? {
        val pm = context.packageManager
        val pkgName = context.packageName
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(
                    pkgName,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            } else {
                pm.getPackageInfo(
                    pkgName,
                    PackageManager.GET_SIGNATURES,
                )
            }
        }.getOrNull() ?: return null
        return info.toSummary(isDebuggable = isInstalledDebuggable(context))
    }

    @Suppress("DEPRECATION")
    fun inspectDownloadedApk(context: Context, apkFile: File): PackageArchiveSummary? {
        if (!apkFile.exists() || apkFile.length() < 100_000L) return null
        val pm = context.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES,
                )
            } else {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNATURES,
                )
            }
        }.getOrNull() ?: return null
        val debuggable = ((info.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return info.toSummary(isDebuggable = debuggable)
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.toSummary(isDebuggable: Boolean): PackageArchiveSummary {
        val versionCodeLong = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            longVersionCode
        } else {
            versionCode.toLong()
        }
        val certHashes = extractCertSha256Set(this)
        return PackageArchiveSummary(
            packageName = packageName.orEmpty(),
            versionName = versionName.orEmpty().ifBlank { versionCodeLong.toString() },
            versionCode = versionCodeLong,
            signingCertSha256s = certHashes,
            isDebuggable = isDebuggable,
        )
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256Set(pkgInfo: PackageInfo): Set<String> {
        val out = LinkedHashSet<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            if (signingInfo != null) {
                val sigs = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                sigs?.forEach { sig ->
                    out.add(sha256Hex(sig.toByteArray()))
                }
            }
        }
        if (out.isEmpty()) {
            pkgInfo.signatures?.forEach { sig ->
                out.add(sha256Hex(sig.toByteArray()))
            }
        }
        return out
    }

    fun computeFileSha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        digest.digest().toHexStringLower()
    }.getOrNull()

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexStringLower()

    fun shortFingerprint(fullHex: String?): String {
        val clean = fullHex?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (clean.length < 12) return clean.ifBlank { "unknown" }
        return "${clean.take(4)}:${clean.substring(4, 8)}…${clean.takeLast(4)}"
    }

    /**
     * Pure compatibility check between the installed app and a downloaded update APK.
     * Prevents Android's cryptic "App not installed as package conflicts with an existing package" error
     * by catching signature mismatch, package ID mismatch, downgrade, or corrupt checksum before install.
     */
    fun verifyCompatibility(
        installed: PackageArchiveSummary?,
        incoming: PackageArchiveSummary?,
        apkFilePath: String,
        assetName: String,
        expectedSha256: String?,
        actualSha256: String?,
        alternateAsset: ReleaseApkAsset?,
        releaseUrl: String,
    ): AppUpdateDownloadState {
        if (!expectedSha256.isNullOrBlank()) {
            if (actualSha256.isNullOrBlank() || !actualSha256.equals(expectedSha256, ignoreCase = true)) {
                return AppUpdateDownloadState.ConflictDetected(
                    apkFilePath = apkFilePath,
                    assetName = assetName,
                    reason = UpdateConflictReason.CHECKSUM_MISMATCH,
                    installedVersion = installed?.versionName.orEmpty(),
                    incomingVersion = incoming?.versionName.orEmpty(),
                    installedSigShort = shortFingerprint(expectedSha256),
                    incomingSigShort = shortFingerprint(actualSha256),
                    releaseUrl = releaseUrl,
                    alternateAsset = alternateAsset,
                )
            }
        }

        if (incoming == null || incoming.packageName.isBlank()) {
            return AppUpdateDownloadState.ConflictDetected(
                apkFilePath = apkFilePath,
                assetName = assetName,
                reason = UpdateConflictReason.INVALID_APK,
                installedVersion = installed?.versionName.orEmpty(),
                incomingVersion = "",
                installedSigShort = shortFingerprint(installed?.signingCertSha256s?.firstOrNull()),
                incomingSigShort = "invalid",
                releaseUrl = releaseUrl,
                alternateAsset = alternateAsset,
            )
        }

        val sha256Verified: Boolean? = if (expectedSha256.isNullOrBlank()) null else true

        if (installed != null) {
            if (!incoming.packageName.equals(installed.packageName, ignoreCase = false)) {
                return AppUpdateDownloadState.ConflictDetected(
                    apkFilePath = apkFilePath,
                    assetName = assetName,
                    reason = UpdateConflictReason.PACKAGE_NAME_MISMATCH,
                    installedVersion = "${installed.packageName} (${installed.versionName})",
                    incomingVersion = "${incoming.packageName} (${incoming.versionName})",
                    installedSigShort = shortFingerprint(installed.signingCertSha256s.firstOrNull()),
                    incomingSigShort = shortFingerprint(incoming.signingCertSha256s.firstOrNull()),
                    releaseUrl = releaseUrl,
                    alternateAsset = alternateAsset,
                )
            }

            if (installed.signingCertSha256s.isNotEmpty() && incoming.signingCertSha256s.isNotEmpty()) {
                val sharesSigner = installed.signingCertSha256s.any { it in incoming.signingCertSha256s }
                if (!sharesSigner) {
                    return AppUpdateDownloadState.ConflictDetected(
                        apkFilePath = apkFilePath,
                        assetName = assetName,
                        reason = UpdateConflictReason.SIGNATURE_MISMATCH,
                        installedVersion = installed.versionName,
                        incomingVersion = incoming.versionName,
                        installedSigShort = shortFingerprint(installed.signingCertSha256s.firstOrNull()),
                        incomingSigShort = shortFingerprint(incoming.signingCertSha256s.firstOrNull()),
                        releaseUrl = releaseUrl,
                        alternateAsset = alternateAsset,
                    )
                }
            }

            if (incoming.versionCode < installed.versionCode) {
                return AppUpdateDownloadState.ConflictDetected(
                    apkFilePath = apkFilePath,
                    assetName = assetName,
                    reason = UpdateConflictReason.VERSION_DOWNGRADE,
                    installedVersion = "${installed.versionName} (${installed.versionCode})",
                    incomingVersion = "${incoming.versionName} (${incoming.versionCode})",
                    installedSigShort = shortFingerprint(installed.signingCertSha256s.firstOrNull()),
                    incomingSigShort = shortFingerprint(incoming.signingCertSha256s.firstOrNull()),
                    releaseUrl = releaseUrl,
                    alternateAsset = alternateAsset,
                )
            }
        }

        return AppUpdateDownloadState.ReadyToInstall(
            apkFilePath = apkFilePath,
            assetName = assetName,
            versionName = incoming.versionName,
            versionCode = incoming.versionCode,
            sha256Verified = sha256Verified,
        )
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createInstallIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createUnknownAppSourcesIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${context.packageName}".toUri(),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun createUninstallCurrentIntent(context: Context): Intent {
        return Intent(Intent.ACTION_DELETE).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun ByteArray.toHexStringLower(): String {
        val chars = CharArray(size * 2)
        val hex = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }
}
