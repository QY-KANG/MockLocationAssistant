package com.example.mockloc.core

import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 防检测 · 微小漂移算法（文档阶段五）。
 *
 * 真实 GPS 永远不会是一个绝对静止的点：它会有几米级的随机抖动、海拔浮动、
 * 速度与方向的细微变化。本类把这种“自然噪声”叠加到虚拟位置上，
 * 降低被 App 风控识别为“固定坐标外挂”的概率。
 *
 * 说明：这是通用工具能力，是否使用由用户自行决定，本工具仅限合法测试/自用场景。
 */
object DriftHelper {

    /** 1 米大约对应的经纬度度数（纬度方向固定，经度随纬度收缩） */
    private const val METERS_PER_DEGREE = 111_320.0

    /**
     * 在原始点上叠加随机漂移。
     * @param lat 原始纬度  @param lng 原始经度
     * @param radiusMeters 漂移半径（米），默认 2~4 米最自然
     * @return 漂移后的位置、海拔、速度、方位角
     */
    data class DriftedPoint(
        val lat: Double,
        val lng: Double,
        val altitude: Double,
        val speed: Float,
        val bearing: Float,
        val accuracy: Float
    )

    fun drift(
        lat: Double,
        lng: Double,
        radiusMeters: Double = 3.0,
        enableDrift: Boolean = true
    ): DriftedPoint {
        if (!enableDrift) {
            return DriftedPoint(lat, lng, 5.0, 0f, 0f, 3f)
        }
        // 极坐标随机：角度 0~2π，半径按 sqrt 分布更接近自然抖动
        val angle = Random.nextDouble(0.0, Math.PI * 2)
        val radius = radiusMeters * kotlin.math.sqrt(Random.nextDouble(0.0, 1.0))
        val dLat = (radius * sin(angle)) / METERS_PER_DEGREE
        val dLng = (radius * cos(angle)) / (METERS_PER_DEGREE * cos(Math.toRadians(lat)))

        val altitude = 5.0 + Random.nextDouble(-1.5, 1.5)          // 海拔轻微浮动
        val speed = Random.nextDouble(0.0, 0.25).toFloat()          // 静止时也有一点速度噪声
        val bearing = Random.nextDouble(0.0, 360.0).toFloat()       // 随机方位
        val accuracy = Random.nextDouble(2.5, 5.0).toFloat()        // 精度轻微变化

        return DriftedPoint(
            lat = lat + dLat,
            lng = lng + dLng,
            altitude = altitude,
            speed = speed,
            bearing = bearing,
            accuracy = accuracy
        )
    }
}
