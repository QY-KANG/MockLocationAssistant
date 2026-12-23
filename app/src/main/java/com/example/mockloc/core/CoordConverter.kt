package com.example.mockloc.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 坐标系转换工具（对应主流模拟定位工具的 l2/h 实现）。
 *
 * 背景：
 * - 高德/腾讯地图在国内使用 GCJ-02（“火星坐标”）；
 * - 系统 Location/GPS 标准是 WGS-84；
 * - 百度地图使用 BD-09。
 *
 * 高德地图上长按选出的点是 GCJ-02，如果原样注入到系统 GPS，
 * 再用高德/百度 SDK 读取时会二次偏移几百米，看起来“位置不准/很假”。
 * 因此在注入前要把 GCJ-02 转成 WGS-84，让系统 GPS 拿到标准坐标。
 *
 * 本文件为通用公开算法（Krasovsky 椭球 + 通用偏移模型），仅用于合法自测。
 */
object CoordConverter {

    private const val PI = Math.PI
    private const val A = 6378245.0            // Krasovsky 长半轴
    private const val EE = 0.00669342162296594323  // 偏心率平方

    data class Point(val lat: Double, val lng: Double)

    /** 是否在中国境外（境外无需转换） */
    private fun outOfChina(lat: Double, lng: Double): Boolean =
        lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    /** WGS-84 → GCJ-02 */
    fun wgs84ToGcj02(lat: Double, lng: Double): Point {
        if (outOfChina(lat, lng)) return Point(lat, lng)
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return Point(lat + dLat, lng + dLng)
    }

    /** GCJ-02 → WGS-84（迭代反解，精度约 1mm） */
    fun gcj02ToWgs84(lat: Double, lng: Double): Point {
        if (outOfChina(lat, lng)) return Point(lat, lng)
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        var mgLat = lat + (lat - gLat)
        var mgLng = lng + (lng - gLng)
        repeat(5) {
            val c = wgs84ToGcj02(mgLat, mgLng)
            mgLat += lat - c.lat
            mgLng += lng - c.lng
        }
        return Point(mgLat, mgLng)
    }

    /** WGS-84 → BD-09 */
    fun wgs84ToBd09(lat: Double, lng: Double): Point {
        val (gLat, gLng) = wgs84ToGcj02(lat, lng)
        return gcj02ToBd09(gLat, gLng)
    }

    /** GCJ-02 → BD-09 */
    fun gcj02ToBd09(lat: Double, lng: Double): Point {
        val x = lng; val y = lat
        val z = sqrt(x * x + y * y) + 0.00002 * sin(y * PI * 3000.0 / 180.0)
        val theta = Math.atan2(y, x) + 0.000003 * cos(x * PI * 3000.0 / 180.0)
        return Point(z * sin(theta) + 0.006, z * cos(theta) + 0.0065)
    }

    /** BD-09 → WGS-84 */
    fun bd09ToWgs84(lat: Double, lng: Double): Point {
        val x = lng - 0.0065; val y = lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * PI * 3000.0 / 180.0)
        val theta = Math.atan2(y, x) - 0.000003 * cos(x * PI * 3000.0 / 180.0)
        val gLng = z * cos(theta); val gLat = z * sin(theta)
        return gcj02ToWgs84(gLat, gLng)
    }
}
