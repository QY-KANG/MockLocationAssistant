package com.example.mockloc.core

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.*
import com.example.mockloc.R
import com.example.mockloc.data.PreferencesRepository

/**
 * 悬浮窗控制服务（文档「悬浮窗操控」）。
 *
 * 无需打开 App 即可：切换收藏点、暂停/继续、恢复真实定位。
 * 用 TYPE_APPLICATION_OVERLAY（Android 8+）显示，需要 SYSTEM_ALERT_WINDOW 权限。
 */
class FloatingWindowService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingView: View
    private lateinit var prefs: PreferencesRepository
    private var params: WindowManager.LayoutParams? = null

    companion object {
        const val ACTION_SHOW = "show"
        const val ACTION_HIDE = "hide"

        fun start(context: Context) = context.startService(
            Intent(context, FloatingWindowService::class.java).apply { action = ACTION_SHOW }
        )
        fun stop(context: Context) = context.startService(
            Intent(context, FloatingWindowService::class.java).apply { action = ACTION_HIDE }
        )
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = PreferencesRepository(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> { stopSelf(); return START_NOT_STICKY }
            ACTION_SHOW -> addFloatingView()
        }
        return START_STICKY
    }

    private fun addFloatingView() {
        if (::floatingView.isInitialized) return
        floatingView = LayoutInflater.from(this).inflate(R.layout.view_floating_control, null)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40; y = 200
        }
        params = lp
        windowManager.addView(floatingView, lp)

        // 拖动
        var initialX = 0; var initialY = 0
        var initialTouchX = 0f; var initialTouchY = 0f
        floatingView.findViewById<View>(R.id.fvDragHandle).setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = lp.x; initialY = lp.y
                    initialTouchX = event.rawX; initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = initialX + (event.rawX - initialTouchX).toInt()
                    lp.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(floatingView, lp)
                    true
                }
                else -> false
            }
        }

        // 暂停 / 继续（通过修改 prefs 标志，服务循环会读取）
        val btnPause = floatingView.findViewById<Button>(R.id.fvBtnPause)
        fun refreshPauseText() {
            btnPause.text = if (prefs.routePaused) "▶ 继续" else "⏸ 暂停"
        }
        refreshPauseText()
        btnPause.setOnClickListener {
            prefs.routePaused = !prefs.routePaused
            refreshPauseText()
        }

        // 恢复真实定位
        floatingView.findViewById<Button>(R.id.fvBtnStop).setOnClickListener {
            MockLocationService.stop(this)
            Toast.makeText(this, "已恢复真实定位", Toast.LENGTH_SHORT).show()
        }

        // 关闭悬浮窗
        floatingView.findViewById<ImageButton>(R.id.fvBtnClose).setOnClickListener {
            stopSelf()
        }

        // 快速切换收藏点：弹一个简易列表
        floatingView.findViewById<Button>(R.id.fvBtnFav).setOnClickListener {
            showFavoritePicker()
        }
    }

    /** 用 PopupWindow 显示收藏点，点击即切换定位 */
    private fun showFavoritePicker() {
        val favorites = prefs.getFavorites()
        if (favorites.isEmpty()) {
            Toast.makeText(this, "还没有收藏点，请先在 App 里收藏", Toast.LENGTH_SHORT).show()
            return
        }
        val items = favorites.map { it.name }.toTypedArray()
        val listView = ListView(this).apply {
            adapter = ArrayAdapter(this@FloatingWindowService, android.R.layout.simple_list_item_1, items)
            background = null
        }
        val popup = PopupWindow(
            listView,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            true
        ).apply { elevation = 8f }
        popup.showAtLocation(floatingView, Gravity.CENTER, 0, 0)
        listView.setOnItemClickListener { _, _, position, _ ->
            val point = favorites[position]
            prefs.saveLastLocation(point.latitude, point.longitude)
            MockLocationService.start(this, point.latitude, point.longitude)
            Toast.makeText(this, "已切换到：${point.name}", Toast.LENGTH_SHORT).show()
            popup.dismiss()
        }
    }

    override fun onDestroy() {
        if (::floatingView.isInitialized) {
            try { windowManager.removeView(floatingView) } catch (_: Exception) {}
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
