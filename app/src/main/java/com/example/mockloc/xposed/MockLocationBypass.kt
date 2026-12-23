package com.example.mockloc.xposed

import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Xposed / LSPatch 反检测模块入口。
 *
 * 对应分享文档里的 MockLocationBypass.java，用 Kotlin 重写并修正了几处会导致
 * 崩溃/无效的问题：
 *   1) isMock() 仅 Android 12(API31)+ 存在，低版本调用会抛 NoSuchMethodError，
 *      这里先做版本判断再 hook，并整体 try/catch，避免拖垮其它 hook。
 *   2) 目标包名从本 App 的设置页配置，经 TargetConfigProvider 跨进程读取，
      用“精确匹配”而非字符串 contains，避免子串误伤。
 *   3) getExtras() 里 mockLocation 键并非系统标准键，保留仅作兼容性清理。
 *
 * 合规：仅供个人学习与自有 App 测试。请勿用于虚假打卡、游戏作弊等违规场景。
 */
class MockLocationBypass : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName

        // 在目标 App 的 Application.onCreate 时安装 hook，此时 Context 可用，
        // 能通过 ContentProvider 读到用户在设置页配置的目标包名。
        hookSafely("Application.onCreate") {
            XposedHelpers.findAndHookMethod(
                Application::class.java, "onCreate",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val app = param.thisObject as? Context ?: return
                        val targets = readTargets(app)

                        // 精确匹配；配置为空则作用于当前（被 Patch 的）进程
                        if (targets.isNotEmpty() && pkg !in targets) {
                            Log.i(TAG, "包名 $pkg 不在目标列表，跳过 hook")
                            return
                        }
                        Log.i(TAG, "模块已加载，目标包名: $pkg，配置目标=$targets")
                        installHooks()
                    }
                }
            )
        }
    }

    /** 通过本 App 暴露的只读 ContentProvider 读取目标包名配置 */
    private fun readTargets(context: Context): Set<String> {
        return try {
            val cr: ContentResolver = context.contentResolver
            val cursor = cr.query(TargetConfigProvider.CONTENT_URI, null, null, null, null)
            val raw = cursor?.use { c ->
                val idx = c.getColumnIndex(TargetConfigProvider.COLUMN_TARGETS)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else ""
            } ?: ""
            raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        } catch (t: Throwable) {
            // Provider 尚不可用时留空 = 作用于当前进程，保证不误伤功能
            Log.w(TAG, "读取目标包名配置失败，按空处理: ${t.message}")
            emptySet()
        }
    }

    /** 安装 5 个反检测 hook（每个独立保护，单个失败不影响其它） */
    private fun installHooks() {
        // 1. isFromMockProvider()：老 API 检测点，全版本存在
        hookSafely("isFromMockProvider") {
            XposedHelpers.findAndHookMethod(
                Location::class.java, "isFromMockProvider",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        param.result = false
                        Log.d(TAG, "拦截 isFromMockProvider() -> false")
                    }
                }
            )
        }

        // 2. isMock()：Android 12+ 核心检测点，低版本不存在
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hookSafely("isMock") {
                XposedHelpers.findAndHookMethod(
                    Location::class.java, "isMock",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = false
                            Log.d(TAG, "拦截 isMock() -> false")
                        }
                    }
                )
            }
        }

        // 3. getExtras()：兼容性清理非标准 mockLocation 标记（多数设备无此键）
        hookSafely("getExtras") {
            XposedHelpers.findAndHookMethod(
                Location::class.java, "getExtras",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val extras = param.result as? Bundle ?: return
                        if (extras.containsKey("mockLocation")) {
                            extras.putBoolean("mockLocation", false)
                            Log.d(TAG, "清理 Bundle 中的 mockLocation 标记")
                        }
                    }
                }
            )
        }

        // 4. Settings.Global.getInt：隐藏“开发者选项已开启”状态
        hookSafely("Settings.Global.getInt") {
            XposedHelpers.findAndHookMethod(
                Settings.Global::class.java, "getInt",
                ContentResolver::class.java, String::class.java, Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (KEY_DEV_SETTINGS == param.args[1] as? String) {
                            param.result = 0
                            Log.d(TAG, "隐藏开发者选项状态 -> 0")
                        }
                    }
                }
            )
        }

        // 5. Settings.Secure.getString：隐藏旧版 mock_location 设置
        hookSafely("Settings.Secure.getString") {
            XposedHelpers.findAndHookMethod(
                Settings.Secure::class.java, "getString",
                ContentResolver::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (KEY_MOCK_LOCATION == param.args[1] as? String) {
                            param.result = "0"
                            Log.d(TAG, "隐藏 mock_location 设置 -> 0")
                        }
                    }
                }
            )
        }
    }

    /** 单个 hook 失败不影响其它 hook：Xposed 找不到方法抛的是 Error，需捕获 Throwable */
    private inline fun hookSafely(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            Log.w(TAG, "hook $name 失败（版本不兼容？）: ${t.message}")
        }
    }

    companion object {
        const val TAG = "MockBypass"
        private const val KEY_DEV_SETTINGS = "development_settings_enabled"
        private const val KEY_MOCK_LOCATION = "mock_location"
    }
}
