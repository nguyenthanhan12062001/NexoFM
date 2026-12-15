package com.nexo.filemanager.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.core.versioning.UpdateChannel
import com.nexo.filemanager.core.versioning.UpdateStatus
import com.nexo.filemanager.fileaccess.GitHubAutoUpdater
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubAutoUpdaterRobolectricTest {

    private fun buildClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun jsonResponse(req: okhttp3.Request, code: Int, body: String): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun bytesResponse(req: okhttp3.Request, code: Int, bytes: ByteArray): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
            .build()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `manifest ahead without published release resolves UpToDate instead of 404`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manifestJson = """
            {
              "schemaVersion": 1,
              "repository": "nguyenthanhan12062001/NexoFM",
              "defaultChannel": "stable",
              "stable": {
                "versionName": "2.0.0",
                "versionCode": 20000,
                "minimumSupportedVersionCode": 10000,
                "releaseDate": "2026-12-09",
                "tag": "v2.0.0",
                "status": "released",
                "apkName": "nexo-file-stable-2.0.0.apk",
                "sha256": ""
              },
              "beta": {
                "versionName": "2.1.0-beta.1",
                "versionCode": 20101,
                "minimumSupportedVersionCode": 10000,
                "releaseDate": "2026-12-09",
                "tag": "v2.1.0-beta.1",
                "status": "prerelease",
                "apkName": "nexo-file-beta-2.1.0-beta.1.apk",
                "sha256": ""
              }
            }
        """.trimIndent()

        val client = buildClient { req ->
            when {
                req.url.encodedPath.endsWith("/releases") -> jsonResponse(req, 200, "[]")
                req.url.encodedPath.endsWith("/version.json") -> jsonResponse(req, 200, manifestJson)
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val updater = GitHubAutoUpdater(
            context = context,
            currentVersionCode = 10202,
            currentVersionName = "1.2.0",
            customClient = client,
        )

        val status = updater.checkForUpdate(UpdateChannel.STABLE, silent = false)
        assertTrue(status is UpdateStatus.UpToDate)
    }

    @Test
    fun `discovers release asset fetches sha256 downloads verifies and caches apk`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fakeApkBytes = "PK\u0003\u0004fake-nexo-apk-payload-2.0.0".toByteArray()
        val expectedSha = sha256Hex(fakeApkBytes)

        val releasesJson = """
            [
              {
                "tag_name": "v2.0.0",
                "name": "Nexo File v2.0.0 (Stable)",
                "prerelease": false,
                "draft": false,
                "html_url": "https://github.com/nguyenthanhan12062001/NexoFM/releases/tag/v2.0.0",
                "published_at": "2026-12-09T03:00:00Z",
                "body": "Stable Release v2.0.0 (versionCode: 20000)",
                "assets": [
                  {
                    "name": "nexo-file-stable-2.0.0.apk",
                    "size": ${fakeApkBytes.size},
                    "browser_download_url": "https://github.com/nguyenthanhan12062001/NexoFM/releases/download/v2.0.0/nexo-file-stable-2.0.0.apk"
                  },
                  {
                    "name": "nexo-file-stable-2.0.0.apk.sha256",
                    "size": 96,
                    "browser_download_url": "https://github.com/nguyenthanhan12062001/NexoFM/releases/download/v2.0.0/nexo-file-stable-2.0.0.apk.sha256"
                  }
                ]
              }
            ]
        """.trimIndent()

        var apkDownloadCount = 0
        val client = buildClient { req ->
            when {
                req.url.encodedPath.endsWith("/releases") -> jsonResponse(req, 200, releasesJson)
                req.url.encodedPath.endsWith("/version.json") -> jsonResponse(req, 404, "{}")
                req.url.encodedPath.endsWith(".apk.sha256") -> jsonResponse(req, 200, "$expectedSha  nexo-file-stable-2.0.0.apk\n")
                req.url.encodedPath.endsWith(".apk") -> {
                    apkDownloadCount++
                    bytesResponse(req, 200, fakeApkBytes)
                }
                else -> jsonResponse(req, 404, "{}")
            }
        }

        val updater = GitHubAutoUpdater(
            context = context,
            currentVersionCode = 10202,
            currentVersionName = "1.2.0",
            customClient = client,
        )
        updater.clearCachedUpdates()

        val checkStatus = updater.checkForUpdate(UpdateChannel.STABLE, silent = false)
        assertTrue(checkStatus is UpdateStatus.UpdateAvailable)
        val avail = checkStatus as UpdateStatus.UpdateAvailable
        assertEquals(expectedSha, avail.expectedSha256)
        assertEquals(fakeApkBytes.size.toLong(), avail.expectedSizeBytes)

        val downloaded = updater.downloadAndVerify(avail)
        assertTrue(downloaded is UpdateStatus.ReadyToInstall)
        val ready = downloaded as UpdateStatus.ReadyToInstall
        assertEquals(expectedSha, ready.verifiedSha256)
        assertTrue(File(ready.localApkPath).exists())
        assertEquals(1, apkDownloadCount)

        // Second check reuses cached verified APK directly without hitting download again
        val recheck = updater.checkForUpdate(UpdateChannel.STABLE, silent = false)
        assertTrue(recheck is UpdateStatus.ReadyToInstall)
        updater.clearCachedUpdates()
    }

    @Test
    fun `silent offline check preserves Idle instead of surfacing error`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val client = buildClient { req -> jsonResponse(req, 503, "offline") }

        val updater = GitHubAutoUpdater(
            context = context,
            currentVersionCode = 20000,
            currentVersionName = "2.0.0",
            customClient = client,
        )

        val status = updater.checkForUpdate(UpdateChannel.STABLE, silent = true)
        assertTrue(status is UpdateStatus.Idle)
    }

    @Test
    fun `cleanupStaleUpdatesOnStartup removes already-installed apks and expired part files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { it.deleteRecursively() }

        val oldInstalledApk = File(updatesDir, "nexo-file-stable-2.8.0.apk").apply {
            writeBytes(ByteArray(1024))
        }
        val currentInstalledApk = File(updatesDir, "nexo-file-stable-2.9.0.apk").apply {
            writeBytes(ByteArray(1024))
        }
        val stalePart = File(updatesDir, "nexo-file-stable-2.8.0.apk.part").apply {
            writeBytes(ByteArray(512))
            setLastModified(System.currentTimeMillis() - 3L * 24L * 3600L * 1000L)
        }
        val futureApk = File(updatesDir, "nexo-file-stable-3.0.0.apk").apply {
            writeBytes(ByteArray(2048))
        }

        val updater = GitHubAutoUpdater(
            context = context,
            currentVersionCode = 20902,
            currentVersionName = "2.9.0",
            customClient = buildClient { req -> jsonResponse(req, 503, "offline") },
        )

        val reclaimed = updater.cleanupStaleUpdatesOnStartup()
        assertTrue(reclaimed >= 2560L)
        assertTrue(!oldInstalledApk.exists())
        assertTrue(!currentInstalledApk.exists())
        assertTrue(!stalePart.exists())
        assertTrue(futureApk.exists())

        updater.clearCachedUpdates()
    }

    @Test
    fun `downloadAndVerify rejects empty sha256 and tampered apk payload`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val payload = "PK\u0003\u0004valid-payload".toByteArray()
        val client = buildClient { req ->
            when {
                req.url.encodedPath.endsWith(".apk.sha256") -> jsonResponse(req, 404, "missing")
                req.url.encodedPath.endsWith(".apk") -> bytesResponse(req, 200, payload)
                else -> jsonResponse(req, 404, "{}")
            }
        }
        val updater = GitHubAutoUpdater(
            context = context,
            currentVersionCode = 10000,
            currentVersionName = "1.0.0",
            customClient = client,
        )
        updater.clearCachedUpdates()

        val release = com.nexo.filemanager.core.versioning.ChannelReleaseInfo(
            versionName = "2.9.9",
            versionCode = 29900,
            minimumSupportedVersionCode = 10000,
            releaseDate = "2026-12-14",
            tag = "v2.9.9",
            status = "released",
            apkName = "nexo-file-stable-2.9.9.apk",
            sha256 = "",
        )
        val noShaAvail = UpdateStatus.UpdateAvailable(
            channel = UpdateChannel.STABLE,
            release = release,
            downloadUrl = "https://github.com/nguyenthanhan12062001/NexoFM/releases/download/v2.9.9/nexo-file-stable-2.9.9.apk",
            expectedSha256 = "",
            isMandatory = false,
            notes = "",
            expectedSizeBytes = payload.size.toLong(),
            releaseUrl = "https://github.com/nguyenthanhan12062001/NexoFM/releases/tag/v2.9.9",
        )
        val missingRes = updater.downloadAndVerify(noShaAvail)
        assertTrue(missingRes is UpdateStatus.Error)
        assertTrue((missingRes as UpdateStatus.Error).message.contains("SHA-256", ignoreCase = true))

        val badShaAvail = noShaAvail.copy(expectedSha256 = "0".repeat(64))
        val mismatchRes = updater.downloadAndVerify(badShaAvail)
        assertTrue(mismatchRes is UpdateStatus.Error)
        assertTrue((mismatchRes as UpdateStatus.Error).message.contains("mismatch", ignoreCase = true))

        updater.clearCachedUpdates()
    }
}
