package eu.schicht8.aiquota.core

import kotlinx.coroutines.test.runTest
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** What an unsuccessful token refresh means for the account's sign-in. */
class TokenRefreshTest {
    private val now = Instant.parse("2026-11-24T10:00:00Z")
    private val expired = TokenSet("old", "refresh-1", now.minusSeconds(60), null)
    private val tokens = InMemoryTokenStore().apply { save("work", expired) }

    /** Fetches the usage with an expired token, whose refresh is answered with [answer]. */
    private suspend fun fetch(answer: HttpResponse): UsageFetchResult {
        val transport = FakeTransport(answer)
        val oauth = OAuthClient(transport, tokens, clock = { now })
        return UsageApiClient(transport, oauth, userAgent = { "test" }, clock = { now }).fetch("work").also {
            assertEquals(listOf("POST"), transport.requests.map { request -> request.method }, "without a token the usage isn't asked")
        }
    }

    private fun answer(status: Int, headers: Map<String, String> = emptyMap()) = HttpResponse(status, headers, "")

    @Test
    fun `a rejected refresh token needs a new login`() = runTest {
        for (status in listOf(400, 401)) {
            tokens.save("work", expired)

            assertEquals(UsageFetchStatus.NotLoggedIn, fetch(answer(status)).status)
            assertEquals(null, tokens.load("work"))
        }
    }

    @Test
    fun `a temporary error keeps the sign-in and is shown like a network error`() = runTest {
        for (status in listOf(403, 408, 500, 503)) {
            assertEquals(UsageFetchResult(UsageFetchStatus.NetworkError, error = FetchError.Http(status)), fetch(answer(status)))
            assertEquals(expired, tokens.load("work"), "HTTP $status")
        }
    }

    @Test
    fun `an answer without a token keeps the sign-in and says so`() = runTest {
        for (body in listOf("", "{}")) {
            val result = fetch(HttpResponse(200, emptyMap(), body))

            assertEquals(UsageFetchResult(UsageFetchStatus.NetworkError, error = FetchError.EmptyTokenResponse), result)
            assertEquals(expired, tokens.load("work"))
        }
    }

    @Test
    fun `a rate-limited refresh keeps the sign-in and waits as long as the server asks`() = runTest {
        val result = fetch(answer(429, mapOf("retry-after" to "120")))

        assertEquals(
            UsageFetchResult(UsageFetchStatus.NetworkError, error = FetchError.Http(429), rateLimited = true, retryAfter = Duration.ofMinutes(2)),
            result,
        )
        assertEquals(expired, tokens.load("work"))
    }
}
