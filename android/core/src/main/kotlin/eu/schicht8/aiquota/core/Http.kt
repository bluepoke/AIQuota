package eu.schicht8.aiquota.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

data class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

/** [headers] are keyed by lower-case name. */
data class HttpResponse(val status: Int, val headers: Map<String, String>, val body: String) {
    val isSuccess: Boolean get() = status in 200..299

    /** How long the server asks to wait: `Retry-After` as seconds or as an HTTP date; null if
     * missing, unreadable or not in the future. */
    fun retryAfter(now: Instant): Duration? {
        val text = headers["retry-after"]?.trim() ?: return null
        val delay = text.toLongOrNull()?.let(Duration::ofSeconds)
            ?: try {
                Duration.between(now, ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
            } catch (_: DateTimeParseException) {
                null
            }
        return delay?.takeIf { !it.isNegative && !it.isZero }
    }
}

/** A request was answered with the error [status] (429: wait for [retryAfter], if given). An
 * [IOException], so a caller that doesn't care treats it like any other network error. */
class HttpStatusException(val status: Int, val retryAfter: Duration? = null) : IOException("HTTP $status")

/** Sends one HTTP request. Throws an [IOException] when no response arrives (no network,
 * timeout, TLS failure) - an HTTP error status is a normal [HttpResponse]. */
fun interface HttpTransport {
    suspend fun execute(request: HttpRequest): HttpResponse
}

/** [HttpTransport] on [HttpURLConnection] - on Android and the JVM alike, without extra
 * dependencies. */
class UrlConnectionTransport(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) : HttpTransport {
    override suspend fun execute(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        val connection = URI(request.url).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = request.method
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.instanceFollowRedirects = false
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (request.body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val body = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapKeys { it.key.lowercase() }
                .mapValues { it.value.joinToString(",") }
            HttpResponse(status, headers, body)
        } finally {
            connection.disconnect()
        }
    }
}
