package com.example.mockloc.map

/** amap flavor：生产高德地图控制器 */
object MapControllerFactory {
    fun create(): MapController = AmapMapController()
}
