package com.example.mockloc.ui

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import com.example.mockloc.core.MockLocationService
import com.example.mockloc.data.PreferencesRepository
import java.text.SimpleDateFormat
import java.util.*

/** 历史记录：最近 20 条定位，点选恢复、清空（文档「历史记录」） */
class HistoryActivity : AppCompatActivity() {

    private lateinit var vm: MainViewModel
    private lateinit var prefs: PreferencesRepository
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "历史记录（最近 20 条）"
        vm = ViewModelProvider(this)[MainViewModel::class.java]
        prefs = PreferencesRepository(this)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(24, 24, 24, 24)
        }
        scroll.addView(container)
        val btnClear = Button(this).apply {
            text = "清空历史"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(24, 8, 24, 24) }
        }
        btnClear.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("确认清空所有历史记录？")
                .setPositiveButton("清空") { _, _ -> vm.clearHistory(); Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show() }
                .setNegativeButton("取消", null)
                .show()
        }
        root.addView(scroll, LinearLayout.LayoutParams(0, 0, 1f))
        root.addView(btnClear)
        setContentView(root)

        vm.history.observe(this) { render() }
        render()
    }

    private fun render() {
        container.removeAllViews()
        val list = vm.history.value.orEmpty()
        if (list.isEmpty()) {
            container.addView(TextView(this).apply {
                text = "暂无历史记录"
                gravity = Gravity.CENTER; setPadding(0, 60, 0, 0)
            })
            return
        }
        val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        list.forEach { p ->
            val btn = Button(this).apply {
                text = "${p.name}  ${fmt.format(Date(p.timestamp))}\n${String.format("%.5f, %.5f", p.latitude, p.longitude)}"
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                isAllCaps = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 4, 0, 4) }
            }
            btn.setOnClickListener {
                prefs.saveLastLocation(p.latitude, p.longitude)
                MockLocationService.start(this, p.latitude, p.longitude)
                Toast.makeText(this, "已恢复到：${p.name}", Toast.LENGTH_SHORT).show()
            }
            container.addView(btn)
        }
    }
}
