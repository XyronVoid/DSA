package com.spacebachao.app.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings

/**
 * What fills the phone, for the storage ring. Everything is read on the phone; nothing is sent anywhere.
 * apps / files are null when "Usage access" is off (Android only shares app sizes with that permission).
 */
data class StorageBreakdown(
    /** Phone size as sold (e.g. 128 GB), like Android's Settings shows it. */
    val total: Long,
    val free: Long,
    val photos: Long,
    val videos: Long,
    /** Installed apps and their data (chats, offline files, cache). */
    val apps: Long?,
    /** Part of [apps] that is cache (each app can rebuild it). */
    val appCache: Long?,
    /** Music, voice notes, documents, downloads and other shared files that aren't photos or videos. */
    val files: Long?,
    /** Android itself (the system part of the storage chip). */
    val system: Long,
    /** Photos and videos in the gallery's trash (counted inside [other]). */
    val trash: Long,
    /** Everything not in a group above (temporary and hidden files, trash, space kept free for updates). */
    val other: Long,
    val hasUsageAccess: Boolean,
) {
    val used: Long get() = (total - free).coerceAtLeast(0)
}

object StorageInfo {

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Opens Android's "Usage access" page (for this app when the phone supports it). */
    fun openUsageAccess(context: Context) {
        val direct = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.onFailure { runCatching { context.startActivity(list) } }
    }

    /** The phone-wide numbers (slow to read). Photos and videos are added later by [compose]. */
    data class Raw(
        val total: Long,
        val free: Long,
        val system: Long,
        val apps: Long?,
        val appCache: Long?,
        val files: Long?,
        val trash: Long,
        val hasUsageAccess: Boolean,
    )

    fun readRaw(context: Context): Raw {
        val stat = StatFs(Environment.getDataDirectory().path)
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val total = runCatching { ssm?.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrNull()
            ?.takeIf { it > 0 } ?: stat.totalBytes
        val free = (runCatching { ssm?.getFreeBytes(StorageManager.UUID_DEFAULT) }.getOrNull()
            ?.takeIf { it > 0 } ?: stat.availableBytes).coerceIn(0L, total)
        // The part of the chip that isn't the user's data partition holds Android itself
        val system = (total - stat.totalBytes).coerceIn(0L, total - free)

        var apps: Long? = null
        var appCache: Long? = null
        var files: Long? = null
        val access = hasUsageAccess(context)
        if (access && ssm != null) {
            runCatching {
                val user = Process.myUserHandle()
                val st = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, user)
                val ext = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, user)
                apps = st.appBytes + st.dataBytes
                appCache = st.cacheBytes
                files = (ext.totalBytes - ext.imageBytes - ext.videoBytes - ext.appBytes).coerceAtLeast(0)
            }
        }
        return Raw(total, free, system, apps, appCache, files, trashBytes(context), access && apps != null)
    }

    /** Splits the used space into groups, with the latest photo and video totals. */
    fun compose(raw: Raw, photos: Long, videos: Long): StorageBreakdown {
        val used = raw.total - raw.free
        val p = photos.coerceIn(0L, used)
        val v = videos.coerceIn(0L, used - p)
        val a = (raw.apps ?: 0L).coerceIn(0L, used - p - v)
        val f = (raw.files ?: 0L).coerceIn(0L, used - p - v - a)
        val s = raw.system.coerceIn(0L, used - p - v - a - f)
        val other = (used - p - v - a - f - s).coerceAtLeast(0)
        return StorageBreakdown(
            total = raw.total,
            free = raw.free,
            photos = p,
            videos = v,
            apps = raw.apps?.let { a },
            appCache = raw.appCache,
            files = raw.files?.let { f },
            system = s,
            trash = raw.trash.coerceAtMost(other),
            other = other,
            hasUsageAccess = raw.hasUsageAccess,
        )
    }

    /**
     * Android 13+ blocks "Usage access" for apps installed from a file (not from Google Play) until the user
     * allows "restricted settings" in the app's info page. Apps from Google Play don't have this step.
     */
    fun needsRestrictedStep(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val installer = runCatching {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        }.getOrNull()
        return installer != "com.android.vending"
    }

    /** Opens this app's info page (where the ⋮ menu has "Allow restricted settings"). */
    fun openAppInfo(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Photos and videos waiting in the gallery's trash (Android 11+). */
    private fun trashBytes(context: Context): Long {
        if (Build.VERSION.SDK_INT < 30) return 0L
        var sum = 0L
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
        for (uri in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), args, null)?.use { c ->
                    while (c.moveToNext()) sum += c.getLong(0)
                }
            }
        }
        return sum
    }
}
