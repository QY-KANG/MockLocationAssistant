package com.example.mockloc.map

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.view.View
import android.webkit.*
import com.example.mockloc.core.LatLng
import com.example.mockloc.core.SearchResult
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/**
 * 免 KEY 地图方案：WebView + Leaflet + OpenStreetMap 瓦片。
 * 搜索与逆地理编码都走 Nominatim（OSM 官方地理编码接口，免 KEY）。
 */
class OsmMapController : MapController {

    private var webView: WebView? = null
    private var longClickListener: ((LatLng) -> Unit)? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client = OkHttpClient()

    @SuppressLint("SetJavaScriptEnabled")
    override fun createView(context: Context): View {
        val wv = WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
                userAgentString = "Mozilla/5.0 (Linux; Android) MockLocAssistant/1.0"
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    evaluateJavascript(
                        "window.onLongClick=function(lat,lng){AndroidMap.onLongClick(lat,lng);};", null
                    )
                }
            }
            addJavascriptInterface(JsBridge(), "AndroidMap")
        }
        wv.loadUrl("file:///android_asset/map.html")
        webView = wv
        return wv
    }

    inner class JsBridge {
        @JavascriptInterface
        fun onLongClick(lat: Double, lng: Double) {
            longClickListener?.invoke(LatLng(lat, lng))
        }
    }

    override fun setOnLongClick(listener: (LatLng) -> Unit) { longClickListener = listener }

    private fun js(script: String) { webView?.evaluateJavascript(script, null) }

    override fun moveTo(point: LatLng, zoom: Float, animate: Boolean) {
        js("window.moveTo(${point.latitude},${point.longitude},$zoom);")
    }

    override fun addMarker(point: LatLng, title: String) {
        val safeTitle = title.replace("'", "\\'")
        js("window.addMarker(${point.latitude},${point.longitude},'$safeTitle');")
    }

    override fun clearMarkers() { js("window.clearMarkers();") }

    override fun drawRoute(points: List<LatLng>) {
        if (points.size < 2) return
        val arr = points.joinToString(",") { "[${it.latitude},${it.longitude}]" }
        js("window.drawRoute([$arr]);")
    }

    /** Nominatim 关键字搜索：地址与 POI 都在结果里，category 作为类型展示 */
    override fun search(keyword: String, callback: (List<SearchResult>) -> Unit) {
        scope.launch(Dispatchers.IO) {
            try {
                val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=10&q=" +
                        java.net.URLEncoder.encode(keyword, "UTF-8")
                val request = Request.Builder().url(url)
                    .header("User-Agent", "MockLocAssistant/1.0 (android)").build()
                val body = client.newCall(request).execute().body?.string() ?: ""
                val array = JSONArray(body)
                val list = (0 until array.length()).map { i ->
                    val o = array.getJSONObject(i)
                    val display = o.optString("display_name")
                    val category = o.optString("category")   // 如 amenity/building/place
                    val type = o.optString("type")
                    SearchResult(
                        name = display.split(",").firstOrNull()?.trim() ?: keyword,
                        address = display,
                        latitude = o.getDouble("lat"),
                        longitude = o.getDouble("lon"),
                        type = listOf(category, type).filter { it.isNotBlank() }.joinToString("/")
                    )
                }
                withContext(Dispatchers.Main) { callback(list) }
            } catch (e: Exception) {
                Log.e("OsmMap", "search failed", e)
                withContext(Dispatchers.Main) { callback(emptyList()) }
            }
        }
    }

    /** Nominatim 逆地理编码：坐标 -> 可读地址 */
    override fun reverseGeocode(point: LatLng, callback: (String?) -> Unit) {
        scope.launch(Dispatchers.IO) {
            try {
                val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&zoom=18&lat=" +
                        "${point.latitude}&lon=${point.longitude}"
                val request = Request.Builder().url(url)
                    .header("User-Agent", "MockLocAssistant/1.0 (android)").build()
                val body = client.newCall(request).execute().body?.string() ?: ""
                val display = if (body.isNotBlank() && body.startsWith("{")) {
                    org.json.JSONObject(body).optString("display_name").ifBlank { null }
                } else null
                withContext(Dispatchers.Main) { callback(display) }
            } catch (e: Exception) {
                Log.e("OsmMap", "reverse geocode failed", e)
                withContext(Dispatchers.Main) { callback(null) }
            }
        }
    }

    override fun onResume() { webView?.onResume() }
    override fun onPause() { webView?.onPause() }
    override fun onDestroy() {
        scope.cancel()
        webView?.destroy()
        webView = null
    }
}
