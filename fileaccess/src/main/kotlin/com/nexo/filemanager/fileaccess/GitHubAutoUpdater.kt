package com.nexo.filemanager.fileaccess

import android.content.Context
import com.nexo.filemanager.core.versioning.ChannelReleaseInfo
import com.nexo.filemanager.core.versioning.RemoteVersionManifest
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
internal data class GitHubAssetDto(
    val name: String = "",
    val size: Long = -1L,
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
)

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    @SerialName("html_url")
    val htmlUrl: String = "",
    @SerialName("published_at")
    val publishedAt: String = "",
    val body: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

/**
 * Checks https://github.com/nguyenthanhan12062001/NexoFM for Stable or Beta updates using both
 * GitHub Releases API and version.json, verifies APK asset availability, downloads to a resumable
 * .part file, verifies SHA-256 + APK archive integrity, and caches verified APKs cleanly.
 */
class GitHubAutoUpdater(
    private val context: Context,
    private val currentVersionCode: Int,
    private val currentVersionName: String,
    private val repository: String = "nguyenthanhan12062001/NexoFM",
    customClient: OkHttpClient? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client: OkHttpClient = customClient ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private val checkMutex = Mutex()
    private val downloadMutex = Mutex()

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    val manifestUrl: String
        get() = "https://raw.githubusercontent.com/$repository/main/version.json"

    val releasesApiUrl: String
        get() = "https://api.github.com/repos/$repository/releases?per_page=15"

    val releasesPageUrl: String
        get() = "https://github.com/$repository/releases"

    suspend fun checkForUpdate(
        channel: UpdateChannel,
        silent: Boolean = false,
    ): UpdateStatus = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val active = _status.value
            if (silent && (active is UpdateStatus.Checking || active is UpdateStatus.Downloading || active is UpdateStatus.ReadyToInstall)) {
                return@withContext active
            }
            if (!silent) {
                _status.value = UpdateStatus.Checking
            }

            val previousStatus = _status.value
            val outcome = runCatching {
                val releasesResult = runCatching { fetchGitHubReleases() }
                val manifestResult = runCatching { fetchVersionManifest() }

                val releases = releasesResult.getOrNull()
                val manifest = manifestResult.getOrNull()

                if (releases == null && manifest == null) {
                    val cause = releasesResult.exceptionOrNull() ?: manifestResult.exceptionOrNull()
                    throw (cause ?: IllegalStateException("Unable to reach GitHub update servers"))
                }

                resolveUpdateStatus(
                    channel = channel,
                    releases = releases,
                    manifest = manifest,
                )
            }

            val nextState = outcome.getOrElse { err ->
                if (silent) {
                    if (previousStatus is UpdateStatus.Checking) UpdateStatus.Idle else previousStatus
                } else {
                    UpdateStatus.Error(
                        message = friendlyNetworkError(err),
                        fallbackUrl = releasesPageUrl,
                    )
                }
            }

            // If we already verified and cached this exact update APK locally, jump directly to ReadyToInstall
            val finalState = when (nextState) {
                is UpdateStatus.UpdateAvailable -> findValidCachedApk(nextState) ?: nextState
                is UpdateStatus.UpToDate -> {
                    clearCachedUpdatesInternal()
                    nextState
                }
                else -> nextState
            }

            _status.value = finalState
            finalState
        }
    }

    private fun resolveUpdateStatus(
        channel: UpdateChannel,
        releases: List<GitHubReleaseDto>?,
        manifest: RemoteVersionManifest?,
    ): UpdateStatus {
        val lang = Locale.getDefault().language

        // 1. Prefer real published GitHub Releases (guarantees downloadable APK asset + size + sha256)
        val eligibleReleases = releases.orEmpty()
            .filter { !it.draft }
            .filter { release ->
                val isBetaTag = release.prerelease ||
                    release.tagName.contains("beta", ignoreCase = true) ||
                    release.tagName.contains("alpha", ignoreCase = true) ||
                    release.tagName.contains("-rc", ignoreCase = true)
                when (channel) {
                    UpdateChannel.STABLE -> !isBetaTag
                    UpdateChannel.BETA -> true
                }
            }

        data class Candidate(
            val dto: GitHubReleaseDto,
            val apkAsset: GitHubAssetDto,
            val shaAsset: GitHubAssetDto?,
            val releaseInfo: ChannelReleaseInfo,
            val isMandatory: Boolean,
            val notes: String,
        )

        val candidates = eligibleReleases.mapNotNull { dto ->
            val apkAsset = pickApkAsset(dto, manifest) ?: return@mapNotNull null
            val shaAsset = dto.assets.firstOrNull {
                it.name.equals("${apkAsset.name}.sha256", ignoreCase = true) ||
                    it.name.endsWith(".sha256", ignoreCase = true)
            }
            val manifestMatch = listOfNotNull(manifest?.stable, manifest?.beta)
                .firstOrNull { it.tag.equals(dto.tagName, ignoreCase = true) }

            val versionCode = manifestMatch?.versionCode
                ?: parseVersionCodeFromBody(dto.body)
                ?: parseSemverVersionCode(dto.tagName)
                ?: return@mapNotNull null

            val versionName = manifestMatch?.versionName
                ?: dto.tagName.removePrefix("v").ifBlank { apkAsset.name.removeSuffix(".apk") }

            val minSupported = manifestMatch?.minimumSupportedVersionCode ?: currentVersionCode
            val releaseInfo = ChannelReleaseInfo(
                versionName = versionName,
                versionCode = versionCode,
                minimumSupportedVersionCode = minSupported,
                releaseDate = manifestMatch?.releaseDate ?: dto.publishedAt.take(10),
                tag = dto.tagName,
                status = if (dto.prerelease) "prerelease" else "released",
                apkName = apkAsset.name,
                sha256 = manifestMatch?.sha256.orEmpty(),
                releaseNotes = manifestMatch?.releaseNotes ?: emptyMap(),
            )
            val notes = manifestMatch?.releaseNotes?.let { map ->
                map[lang] ?: map["en"] ?: map.values.firstOrNull()
            } ?: cleanReleaseNotes(dto.body)

            Candidate(
                dto = dto,
                apkAsset = apkAsset,
                shaAsset = shaAsset,
                releaseInfo = releaseInfo,
                isMandatory = currentVersionCode < minSupported,
                notes = notes,
            )
        }

        val bestCandidate = candidates
            .filter { it.releaseInfo.versionCode > currentVersionCode }
            .maxByOrNull { it.releaseInfo.versionCode }

        if (bestCandidate != null) {
            val inlineSha = extractSha256Hex(bestCandidate.releaseInfo.sha256)
                ?: extractSha256FromBody(bestCandidate.dto.body)
                ?: bestCandidate.shaAsset?.browserDownloadUrl?.let { fetchSha256Text(it) }
                ?: ""
            val releaseUrl = bestCandidate.dto.htmlUrl.ifBlank {
                "https://github.com/$repository/releases/tag/${bestCandidate.dto.tagName}"
            }
            return UpdateStatus.UpdateAvailable(
                channel = channel,
                release = bestCandidate.releaseInfo,
                downloadUrl = bestCandidate.apkAsset.browserDownloadUrl,
                expectedSha256 = inlineSha,
                isMandatory = bestCandidate.isMandatory,
                notes = bestCandidate.notes,
                expectedSizeBytes = bestCandidate.apkAsset.size,
                releaseUrl = releaseUrl,
            )
        }

        // 2. Fallback to version.json ONLY when GitHub Releases API failed / had no match AND HEAD confirms asset exists
        if (releases == null && manifest != null) {
            val targetRelease = when (channel) {
                UpdateChannel.STABLE -> manifest.stable
                UpdateChannel.BETA -> {
                    if (manifest.stable.versionCode > manifest.beta.versionCode) manifest.stable
                    else manifest.beta
                }
            }
            if (targetRelease.versionCode > currentVersionCode) {
                val downloadUrl = "https://github.com/$repository/releases/download/${targetRelease.tag}/${targetRelease.apkName}"
                val headCheck = probeAssetHead(downloadUrl)
                if (headCheck.exists) {
                    val notes = targetRelease.releaseNotes[lang]
                        ?: targetRelease.releaseNotes["en"]
                        ?: targetRelease.releaseNotes.values.firstOrNull()
                        ?: ""
                    val resolvedSha = extractSha256Hex(targetRelease.sha256)
                        ?: fetchSha256Text("$downloadUrl.sha256")
                        ?: ""
                    return UpdateStatus.UpdateAvailable(
                        channel = channel,
                        release = targetRelease,
                        downloadUrl = downloadUrl,
                        expectedSha256 = resolvedSha,
                        isMandatory = currentVersionCode < targetRelease.minimumSupportedVersionCode,
                        notes = notes,
                        expectedSizeBytes = headCheck.contentLength,
                        releaseUrl = "https://github.com/$repository/releases/tag/${targetRelease.tag}",
                    )
                }
            }
        }

        return UpdateStatus.UpToDate(channel, currentVersionName)
    }

    suspend fun downloadAndVerify(
        available: UpdateStatus.UpdateAvailable,
        requireVerifiedChecksum: Boolean = true,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
    ): UpdateStatus = withContext(Dispatchers.IO) {
        downloadMutex.withLock {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetApk = File(updatesDir, available.release.apkName)
            val partApk = File(updatesDir, "${available.release.apkName}.part")

            // Fast path: reuse verified cached APK if already downloaded
            findValidCachedApk(available, requireVerifiedChecksum)?.let { cachedReady ->
                _status.value = cachedReady
                return@withContext cachedReady
            }

            val outcome = runCatching {
                val existingBytes = if (partApk.exists()) partApk.length() else 0L
                val canResume = existingBytes > 0L &&
                    available.expectedSizeBytes > 0L &&
                    existingBytes < available.expectedSizeBytes

                val reqBuilder = Request.Builder()
                    .url(available.downloadUrl)
                    .header("User-Agent", "NexoFile/$currentVersionName")
                if (canResume) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 416) {
                            partApk.delete()
                        }
                        error("Download failed (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: error("Empty APK stream")
                    val isResumed206 = canResume && resp.code == 206
                    val startOffset = if (isResumed206) existingBytes else 0L
                    val respContentLen = body.contentLength()
                    val total = when {
                        respContentLen > 0L -> startOffset + respContentLen
                        available.expectedSizeBytes > 0L -> available.expectedSizeBytes
                        else -> -1L
                    }

                    var downloaded = startOffset
                    val buffer = ByteArray(32 * 1024)
                    var lastEmitTime = 0L

                    _status.value = UpdateStatus.Downloading(available.release, downloaded, total)
                    onProgress(downloaded, total)

                    body.byteStream().use { input ->
                        FileOutputStream(partApk, isResumed206).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitTime >= 140L || (total > 0L && downloaded >= total)) {
                                    lastEmitTime = now
                                    _status.value = UpdateStatus.Downloading(available.release, downloaded, total)
                                    onProgress(downloaded, total)
                                }
                            }
                            output.flush()
                        }
                    }

                    val expectedSha = extractSha256Hex(available.expectedSha256)
                        ?: fetchSha256Text("${available.downloadUrl}.sha256")
                        ?: ""
                    val computedSha = computeSha256(partApk)

                    if (requireVerifiedChecksum && expectedSha.isEmpty()) {
                        partApk.delete()
                        error("APK SHA-256 checksum is missing; refusing unverified update package")
                    }
                    if (expectedSha.isNotEmpty() && computedSha != expectedSha) {
                        partApk.delete()
                        error("APK checksum mismatch! Expected $expectedSha, got $computedSha")
                    }

                    validateApkArchive(partApk)

                    // Remove older cached APKs to preserve storage space
                    updatesDir.listFiles()?.forEach { old ->
                        if (old.isFile && old.name != targetApk.name && old.name != partApk.name) {
                            old.delete()
                        }
                    }

                    if (targetApk.exists()) targetApk.delete()
                    if (!partApk.renameTo(targetApk)) {
                        partApk.copyTo(targetApk, overwrite = true)
                        partApk.delete()
                    }

                    UpdateStatus.ReadyToInstall(
                        release = available.release,
                        localApkPath = targetApk.absolutePath,
                        verifiedSha256 = computedSha,
                        fileSizeBytes = targetApk.length(),
                    )
                }
            }

            val finalState = outcome.getOrElse { err ->
                UpdateStatus.Error(
                    message = err.message ?: "APK download failed",
                    fallbackUrl = available.releaseUrl.ifBlank { releasesPageUrl },
                )
            }
            _status.value = finalState
            finalState
        }
    }

    fun clearCachedUpdates() {
        clearCachedUpdatesInternal()
        _status.value = UpdateStatus.Idle
    }

    private fun clearCachedUpdatesInternal(): Long {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return 0L
        var reclaimed = 0L
        updatesDir.listFiles()?.forEach { file ->
            val len = file.length()
            if (file.deleteRecursively()) {
                reclaimed += len
            }
        }
        return reclaimed
    }

    /**
     * Deletes previously installed update APKs (versionCode <= currentVersionCode),
     * corrupted/foreign APKs, and expired partial downloads so repeated auto-updates never bloat storage.
     */
    fun cleanupStaleUpdatesOnStartup(
        stalePartMaxAgeMillis: Long = TimeUnit.DAYS.toMillis(2),
    ): Long {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return 0L
        val now = System.currentTimeMillis()
        var reclaimed = 0L
        val validPendingApks = mutableListOf<Pair<File, Int>>()

        updatesDir.listFiles()?.forEach { file ->
            if (!file.isFile) {
                val size = file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                if (file.deleteRecursively()) reclaimed += size
                return@forEach
            }
            val nameLower = file.name.lowercase(Locale.ROOT)
            val len = file.length()
            val age = now - file.lastModified()
            when {
                nameLower.endsWith(".part") -> {
                    if (age > stalePartMaxAgeMillis || len <= 0L) {
                        if (file.delete()) reclaimed += len
                    }
                }
                nameLower.endsWith(".apk") -> {
                    val pkgInfo = runCatching {
                        context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
                    }.getOrNull()
                    val apkVersionCode: Int? = pkgInfo?.let { info ->
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            info.longVersionCode.toInt()
                        } else {
                            @Suppress("DEPRECATION")
                            info.versionCode
                        }
                    } ?: parseSemverVersionCode(file.name)

                    val isForeignPackage = pkgInfo != null && pkgInfo.packageName != context.packageName
                    val isAlreadyInstalledOrOlder = apkVersionCode != null && apkVersionCode <= currentVersionCode
                    val isOldUnreadable = pkgInfo == null && age > TimeUnit.HOURS.toMillis(12)

                    if (isForeignPackage || isAlreadyInstalledOrOlder || isOldUnreadable || len <= 0L) {
                        if (file.delete()) reclaimed += len
                    } else {
                        validPendingApks.add(file to (apkVersionCode ?: 0))
                    }
                }
                else -> {
                    if (file.delete()) reclaimed += len
                }
            }
        }

        // Keep at most 1 newest pending update APK; prune any older staged installers
        if (validPendingApks.size > 1) {
            val newest = validPendingApks.maxByOrNull { it.second }?.first
            for ((file, _) in validPendingApks) {
                if (file != newest) {
                    val len = file.length()
                    if (file.delete()) reclaimed += len
                }
            }
        }
        return reclaimed
    }

    fun resetStatus() {
        _status.value = UpdateStatus.Idle
    }

    private fun fetchGitHubReleases(): List<GitHubReleaseDto> {
        val request = Request.Builder()
            .url(releasesApiUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "NexoFile/$currentVersionName")
            .build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("GitHub API HTTP ${resp.code}")
            val body = resp.body?.string() ?: error("Empty GitHub releases response")
            json.decodeFromString<List<GitHubReleaseDto>>(body)
        }
    }

    private fun fetchVersionManifest(): RemoteVersionManifest {
        val request = Request.Builder()
            .url(manifestUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Cache-Control", "no-cache")
            .header("Accept", "application/json")
            .header("User-Agent", "NexoFile/$currentVersionName")
            .build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} while checking updates")
            val bodyStr = resp.body?.string() ?: error("Empty response from update manifest")
            json.decodeFromString<RemoteVersionManifest>(bodyStr)
        }
    }

    private data class HeadProbeResult(val exists: Boolean, val contentLength: Long)

    private fun probeAssetHead(url: String): HeadProbeResult {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "NexoFile/$currentVersionName")
                .build()
            client.newCall(req).execute().use { resp ->
                HeadProbeResult(
                    exists = resp.isSuccessful,
                    contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                )
            }
        }.getOrDefault(HeadProbeResult(exists = false, contentLength = -1L))
    }

    private fun fetchSha256Text(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .header("User-Agent", "NexoFile/$currentVersionName")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                extractSha256Hex(resp.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    private fun findValidCachedApk(
        available: UpdateStatus.UpdateAvailable,
        requireVerifiedChecksum: Boolean = true,
    ): UpdateStatus.ReadyToInstall? {
        val updatesDir = File(context.cacheDir, "updates")
        val targetApk = File(updatesDir, available.release.apkName)
        if (!targetApk.exists() || targetApk.length() <= 0L) return null
        if (available.expectedSizeBytes > 0L && targetApk.length() != available.expectedSizeBytes) return null
        val computedSha = runCatching { computeSha256(targetApk) }.getOrNull() ?: return null
        val expected = extractSha256Hex(available.expectedSha256)
        if (requireVerifiedChecksum && expected == null) {
            return null
        }
        if (expected != null && computedSha != expected) {
            targetApk.delete()
            return null
        }
        if (runCatching { validateApkArchive(targetApk) }.isFailure) {
            targetApk.delete()
            return null
        }
        return UpdateStatus.ReadyToInstall(
            release = available.release,
            localApkPath = targetApk.absolutePath,
            verifiedSha256 = computedSha,
            fileSizeBytes = targetApk.length(),
        )
    }

    private fun validateApkArchive(file: File) {
        if (!file.exists() || file.length() < 4L) {
            error("Downloaded update file is empty or incomplete")
        }
        val magic = ByteArray(2)
        FileInputStream(file).use { input ->
            if (input.read(magic) < 2) error("Invalid APK header")
        }
        if (magic[0] != 'P'.code.toByte() || magic[1] != 'K'.code.toByte()) {
            file.delete()
            error("Downloaded file is not a valid APK package")
        }
        val pkgInfo = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }.getOrNull()
        if (pkgInfo != null && pkgInfo.packageName != context.packageName) {
            file.delete()
            error("Package mismatch (${pkgInfo.packageName} != ${context.packageName})")
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(32 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun pickApkAsset(dto: GitHubReleaseDto, manifest: RemoteVersionManifest?): GitHubAssetDto? {
        val apks = dto.assets.filter { it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank() }
        if (apks.isEmpty()) return null
        val manifestNames = listOfNotNull(manifest?.stable?.apkName, manifest?.beta?.apkName)
        return apks.firstOrNull { asset -> manifestNames.any { it.equals(asset.name, ignoreCase = true) } }
            ?: apks.first()
    }

    private fun parseVersionCodeFromBody(body: String): Int? {
        val match = Regex("""versionCode[:\s]+(\d+)""", RegexOption.IGNORE_CASE).find(body)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun parseSemverVersionCode(tag: String): Int? {
        val m = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:[-.]beta\.?(\d+))?""", RegexOption.IGNORE_CASE)
            .find(tag.trim()) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: return null
        val patch = m.groupValues[3].toIntOrNull() ?: return null
        val beta = m.groupValues[4].toIntOrNull()
        return major * 10000 + minor * 100 + patch + (beta ?: 0)
    }

    private fun extractSha256FromBody(body: String): String? {
        val m = Regex("""SHA-?256[:\s`]*([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE).find(body)
        return m?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    private fun extractSha256Hex(raw: String): String? {
        val m = Regex("""\b([0-9a-fA-F]{64})\b""").find(raw.trim())
        return m?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    private fun cleanReleaseNotes(body: String): String {
        return body.lines()
            .filterNot { it.trimStart().startsWith("SHA-256:", ignoreCase = true) }
            .joinToString("\n")
            .trim()
    }

    private fun friendlyNetworkError(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            msg.contains("403") -> "GitHub API rate limit reached. Please retry shortly or open Releases."
            msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("UnknownHostException", ignoreCase = true) ->
                "No internet connection while checking for updates."
            msg.contains("timeout", ignoreCase = true) ->
                "Connection timed out while contacting GitHub."
            msg.isNotBlank() -> msg
            else -> "Update check failed"
        }
    }
}
