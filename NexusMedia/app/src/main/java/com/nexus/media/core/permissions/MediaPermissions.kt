package com.nexus.media.core.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Audio-only app: only READ_MEDIA_AUDIO (API 33+) / READ_EXTERNAL_STORAGE (<=32) grants library access. */
object MediaPermissions {
    private val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(audioPermission, Manifest.permission.POST_NOTIFICATIONS)
        else arrayOf(audioPermission)

    private fun granted(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun hasMedia(ctx: Context): Boolean = granted(ctx, audioPermission)

    /** True when the system will no longer show the dialog (permanent denial). */
    fun isPermanentlyDenied(activity: Activity): Boolean =
        !granted(activity, audioPermission) && !activity.shouldShowRequestPermissionRationale(audioPermission)
}
