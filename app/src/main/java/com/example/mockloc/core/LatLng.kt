package com.example.mockloc.core

/** 通用经纬度坐标（跨 flavor 共用，避免直接依赖某个地图 SDK 的坐标类） */
data class LatLng(val latitude: Double, val longitude: Double)

/** 地址/POI 搜索结果，两个地图 flavor 都把它转换成这个统一结构 */
data class SearchResult(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val type: String = ""   // POI 类别，如"餐饮/美食"，普通地址为空
)
