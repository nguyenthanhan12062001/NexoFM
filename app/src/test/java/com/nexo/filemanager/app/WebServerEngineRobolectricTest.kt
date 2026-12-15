package com.nexo.filemanager.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nexo.filemanager.core.webserver.PhpConfig
import com.nexo.filemanager.core.webserver.WebAuthConfig
import com.nexo.filemanager.core.webserver.WebAuthCredentialCodec
import com.nexo.filemanager.core.webserver.WebHostingMode
import com.nexo.filemanager.core.webserver.WebsiteProfile
import com.nexo.filemanager.fileaccess.WebServerEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebServerEngineRobolectricTest {

    private lateinit var context: Context
    private lateinit var tempRoot: File
    private var activeEngine: WebServerEngine? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempRoot = File(context.cacheDir, "webserver_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() = runBlocking {
        activeEngine?.stop()
        tempRoot.deleteRecursively()
        Unit
    }

    @Test
    fun `missing php-cgi runtime reports unavailable honestly and refuses php hosting`() = runBlocking {
        val siteDir = File(tempRoot, "site_no_php").apply { mkdirs() }
        File(siteDir, "index.php").writeText("<?php echo 'hello'; ?>")

        val engine = WebServerEngine(context).also { activeEngine = it }
        val probed = engine.phpExecutor.probeRuntime()
        assertFalse(probed.isAvailable)
        assertTrue(probed.diagnosticMessage.isNotBlank())

        val startRes = engine.start(
            WebsiteProfile(
                id = "php_missing",
                name = "PHP Site",
                rootPath = siteDir.absolutePath,
                mode = WebHostingMode.PHP,
                port = 0,
                defaultDocument = "index.php",
            )
        )
        assertTrue(startRes.isFailure)
        assertFalse(engine.status.value.isRunning)
    }

    @Test
    fun `static hosting serves html, etag 304, head, basic auth, and blocks traversal, php source, and sqlite files`(): Unit =
        runBlocking {
            val siteDir = File(tempRoot, "static_site").apply { mkdirs() }
            val secretOutside = File(tempRoot, "outside_secret.txt").apply {
                writeText("TOP_SECRET_OUTSIDE")
            }
            assertTrue(secretOutside.exists())

            File(siteDir, "index.html").writeText("<h1>Hello Static Nexo</h1>")
            File(siteDir, "style.css").writeText("body { color: #123; }")
            File(siteDir, "config.php").writeText("<?php echo 'secret'; ?>")
            val subdir = File(siteDir, "subdir").apply { mkdirs() }
            File(subdir, "note.txt").writeText("inside-subdir")

            val engine = WebServerEngine(context).also { activeEngine = it }
            val dbRes = engine.createSqliteDatabaseFile(siteDir.absolutePath, "app.sqlite")
            assertTrue(dbRes.isSuccess)
            assertTrue(File(siteDir, "app.sqlite").exists())

            val profile = WebsiteProfile(
                id = "static_1",
                name = "Static Test",
                rootPath = siteDir.absolutePath,
                mode = WebHostingMode.STATIC,
                port = 0,
                defaultDocument = "index.html",
                directoryListing = false,
                bindLanOnly = true,
            )
            val status = engine.start(profile).getOrThrow()
            val baseUrl = "http://127.0.0.1:${status.port}"

            // 1. GET default doc / -> 200 OK with text/html & ETag
            val home = httpRequest("$baseUrl/", method = "GET")
            assertEquals(200, home.code)
            assertTrue(home.body.contains("Hello Static Nexo"))
            assertTrue(home.contentType.startsWith("text/html"))
            val etag = home.headers["ETag"]?.firstOrNull() ?: ""
            assertTrue(etag.isNotBlank())

            // 2. Conditional GET with If-None-Match -> 304 Not Modified
            val notModified = httpRequest("$baseUrl/", method = "GET", headers = mapOf("If-None-Match" to etag))
            assertEquals(304, notModified.code)
            assertEquals("", notModified.body)

            // 3. HEAD returns 200 and empty body
            val headCss = httpRequest("$baseUrl/style.css", method = "HEAD")
            assertEquals(200, headCss.code)
            assertTrue(headCss.contentType.startsWith("text/css"))
            assertEquals("", headCss.body)

            // 4. Static mode MUST block .php source exposure
            val phpInStatic = httpRequest("$baseUrl/config.php", method = "GET")
            assertEquals(403, phpInStatic.code)

            // 5. SQLite database files MUST NOT be downloadable over HTTP
            val dbDownload = httpRequest("$baseUrl/app.sqlite", method = "GET")
            assertEquals(403, dbDownload.code)

            // 6. Path traversal outside root MUST be blocked (403)
            val traversal = httpRequest("$baseUrl/%2e%2e/outside_secret.txt", method = "GET")
            assertEquals(403, traversal.code)
            assertFalse(traversal.body.contains("TOP_SECRET_OUTSIDE"))

            // 7. Directory listing disabled -> 403
            val dirNoListing = httpRequest("$baseUrl/subdir/", method = "GET")
            assertEquals(403, dirNoListing.code)

            // 8. Missing file -> 404
            val missing = httpRequest("$baseUrl/does-not-exist.html", method = "GET")
            assertEquals(404, missing.code)

            // 9. Restart with directoryListing + HTTP Basic Auth enabled
            engine.start(
                profile.copy(
                    directoryListing = true,
                    authConfig = WebAuthConfig(
                        enabled = true,
                        username = "dev",
                        passwordSaltAndHash = WebAuthCredentialCodec.hashPassword("s3cr3t!"),
                    ),
                )
            ).getOrThrow().also { authStatus ->
                val authBase = "http://127.0.0.1:${authStatus.port}"
                val unauth = httpRequest("$authBase/subdir/", method = "GET")
                assertEquals(401, unauth.code)

                val wrongAuth = httpRequest(
                    "$authBase/subdir/",
                    headers = mapOf("Authorization" to basicHeader("dev", "wrong")),
                )
                assertEquals(401, wrongAuth.code)

                val okListing = httpRequest(
                    "$authBase/subdir/",
                    headers = mapOf("Authorization" to basicHeader("dev", "s3cr3t!")),
                )
                assertEquals(200, okListing.code)
                assertTrue(okListing.body.contains("note.txt"))
            }
            Unit
        }

    @Test
    fun `php cgi pipeline probes runtime, builds sandboxed php ini, and forwards CGI headers and POST body`(): Unit =
        runBlocking {
            val siteDir = File(tempRoot, "php_site").apply { mkdirs() }
            File(siteDir, "api.php").writeText("<?php // handled by test CGI harness ?>")

            // Executable POSIX shell CGI harness simulating php-cgi -v, -m, and CGI/1.1 request execution
            val harness = File(tempRoot, "fake_php_cgi.sh").apply {
                writeText(
                    """
                    #!/bin/sh
                    if [ "$1" = "-v" ]; then
                      echo "PHP 8.3.17 (cgi-fcgi) (built: Jan 01 2026 00:00:00)"
                      exit 0
                    fi
                    if [ "$1" = "-m" ]; then
                      echo "[PHP Modules]"
                      echo "PDO"
                      echo "pdo_sqlite"
                      echo "session"
                      echo "openssl"
                      exit 0
                    fi
                    BODY=""
                    if [ "${'$'}{CONTENT_LENGTH:-0}" -gt 0 ] 2>/dev/null; then
                      BODY="$(cat)"
                    fi
                    printf "Status: 201 Created\r\n"
                    printf "Content-Type: application/json\r\n"
                    printf "Set-Cookie: NEXO_SESS=ok123; Path=/\r\n\r\n"
                    printf '{"method":"%s","script":"%s","path_info":"%s","query":"%s","custom_hdr":"%s","body":"%s"}' \
                      "${'$'}REQUEST_METHOD" "${'$'}SCRIPT_NAME" "${'$'}PATH_INFO" "${'$'}QUERY_STRING" "${'$'}HTTP_X_TEST" "${'$'}BODY"
                    """.trimIndent()
                )
                setExecutable(true)
            }

            val engine = WebServerEngine(
                context = context,
                phpBinaryOverride = harness.absolutePath,
            ).also { activeEngine = it }

            val profile = WebsiteProfile(
                id = "php_site_1",
                name = "PHP Harness Site",
                rootPath = siteDir.absolutePath,
                mode = WebHostingMode.PHP,
                port = 0,
                defaultDocument = "api.php",
                phpConfig = PhpConfig(
                    memoryLimitMb = 128,
                    maxExecutionTimeSec = 20,
                    uploadMaxFilesizeMb = 16,
                    postMaxSizeMb = 32,
                    customIniDirectives = "open_basedir = /etc\ndate.timezone = Asia/Ho_Chi_Minh",
                ),
            )

            val runtimeInfo = engine.phpExecutor.probeRuntime()
            assertTrue(runtimeInfo.isAvailable)
            assertEquals("8.3.17", runtimeInfo.versionString)
            assertEquals("cgi-fcgi", runtimeInfo.sapiName)
            assertTrue("pdo_sqlite" in runtimeInfo.extensions)

            // Verify generated php.ini enforces open_basedir & blocks customIni override of open_basedir
            val iniFile = engine.phpExecutor.prepareProfileWorkspace(profile, siteDir.canonicalPath)
            val iniText = iniFile.readText()
            assertTrue(iniText.contains("cgi.force_redirect = 0"))
            assertTrue(iniText.contains("open_basedir = \"${siteDir.canonicalPath}:"))
            assertTrue(iniText.contains("date.timezone = Asia/Ho_Chi_Minh"))
            assertFalse(iniText.contains("open_basedir = /etc"))

            val started = engine.start(profile).getOrThrow()
            val resp = httpRequest(
                url = "http://127.0.0.1:${started.port}/api.php/users/42?filter=active",
                method = "POST",
                headers = mapOf(
                    "Content-Type" to "text/plain",
                    "X-Test" to "nexo-cgi",
                ),
                body = "payload=sqlite",
            )
            assertEquals(201, resp.code)
            assertTrue(resp.contentType.startsWith("application/json"))
            assertEquals("NEXO_SESS=ok123; Path=/", resp.headers["Set-Cookie"]?.firstOrNull())
            assertTrue(resp.body.contains("\"method\":\"POST\""))
            assertTrue(resp.body.contains("\"script\":\"/api.php\""))
            assertTrue(resp.body.contains("\"path_info\":\"/users/42\""))
            assertTrue(resp.body.contains("\"query\":\"filter=active\""))
            assertTrue(resp.body.contains("\"custom_hdr\":\"nexo-cgi\""))
            assertTrue(resp.body.contains("\"body\":\"payload=sqlite\""))
            Unit
        }

    private data class HttpResp(
        val code: Int,
        val contentType: String,
        val headers: Map<String, List<String>>,
        val body: String,
    )

    private fun basicHeader(user: String, pass: String): String {
        val token = Base64.getEncoder().encodeToString("$user:$pass".toByteArray(Charsets.UTF_8))
        return "Basic $token"
    }

    private fun httpRequest(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): HttpResp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 4000
            readTimeout = 4000
            instanceFollowRedirects = false
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code >= 400) conn.errorStream else conn.inputStream
        val bodyText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val respHeaders = conn.headerFields.filterKeys { it != null }
        val ct = conn.contentType.orEmpty()
        conn.disconnect()
        return HttpResp(code = code, contentType = ct, headers = respHeaders, body = bodyText)
    }
}
