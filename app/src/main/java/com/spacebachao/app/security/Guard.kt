package com.spacebachao.app.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.spacebachao.app.BuildConfig
import java.io.File
import java.security.MessageDigest

/**
 * Checks that this is the real app and not a modified ("modded") copy. A modified copy keeps working on the
 * free plan, but paid plans and coupons are switched off in it.
 *
 * What is checked:
 * - the signing certificate (a modified APK has to be re-signed with someone else's key)
 * - where it was installed from (Google Play), when the Play signing certificate isn't configured yet
 * - the "debuggable" flag (added by most modding tools)
 * - hooking tools loaded into the app (Frida, Xposed, LSPosed, Substrate)
 *
 * The result is worked out once per launch and cached.
 */
internal object Guard {

    @Volatile
    private var cached: Boolean? = null

    // Certificate fingerprints (SHA-256), stored masked so they aren't searchable as plain hex in the APK.
    private const val MASK = 0x5A

    private val KNOWN: List<ByteArray> by lazy {
        listOf(
            // Upload key
            intArrayOf(195, 100, 235, 136, 192, 15, 143, 188, 19, 6, 202, 7, 114, 19, 130, 137, 44, 105, 185, 227, 180, 78, 86, 181, 169, 225, 54, 201, 27, 117, 237, 72),
            // Test key used by developer builds
            intArrayOf(185, 73, 188, 142, 16, 249, 251, 122, 10, 221, 44, 148, 25, 124, 214, 120, 21, 210, 108, 104, 146, 215, 62, 27, 27, 220, 100, 37, 64, 23, 122, 49),
        ).map { unmask(it) } + listOfNotNull(
            // Google Play app-signing key, filled in from gradle.properties once the app is on Play
            BuildConfig.PLAY_CERT_SHA256.takeIf { it.length == 64 }?.let { hex(it) },
        )
    }

    private val playCertConfigured: Boolean get() = BuildConfig.PLAY_CERT_SHA256.length == 64

    fun trusted(context: Context): Boolean {
        cached?.let { return it }
        val ok = runCatching { check(context) }.getOrDefault(false)
        cached = ok
        return ok
    }

    private fun check(context: Context): Boolean {
        // Plain debug builds from Android Studio are allowed (never shipped)
        if (BuildConfig.DEBUG) return true

        val app = context.applicationInfo
        if ((app.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) return false
        if (Debug.isDebuggerConnected()) return false
        if (hooked()) return false

        val signatureOk = signerHashes(context).any { signer -> KNOWN.any { MessageDigest.isEqual(it, signer) } }
        if (playCertConfigured) return signatureOk
        return signatureOk || installer(context) == PLAY_STORE
    }

    private val PLAY_STORE: String get() = String(byteArrayOf(99, 111, 109, 46, 97, 110, 100, 114, 111, 105, 100, 46, 118, 101, 110, 100, 105, 110, 103))

    @Suppress("DEPRECATION")
    private fun signerHashes(context: Context): List<ByteArray> {
        val pm = context.packageManager
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signing = info.signingInfo ?: return emptyList()
        val certs = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        val sha = MessageDigest.getInstance("SHA-256")
        return certs.orEmpty().map { sha.digest(it.toByteArray()) }
    }

    @Suppress("DEPRECATION")
    private fun installer(context: Context): String? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else pm.getInstallerPackageName(context.packageName)
    }.getOrNull()

    /** Hooking frameworks that let someone change how the app behaves while it runs. */
    private fun hooked(): Boolean {
        val markers = listOf("frida", "gum-js-loop", "gmain", "xposed", "lspd", "lsposed", "edxposed", "substrate")
        val maps = runCatching { File("/proc/self/maps").readText().lowercase() }.getOrDefault("")
        if (markers.any { it != "gmain" && it != "gum-js-loop" && maps.contains(it) }) return true
        // Frida names its threads
        val threads = runCatching {
            File("/proc/self/task").listFiles()?.mapNotNull { t ->
                runCatching { File(t, "comm").readText().trim().lowercase() }.getOrNull()
            }
        }.getOrNull().orEmpty()
        if (threads.any { it == "gmain" || it == "gum-js-loop" || it.startsWith("frida") }) return true
        // Xposed puts its bridge class on the stack of every hooked call
        val stack = Throwable().stackTrace
        if (stack.any { it.className.contains("xposed", ignoreCase = true) }) return true
        return runCatching { Class.forName("de.robv.android.xposed.XposedBridge"); true }.getOrDefault(false)
    }

    private fun hex(s: String): ByteArray = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    private fun unmask(b: IntArray): ByteArray = ByteArray(b.size) { i -> ((b[i] xor (MASK + i)) and 0xFF).toByte() }
}
