package com.example.mockloc.data

import android.content.Context
import android.content.SharedPreferences
import com.example.mockloc.core.LatLng
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地数据仓库：用 SharedPreferences 持久化收藏点、历史记录、设置项。
 * 文档里说“无数据库压力、SharedPreferences/轻量 SQLite 均可”，这里选最轻量的 SP。
 */
class PreferencesRepository(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("mockloc_prefs", Context.MODE_PRIVATE)

    // ── 当前位置 ──
    var lastLat: Double
        get() = sp.getFloat(KEY_LAST_LAT, 39.9042f).toDouble()   // 默认北京
        set(value) = sp.edit().putFloat(KEY_LAST_LAT, value.toFloat()).apply()

    var lastLng: Double
        get() = sp.getFloat(KEY_LAST_LNG, 116.4074f).toDouble()
        set(value) = sp.edit().putFloat(KEY_LAST_LNG, value.toFloat()).apply()

    fun saveLastLocation(lat: Double, lng: Double) {
        sp.edit().putFloat(KEY_LAST_LAT, lat.toFloat()).putFloat(KEY_LAST_LNG, lng.toFloat()).apply()
    }

    // ── 收藏点 ──
    fun getFavorites(): List<FavoritePoint> {
        val arr = JSONArray(sp.getString(KEY_FAVORITES, "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            // opt 系列兼容旧数据：老收藏点没有这两个字段时按 null（跟随全局）处理
            val drift = if (o.has("drift") && !o.isNull("drift")) o.getDouble("drift").toFloat() else null
            val interval = if (o.has("interval") && !o.isNull("interval")) o.getLong("interval") else null
            FavoritePoint(
                id = o.getLong("id"),
                name = o.getString("name"),
                latitude = o.getDouble("lat"),
                longitude = o.getDouble("lng"),
                timestamp = o.getLong("ts"),
                driftRadius = drift,
                injectIntervalMs = interval
            )
        }
    }

    fun addFavorite(name: String, lat: Double, lng: Double) {
        val list = getFavorites().toMutableList()
        list.add(FavoritePoint(System.currentTimeMillis(), name, lat, lng, System.currentTimeMillis()))
        sp.edit().putString(KEY_FAVORITES, favoritesToJson(list)).apply()
    }

    fun removeFavorite(id: Long) {
        val list = getFavorites().filterNot { it.id == id }
        sp.edit().putString(KEY_FAVORITES, favoritesToJson(list)).apply()
    }

    fun renameFavorite(id: Long, newName: String) {
        val list = getFavorites().map {
            if (it.id == id) it.copy(name = newName) else it
        }
        sp.edit().putString(KEY_FAVORITES, favoritesToJson(list)).apply()
    }

    /** 给某个收藏点设置独立参数；传 null 表示恢复跟随全局 */
    fun updateFavoriteParams(id: Long, driftRadius: Float?, injectIntervalMs: Long?) {
        val list = getFavorites().map {
            if (it.id == id) it.copy(driftRadius = driftRadius, injectIntervalMs = injectIntervalMs) else it
        }
        sp.edit().putString(KEY_FAVORITES, favoritesToJson(list)).apply()
    }

    private fun favoritesToJson(list: List<FavoritePoint>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("name", it.name)
                put("lat", it.latitude); put("lng", it.longitude); put("ts", it.timestamp)
                // 只在有独立值时写入，null 不落盘，保持旧数据格式干净
                it.driftRadius?.let { r -> put("drift", r.toDouble()) }
                it.injectIntervalMs?.let { ms -> put("interval", ms) }
            })
        }
        return arr.toString()
    }

    // ── 历史记录（最多 20 条） ──
    fun getHistory(): List<HistoryPoint> {
        val arr = JSONArray(sp.getString(KEY_HISTORY, "[]"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            HistoryPoint(
                o.getLong("id"), o.getString("name"),
                o.getDouble("lat"), o.getDouble("lng"), o.getLong("ts")
            )
        }
    }

    fun addHistory(name: String, lat: Double, lng: Double) {
        val list = getHistory().toMutableList()
        list.add(0, HistoryPoint(System.currentTimeMillis(), name, lat, lng, System.currentTimeMillis()))
        val trimmed = list.take(20)   // 只保留最近 20 条
        val arr = JSONArray()
        trimmed.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("name", it.name)
                put("lat", it.latitude); put("lng", it.longitude); put("ts", it.timestamp)
            })
        }
        sp.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory() {
        sp.edit().putString(KEY_HISTORY, "[]").apply()
    }

    // ── 路线点 ──
    var routeJson: String
        get() = sp.getString(KEY_ROUTE, "[]") ?: "[]"
        set(value) = sp.edit().putString(KEY_ROUTE, value).apply()

    fun saveRoute(points: List<LatLng>) {
        val arr = JSONArray()
        points.forEach { arr.put(JSONArray().put(it.latitude).put(it.longitude)) }
        routeJson = arr.toString()
    }

    fun getRoute(): List<LatLng> {
        val arr = JSONArray(routeJson)
        return (0 until arr.length()).map { i ->
            val pair = arr.getJSONArray(i)
            LatLng(pair.getDouble(0), pair.getDouble(1))
        }
    }

    fun hasRoute(): Boolean = getRoute().size >= 2

    // ── 设置项 ──
    var routeMode: Boolean
        get() = sp.getBoolean(KEY_ROUTE_MODE, false)
        set(value) = sp.edit().putBoolean(KEY_ROUTE_MODE, value).apply()

    var routeLoop: Boolean
        get() = sp.getBoolean(KEY_ROUTE_LOOP, true)
        set(value) = sp.edit().putBoolean(KEY_ROUTE_LOOP, value).apply()

    var routePaused: Boolean
        get() = sp.getBoolean(KEY_ROUTE_PAUSED, false)
        set(value) = sp.edit().putBoolean(KEY_ROUTE_PAUSED, value).apply()

    var driftEnabled: Boolean
        get() = sp.getBoolean(KEY_DRIFT, true)
        set(value) = sp.edit().putBoolean(KEY_DRIFT, value).apply()

    // 注入刷新间隔（毫秒）：越小位置越连贯，默认 250ms 对齐主流模拟定位工具
    var injectIntervalMs: Long
        get() = sp.getLong(KEY_INJECT_INTERVAL, 250L)
        set(value) = sp.edit().putLong(KEY_INJECT_INTERVAL, value).apply()

    // 漂移半径（米）：默认 3m 是自然抖动；可调到 50~500m 模拟范围内移动
    var driftRadius: Float
        get() = sp.getFloat(KEY_DRIFT_RADIUS, 3.0f)
        set(value) = sp.edit().putFloat(KEY_DRIFT_RADIUS, value).apply()

    // 反检测：注入前抹掉 Location 的 mock 标记（API31+），默认开启
    var antiDetectEnabled: Boolean
        get() = sp.getBoolean(KEY_ANTI_DETECT, true)
        set(value) = sp.edit().putBoolean(KEY_ANTI_DETECT, value).apply()

    // 坐标转换：地图选点(GCJ-02)注入前转为标准 WGS-84，默认开启
    var coordConvertEnabled: Boolean
        get() = sp.getBoolean(KEY_COORD_CONVERT, true)
        set(value) = sp.edit().putBoolean(KEY_COORD_CONVERT, value).apply()

    var routeSpeed: Float
        get() = sp.getFloat(KEY_ROUTE_SPEED, 1.5f)
        set(value) = sp.edit().putFloat(KEY_ROUTE_SPEED, value).apply()

    // 反检测目标包名（逗号分隔），由 Xposed 模块通过 ContentProvider 跨进程读取。
    // 留空 = 作用于所有被 LSPatch Patch 的进程（推荐）。
    var targetPackages: String
        get() = sp.getString(KEY_TARGET_PACKAGES, "") ?: ""
        set(value) = sp.edit().putString(KEY_TARGET_PACKAGES, value).apply()

    var floatingShown: Boolean
        get() = sp.getBoolean(KEY_FLOATING_SHOWN, false)
        set(value) = sp.edit().putBoolean(KEY_FLOATING_SHOWN, value).apply()

    // 首次开启模拟时是否弹过“生效范围/反检测”提示（只弹一次，不打扰后续使用）
    var antiDetectTipShown: Boolean
        get() = sp.getBoolean(KEY_ANTI_DETECT_TIP, false)
        set(value) = sp.edit().putBoolean(KEY_ANTI_DETECT_TIP, value).apply()

    companion object {
        private const val KEY_LAST_LAT = "last_lat"
        private const val KEY_LAST_LNG = "last_lng"
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_HISTORY = "history"
        private const val KEY_ROUTE = "route"
        private const val KEY_ROUTE_MODE = "route_mode"
        private const val KEY_ROUTE_LOOP = "route_loop"
        private const val KEY_ROUTE_PAUSED = "route_paused"
        private const val KEY_DRIFT = "drift"
        private const val KEY_INJECT_INTERVAL = "inject_interval_ms"
        private const val KEY_DRIFT_RADIUS = "drift_radius"
        private const val KEY_ANTI_DETECT = "anti_detect"
        private const val KEY_COORD_CONVERT = "coord_convert"
        private const val KEY_ROUTE_SPEED = "route_speed"
        private const val KEY_FLOATING_SHOWN = "floating_shown"
        private const val KEY_ANTI_DETECT_TIP = "anti_detect_tip_shown"
        private const val KEY_TARGET_PACKAGES = "target_packages"
    }
}
