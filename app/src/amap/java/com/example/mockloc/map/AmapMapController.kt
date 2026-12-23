package com.example.mockloc.map

import android.content.Context
import android.view.View
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView
import com.amap.api.maps.model.*
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.PoiItem
import com.amap.api.services.core.ServiceSettings
import com.amap.api.services.geocoder.*
import com.amap.api.services.poisearch.PoiResult
import com.amap.api.services.poisearch.PoiSearch
import com.example.mockloc.core.LatLng
import com.example.mockloc.core.SearchResult

/**
 * 高德地图方案（文档推荐）：搜索 = POI 关键字搜索 + 地理编码，逆地理编码显示地址。
 * 需要在 app/libs 放入高德 3D 地图 + 搜索 jar，并在 local.properties 配置 AMAP_KEY。
 */
class AmapMapController : MapController {

    private var mapView: MapView? = null
    private var aMap: AMap? = null
    private var longClickListener: ((LatLng) -> Unit)? = null
    private var geocodeSearch: GeocodeSearch? = null

    // 正/逆地理编码回调分开保存，共用一个监听器按回调类型分发
    private var regeoCallback: ((String?) -> Unit)? = null
    // 正地理编码回调单独字段，避免与 search 的 POI 合并回调混淆
    private var geocodeSearchCallback: ((List<SearchResult>) -> Unit)? = null

    override fun createView(context: Context): View {
        // 高德 SDK 强制要求：任何地图/搜索接口调用前必须先声明隐私合规，否则抛 AMapException 崩溃。
        ServiceSettings.updatePrivacyShow(context, true, true)
        ServiceSettings.updatePrivacyAgree(context, true)

        val mv = MapView(context)
        mv.onCreate(null)
        val map = mv.map
        map.uiSettings.setZoomControlsEnabled(false)
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(com.amap.api.maps.model.LatLng(39.9042, 116.4074), 12f))
        map.setOnMapLongClickListener { latLng ->
            longClickListener?.invoke(LatLng(latLng.latitude, latLng.longitude))
        }

