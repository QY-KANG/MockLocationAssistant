package com.example.mockloc.map

/** osm flavor：生产免 KEY 的地图控制器 */
object MapControllerFactory {
    fun create(): MapController = OsmMapController()
}
