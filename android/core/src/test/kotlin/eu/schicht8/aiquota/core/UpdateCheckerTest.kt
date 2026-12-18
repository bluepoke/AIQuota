package eu.schicht8.aiquota.core

import kotlinx.coroutines.test.runTest
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class UpdateCheckerTest {
    private val releases = """
        [
          { "tag_name": "v2.1.1", "draft": false, "prerelease": false, "assets": [] },
          { "tag_name": "android-v1.1.0", "draft": false, "prerelease": false, "assets": [
              { "name": "AIQuota-Android-1.1.0.apk", "size": 9000000,
                "browser_download_url": "https://github.com/bluepoke/AIQuota/releases/download/android-v1.1.0/AIQuota-Android-1.1.0.apk" },
              { "name": "AIQuota-Android-1.1.0.apk.sha256", "size": 91,
                "browser_download_url": "https://github.com/bluepoke/AIQuota/releases/download/android-v1.1.0/AIQuota-Android-1.1.0.apk.sha256" }
          ] }
        ]
    """

    @Test
    fun `finds a newer release, asking GitHub over HTTPS as plain AIQuota`() = runTest {
        val transport = FakeTransport(HttpResponse(200, emptyMap(), releases))

        val result = UpdateChecker(transport, installed = AppVersion(1, 0, 0)).check()

        assertEquals(AppVersion(1, 1, 0), assertIs<UpdateCheckResult.Available>(result).release.version)
        val request = transport.requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://api.github.com/repos/bluepoke/AIQuota/releases?per_page=100", request.url)
        assertEquals("AIQuota", request.headers["User-Agent"])
    }

    @Test
    fun `is up to date on the newest version, or a newer one`() = runTest {
        val transport = FakeTransport(HttpResponse(200, emptyMap(), releases))

        assertEquals(UpdateCheckResult.UpToDate, UpdateChecker(transport, installed = AppVersion(1, 1, 0)).check())
        assertEquals(UpdateCheckResult.UpToDate, UpdateChecker(transport, installed = AppVersion(1, 2, 0)).check())
        assertEquals(UpdateCheckResult.UpToDate, UpdateChecker(FakeTransport(HttpResponse(200, emptyMap(), "[]")), AppVersion(1, 0, 0)).check())
    }

    @Test
    fun `says why the check failed`() = runTest {
        suspend fun check(transport: FakeTransport) = UpdateChecker(transport, AppVersion(1, 0, 0)).check()

        assertEquals(UpdateCheckResult.Failed(FetchError.Http(403)), check(FakeTransport(HttpResponse(403, emptyMap(), "rate limit"))))
        assertEquals(UpdateCheckResult.Failed(FetchError.Http(429)), check(FakeTransport(HttpResponse(429, emptyMap(), ""))))
        assertEquals(UpdateCheckResult.Failed(FetchError.NoInternet), check(FakeTransport(failure = UnknownHostException("api.github.com"))))
        assertEquals(UpdateCheckResult.Failed(FetchError.UnexpectedFormat), check(FakeTransport(HttpResponse(200, emptyMap(), "<html>"))))
        assertEquals(UpdateCheckResult.Failed(FetchError.UnexpectedFormat), check(FakeTransport(HttpResponse(200, emptyMap(), "{}"))))
    }
}
