package eu.schicht8.aiquota.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** What the checks need to know about an APK: read from the downloaded file, or from the
 * installed app. [signers] are the SHA-256 fingerprints of its signing certificates. */
data class ApkInfo(val packageName: String, val versionCode: Long, val signers: Set<String>)

/** Why an update couldn't be downloaded, or was rejected after the download. */
sealed interface UpdateFailure {
    data class Network(val error: FetchError) : UpdateFailure
    /** A redirect without a target, or away from HTTPS. */
    data object InvalidRedirect : UpdateFailure
    data object TooManyRedirects : UpdateFailure
    /** Writing the file failed, e.g. because the storage is full. */
    data object NotSaved : UpdateFailure
    data object ChecksumUnreadable : UpdateFailure
    data object ChecksumMismatch : UpdateFailure
    data object UnreadableApk : UpdateFailure
    data object OtherApp : UpdateFailure
    data object OtherCertificate : UpdateFailure
    data object NotNewer : UpdateFailure
}

sealed interface DownloadResult {
    data class Ok(val apk: DownloadedApk) : DownloadResult
    data class Failed(val reason: UpdateFailure) : DownloadResult
}

/**
 * Downloads a release's APK into a folder that holds only the current download, and keeps it
 * only if it matches the `.sha256` file published with it and is an update of the [installed]
 * app: the same application ID, signed with the same certificates, and a higher versionCode.
 * Anything else is deleted. [inspect] reads an APK file (Android's PackageManager); null if it
 * can't be read.
 *
 * Redirects are followed (GitHub's download links redirect to its file host), but never from
 * HTTPS to plain HTTP. Requests carry only [UPDATE_USER_AGENT]. Cancelling the coroutine stops
 * the download and deletes what was downloaded. Uses [HttpURLConnection] directly rather than
 * [HttpTransport], which reads a whole response into a string: the APK is streamed to disk.
 */
class UpdateDownloader(
    private val installed: ApkInfo,
    private val inspect: (File) -> ApkInfo?,
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000,
) {
    suspend fun download(release: AndroidRelease, directory: File, onProgress: (done: Long, total: Long) -> Unit): DownloadResult =
        withContext(Dispatchers.IO) {
            directory.mkdirs()
            directory.listFiles()?.forEach(File::deleteRecursively)
            val target = File(directory, release.apkName)
            val partial = File(directory, release.apkName + ".part")
            var kept = false
            try {
                val expected = when (val checksum = readChecksum(release)) {
                    is Checked.Failed -> return@withContext DownloadResult.Failed(checksum.reason)
                    is Checked.Value -> checksum.sha256
                }
                val actual = when (val apk = downloadApk(release, partial, onProgress)) {
                    is Checked.Failed -> return@withContext DownloadResult.Failed(apk.reason)
                    is Checked.Value -> apk.sha256
                }
                if (actual != expected) return@withContext DownloadResult.Failed(UpdateFailure.ChecksumMismatch)
                if (!partial.renameTo(target)) return@withContext DownloadResult.Failed(UpdateFailure.NotSaved)
                rejection(inspect(target))?.let { return@withContext DownloadResult.Failed(it) }
                kept = true
                DownloadResult.Ok(DownloadedApk(release.version, target.name, actual))
            } catch (_: NotSavedException) {
                DownloadResult.Failed(UpdateFailure.NotSaved)
            } catch (e: IOException) {
                DownloadResult.Failed(UpdateFailure.Network(fetchErrorOf(e)))
            } finally {
                if (!kept) directory.listFiles()?.forEach(File::deleteRecursively)
            }
        }

    private fun rejection(apk: ApkInfo?): UpdateFailure? = when {
        apk == null -> UpdateFailure.UnreadableApk
        apk.packageName != installed.packageName -> UpdateFailure.OtherApp
        apk.signers.isEmpty() || apk.signers != installed.signers -> UpdateFailure.OtherCertificate
        apk.versionCode <= installed.versionCode -> UpdateFailure.NotNewer
        else -> null
    }

    private sealed interface Checked {
        data class Value(val sha256: String) : Checked
        data class Failed(val reason: UpdateFailure) : Checked
    }

    /** The `.sha256` file as `sha256sum` writes it: "<64 hex digits>  <file name>". */
    private suspend fun readChecksum(release: AndroidRelease): Checked = open(release.checksumUrl) { connection ->
        // Not readNBytes(): Android has it only from API 33.
        val text = connection.inputStream.use { input ->
            val buffer = ByteArray(MAX_CHECKSUM_FILE)
            var size = 0
            while (size < buffer.size) {
                val read = input.read(buffer, size, buffer.size - size)
                if (read < 0) break
                size += read
            }
            String(buffer, 0, size, Charsets.UTF_8)
        }
        val parts = text.trim().split(Regex("""\s+"""))
        val hash = parts.firstOrNull()?.lowercase()
        val name = parts.getOrNull(1)?.removePrefix("*")
        if (hash != null && SHA256.matches(hash) && (name == null || name == release.apkName)) Checked.Value(hash)
        else Checked.Failed(UpdateFailure.ChecksumUnreadable)
    }

    private suspend fun downloadApk(release: AndroidRelease, file: File, onProgress: (Long, Long) -> Unit): Checked =
        open(release.apkUrl) { connection ->
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            onProgress(0, total)
            connection.inputStream.use { input ->
                saving { file.outputStream() }.use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        saving { output.write(buffer, 0, read) }
                        digest.update(buffer, 0, read)
                        done += read
                        onProgress(done, maxOf(total, done))
                    }
                }
            }
            Checked.Value(digest.digest().toHex())
        }

    /** Runs [write], telling its errors apart from those of the connection. */
    private inline fun <T> saving(write: () -> T): T = try {
        write()
    } catch (e: IOException) {
        throw NotSavedException(e)
    }

    private class NotSavedException(cause: IOException) : IOException(cause)

    /** GETs [url], following up to [MAX_REDIRECTS] redirects, and hands a successful response
     * to [read]; an HTTP error or a redirect that can't be followed is a [Checked.Failed]. */
    private suspend fun open(url: String, read: suspend (HttpURLConnection) -> Checked): Checked {
        var current = URI(url)
        repeat(MAX_REDIRECTS + 1) {
            val connection = current.toURL().openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = connectTimeoutMillis
                connection.readTimeout = readTimeoutMillis
                connection.setRequestProperty("User-Agent", UPDATE_USER_AGENT)
                val status = connection.responseCode
                when {
                    status in 300..399 -> {
                        val location = connection.getHeaderField("Location") ?: return Checked.Failed(UpdateFailure.InvalidRedirect)
                        val next = current.resolve(location)
                        if (current.scheme == "https" && next.scheme != "https") return Checked.Failed(UpdateFailure.InvalidRedirect)
                        current = next
                    }
                    status !in 200..299 -> return Checked.Failed(UpdateFailure.Network(FetchError.Http(status)))
                    else -> return read(connection)
                }
            } finally {
                connection.disconnect()
            }
        }
        return Checked.Failed(UpdateFailure.TooManyRedirects)
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        const val MAX_CHECKSUM_FILE = 4096
        val SHA256 = Regex("^[0-9a-f]{64}$")
    }
}
