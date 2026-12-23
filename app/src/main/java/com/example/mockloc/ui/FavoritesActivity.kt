package com.example.mockloc.ui

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.example.mockloc.core.MockLocationService
import com.example.mockloc.data.FavoritePoint
import com.example.mockloc.data.PreferencesRepository

/** 收藏点管理：切换定位、独立漂移/频率参数、重命名、删除（文档「收藏定位点」） */
class FavoritesActivity : AppCompatActivity() {

    private lateinit var vm: MainViewModel
    private lateinit var prefs: PreferencesRepository
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "收藏点"
        vm = ViewModelProvider(this)[MainViewModel::class.java]
        prefs = PreferencesRepository(this)

        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(24, 24, 24, 24)
        }
        scroll.addView(container)
        setContentView(scroll)

        vm.favorites.observe(this) { render() }
        render()
    }

    private fun render() {
        container.removeAllViews()
        val list = vm.favorites.value.orEmpty()
        if (list.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "还没有收藏点。\n在地图上长按选点后，可通过设置页或本页添加。"
                gravity = Gravity.CENTER
                setPadding(0, 60, 0, 0)
            })
            return
        }
        list.forEach { point ->
            // 卡片改为两行：第一行名称/坐标/独立参数摘要，第二行操作按钮
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 16, 12, 16)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
                setBackgroundColor(0xFFFFFFFF.toInt())
            }
            val paramSummary = buildParamSummary(point)
            val info = TextView(this).apply {
                text = "${point.name}\n${String.format("%.5f, %.5f", point.latitude, point.longitude)}\n$paramSummary"
                textSize = 14f
                setTextColor(0xFF222222.toInt())
            }
            card.addView(info)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 8, 0, 0) }
            }
            val btnGo = Button(this).apply {
                text = "定位"; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnParam = Button(this).apply {
                text = "参数"; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnEdit = Button(this).apply {
                text = "改名"; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnDel = Button(this).apply {
                text = "删除"; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            btnGo.setOnClickListener {
                prefs.saveLastLocation(point.latitude, point.longitude)
                // 用该收藏点的独立参数启动模拟（未配置的项为 null，服务内自动回退全局）
                MockLocationService.start(
                    this, point.latitude, point.longitude,
                    point.driftRadius, point.injectIntervalMs
                )
                Toast.makeText(this, "已切换：${point.name}\n$paramSummary", Toast.LENGTH_SHORT).show()
            }
            btnParam.setOnClickListener { paramDialog(point) }
            btnEdit.setOnClickListener { renameDialog(point.id, point.name) }
            btnDel.setOnClickListener { vm.removeFavorite(point.id); Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show() }

            btnRow.addView(btnGo); btnRow.addView(btnParam); btnRow.addView(btnEdit); btnRow.addView(btnDel)
            card.addView(btnRow)
            container.addView(card)
        }
    }

    /** 收藏点参数摘要：显示该点是否使用独立漂移半径/刷新频率 */
    private fun buildParamSummary(point: FavoritePoint): String {
        val drift = point.driftRadius?.let { "${it.toInt()}m" } ?: "跟随全局(${prefs.driftRadius.toInt()}m)"
        val interval = point.injectIntervalMs?.let { "${it}ms" } ?: "跟随全局(${prefs.injectIntervalMs}ms)"
        return "漂移：$drift　刷新：$interval"
    }

    /** 收藏点独立参数配置：漂移半径 + 刷新频率，均可选择“跟随全局” */
    private fun paramDialog(point: FavoritePoint) {
        val driftValues = arrayOf(1f, 2f, 3f, 5f, 10f, 20f, 50f, 100f, 200f, 500f)
        val intervalValues = longArrayOf(100L, 250L, 500L, 1000L, 2000L)
        val driftItems = listOf("跟随全局（${prefs.driftRadius.toInt()}m）") + driftValues.map { "${it.toInt()} 米" }
        val intervalItems = listOf("跟随全局（${prefs.injectIntervalMs}ms）") + intervalValues.map { "$it 毫秒" }

        var driftSel = point.driftRadius?.let { driftValues.indexOf(it) + 1 } ?: 0
        var intervalSel = point.injectIntervalMs?.let { intervalValues.indexOf(it) + 1 } ?: 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        root.addView(TextView(this).apply {
            text = "为「${point.name}」单独设置参数，启动该收藏点时生效；\n选择“跟随全局”则使用设置页的配置。"
            textSize = 13f; setPadding(0, 0, 0, 12)
        })
        root.addView(TextView(this).apply { text = "漂移半径" })
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@FavoritesActivity, android.R.layout.simple_spinner_dropdown_item, driftItems
            )
            setSelection(driftSel)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { driftSel = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })
        root.addView(TextView(this).apply { text = "刷新频率"; setPadding(0, 12, 0, 0) })
        root.addView(Spinner(this).apply {
            adapter = ArrayAdapter(
                this@FavoritesActivity, android.R.layout.simple_spinner_dropdown_item, intervalItems
            )
            setSelection(intervalSel)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) { intervalSel = pos }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        })

        AlertDialog.Builder(this)
            .setTitle("收藏点独立参数")
            .setView(root)
            .setPositiveButton("保存") { _, _ ->
                val newDrift = if (driftSel == 0) null else driftValues[driftSel - 1]
                val newInterval = if (intervalSel == 0) null else intervalValues[intervalSel - 1]
                vm.updateFavoriteParams(point.id, newDrift, newInterval)
                Toast.makeText(this, "参数已保存", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("恢复跟随全局") { _, _ ->
                vm.updateFavoriteParams(point.id, null, null)
                Toast.makeText(this, "已恢复跟随全局", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun renameDialog(id: Long, oldName: String) {
        val et = EditText(this).apply { setText(oldName) }
        AlertDialog.Builder(this)
            .setTitle("重命名收藏点")
            .setView(et)
            .setPositiveButton("保存") { _, _ -> vm.renameFavorite(id, et.text.toString().trim()) }
            .setNegativeButton("取消", null)
            .show()
    }
}
