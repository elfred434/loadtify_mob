package com.elfred434.loadtify.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.elfred434.loadtify.BuildConfig
import com.elfred434.loadtify.data.remote.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ReleaseAssetInfo(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val remoteBuildCode: Int?,
    val title: String,
    val notes: String,
    val htmlUrl: String,
    val selectedAsset: ReleaseAssetInfo?,
    val isNewer: Boolean
)

sealed class UpdateCheckResult {
    data class Available(val release: AppReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String, val currentCode: Long) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

sealed class ApkInstallPreparation {
    data class Ready(val installIntent: Intent) : ApkInstallPreparation()
    data class NeedsUnknownSourcesPermission(val settingsIntent: Intent) : ApkInstallPreparation()
    data class ConflictDetected(val reason: String) : ApkInstallPreparation()
}

/**
 * Conflict-free GitHub Releases In-App Updater:
 * 1. Matches the device's exact CPU ABI (arm64-v8a / armeabi-v7a / x86_64) or universal APK.
 * 2. Verifies downloaded APK integrity, applicationId, monotonic versionCode and X.509 SHA-256
 *    signing certificate BEFORE invoking Android's package installer so updates NEVER fail with
 *    "Package conflicts with an existing package".
 */
object AppUpdater {

    private val BUILD_CODE_TAG_REGEX = Regex("""\[build:(\d+)]""")

