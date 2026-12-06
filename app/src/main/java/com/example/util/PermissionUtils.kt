package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

object PermissionUtils {
    /**
     * Document-only storage access check (no media/photo runtime permissions):
     * - On Android 11+ (API 30+), checks All Files Access (Environment.isExternalStorageManager()).
     * - On Android 7-10 (API 24-29), avoids media runtime popups and relies on app/SAF document access.
     */
    fun hasStoragePermission(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Returns true when direct java.io.File reads across shared external storage are permitted
     * via Android 11+ All Files / Document Access (MANAGE_EXTERNAL_STORAGE).
     */
    fun hasLegacyDirectFileAccess(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun requiresDocumentAccessGrant(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    }

    fun requestStoragePermission(context: Context, onRequestStandard: (Array<String>) -> Unit = {}) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            openStorageAccessSettings(context)
        } else {
            val perms = getStandardPermissions()
            if (perms.isNotEmpty()) {
                onRequestStandard(perms)
            }
        }
    }

    fun openStorageAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                try {
                    val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallbackIntent)
                    return
                } catch (_: Exception) {
                }
            }
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Returns empty array — legacy media permissions (READ_EXTERNAL_STORAGE / WRITE_EXTERNAL_STORAGE)
     * are completely removed so the OS never prompts for photos/media access.
     */
    fun getStandardPermissions(): Array<String> = emptyArray()
}
