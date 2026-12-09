package eu.schicht8.aiquota.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import eu.schicht8.aiquota.core.ApkInfo
import java.io.File
import java.security.MessageDigest

/** Reads what the update checks compare (#24) - application ID, versionCode and the SHA-256 of
 * the signing certificates - from the installed app or from a downloaded APK. */
internal object ApkReader {
    private val FLAGS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES

    fun installed(context: Context): ApkInfo = info(packageInfo(context.packageManager, context.packageName))

    /** Null if [file] isn't a readable APK. */
    fun archive(context: Context, file: File): ApkInfo? = archiveInfo(context.packageManager, file.path)?.let(::info)

    /** The app that installed this one: a store's package, a browser's or file manager's
     * package installer, or this app itself after its own update. Null if unknown. */
    fun installer(context: Context): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    private fun info(info: PackageInfo) = ApkInfo(info.packageName, PackageInfoCompat.getLongVersionCode(info), signers(info))

    private fun signers(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures.orEmpty().map { sha256(it.toByteArray()) }.toSet()
    }

    private fun packageInfo(manager: PackageManager, name: String): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageInfo(name, PackageManager.PackageInfoFlags.of(FLAGS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(name, FLAGS)
        }

    private fun archiveInfo(manager: PackageManager, path: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(FLAGS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(path, FLAGS)
        }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
