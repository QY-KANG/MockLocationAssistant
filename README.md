# 模拟定位助手（MockLocationAssistant）

一款纯本地运行的安卓模拟定位工具，依据《安卓模拟定位助手软件开发完整规划方案》开发。
**仅限个人学习、测试、自用，请勿用于游戏作弊、虚假打卡或任何违法违规场景。**

## 已实现功能（对应规划方案）

| 规划方案要求 | 状态 | 实现位置 |
| --- | --- | --- |
| 地图选点定位（长按地图） | ✅ | 两个 flavor 的 MapController |
| 精准经纬度手动输入 | ✅ | MainActivity 经纬度按钮 |
| 地址/地标搜索 | ✅ | 高德 GeocodeSearch / OSM Nominatim |
| 收藏点（增改删、快速切换） | ✅ | FavoritesActivity + 悬浮窗 |
| 一键开启 / 恢复真实定位 | ✅ | MockLocationService |
| 路线模拟（匀速/循环/暂停/调速） | ✅ | RouteSimulator |
| 防检测微小漂移 | ✅ | DriftHelper |
| 悬浮窗操控 | ✅ | FloatingWindowService |
| 历史记录（最近 20 条） | ✅ | HistoryActivity |
| 适配 Android 10~15 | ✅ | minSdk 23 / targetSdk 34 |
| 无后端、纯本地 | ✅ | SharedPreferences 持久化 |

## 两个地图版本（二选一打包）

- **osm（免 KEY，推荐先用它跑通）**：WebView + Leaflet + OpenStreetMap，零密钥、零第三方 SDK。
  打包命令：`./gradlew assembleOsmRelease`
- **amap（高德地图，符合文档推荐）**：国内定位快、搜索准。需自行申请 KEY 并放入 AAR。
  打包命令：`./gradlew assembleAmapRelease`

## 快速开始

1. 用 Android Studio（Hedgehog 2023.1 或更新）打开本文件夹。
2. 首次打开会自动下载 Gradle 并生成 `gradle-wrapper.jar`；若提示缺少 wrapper，点确定让 Studio 自动修复。
3. 选择 Build Variant：
   - 想省事 → 选 `osmRelease`
   - 想用高德 → 先按《打包发布指南.md》第 3 节配置 KEY 和 AAR，再选 `amapRelease`
4. 连上真机，点 ▶ 运行。首次按 App 内「授权指引」完成 3 项授权。

详细打包、签名、上架步骤见 **[打包发布指南.md](打包发布指南.md)**。

## 技术架构

```
Kotlin + MVVM + ViewBinding + Coroutines
├─ core/    模拟定位引擎、路线模拟、漂移算法、前台/悬浮服务
├─ data/    SharedPreferences 数据仓库（收藏/历史/设置）
├─ map/     MapController 抽象层 → amap / osm 两套实现
├─ ui/      MainActivity + 收藏/历史/设置页 + ViewModel
└─ util/    权限管理
```
