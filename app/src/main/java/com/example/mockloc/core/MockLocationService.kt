package com.example.mockloc.core

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.mockloc.BuildConfig
import com.example.mockloc.R
import com.example.mockloc.data.PreferencesRepository
import kotlinx.coroutines.*

/**
 * 前台服务：在后台持续注入虚拟位置（文档「后台持续定位」）。
 *
 * 用前台服务 + 常驻通知来降低被系统杀掉的概率；
 * 循环里每秒注入一次，支持三种模式：定点（带漂移）、路线移动、停止。
 */
class MockLocationService : Service() {

    private lateinit var manager: MockLocationManager
    private lateinit var prefs: PreferencesRepository
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    companion object {
        const val CHANNEL_ID = "mock_location_channel"
        const val ACTION_START = "com.example.mockloc.START"
        const val ACTION_STOP = "com.example.mockloc.STOP"
        const val EXTRA_LAT = "extra_lat"
        const val EXTRA_LNG = "extra_lng"
        // 收藏点独立参数：可选覆盖全局漂移半径/刷新频率
        const val EXTRA_DRIFT_RADIUS = "extra_drift_radius"
        const val EXTRA_INTERVAL_MS = "extra_interval_ms"
        const val EXTRA_HAS_CUSTOM = "extra_has_custom"

        /**
         * @param driftRadius 收藏点独立漂移半径（米），null=跟随全局
         * @param intervalMs  收藏点独立刷新频率（毫秒），null=跟随全局
         */
        fun start(
            context: Context, lat: Double, lng: Double,
            driftRadius: Float? = null, intervalMs: Long? = null
        ) {
            val intent = Intent(context, MockLocationService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LAT, lat)
                putExtra(EXTRA_LNG, lng)
                val hasCustom = driftRadius != null || intervalMs != null
                putExtra(EXTRA_HAS_CUSTOM, hasCustom)
                if (driftRadius != null) putExtra(EXTRA_DRIFT_RADIUS, driftRadius)
                if (intervalMs != null) putExtra(EXTRA_INTERVAL_MS, intervalMs)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MockLocationService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        manager = MockLocationManager(this)
        prefs = PreferencesRepository(this)
        createChannel()
        startForeground(1, buildNotification("模拟定位已启动"))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_START -> {
                val lat = intent.getDoubleExtra(EXTRA_LAT, prefs.lastLat)
                val lng = intent.getDoubleExtra(EXTRA_LNG, prefs.lastLng)
                prefs.saveLastLocation(lat, lng)
                // 收藏点独立参数优先，未传则用全局设置
                val hasCustom = intent.getBooleanExtra(EXTRA_HAS_CUSTOM, false)
                val driftOverride = if (hasCustom && intent.hasExtra(EXTRA_DRIFT_RADIUS))
                    intent.getFloatExtra(EXTRA_DRIFT_RADIUS, prefs.driftRadius) else null
                val intervalOverride = if (hasCustom && intent.hasExtra(EXTRA_INTERVAL_MS))
                    intent.getLongExtra(EXTRA_INTERVAL_MS, prefs.injectIntervalMs) else null
                runLoop(lat, lng, driftOverride, intervalOverride)
            }
        }
        return START_STICKY
    }

    /** 注入主循环：刷新间隔/漂移半径优先用收藏点独立值，否则用全局设置 */
    private fun runLoop(
        startLat: Double, startLng: Double,
        driftOverride: Float? = null, intervalOverride: Long? = null
    ) {
        job?.cancel()
        manager.antiDetectEnabled = prefs.antiDetectEnabled
        // 每次启动读取一次配置，运行中保持不变，避免每帧读 SP
        val intervalMs = (intervalOverride ?: prefs.injectIntervalMs).coerceIn(50L, 5000L)
        val driftRadius = (driftOverride ?: prefs.driftRadius).toDouble()
        val simulator = RouteSimulator().apply {
            loop = prefs.routeLoop
            if (prefs.hasRoute()) setRoute(prefs.getRoute())
        }
        var currentLat = startLat
        var currentLng = startLng
        // 通知节流：注入频率可能高达 250ms，但通知栏每秒刷新一次即可，避免耗电与限流
        var lastNotifyMs = 0L

        job = scope.launch {
            while (isActive) {
                val result = if (prefs.routeMode && simulator.hasRoute()) {
                    if (simulator.isPaused()) {
                        // 暂停：注入原地带漂移的点，保持"在线"
                        DriftHelper.drift(currentLat, currentLng, radiusMeters = driftRadius, enableDrift = prefs.driftEnabled)
                    } else {
                        val p = simulator.step(prefs.routeSpeed, prefs.driftEnabled)
                        if (p == null) {
                            // 路线结束且不循环 → 停在当前点
                            DriftHelper.drift(currentLat, currentLng, radiusMeters = driftRadius, enableDrift = prefs.driftEnabled)
                        } else {
                            currentLat = p.lat; currentLng = p.lng
                            p
                        }
                    }
                } else {
                    DriftHelper.drift(prefs.lastLat, prefs.lastLng, radiusMeters = driftRadius, enableDrift = prefs.driftEnabled)
                }

                // 地图选点是 GCJ-02；注入前转为标准 WGS-84，避免高德/百度 SDK 二次偏移。
                // 高德版需要转换；osm 版地图是 WGS-84，无需转换（flavor 判断）。
                val target = if (prefs.coordConvertEnabled && BuildConfig.FLAVOR == "amap") {
                    CoordConverter.gcj02ToWgs84(result.lat, result.lng)
                } else {
                    CoordConverter.Point(result.lat, result.lng)
                }
                val injectResult = manager.inject(
                    lat = target.lat, lng = target.lng,
                    altitude = result.altitude, speed = result.speed,
                    bearing = result.bearing, accuracy = result.accuracy
                )
                if (injectResult.isFailure) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@MockLocationService,
                            injectResult.exceptionOrNull()?.message ?: "注入失败，请检查模拟位置授权",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    break
                }
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= 1000L) {
                    updateNotification("虚拟位置：${String.format("%.5f", result.lat)}, ${String.format("%.5f", result.lng)}")
                    lastNotifyMs = now
                }
                delay(intervalMs)
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "模拟定位服务", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "保持虚拟定位在后台持续生效" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, com.example.mockloc.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_location)
            .setContentTitle("模拟定位助手正在运行")
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(1, buildNotification(text))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        manager.stop()  // 恢复真实定位
        super.onDestroy()
    }
}
