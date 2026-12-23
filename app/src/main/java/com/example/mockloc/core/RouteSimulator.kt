package com.example.mockloc.core

import kotlin.math.*

/**
 * 路线模拟器（文档阶段四）。
 *
 * 支持两点/多点之间的直线插值匀速移动，可设置速度、循环行走、暂停继续。
 * 每帧根据当前进度算出插值点，再交给 MockLocationManager 注入；
 * 同时叠加 DriftHelper 的自然抖动，让移动轨迹更真实。
 */
class RouteSimulator {

    private var points: List<LatLng> = emptyList()
    private var segmentIndex = 0
    private var segmentProgress = 0.0   // 当前路段已走比例 0~1
    private var paused = false
    var loop = true

    /** 设置路线点（至少 2 个） */
    fun setRoute(routePoints: List<LatLng>) {
        points = routePoints
        segmentIndex = 0
        segmentProgress = 0.0
    }

    fun hasRoute(): Boolean = points.size >= 2

    fun pause() { paused = true }
    fun resume() { paused = false }
    fun isPaused(): Boolean = paused

    fun reset() {
        segmentIndex = 0
        segmentProgress = 0.0
    }

    /**
     * 推进一步。
     * @param speedMps 移动速度（米/秒）
     * @param drift 是否叠加自然抖动
     * @return 本帧应注入的位置；到达终点且不循环时返回 null
     */
    fun step(speedMps: Float, drift: Boolean): DriftHelper.DriftedPoint? {
        if (!hasRoute() || paused) return null

        val a = points[segmentIndex]
        val b = points[segmentIndex + 1]
        val distance = haversine(a, b)
        if (distance <= 0.1) {
            advanceSegment()
            return null
        }

        // 帧间隔按 1 秒估算（服务里 1 秒一帧），速度换算成比例
        segmentProgress += (speedMps.toDouble() / distance)
        if (segmentProgress >= 1.0) {
            segmentProgress = 0.0
            val reachedEnd = segmentIndex == points.size - 2
            advanceSegment()
            if (reachedEnd && !loop) return null
        }

        val curA = points[segmentIndex]
        val curB = points[minOf(segmentIndex + 1, points.size - 1)]
        val lat = curA.latitude + (curB.latitude - curA.latitude) * segmentProgress
        val lng = curA.longitude + (curB.longitude - curA.longitude) * segmentProgress
        val bearing = bearingDegrees(curA, curB).toFloat()
        val d = DriftHelper.drift(lat, lng, radiusMeters = 2.0, enableDrift = drift)
        return d.copy(speed = speedMps, bearing = bearing)
    }

    private fun advanceSegment() {
        if (segmentIndex < points.size - 2) {
            segmentIndex++
        } else if (loop) {
            segmentIndex = 0
        }
    }

    /** 两点球面距离（米） */
    private fun haversine(p1: LatLng, p2: LatLng): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(p2.latitude - p1.latitude)
        val dLng = Math.toRadians(p2.longitude - p1.longitude)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(p1.latitude)) * cos(Math.toRadians(p2.latitude)) *
                sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }

    /** 两点方位角（度，0=正北） */
    private fun bearingDegrees(p1: LatLng, p2: LatLng): Double {
        val lat1 = Math.toRadians(p1.latitude)
        val lat2 = Math.toRadians(p2.latitude)
        val dLng = Math.toRadians(p2.longitude - p1.longitude)
        val y = sin(dLng) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }
}