        geocodeSearch = GeocodeSearch(context).apply {
            setOnGeocodeSearchListener(object : GeocodeSearch.OnGeocodeSearchListener {
                /** 正地理编码：关键字 -> 坐标（search 兜底用） */
                override fun onGeocodeSearched(result: GeocodeResult?, rCode: Int) {
                    val cb = geocodeSearchCallback ?: return
                    geocodeSearchCallback = null
                    if (rCode == 1000 && result != null) {
                        val list = result.geocodeAddressList?.map { addr ->
                            val p: LatLonPoint = addr.latLonPoint
                            SearchResult(
                                name = addr.formatAddress ?: "",
                                address = addr.formatAddress ?: "",
                                latitude = p.latitude,
                                longitude = p.longitude
                            )
                        } ?: emptyList()
                        cb(list)
                    } else cb(emptyList())
                }

                /** 逆地理编码：坐标 -> 地址 */
                override fun onRegeocodeSearched(result: RegeocodeResult?, rCode: Int) {
                    val cb = regeoCallback ?: return
                    regeoCallback = null
                    if (rCode == 1000 && result != null) {
                        cb(result.regeocodeAddress?.formatAddress)
                    } else cb(null)
                }
            })
        }
        mapView = mv
        aMap = map
        return mv
    }

    override fun setOnLongClick(listener: (LatLng) -> Unit) { longClickListener = listener }

    private fun toAmap(p: LatLng) = com.amap.api.maps.model.LatLng(p.latitude, p.longitude)

    override fun moveTo(point: LatLng, zoom: Float, animate: Boolean) {
        val target = toAmap(point)
        if (animate) aMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(target, zoom))
        else aMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(target, zoom))
    }

    override fun addMarker(point: LatLng, title: String) {
        aMap?.clear()
        aMap?.addMarker(
            MarkerOptions()
                .position(toAmap(point))
                .title(title)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
        )
        moveTo(point, 15f)
    }

    override fun clearMarkers() { aMap?.clear() }

    override fun drawRoute(points: List<LatLng>) {
        if (points.size < 2) return
        aMap?.addPolyline(
            PolylineOptions()
                .addAll(points.map { toAmap(it) })
                .color(0xFF1A73E8.toInt())
                .width(8f)
                .geodesic(true)
        )
    }

    /**
     * 关键字搜索：优先 POI 搜索（餐饮/景点/地标等），再用地理编码补充地址类结果，
     * 两路异步都结束后按名称去重合并回调，保证搜索列表既全又准。
     */
    override fun search(keyword: String, callback: (List<SearchResult>) -> Unit) {
        val context = mapView?.context
        if (context == null) { callback(emptyList()); return }

        val lock = Any()
        var poiDone = false
        var geoDone = false
        var poiList = listOf<SearchResult>()
        var geoList = listOf<SearchResult>()
        fun finishIfReady() {
            synchronized(lock) {
                if (!poiDone || !geoDone) return
                // POI 在前，地理编码在后，按名称去重
                val seen = HashSet<String>()
                val merged = (poiList + geoList).filter { seen.add(it.name) }
                callback(merged)
            }
        }

        // ① POI 关键字搜索
        try {
            val query = PoiSearch.Query(keyword, "", "")   // 空城市=全国范围
            query.pageSize = 20
            query.pageNum = 0
            val poiSearch = PoiSearch(context, query)
            poiSearch.setOnPoiSearchListener(object : PoiSearch.OnPoiSearchListener {
                override fun onPoiSearched(result: PoiResult?, rCode: Int) {
                    poiList = if (rCode == 1000 && result != null) {
                        result.pois?.map { it.toSearchResult() } ?: emptyList()
                    } else emptyList()
                    poiDone = true
                    finishIfReady()
                }
                override fun onPoiItemSearched(item: PoiItem?, rCode: Int) {}
            })
            poiSearch.searchPOIAsyn()
        } catch (e: Exception) {
            poiDone = true
            finishIfReady()
        }

        // ② 地理编码兜底（地址/门牌号类关键字）
        val gs = geocodeSearch
        if (gs == null) {
            geoDone = true
            finishIfReady()
        } else {
            geocodeSearchCallback = { list ->
                geoList = list
                geoDone = true
                finishIfReady()
            }
            gs.getFromLocationNameAsyn(GeocodeQuery(keyword, ""))
            // 防止 SDK 拒不回调导致列表卡住：超时兜底
            mapView?.postDelayed({
                if (!geoDone) {
                    geoDone = true
                    finishIfReady()
                }
            }, 8000L)
        }
    }

    private fun PoiItem.toSearchResult() = SearchResult(
        name = title ?: "",
        address = listOfNotNull(provinceName, cityName, adName, snippet).distinct().joinToString(""),
        latitude = latLonPoint?.latitude ?: 0.0,
        longitude = latLonPoint?.longitude ?: 0.0,
        type = typeDes ?: ""
    )

    /** 逆地理编码：坐标 -> 可读地址 */
    override fun reverseGeocode(point: LatLng, callback: (String?) -> Unit) {
        val gs = geocodeSearch
        if (gs == null) { callback(null); return }
        regeoCallback = callback
        val query = RegeocodeQuery(
            LatLonPoint(point.latitude, point.longitude),
            200f,
            GeocodeSearch.AMAP   // 输入是高德坐标(GCJ-02)
        )
        gs.getFromLocationAsyn(query)
        // 超时兜底，避免不回调导致调用方一直等待
        mapView?.postDelayed({
            val cb = regeoCallback
            if (cb != null) { regeoCallback = null; cb(null) }
        }, 8000L)
    }

    override fun onResume() { mapView?.onResume() }
    override fun onPause() { mapView?.onPause() }
    override fun onDestroy() { mapView?.onDestroy() }
}
