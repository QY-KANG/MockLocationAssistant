package com.example.mockloc.map

import android.content.Context
import android.view.View
import com.example.mockloc.core.LatLng
import com.example.mockloc.core.SearchResult

/**
 * 地图能力抽象层。
 * 上层（MainActivity）只依赖这个接口，底层由两个 flavor 各自实现：
 *  - amap flavor → AmapMapController（高德 SDK）
 *  - osm  flavor → OsmMapController（WebView + Leaflet，免 KEY）
 * 这样切换地图方案时，业务逻辑完全不用改。
 */
interface MapController {

    /** 创建地图 View，交给 Activity 添加到布局 */
    fun createView(context: Context): View

    /** 长按地图选点回调 */
    fun setOnLongClick(listener: (LatLng) -> Unit)

    /** 移动镜头到指定点 */
    fun moveTo(point: LatLng, zoom: Float = 15f, animate: Boolean = true)

    /** 在地图上打一个标记 */
    fun addMarker(point: LatLng, title: String)

    /** 清除所有标记 */
    fun clearMarkers()

    /** 绘制路线（折线） */
    fun drawRoute(points: List<LatLng>)

    /**
     * 关键字搜索地址/地标。
     * 搜索是异步的，结果通过 callback 回传。
     */
    fun search(keyword: String, callback: (List<SearchResult>) -> Unit)

    /**
     * 逆地理编码：把经纬度解析成可读地址（地图页选点后显示）。
     * 异步回调，失败时回传 null。
     */
    fun reverseGeocode(point: LatLng, callback: (String?) -> Unit)

    fun onResume()
    fun onPause()
    fun onDestroy()
}
