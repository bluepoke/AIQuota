package eu.schicht8.aiquota.core

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UpdateDownloaderTest {
    private val apkBytes = ByteArray(300_000) { (it * 31 % 251).toByte() }
    private val apkSha256 = MessageDigest.getInstance("SHA-256").digest(apkBytes).joinToString("") { "%02x".format(it) }
    private val installed = ApkInfo("eu.schicht8.aiquota", versionCode = 10000, signers = setOf("cert-a"))
    private val newer = ApkInfo("eu.schicht8.aiquota", versionCode = 10100, signers = setOf("cert-a"))
    private val directory: File = Files.createTempDirectory("updates").toFile()
    private val userAgents = mutableListOf<String?>()

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            userAgents += exchange.requestHeaders.getFirst("User-Agent")
            val path = exchange.requestURI.path
            val (status, body, location) = routes[path] ?: Triple(404, ByteArray(0), null)
            location?.let { exchange.responseHeaders.add("Location", it) }
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        start()
    }
    private val base = "http://127.0.0.1:${server.address.port}"
    private val routes = mutableMapOf<String, Triple<Int, ByteArray, String?>>()

    private val release = AndroidRelease(
        version = AppVersion(1, 1, 0),
        releaseUrl = "https://github.com/bluepoke/AIQuota/releases/tag/android-v1.1.0",
        apkUrl = "$base/download/AIQuota-Android-1.1.0.apk",
        apkSize = apkBytes.size.toLong(),
        checksumUrl = "$base/download/AIQuota-Android-1.1.0.apk.sha256",
    )

    @AfterTest
    fun stop() {
        server.stop(0)
        directory.deleteRecursively()
    }

    private fun serve(path: String, body: ByteArray, status: Int = 200) {
        routes[path] = Triple(status, body, null)
    }

    private fun redirect(path: String, to: String) {
        routes[path] = Triple(302, ByteArray(0), to)
    }

    private fun serveRelease(checksumFile: String = "$apkSha256  AIQuota-Android-1.1.0.apk\n") {
        redirect("/download/AIQuota-Android-1.1.0.apk", "$base/assets/apk")
        serve("/assets/apk", apkBytes)
        serve("/download/AIQuota-Android-1.1.0.apk.sha256", checksumFile.toByteArray())
    }

    private fun downloader(apk: ApkInfo? = newer) = UpdateDownloader(installed, inspect = { apk })

    @Test
    fun `downloads the APK, following GitHub's redirect, and checks it`() = runTest {
        serveRelease()
        val progress = mutableListOf<Pair<Long, Long>>()

        val result = downloader().download(release, directory) { done, total -> progress += done to total }

        assertEquals(DownloadResult.Ok(DownloadedApk(AppVersion(1, 1, 0), "AIQuota-Android-1.1.0.apk", apkSha256)), result)
        assertTrue(File(directory, "AIQuota-Android-1.1.0.apk").readBytes().contentEquals(apkBytes))
        assertEquals(listOf("AIQuota-Android-1.1.0.apk"), directory.list()!!.toList())
        assertEquals(apkBytes.size.toLong() to apkBytes.size.toLong(), progress.last())
        assertTrue(progress.size > 1)
        assertEquals(setOf("AIQuota"), userAgents.toSet())
    }

    @Test
    fun `rejects a download that doesn't match its checksum`() = runTest {
        serveRelease(checksumFile = "${"0".repeat(64)}  AIQuota-Android-1.1.0.apk\n")

        assertEquals(DownloadResult.Failed(UpdateFailure.ChecksumMismatch), downloader().download(release, directory) { _, _ -> })
        assertEquals(emptyList(), directory.list()!!.toList())
    }

    @Test
    fun `rejects an unreadable checksum file`() = runTest {
        serveRelease(checksumFile = "<html>Not here</html>")

        assertEquals(DownloadResult.Failed(UpdateFailure.ChecksumUnreadable), downloader().download(release, directory) { _, _ -> })
        assertEquals(emptyList(), directory.list()!!.toList())
    }

    @Test
    fun `rejects an APK of another app, with another certificate, or not newer`() = runTest {
        serveRelease()

        suspend fun downloadAs(apk: ApkInfo?) = downloader(apk).download(release, directory) { _, _ -> }

        assertEquals(DownloadResult.Failed(UpdateFailure.OtherApp), downloadAs(newer.copy(packageName = "com.example.other")))
        assertEquals(DownloadResult.Failed(UpdateFailure.OtherCertificate), downloadAs(newer.copy(signers = setOf("cert-b"))))
        assertEquals(DownloadResult.Failed(UpdateFailure.NotNewer), downloadAs(newer.copy(versionCode = 10000)))
        assertEquals(DownloadResult.Failed(UpdateFailure.UnreadableApk), downloadAs(null))
        assertEquals(emptyList(), directory.list()!!.toList())
    }

    @Test
    fun `reports a failed download`() = runTest {
        serveRelease()
        serve("/assets/apk", ByteArray(0), status = 404)

        assertEquals(DownloadResult.Failed(UpdateFailure.Network(FetchError.Http(404))), downloader().download(release, directory) { _, _ -> })
        assertEquals(emptyList(), directory.list()!!.toList())
    }

    @Test
    fun `gives up on a redirect that leads nowhere, or in circles`() = runTest {
        serveRelease()
        val checksum = "/download/AIQuota-Android-1.1.0.apk.sha256"

        redirect(checksum, "$base$checksum")
        assertEquals(DownloadResult.Failed(UpdateFailure.TooManyRedirects), downloader().download(release, directory) { _, _ -> })

        routes[checksum] = Triple(302, ByteArray(0), null)
        assertEquals(DownloadResult.Failed(UpdateFailure.InvalidRedirect), downloader().download(release, directory) { _, _ -> })
    }

    @Test
    fun `says when the download can't be saved`() = runTest {
        serveRelease()
        // A file where the folder should be: nothing can be written into it.
        val blocked = File(directory, "updates").apply { writeText("not a folder") }

        assertEquals(DownloadResult.Failed(UpdateFailure.NotSaved), downloader().download(release, blocked) { _, _ -> })
    }

    @Test
    fun `keeps only the current download in its folder`() = runTest {
        serveRelease()
        File(directory, "AIQuota-Android-1.0.5.apk").writeText("old")

        downloader().download(release, directory) { _, _ -> }

        assertEquals(listOf("AIQuota-Android-1.1.0.apk"), directory.list()!!.toList())
    }
}
