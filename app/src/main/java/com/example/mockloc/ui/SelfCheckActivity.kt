package com.example.mockloc.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.mockloc.BuildConfig
import com.example.mockloc.data.PreferencesRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 定位自检页（调试用，不参与定位注入）。
 *
 * 目的：不用靠猜，直接看三件事是不是真的成立——
 *   1. 系统侧有没有把本 App 认成“模拟位置应用”；
 *   2. App 侧的注入配置（反检测 / 坐标纠偏 / 路线）当前是什么状态；
 *   3. 用标准 LocationManager 监听 5 秒，看看系统实际派发出来的位置长什么样
 *      （坐标、精度、卫星数、数据年龄，以及 isMock 标记）。
 *
 * 第 3 条是重点：它读的是“系统给到 App 的那份位置”，也就是其它软件会拿到的东西。
 */
class SelfCheckActivity : AppCompatActivity() {

    companion object {
        private const val PROBE_MS = 5_000L
        private val PROBE_PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        )
    }

    private lateinit var prefs: PreferencesRepository
    private lateinit var lm: LocationManager
    private lateinit var tvReport: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)

    /** provider 名 → 一行回读描述（含“最后已知位置”的临时键） */
    private val received = LinkedHashMap<String, String>()
    private var probeFinished = false
    private var probeError: String? = null
    private var reportText = ""

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val p = location.provider ?: "unknown"
            received[p] = describe(location)
            render()
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "定位自检"
        prefs = PreferencesRepository(this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        buildUI()
        startProbe()
    }

    private fun buildUI() {
        val root = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(24, 20, 24, 24)
        }

        val tip = TextView(this).apply {
            text = "下面这一份是“系统实际派发出来的位置”，也就是其它 App 会读到的内容。"
            textSize = 13f
            setTextColor(0xFF888888.toInt())
            setPadding(0, 0, 0, 12)
        }
        box.addView(tip)

        tvReport = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF222222.toInt())
            setLineSpacing(2f, 1f)
            setTextIsSelectable(true)
        }
        box.addView(tvReport)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 20, 0, 0) }
        }
        val btnRetest = Button(this).apply {
            text = "重新检测"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnRetest.setOnClickListener { startProbe() }
        val btnCopy = Button(this).apply {
            text = "复制结果"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnCopy.setOnClickListener {
            if (reportText.isBlank()) {
                Toast.makeText(this, "还没有结果", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("定位自检", reportText))
            Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
        }
        actions.addView(btnRetest)
        actions.addView(btnCopy)
        box.addView(actions)

        root.addView(box)
        setContentView(root)
    }

    // ───────────────────────── 探针 ─────────────────────────

    private fun startProbe() {
        stopProbe()
        received.clear()
        probeFinished = false
        probeError = null
        render()

        if (!hasLocationPermission()) {
            probeError = "没有定位权限，读不到系统位置。请先授予“使用期间允许”。"
            probeFinished = true
            render()
            return
        }

        var registered = 0
        PROBE_PROVIDERS.forEach { provider ->
            try {
                // 先取一次“最后已知位置”，作为没等到实时回调时的兜底信号
                lm.getLastKnownLocation(provider)?.let {
                    received["$provider（最后已知）"] = describe(it)
                }
                lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                registered++
            } catch (e: SecurityException) {
                probeError = "定位权限被拒绝：${e.message}"
            } catch (e: IllegalArgumentException) {
                probeError = "系统没有 $provider 这个定位源：${e.message}"
            } catch (e: Exception) {
                probeError = "注册监听失败（$provider）：${e.javaClass.simpleName}"
            }
        }
        if (registered == 0 && probeError == null) {
            probeError = "两个定位源都没能注册上监听"
        }

        mainHandler.postDelayed({ finishProbe() }, PROBE_MS)
    }

    private fun finishProbe() {
        probeFinished = true
        stopProbe()
        render()
    }

    private fun stopProbe() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            lm.removeUpdates(listener)
        } catch (_: Exception) {
        }
    }

    // ───────────────────────── 报告 ─────────────────────────

    private fun render() {
        val sb = StringBuilder()

        sb.append("检测时间：").append(timeFmt.format(Date())).append('\n')
        sb.append("设备：Android ").append(Build.VERSION.RELEASE)
            .append("（API ").append(Build.VERSION.SDK_INT).append("）\n")
        sb.append("版本：").append(BuildConfig.VERSION_NAME)
            .append(" · ").append(BuildConfig.FLAVOR).append(" 版\n\n")

        // 1. 系统侧
        sb.append("【1】系统侧状态\n")
        sb.append("· 是否被选为模拟位置应用：").append(mockAppOpsState()).append('\n')
        sb.append("· mock_location 开关值：").append(secureMockFlagValue()).append('\n')
        sb.append("· 开发者选项：").append(developerOptionsState()).append('\n')
        sb.append("· 定位权限：").append(if (hasLocationPermission()) "已授予" else "未授予").append("\n\n")

        // 2. App 侧配置
        sb.append("【2】App 侧注入配置\n")
        sb.append("· 反检测（隐藏模拟标记）：").append(onOff(prefs.antiDetectEnabled)).append('\n')
        sb.append("· 防检测微小漂移：").append(onOff(prefs.driftEnabled)).append('\n')
        sb.append("· 坐标纠偏（GCJ-02→WGS-84）：").append(onOff(prefs.coordConvertEnabled))
            .append(if (BuildConfig.FLAVOR == "amap") "（amap 版生效）" else "（osm 版不转换）").append('\n')
        sb.append("· 路线模式：").append(onOff(prefs.routeMode)).append('\n')
        sb.append("· 界面选点：")
            .append(String.format(Locale.US, "%.6f, %.6f", prefs.lastLat, prefs.lastLng))
            .append("（地图坐标系）\n\n")

        // 3. 实时回读
        sb.append("【3】系统实际派发的位置（监听 ").append(PROBE_MS / 1000).append(" 秒）\n")
        if (received.isEmpty()) {
            sb.append("· 暂无回调").append(if (probeFinished) "（" + (PROBE_MS / 1000) + " 秒内没收到任何位置）" else "…").append('\n')
        } else {
            received.forEach { (k, v) -> sb.append("· ").append(k).append("：").append(v).append('\n') }
        }
        probeError?.let { sb.append("· 异常：").append(it).append('\n') }
        sb.append('\n')

        // 4. 结论
        sb.append("【4】结论\n")
        conclusionLines().forEach { sb.append("· ").append(it).append('\n') }

        reportText = sb.toString()
        tvReport.text = reportText
    }

    private fun conclusionLines(): List<String> {
        val lines = mutableListOf<String>()
        val live = received.filterKeys { !it.contains("最后已知") }

        if (!hasLocationPermission()) {
            lines += "没有定位权限，先授权再回来检测。"
            return lines
        }
        if (live.isEmpty() && received.isEmpty()) {
            lines += "没收到任何位置回调。常见原因：模拟服务没开启（首页按钮没点）、"
            lines += "没在开发者选项里把本 App 选为模拟位置应用，或系统定位总开关关着。"
            if (probeError != null) lines += "本次异常：" + probeError!!
            return lines
        }

        val mockFlags = live.values.any { it.contains("isMock=true") || it.contains("isFromMockProvider=true") }
        val allReal = live.isNotEmpty() && !mockFlags

        if (mockFlags) {
            lines += "读到的位置带 mock 标记（isMock=true）：这是系统在派发时打的标，"
            lines += "App 自己 setMock(false) 改不掉系统这一份，所以读标准定位的软件仍能识别。"
            lines += "这不是你 App 的 bug，也不是改代码能消除的行为。"
        }
        if (allReal) {
            if (coordinatesNearSelected()) {
                lines += "坐标接近界面选点且 isMock=false：当前读到的是真实定位，说明注入没有生效"
                lines += "（服务没开 / 授权没给 / 注入被系统拒绝）。"
            } else {
                lines += "读到的位置 isMock=false 且离选点很远：这是手机的 GPS 真实位置，"
                lines += "说明当下没有注入在跑。"
            }
        }
        if (live.isNotEmpty() && mockFlags && coordinatesNearSelected()) {
            lines += "坐标与界面选点接近且能持续刷新 → 注入链路本身是通的，问题只在“标记”这一层。"
        }
        lines += "需要继续排查时，点“复制结果”，把这份报告发我。"
        return lines
    }

    // ───────────────────────── 各状态读取 ─────────────────────────

    private fun describe(loc: Location): String {
        val sb = StringBuilder()
        sb.append(String.format(Locale.US, "%.6f, %.6f", loc.latitude, loc.longitude))
        sb.append(" | 精度 ").append(String.format(Locale.US, "%.1f", loc.accuracy)).append("m")
        sb.append(" | 海拔 ").append(String.format(Locale.US, "%.1f", loc.altitude)).append("m")
        val sats = loc.extras?.getInt("satellites", -1) ?: -1
        sb.append(" | 卫星 ").append(if (sats >= 0) sats.toString() else "无")
        val ageMs = if (loc.elapsedRealtimeNanos > 0) {
            (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000
        } else -1L
        sb.append(" | 数据年龄 ").append(if (ageMs >= 0) "${ageMs}ms" else "无")
        sb.append(" | ").append(mockFlagText(loc))
        return sb.toString()
    }

    private fun mockFlagText(loc: Location): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "isMock=" + loc.isMock
        } else {
            @Suppress("DEPRECATION")
            "isFromMockProvider=" + loc.isFromMockProvider
        }
    }

    private fun mockAppOpsState(): String {
        return try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow("android:mock_location", Process.myUid(), packageName)
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow("android:mock_location", Process.myUid(), packageName)
            }
            when (mode) {
                android.app.AppOpsManager.MODE_ALLOWED -> "是（AppOps 允许）"
                android.app.AppOpsManager.MODE_ERRORED -> "否（AppOps 拒绝）"
                android.app.AppOpsManager.MODE_IGNORED -> "否（AppOps 忽略）"
                else -> "未设置（AppOps=${mode}，通常等于未选中）"
            }
        } catch (e: Exception) {
            "无法判定（${e.javaClass.simpleName}）"
        }
    }

    private fun secureMockFlagValue(): String {
        return try {
            val v = Settings.Secure.getInt(contentResolver, "mock_location", -1)
            if (v < 0) "不存在（新系统改用 AppOps，属正常）" else v.toString()
        } catch (e: Exception) {
            "读不到（${e.javaClass.simpleName}）"
        }
    }

    private fun developerOptionsState(): String {
        return try {
            val v = Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
            if (v == 1) "已开启" else "未开启（需要它才能指定模拟位置应用）"
        } catch (e: Exception) {
            "读不到（${e.javaClass.simpleName}）"
        }
    }

    private fun coordinatesNearSelected(): Boolean {
        val live = received.filterKeys { !it.contains("最后已知") }
        if (live.isEmpty()) return false
        // 用“最后已知”或“实时”里任意一条与选点比较，容差 0.02°（约 2km），
        // 因为 amap 版会做 GCJ-02→WGS-84 转换，正常差几百米。
        return try {
            val text = live.values.first()
            val coords = text.substringBefore(" |").split(",")
            val lat = coords[0].trim().toDouble()
            val lng = coords[1].trim().toDouble()
            Math.abs(lat - prefs.lastLat) < 0.02 && Math.abs(lng - prefs.lastLng) < 0.02
        } catch (e: Exception) {
            false
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun onOff(b: Boolean): String = if (b) "开" else "关"

    override fun onDestroy() {
        stopProbe()
        super.onDestroy()
    }
}
