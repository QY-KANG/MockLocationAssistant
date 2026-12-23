# 高德地图混淆保留（若使用 amap flavor）
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-dontwarn com.amap.api.**
-dontwarn com.autonavi.**

# WebView JS 桥接方法保留（osm flavor）
-keepclassmembers class com.example.mockloc.map.* {
    @android.webkit.JavascriptInterface <methods>;
}
