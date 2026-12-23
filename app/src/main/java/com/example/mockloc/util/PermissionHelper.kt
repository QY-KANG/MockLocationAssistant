package com.example.mockloc.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.Manifest

/**
 * 权限集中管理（文档阶段一「配置权限清单」）。
 * 三类特殊权限无法用常规运行时弹窗，需要跳到系统设置页手动开启：
 *  1) 模拟位置应用（开发者选项）
 *  2) 悬浮窗
 *  3) 通知（Android 13+ 可常规申请）
 */
object PermissionHelper {

    private val LOCATION_PERMS = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )

    fun hasLocationPermission(context: Context): Boolean =
        LOCATION_PERMS.all { ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

    fun requestLocationPermission(activity: Activity, requestCode: Int) {
        ActivityCompat.requestPermissions(activity, LOCATION_PERMS, requestCode)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun canDrawOverlay(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.canDrawOverlays(context) else true

    /** 跳到悬浮窗权限设置页 */
    fun openOverlaySettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
        }
    }

    /** 跳到开发者选项（用户需在其中选择本 App 为模拟位置应用） */
    fun openDeveloperOptions(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        } catch (e: Exception) {
            // 部分机型开发者选项入口不同，兜底跳到系统设置
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    /**
     * 一键直达“选择模拟位置信息应用”页面。
     * 各厂商该页面的 Intent 不统一，按命中率从高到低依次尝试，全部失败则回退到开发者选项。
     */
    fun openMockLocationSettings(context: Context) {
        val candidates = listOf(
            // AOSP 较新版本提供的模拟位置应用选择页
            Intent("android.settings.MOCK_LOCATION_APPS"),
            // 部分机型用带 extra 的开发者选项直接定位到模拟位置项
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":android:show_fragment", "com.android.settings.development.MockLocationAppPreferenceFragment"),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // 继续尝试下一个
            }
        }
        // 全部失败，回退到系统设置
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    /** 跳到本 App 的详情页（便于用户找“修改系统设置/电池”权限） */
    fun openAppDetails(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    }
}
