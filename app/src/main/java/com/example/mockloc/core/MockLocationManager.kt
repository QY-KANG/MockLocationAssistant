package com.example.mockloc.core

import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock

/**
 * 模拟定位核心引擎。
 *
 * 原理（对应文档「五、核心原理」）：
 * Android 允许把本 App 指定为“模拟位置应用”，之后 App 就能通过
 * LocationManager.addTestProvider + setTestProviderLocation 向系统注入虚假 GPS 数据，
 * 系统上所有读取定位的 App 都会拿到这个假位置。
 *
 * 注意：ACCESS_MOCK_LOCATION 是“签名级/开发级”权限，三方 App 无法在运行时申请，
 * 必须由用户在「设置 → 开发者选项 → 选择模拟位置信息应用」里手动选中本 App 才能生效。
 */
class MockLocationManager(private val context: Context) {

    private val locationManager: LocationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    /** 记录已经注册过的测试 provider，避免重复 addTestProvider 抛异常 */
    private val addedProviders = mutableSetOf<String>()

    /**
     * 反检测开关：是否在注入前抹掉 Location 的 mock 标记（API 31+）。
     * 开启后可提升对“仅检查 isFromMockProvider() 标记”的普通 App 的命中率。
     * 注意：对微信/钉钉等有独立定位 SDK + WiFi/基站多重校验的 App 无效。
     */
    var antiDetectEnabled: Boolean = true

    companion object {
        const val TAG = "MockLocation"
        // 同时伪造 GPS 与网络定位，覆盖绝大多数 App 的定位来源
        private val PROVIDERS = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    }

    /**
     * 是否已经具备模拟定位授权（用户是否在开发者选项里选了本 App）。
     * 说明：不同安卓版本/厂商对 Settings 字段的实现不一致，最可靠的判断是
     * “实际尝试注册测试 provider”——成功即说明系统已授予模拟位置权限。
     */
    fun isMockLocationEnabled(): Boolean = tryRegisterProviders()

    /** 注册测试 provider（只有被选为模拟位置应用时才会成功） */
    private fun tryRegisterProviders(): Boolean {
        return try {
            PROVIDERS.forEach { addTestProviderIfNeeded(it) }
            true
        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
    }

    private fun addTestProviderIfNeeded(provider: String) {
        if (provider in addedProviders) return
        // 对齐主流模拟定位工具的参数：GPS provider 声明卫星/海拔/速度/方位能力，
        // 让其看起来更像真实 GPS fix；network provider 全部 false。
        val isGps = provider == LocationManager.GPS_PROVIDER
        locationManager.addTestProvider(
            provider,
            false,   // requiresNetwork
            isGps,   // requiresSatellite
            isGps,   // requiresCell
            false,   // hasMonetaryCost
            true,    // supportsAltitude
            true,    // supportsSpeed
            true,    // supportsBearing
            if (isGps) Criteria.POWER_HIGH else Criteria.POWER_LOW,
            Criteria.ACCURACY_FINE
        )
        locationManager.setTestProviderEnabled(provider, true)
        addedProviders.add(provider)
    }

    /**
     * 注入一个虚拟位置。
     * @param lat 纬度  @param lng 经度
     * @param altitude 海拔（用于防检测的自然浮动）
     * @param speed 速度 m/s  @param bearing 方位角 0~360
     * @param accuracy 精度（米）
     */
    fun inject(
        lat: Double,
        lng: Double,
        altitude: Double = 5.0,
        speed: Float = 0f,
        bearing: Float = 0f,
        accuracy: Float = 3f
    ): Result<Unit> {
        return try {
            PROVIDERS.forEach { provider ->
                addTestProviderIfNeeded(provider)
                val loc = Location(provider).apply {
                    this.latitude = lat
                    this.longitude = lng
                    this.altitude = altitude
                    this.speed = speed
                    this.bearing = bearing
                    this.accuracy = accuracy
                    this.time = System.currentTimeMillis()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                        this.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        this.elapsedRealtimeUncertaintyNanos = 0.0
                    }
                    // 伪造卫星数等 extras，让位置数据更像真实 GPS fix
                    val extras = Bundle().apply {
                        putInt("satellites", 7)
                    }
                    this.extras = extras

                    // ★ 反检测核心：抹掉 Location 的 mock 标记（Android 12 / API 31+）。
                    // 这样“仅检查 isFromMockProvider()/isMock 标记”的 App 会把它当成真实定位。
                    // 仅对这类 App 有效；有独立定位校验的 App（微信/钉钉等）仍可能识别。
                    if (antiDetectEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        this.isMock = false
                    }
                }
                locationManager.setTestProviderLocation(provider, loc)
            }
            Result.success(Unit)
        } catch (e: SecurityException) {
            Result.failure(Exception("没有模拟定位授权：请在开发者选项中选择本 App 为“模拟位置信息应用”。"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 停止模拟：移除测试 provider，系统恢复真实 GPS */
    fun stop() {
        addedProviders.forEach { provider ->
            try {
                locationManager.setTestProviderEnabled(provider, false)
                locationManager.clearTestProviderLocation(provider)
                locationManager.removeTestProvider(provider)
            } catch (_: Exception) {
            }
        }
        addedProviders.clear()
    }
}