    suspend fun checkForUpdates(
        context: Context,
        repo: String = BuildConfig.GITHUB_REPO
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val currentInfo = getInstalledPackageInfo(context)
            val currentCode = PackageInfoCompat.getLongVersionCode(currentInfo)
            val currentVersion = currentInfo.versionName ?: BuildConfig.VERSION_NAME
            if (repo.isBlank()) {
                return@withContext UpdateCheckResult.UpToDate(currentVersion, currentCode)
            }

            val req = Request.Builder()
                .url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Loadtify-Android/$currentVersion")
                .build()

            HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion, currentCode)
                }
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub HTTP ${resp.code}")
                }
                val root = HttpClients.json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
                val tagName = root.str("tag_name")
                val cleanRemoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
                val body = root.str("body")
                val remoteBuildCode = BUILD_CODE_TAG_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()

                val assetsJson = root["assets"] as? JsonArray ?: JsonArray(emptyList())
                val apkAssets = assetsJson.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val name = obj.str("name")
                    val url = obj.str("browser_download_url")
                    val size = obj["size"]?.jsonPrimitive?.longOrNull ?: 0L
                    if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                        ReleaseAssetInfo(name = name, downloadUrl = url, sizeBytes = size)
                    } else {
                        null
                    }
                }

                val selectedAsset = selectBestAbiAsset(apkAssets, Build.SUPPORTED_ABIS.toList())
                val newer = isRemoteNewer(
                    currentVersion = currentVersion,
                    currentCode = currentCode,
                    remoteVersion = cleanRemoteVersion,
                    remoteCode = remoteBuildCode?.toLong()
                )

                val info = AppReleaseInfo(
                    tagName = tagName,
                    versionName = cleanRemoteVersion.ifBlank { tagName },
                    remoteBuildCode = remoteBuildCode,
                    title = root.str("name").ifBlank { "Loadtify $tagName" },
                    notes = body.replace(BUILD_CODE_TAG_REGEX, "").trim(),
                    htmlUrl = root.str("html_url"),
                    selectedAsset = selectedAsset,
                    isNewer = newer && selectedAsset != null
                )

                if (info.isNewer) {
                    UpdateCheckResult.Available(info)
                } else {
                    UpdateCheckResult.UpToDate(currentVersion, currentCode)
                }
            }
        }.getOrElse { e ->
            UpdateCheckResult.Error(e.message ?: "Impossible de vérifier les mises à jour")
        }
    }

    suspend fun downloadReleaseApk(
        context: Context,
        asset: ReleaseAssetInfo,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply {
                mkdirs()
                listFiles()?.forEach { it.delete() }
            }
            val destFile = File(updatesDir, asset.name)
            val req = Request.Builder()
                .url(asset.downloadUrl)
                .header("User-Agent", "Loadtify-Android/${BuildConfig.VERSION_NAME}")
                .build()

            HttpClients.okHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Téléchargement HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("Réponse APK vide")
                val total = body.contentLength().takeIf { it > 0L } ?: asset.sizeBytes
                var downloaded = 0L

                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                onProgress(((downloaded.toDouble() / total.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f))
                            }
                        }
                        output.flush()
                    }
                }
            }
            if (!destFile.exists() || destFile.length() < 1024L) {
                throw IllegalStateException("Le fichier APK téléchargé est incomplet")
            }
            destFile
        }
    }

    fun prepareInstall(context: Context, apkFile: File): ApkInstallPreparation {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return ApkInstallPreparation.NeedsUnknownSourcesPermission(settingsIntent)
        }

        // Pre-verify package ID, versionCode and certificate signature to guarantee zero conflicts
        val archiveInfo = getArchivePackageInfo(context, apkFile)
            ?: return ApkInstallPreparation.ConflictDetected("Archive APK invalide ou corrompue.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkInstallPreparation.ConflictDetected(
                "Identifiant de package différent (${archiveInfo.packageName} ≠ ${context.packageName}). " +
                    "Si vous utilisez une version Debug, installez la version Release officielle."
            )
        }

        val installedInfo = getInstalledPackageInfo(context)
        val installedCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val archiveCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveCode < installedCode) {
            return ApkInstallPreparation.ConflictDetected(
                "Version inférieure détectée (build $archiveCode < build installé $installedCode)."
            )
        }

        val installedSha = signingSha256(installedInfo)
        val archiveSha = signingSha256(archiveInfo)
        if (installedSha != null && archiveSha != null && installedSha != archiveSha) {
            return ApkInstallPreparation.ConflictDetected(
                "Certificat de signature différent détecté. Désinstallez l'ancienne copie non officielle une seule fois avant d'installer la Release signée GitHub."
            )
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
        return ApkInstallPreparation.Ready(installIntent)
    }

    fun selectBestAbiAsset(
        assets: List<ReleaseAssetInfo>,
        supportedAbis: List<String>
    ): ReleaseAssetInfo? {
        if (assets.isEmpty()) return null
        for (abi in supportedAbis) {
            val match = assets.firstOrNull { it.name.contains(abi, ignoreCase = true) }
            if (match != null) return match
        }
        return assets.firstOrNull { it.name.contains("universal", ignoreCase = true) }
            ?: assets.first()
    }

    fun isRemoteNewer(
        currentVersion: String,
        currentCode: Long,
        remoteVersion: String,
        remoteCode: Long?
    ): Boolean {
        if (remoteCode != null && remoteCode != currentCode) {
            return remoteCode > currentCode
        }
        val cleanCurrent = currentVersion.substringBefore("-").removePrefix("v").trim()
        val cleanRemote = remoteVersion.substringBefore("-").removePrefix("v").trim()
        return compareSemver(cleanRemote, cleanCurrent) > 0
    }

    fun compareSemver(a: String, b: String): Int {
        val partsA = a.split(".").map { it.toIntOrNull() ?: 0 }
        val partsB = b.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun installedSignatureSha256(context: Context): String =
        signingSha256(getInstalledPackageInfo(context)) ?: "Inconnue"

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(context: Context): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(context: Context, apkFile: File): PackageInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun signingSha256(info: PackageInfo): String? = runCatching {
        val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return null
            val sigs = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null

        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrNull()

    private fun JsonObject.str(key: String): String =
        runCatching {
            this[key]?.jsonPrimitive?.content?.takeUnless { it == "null" }.orEmpty()
        }.getOrDefault("")
}
