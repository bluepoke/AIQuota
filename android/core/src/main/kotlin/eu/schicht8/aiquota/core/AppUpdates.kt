package eu.schicht8.aiquota.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** An Android app version "X.Y.Z", compared as numbers (1.0.10 is newer than 1.0.9). */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int = compareValuesBy(this, other, AppVersion::major, AppVersion::minor, AppVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    /** The versionCode .github/workflows/release-android.yml gives this version:
     * major * 10000 + minor * 100 + patch, e.g. 1.4.2 → 10402. */
    val versionCode: Long get() = major * 10_000L + minor * 100L + patch

    companion object {
        private val PATTERN = Regex("""^(\d{1,4})\.(\d{1,4})\.(\d{1,4})$""")

        /** "1.4.2" → 1.4.2; null for anything else. */
        fun parse(text: String): AppVersion? = PATTERN.matchEntire(text)?.destructured?.let { (major, minor, patch) ->
            AppVersion(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}

/** A published Android release (#22): its page on GitHub, the APK with its size, and the
 * APK's .sha256 file. */
data class AndroidRelease(
    val version: AppVersion,
    val releaseUrl: String,
    val apkUrl: String,
    val apkSize: Long,
    val checksumUrl: String,
) {
    val apkName: String get() = AndroidReleases.apkName(version)
}

/**
 * Picks the newest Android release from GitHub's release list
 * (`GET /repos/bluepoke/AIQuota/releases`), not `releases/latest`, which is always the Windows
 * app (#22).
 *
 * Only published releases (no drafts, no pre-releases) tagged exactly `android-vX.Y.Z` count,
 * and only with both files `AIQuota-Android-X.Y.Z.apk` and `AIQuota-Android-X.Y.Z.apk.sha256`
 * downloadable from this repository's releases. Everything else - the Windows app's `vX.Y.Z`
 * releases, other assets, an incomplete release - is skipped. The tag and file names are
 * published by .github/workflows/release-android.yml: installed versions rely on them.
 */
object AndroidReleases {
    const val REPOSITORY_URL = "https://github.com/bluepoke/AIQuota"
    const val RELEASES_API_URL = "https://api.github.com/repos/bluepoke/AIQuota/releases?per_page=100"
    private const val DOWNLOAD_PREFIX = "$REPOSITORY_URL/releases/download/"

    /** SHA-256 of the certificate every release APK is signed with (#22), as in the README.
     * Only an installation signed with it offers updates: not a debug build, nor one from a
     * store, which signs with its own key. */
    const val RELEASE_CERTIFICATE_SHA256 = "03560535d6a1784622cfce4ea3b7670277c3db531b4ecca279089cc03ae6e575"
    private const val TAG_PREFIX = "android-v"

    fun tag(version: AppVersion) = "$TAG_PREFIX$version"

    fun apkName(version: AppVersion) = "AIQuota-Android-$version.apk"

    fun checksumName(version: AppVersion) = apkName(version) + ".sha256"

    fun selectNewest(releases: JsonElement): AndroidRelease? =
        (releases as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.let(::androidRelease) }
            .maxByOrNull { it.version }

    private fun androidRelease(release: JsonObject): AndroidRelease? {
        if (release.bool("draft") == true || release.bool("prerelease") == true) return null
        val tag = release.string("tag_name") ?: return null
        val version = tag.takeIf { it.startsWith(TAG_PREFIX) }?.removePrefix(TAG_PREFIX)?.let(AppVersion::parse) ?: return null
        if (tag != tag(version)) return null
        val assets = (release["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        fun asset(name: String) = assets.firstOrNull { it.string("name") == name }
            ?.takeIf { it.string("browser_download_url") == "$DOWNLOAD_PREFIX$tag/$name" }
        val apk = asset(apkName(version)) ?: return null
        val checksum = asset(checksumName(version)) ?: return null
        return AndroidRelease(
            version = version,
            releaseUrl = "$REPOSITORY_URL/releases/tag/$tag",
            apkUrl = apk.string("browser_download_url")!!,
            apkSize = apk.long("size") ?: 0L,
            checksumUrl = checksum.string("browser_download_url")!!,
        )
    }
}

/** What a check found: a newer [AndroidRelease], none, or why it failed (403 or 429: GitHub
 * refuses requests for now). */
sealed interface UpdateCheckResult {
    data class Available(val release: AndroidRelease) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val error: FetchError) : UpdateCheckResult
}

/** The User-Agent of every request about updates: the app's name only - not Android's default,
 * which names the system version and the device model. */
const val UPDATE_USER_AGENT = "AIQuota"

/** Asks GitHub for the newest Android release (see [AndroidReleases]) and compares it with the
 * [installed] version. */
class UpdateChecker(private val transport: HttpTransport, private val installed: AppVersion) {
    suspend fun check(): UpdateCheckResult = try {
        val response = transport.execute(
            HttpRequest(
                "GET", AndroidReleases.RELEASES_API_URL,
                mapOf("User-Agent" to UPDATE_USER_AGENT, "Accept" to "application/vnd.github+json"),
            ),
        )
        val releases = if (response.isSuccess) Json.parseToJsonElement(response.body) else null
        when {
            !response.isSuccess -> UpdateCheckResult.Failed(FetchError.Http(response.status))
            releases !is JsonArray -> UpdateCheckResult.Failed(FetchError.UnexpectedFormat("not a list of releases"))
            else -> AndroidReleases.selectNewest(releases)
                ?.takeIf { it.version > installed }
                ?.let(UpdateCheckResult::Available)
                ?: UpdateCheckResult.UpToDate
        }
    } catch (e: SerializationException) {
        UpdateCheckResult.Failed(FetchError.UnexpectedFormat(e.message ?: ""))
    } catch (e: IOException) {
        UpdateCheckResult.Failed(networkError(e))
    }
}

/**
 * What the app knows about updates, across restarts: the newer release last found
 * ([available], offered in Settings until installed), the version the user dismissed with
 * "Not now" or by swiping its notification away, and the verified APK waiting to be installed.
 */
data class AppUpdateState(
    val available: AndroidRelease? = null,
    val dismissed: AppVersion? = null,
    val downloaded: DownloadedApk? = null,
) {
    /** Whether the daily check notifies [version]: not once it or a newer one was dismissed -
     * Settings still offers it. A version the user just ignored is notified again. */
    fun shouldNotify(version: AppVersion): Boolean = dismissed == null || version > dismissed

    /**
     * On startup: forgets a release that is no longer newer than the [installed] version (it
     * was installed), and empties the download [directory] except for the verified APK of a
     * newer version that is still offered - unchanged since it was checked.
     */
    fun cleanUp(directory: File, installed: AppVersion): AppUpdateState {
        val offered = available?.takeIf { it.version > installed }
        val keep = downloaded?.takeIf { apk ->
            apk.version == offered?.version && File(directory, apk.fileName).let { it.isFile && sha256Of(it) == apk.sha256 }
        }
        directory.listFiles()?.filter { it.name != keep?.fileName }?.forEach(File::deleteRecursively)
        return copy(available = offered, downloaded = keep)
    }
}

/** The file's SHA-256 as lower-case hex, as `sha256sum` writes it. */
internal fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().toHex()
}

/** Lower-case hex, as `sha256sum` writes a hash. */
internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

/** A downloaded APK that passed every check (see [UpdateDownloader]), with its SHA-256 to
 * recognise it later. */
data class DownloadedApk(val version: AppVersion, val fileName: String, val sha256: String)

/** [AppUpdateState] as one JSON file. A missing or damaged file is an empty state: the next
 * check finds the release again. */
class JsonFileAppUpdateStateStore(private val file: File) {
    @Synchronized
    fun load(): AppUpdateState {
        val json = try {
            if (file.exists()) Json.parseToJsonElement(file.readText()) as? JsonObject else null
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } ?: return AppUpdateState()

        val available = json.obj("available")?.let { release ->
            AndroidRelease(
                version = release.string("version")?.let(AppVersion::parse) ?: return@let null,
                releaseUrl = release.string("releaseUrl") ?: return@let null,
                apkUrl = release.string("apkUrl") ?: return@let null,
                apkSize = release.long("apkSize") ?: 0L,
                checksumUrl = release.string("checksumUrl") ?: return@let null,
            )
        }
        val downloaded = json.obj("downloaded")?.let { apk ->
            DownloadedApk(
                version = apk.string("version")?.let(AppVersion::parse) ?: return@let null,
                fileName = apk.string("fileName") ?: return@let null,
                sha256 = apk.string("sha256") ?: return@let null,
            )
        }
        return AppUpdateState(available, json.string("dismissed")?.let(AppVersion::parse), downloaded)
    }

    @Synchronized
    fun save(state: AppUpdateState) {
        val json = buildJsonObject {
            state.available?.let { release ->
                put(
                    "available",
                    buildJsonObject {
                        put("version", release.version.toString())
                        put("releaseUrl", release.releaseUrl)
                        put("apkUrl", release.apkUrl)
                        put("apkSize", release.apkSize)
                        put("checksumUrl", release.checksumUrl)
                    },
                )
            }
            state.dismissed?.let { put("dismissed", it.toString()) }
            state.downloaded?.let { apk ->
                put(
                    "downloaded",
                    buildJsonObject {
                        put("version", apk.version.toString())
                        put("fileName", apk.fileName)
                        put("sha256", apk.sha256)
                    },
                )
            }
        }
        writeAtomically(file, json.toString().toByteArray(Charsets.UTF_8))
    }
}
