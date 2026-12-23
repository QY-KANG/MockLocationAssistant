package com.example.mockloc

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.example.mockloc.core.LatLng
import com.example.mockloc.core.MockLocationManager
import com.example.mockloc.core.MockLocationService
import com.example.mockloc.core.SearchResult
import com.example.mockloc.data.PreferencesRepository
import com.example.mockloc.map.MapController
import com.example.mockloc.map.MapControllerFactory
import com.example.mockloc.ui.FavoritesActivity
import com.example.mockloc.ui.HistoryActivity
import com.example.mockloc.ui.MainViewModel
import com.example.mockloc.ui.SettingsActivity
import com.example.mockloc.ui.SelfCheckActivity
import com.example.mockloc.util.PermissionHelper

/**
 * 主页面：地图选点 + 搜索 + 一键模拟 + 收藏/历史/路线/悬浮窗/设置入口。
 * 页面原型对应文档「四、页面文字原型」。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var mapController: MapController
    private lateinit var vm: MainViewModel
    private lateinit var prefs: PreferencesRepository
    private lateinit var mockManager: MockLocationManager

    private lateinit var etSearch: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvCoords: TextView
    private lateinit var tvAddress: TextView
    private lateinit var btnStartStop: Button

    private var currentPoint: LatLng = LatLng(39.9042, 116.4074)
    private val routePoints = mutableListOf<LatLng>()
    private var simulating = false

    companion object {
        private const val REQ_LOCATION = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = ViewModelProvider(this)[MainViewModel::class.java]
        prefs = PreferencesRepository(this)
        mockManager = MockLocationManager(this)
        currentPoint = LatLng(prefs.lastLat, prefs.lastLng)
        routePoints.addAll(prefs.getRoute())

        buildUI()
        requestPermissionsIfNeeded()
    }

    /** 用代码构建界面，避免依赖复杂布局文件，稳定不易出错 */
    private fun buildUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(0xFFF5F6F8.toInt())
        }

        // ── 顶部标题 ──
        val title = TextView(this).apply {
            text = "模拟定位助手"
            textSize = 18f; setTextColor(0xFF222222.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 16)
        }
        root.addView(title)

        // ── 搜索栏 ──
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(16, 0, 16, 8) }
        }
        etSearch = EditText(this).apply {
            hint = "搜索城市 / 地址 / 地标"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSearch = Button(this).apply { text = "搜索" }
        val btnCoord = Button(this).apply { text = "经纬度" }
        searchRow.addView(etSearch)
        searchRow.addView(btnSearch)
        searchRow.addView(btnCoord)
        root.addView(searchRow)

        // ── 地图容器 ──
        mapController = MapControllerFactory.create()
        val mapView = mapController.createView(this)
        mapView.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )
        root.addView(mapView)

        // 长按地图选点
        mapController.setOnLongClick { point -> selectPoint(point, "地图选点") }

        // ── 当前坐标显示 ──
        tvCoords = TextView(this).apply {
            text = formatCoords(currentPoint)
            textSize = 13f; setTextColor(0xFF555555.toInt())
            gravity = Gravity.CENTER
            setPadding(12, 12, 12, 4)
        }
        root.addView(tvCoords)

        // ── 逆地理编码地址显示 ──
        tvAddress = TextView(this).apply {
            text = "地址：正在获取…"
            textSize = 12f; setTextColor(0xFF888888.toInt())
            gravity = Gravity.CENTER
            setPadding(12, 0, 12, 4)
            maxLines = 2
        }
        root.addView(tvAddress)

        tvStatus = TextView(this).apply {
            text = "状态：未启动"
            textSize = 13f; setTextColor(0xFF888888.toInt())
            gravity = Gravity.CENTER
            setPadding(12, 0, 12, 12)
        }
        root.addView(tvStatus)

        // ── 主操作按钮 ──
        btnStartStop = Button(this).apply {
            text = "▶ 一键开启模拟定位"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(16, 4, 16, 8) }
            setBackgroundColor(0xFF1A73E8.toInt())
            setTextColor(0xFFFFFFFF.toInt())
        }
        root.addView(btnStartStop)

        // ── 功能按钮区（两行） ──
        val grid = GridLayout(this).apply {
            columnCount = 3
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(16, 0, 16, 16) }
        }
        val btnFav = makeGridButton("收藏点")
        val btnHistory = makeGridButton("历史记录")
        val btnRoute = makeGridButton("路线模拟")
        val btnFloat = makeGridButton("悬浮窗")
        val btnGuide = makeGridButton("授权指引")
        val btnMockAuth = makeGridButton("模拟授权")
        val btnSettings = makeGridButton("设置")
        val btnSelfCheck = makeGridButton("定位自检")
        listOf(btnFav, btnHistory, btnRoute, btnFloat, btnGuide, btnMockAuth, btnSettings, btnSelfCheck)
            .forEach { grid.addView(it) }
        root.addView(grid)

        setContentView(root)

        // ── 事件绑定 ──
        btnSearch.setOnClickListener { doSearch() }
        btnCoord.setOnClickListener { showCoordinateDialog() }
        btnStartStop.setOnClickListener { toggleSimulation() }
        btnFav.setOnClickListener { startActivity(Intent(this, FavoritesActivity::class.java)) }
        btnHistory.setOnClickListener { startActivity(Intent(this, HistoryActivity::class.java)) }
        btnSettings.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        btnRoute.setOnClickListener { showRouteDialog() }
        btnFloat.setOnClickListener { toggleFloating() }
        btnGuide.setOnClickListener { showAuthGuide() }
        btnMockAuth.setOnClickListener { showMockAuthShortcut() }
        btnSelfCheck.setOnClickListener { startActivity(Intent(this, SelfCheckActivity::class.java)) }

        // 恢复上次位置显示
        mapController.moveTo(currentPoint, 15f, false)
        mapController.addMarker(currentPoint, "当前虚拟位置")
        resolveAddress(currentPoint)
    }

    /** 逆地理编码：把选中的坐标解析成地址显示到地图上 */
    private fun resolveAddress(point: LatLng) {
        tvAddress.text = "地址：正在获取…"
        mapController.reverseGeocode(point) { address ->
            tvAddress.text = if (address.isNullOrBlank()) {
                "地址：无法解析（请检查网络）"
            } else {
                "地址：$address"
            }
        }
    }

    private fun makeGridButton(text: String): Button = Button(this).apply {
        this.text = text
        textSize = 13f
        layoutParams = GridLayout.LayoutParams().apply {
            width = 0; height = ViewGroup.LayoutParams.WRAP_CONTENT
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(4, 4, 4, 4)
        }
    }

    private fun formatCoords(p: LatLng): String =
        String.format("当前位置：纬度 %.5f，经度 %.5f", p.latitude, p.longitude)

    /** 选中一个点：更新坐标、打标记、写入历史 */
    private fun selectPoint(point: LatLng, name: String) {
        currentPoint = point
        vm.setCurrent(point.latitude, point.longitude)
        vm.addHistory(name, point.latitude, point.longitude)
        tvCoords.text = formatCoords(point)
        mapController.addMarker(point, name)
        resolveAddress(point)
    }

    private fun doSearch() {
        val keyword = etSearch.text.toString().trim()
        if (keyword.isEmpty()) {
            Toast.makeText(this, "请输入要搜索的地址", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "搜索中…", Toast.LENGTH_SHORT).show()
        mapController.search(keyword) { results ->
            if (results.isEmpty()) {
                Toast.makeText(this, "没有找到结果，试试更具体的地址", Toast.LENGTH_SHORT).show()
            } else {
                showSearchResults(results)
            }
        }
    }

    private fun showSearchResults(results: List<SearchResult>) {
        // 每项显示：名称（POI 类别） + 详细地址，点击后定位到该点
        val displayList = results.map { r ->
            val title = if (r.type.isNotBlank()) "${r.name}  [${r.type}]" else r.name
            if (r.address.isNotBlank() && r.address != r.name) "$title\n　${r.address}" else title
        }
        val adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_list_item_2, android.R.id.text1, displayList
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val parts = displayList[position].split("\n", limit = 2)
                view.findViewById<TextView>(android.R.id.text1).text = parts[0]
                view.findViewById<TextView>(android.R.id.text2).text =
                    if (parts.size > 1) parts[1] else ""
                return view
            }
        }
        AlertDialog.Builder(this)
            .setTitle("搜索结果（${results.size} 条，点选定位）")
            .setAdapter(adapter) { _, which ->
                val r = results[which]
                selectPoint(LatLng(r.latitude, r.longitude), r.name)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 经纬度手动输入（对应文档「精准经纬度手动输入」） */
    private fun showCoordinateDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val latEt = EditText(this).apply { hint = "纬度，如 39.90420"; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val lngEt = EditText(this).apply { hint = "经度，如 116.40740"; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL }
        latEt.setText(String.format("%.5f", currentPoint.latitude))
        lngEt.setText(String.format("%.5f", currentPoint.longitude))
        container.addView(latEt); container.addView(lngEt)

        AlertDialog.Builder(this)
            .setTitle("手动输入经纬度")
            .setView(container)
            .setPositiveButton("定位") { _, _ ->
                try {
                    val lat = latEt.text.toString().toDouble()
                    val lng = lngEt.text.toString().toDouble()
                    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) {
                        Toast.makeText(this, "经纬度超出范围", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    selectPoint(LatLng(lat, lng), "手动输入")
                } catch (e: Exception) {
                    Toast.makeText(this, "请输入合法数字", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 一键开启 / 关闭模拟定位 */
    private fun toggleSimulation() {
        if (simulating) {
            MockLocationService.stop(this)
            simulating = false
            btnStartStop.text = "▶ 一键开启模拟定位"
            btnStartStop.setBackgroundColor(0xFF1A73E8.toInt())
            tvStatus.text = "状态：已停止（真实定位）"
        } else {
            if (!PermissionHelper.hasLocationPermission(this)) {
                PermissionHelper.requestLocationPermission(this, REQ_LOCATION)
                return
            }
            // 检查是否已授权模拟位置；未授权则引导
            if (!mockManager.isMockLocationEnabled()) {
                AlertDialog.Builder(this)
                    .setTitle("需要先授权模拟位置")
                    .setMessage("请点“去设置”，在开发者选项中找到“选择模拟位置信息应用”，选中本 App，然后回来重试。\n\n如果找不到开发者选项：设置→关于手机→连点版本号 7 次开启。")
                    .setPositiveButton("去设置") { _, _ -> PermissionHelper.openDeveloperOptions(this) }
                    .setNegativeButton("取消", null)
                    .show()
                return
            }
            if (!PermissionHelper.hasNotificationPermission(this)) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions(
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1003
                    )
                }
            }
            prefs.routeMode = prefs.hasRoute() && prefs.routeMode
            MockLocationService.start(this, currentPoint.latitude, currentPoint.longitude)
            simulating = true
            btnStartStop.text = "■ 停止模拟（恢复真实定位）"
            btnStartStop.setBackgroundColor(0xFFE53935.toInt())
            tvStatus.text = "状态：模拟中" + if (prefs.routeMode) " · 路线模式" else " · 定点模式"
            // 首次开启时弹出“生效范围”提示，避免用户误以为对微信/钉钉不生效是 App 故障
            showAntiDetectTipOnce()
        }
    }

    /** 路线模拟：把当前点依次加入路线，再设定速度开始 */
    private fun showRouteDialog() {
        val tv = TextView(this).apply {
            text = "路线点数：${routePoints.size}（至少 2 个）\n提示：先在地图上长按选点，再点“添加当前点”"
            setPadding(48, 24, 48, 8)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; addView(tv)
        }

        fun refreshText() {
            tv.text = "路线点数：${routePoints.size}（至少 2 个）\n提示：先在地图上长按选点，再点“添加当前点”"
        }

        AlertDialog.Builder(this)
            .setTitle("路线模拟")
            .setView(container)
            .setNeutralButton("添加当前点") { _, _ ->
                routePoints.add(currentPoint)
                prefs.saveRoute(routePoints)
                mapController.drawRoute(routePoints)
                refreshText()
            }
            .setPositiveButton("开始路线") { _, _ ->
                if (routePoints.size < 2) {
                    Toast.makeText(this, "请先添加至少 2 个路线点", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                prefs.saveRoute(routePoints)
                prefs.routeMode = true
                mapController.drawRoute(routePoints)
                if (!simulating) toggleSimulation()
                else Toast.makeText(this, "路线已应用，正在行走", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("清空路线") { _, _ ->
                routePoints.clear()
                prefs.saveRoute(emptyList())
                prefs.routeMode = false
                mapController.clearMarkers()
            }
            .show()
    }

    /** 悬浮窗开关 */
    private fun toggleFloating() {
        if (!PermissionHelper.canDrawOverlay(this)) {
            AlertDialog.Builder(this)
                .setTitle("需要悬浮窗权限")
                .setMessage("点击“去设置”开启本 App 的悬浮窗权限，返回后再点一次。")
                .setPositiveButton("去设置") { _, _ -> PermissionHelper.openOverlaySettings(this) }
                .setNegativeButton("取消", null)
                .show()
            return
        }
        // 用 prefs 里的一个标志位记录悬浮窗开关状态
        if (prefs.floatingShown) {
            com.example.mockloc.core.FloatingWindowService.stop(this)
            prefs.floatingShown = false
            Toast.makeText(this, "悬浮窗已关闭", Toast.LENGTH_SHORT).show()
        } else {
            com.example.mockloc.core.FloatingWindowService.start(this)
            prefs.floatingShown = true
            Toast.makeText(this, "悬浮窗已显示，可拖动", Toast.LENGTH_SHORT).show()
        }
    }

    /** 授权指引页（对应文档「启动页 & 权限申请页」）+ 生效范围说明 */
    private fun showAuthGuide() {
        val msg = """
            【使用前请完成 3 项授权】
            1. 定位权限：允许“仅使用期间”。
            2. 模拟位置应用：开发者选项 → 选择模拟位置信息应用 → 选中本 App。
            3. 悬浮窗权限（用悬浮操控时）：系统弹窗里允许。

            【生效范围说明（必读）】
            本 App 向系统注入的是带 “mock（模拟）” 标记的定位，
            只读取系统标准定位、不做校验的软件会生效（如系统地图、天气、
            浏览器网页定位、自研测试 App 等）。

            但以下软件有独立的防作弊校验，通常【不生效】：
            • 微信 / QQ：会识别 mock 标记，回退到基站/WiFi 真实位置。
            • 钉钉 / 北森 / 企业微信等考勤打卡：多重校验（mock 标记 + WiFi +
              基站 + 蓝牙 + 人脸），检测到模拟环境会直接拒绝。
            • 高德 / 百度地图等大厂导航：部分版本会交叉验证，可能不生效。

            这是对方 App 的反作弊机制，本工具无法绕过，也请勿用于虚假打卡
            等违规用途。若某软件不生效，属于上述限制，并非本 App 故障
            （可在“设置”里确认注入是否已开启）。

            本工具仅限个人学习与合法测试用途。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("授权指引 & 生效范围")
            .setMessage(msg)
            .setNeutralButton("开发者选项") { _, _ -> PermissionHelper.openDeveloperOptions(this) }
            .setPositiveButton("悬浮窗权限") { _, _ -> PermissionHelper.openOverlaySettings(this) }
            .setNegativeButton("知道了", null)
            .show()
    }

    /** 一键跳转“选择模拟位置信息应用”，并提示当前授权状态 */
    private fun showMockAuthShortcut() {
        val authorized = try {
            mockManager.isMockLocationEnabled()
        } catch (_: Exception) {
            false
        }
        val state = if (authorized) "当前：已获得模拟位置授权" else "当前：尚未授权（注入不会生效）"
        AlertDialog.Builder(this)
            .setTitle("模拟位置授权")
            .setMessage(
                "$state\n\n" +
                "点“去勾选”会打开系统的开发者选项相关页面，请找到“选择模拟位置信息应用”，\n" +
                "在其中选中“模拟定位助手”（包名 com.example.mockloc）。\n\n" +
                "若打开的不是该页面，请手动进入：\n" +
                "设置 → 系统/其他设置 → 开发者选项 → 选择模拟位置信息应用。\n\n" +
                "找不到开发者选项：设置 → 关于手机 → 连点“版本号”7 次。"
            )
            .setPositiveButton("去勾选") { _, _ -> PermissionHelper.openMockLocationSettings(this) }
            .setNeutralButton("仅开开发者选项") { _, _ -> PermissionHelper.openDeveloperOptions(this) }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 首次成功开启模拟时的提示：说明哪些软件可能不生效，避免误以为 App 坏了 */
    private fun showAntiDetectTipOnce() {
        if (prefs.antiDetectTipShown) return
        prefs.antiDetectTipShown = true
        val msg = """
            模拟位置已开启,系统定位已切换为你选的坐标。

            请留意生效范围:
            • 只读系统定位的软件会生效(系统地图、天气、网页定位等)。
            • 微信、钉钉、北森、企业微信等有独立防作弊校验,会识别 mock
              标记并回退到真实位置,通常【不生效】,这是对方机制,本工具
              无法绕过,也不建议用于打卡作弊。

            若某软件定位没变,多半属于上述情况,并非本 App 故障。
            完整说明见首页“授权指引”。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("生效范围提示")
            .setMessage(msg)
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun requestPermissionsIfNeeded() {
        if (!PermissionHelper.hasLocationPermission(this)) {
            PermissionHelper.requestLocationPermission(this, REQ_LOCATION)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // 权限结果无需特殊处理，用户点“开启模拟”时会再次校验
    }

    override fun onResume() { super.onResume(); mapController.onResume() }
    override fun onPause() { super.onPause(); mapController.onPause() }
    override fun onDestroy() { mapController.onDestroy(); super.onDestroy() }
}
