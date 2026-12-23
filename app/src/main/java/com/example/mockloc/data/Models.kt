package com.example.mockloc.data

/** 收藏点（可覆盖全局漂移半径/刷新频率；null 表示跟随全局设置） */
data class FavoritePoint(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long,
    val driftRadius: Float? = null,        // 米，null=跟随全局
    val injectIntervalMs: Long? = null     // 毫秒，null=跟随全局
)

/** 历史定位记录 */
data class HistoryPoint(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timestamp: Long
)
