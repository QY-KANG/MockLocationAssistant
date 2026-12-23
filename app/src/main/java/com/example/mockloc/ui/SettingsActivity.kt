package com.example.mockloc.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.mockloc.BuildConfig
import com.example.mockloc.data.PreferencesRepository

/** 设置中心：速度 / 循环 / 防漂移 / 版本与帮助（文档「设置中心」） */
class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: PreferencesRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "设置"
        prefs = PreferencesRepository(this)

        val root = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(24, 24, 24, 24)
        }

        // 移动速度
        val tvSpeed = TextView(this).apply { text = "路线移动速度：${prefs.routeSpeed} 米/秒" }
        val seek = SeekBar(this).apply {
            max = 40; progress = (prefs.routeSpeed * 10).toInt()  // 0.1 ~ 4.0 m/s
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = (p.coerceAtLeast(1) / 10f)
                tvSpeed.text = "路线移动速度：$v 米/秒"
                if (fromUser) prefs.routeSpeed = v
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(tvSpeed); box.addView(seek)

        box.addView(makeSwitch("路线循环行走", prefs.routeLoop) { prefs.routeLoop = it })
        box.addView(makeSwitch("防检测微小漂移", prefs.driftEnabled) {
            prefs.driftEnabled = it
        })

        // 漂移半径（米）：默认 3m 自然抖动，可调大到 50~500m 模拟范围内移动
        val radiusValues = intArrayOf(1, 2, 3, 5, 10, 20, 50, 100, 200, 300, 500)
        fun radiusLabel(v: Int) = if (v <= 10) "漂移半径：${v} 米（自然抖动）" else "漂移半径：${v} 米（范围移动）"
        val tvRadius = TextView(this).apply { text = radiusLabel(prefs.driftRadius.toInt()) }
        val radiusSeek = SeekBar(this).apply {
            max = radiusValues.size - 1
            progress = radiusValues.indexOf(prefs.driftRadius.toInt()).coerceAtLeast(0)
        }
        radiusSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = radiusValues[p.coerceIn(radiusValues.indices)]
                tvRadius.text = radiusLabel(v)
                if (fromUser) prefs.driftRadius = v.toFloat()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(tvRadius); box.addView(radiusSeek)
        box.addView(TextView(this).apply {
            text = "　· 3 米左右最像真人静止抖动；调到几十~几百米可在小范围内移动。下次开启模拟时生效。"
            textSize = 12f; setTextColor(0xFF888888.toInt()); setPadding(0, 4, 0, 8)
        })

        // 注入刷新频率：默认 250ms，对齐主流模拟定位工具；越小越连贯、越耗电
        val intervalValues = longArrayOf(100L, 250L, 500L, 1000L, 2000L)
        fun intervalLabel(v: Long) = "刷新频率：${v} 毫秒" + when (v) {
            100L -> "（最连贯·较耗电）"
            250L -> "（推荐）"
            1000L -> "（省电）"
            else -> ""
        }
        val tvInterval = TextView(this).apply { text = intervalLabel(prefs.injectIntervalMs) }
        val intervalSeek = SeekBar(this).apply {
            max = intervalValues.size - 1
            progress = intervalValues.indexOf(prefs.injectIntervalMs).coerceAtLeast(0)
        }
        intervalSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = intervalValues[p.coerceIn(intervalValues.indices)]
                tvInterval.text = intervalLabel(v)
                if (fromUser) prefs.injectIntervalMs = v
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(tvInterval); box.addView(intervalSeek)
        box.addView(TextView(this).apply {
            text = "　· 250ms 与主流的模拟定位工具一致；数值越小位置越连贯，但越耗电。下次开启模拟时生效。"
            textSize = 12f; setTextColor(0xFF888888.toInt()); setPadding(0, 4, 0, 8)
        })

        box.addView(makeSwitch("反检测（隐藏模拟标记）", prefs.antiDetectEnabled) {
            prefs.antiDetectEnabled = it
        })
        val tvAntiDetectHint = TextView(this).apply {
            text = "　· 反检测会在注入前抹掉位置的模拟标记，提升普通软件识别通过率；\n" +
                   "　  对微信/钉钉/考勤等有独立校验的软件无效。下次开启模拟时生效。"
            textSize = 12f
            setTextColor(0xFF888888.toInt())
            setPadding(0, 4, 0, 8)
        }
        box.addView(tvAntiDetectHint)
        box.addView(makeSwitch("坐标纠偏（GCJ-02 转 WGS-84）", prefs.coordConvertEnabled) {
            prefs.coordConvertEnabled = it
        })
        val tvCoordHint = TextView(this).apply {
            text = "　· 高德版地图选点是 GCJ-02，转成标准 WGS-84 再注入，可避免\n" +
                   "　  高德/百度等 SDK 二次偏移导致位置不准。下次开启模拟时生效。"
            textSize = 12f
            setTextColor(0xFF888888.toInt())
            setPadding(0, 4, 0, 8)
        }
        box.addView(tvCoordHint)
        box.addView(makeSwitch("启用路线模式（有路线时）", prefs.routeMode) { prefs.routeMode = it })

        val btnHelp = Button(this).apply { text = "使用帮助 / 合规说明" }
        btnHelp.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("帮助与合规")
                .setMessage(
                    "1. 本工具仅限个人学习、测试、自用，请勿用于游戏作弊、虚假打卡或任何违法场景。\n\n" +
                    "2. 首次使用需在开发者选项把本 App 设为“模拟位置信息应用”。\n\n" +
                    "3. 关闭模拟后系统会自动恢复真实定位。\n\n" +
                    "4. 当前地图方案：" + BuildConfig.FLAVOR + "\n版本：" + BuildConfig.VERSION_NAME
                )
                .setPositiveButton("知道了", null).show()
        }
        box.addView(btnHelp)

        // ── 反检测目标包名配置（由 Xposed 模块跨进程读取）──
        box.addView(TextView(this).apply {
            text = "\n【反检测目标包名】"
            textSize = 15f
            setTextColor(0xFF1A73E8.toInt())
        })
        box.addView(TextView(this).apply {
            text = "填写需要反检测的目标 App 包名，多个用英文逗号分隔。\n" +
                   "留空 = 对所有被 LSPatch Patch 的 App 生效（推荐）。\n" +
                   "例：com.tencent.mm,com.taobao.taobao"
            textSize = 12f; setTextColor(0xFF888888.toInt())
        })
        val etTargets = EditText(this).apply {
            hint = "留空表示全部生效"
            setText(prefs.targetPackages)
        }
        box.addView(etTargets)
        val btnSaveTargets = Button(this).apply { text = "保存目标包名" }
        btnSaveTargets.setOnClickListener {
            prefs.targetPackages = etTargets.text.toString().trim()
            Toast.makeText(this, "已保存，模块下次启动时生效", Toast.LENGTH_SHORT).show()
        }
        box.addView(btnSaveTargets)

        // Xposed / LSPatch 模块说明（对应分享文档的「集成与使用步骤」）
        val btnModule = Button(this).apply { text = "反检测模块（Xposed/LSPatch）说明" }
        btnModule.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("反检测模块使用说明")
                .setMessage(
                    "本 APK 同时是一个 Xposed/LSPatch 模块，可在目标 App 进程内抹除 isMock() 标记、隐藏开发者选项状态。\n\n" +
                    "【使用步骤】\n" +
                    "1. 编译/安装本 APK（无需 Root）。\n" +
                    "2. 下载 LSPatch Manager，选择要处理的目标 App。\n" +
                    "3. 模块选择界面勾选本 APK，执行 Patch 并安装生成的 App。\n" +
                    "4. 开发者选项 → 选择模拟位置信息应用 → 选中本 App。\n" +
                    "5. 本 App 输入坐标启动模拟，再打开被 Patch 的 App。\n\n" +
                    "【目标包名】\n" +
                    "在上方填入目标包名并保存；留空则对所有被 Patch 的 App 生效。\n" +
                    "改完需完全关闭并重启目标 App 才会重新读取配置。\n\n" +
                    "【可选】如需隐藏开发者选项状态，先通过 ADB 授权：\n" +
                    "adb shell pm grant com.example.mockloc android.permission.WRITE_SECURE_SETTINGS\n\n" +
                    "【重要局限】\n" +
                    "· 仅对“只检查 mock 标记”的 App 有效；微信/钉钉/考勤等有独立定位 SDK、服务端校验与签名检测，通常无效，且 Patch 可能触发封号。\n" +
                    "· 仅供个人学习与自有 App 测试，请勿用于虚假打卡或游戏作弊。"
                )
                .setPositiveButton("知道了", null).show()
        }
        box.addView(btnModule)

        val tvAbout = TextView(this).apply {
            text = "\n模拟定位助手 v${BuildConfig.VERSION_NAME}\n纯本地运行 · 无后台服务器 · 不上传任何数据"
            gravity = android.view.Gravity.CENTER
            setTextColor(0xFF888888.toInt())
        }
        box.addView(tvAbout)

        root.addView(box)
        setContentView(root)
    }

    private fun makeSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 0) }
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(TextView(this@SettingsActivity).apply {
                text = label; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                textSize = 15f
            })
            val sw = Switch(this@SettingsActivity).apply { isChecked = checked }
            sw.setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
            addView(sw)
        }
    }
}
