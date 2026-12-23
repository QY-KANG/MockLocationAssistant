package com.example.mockloc

import android.app.Application

class MockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // amap flavor 下，高德 SDK 会在 MapView 创建时依据 Manifest 里的 KEY 自动初始化
    }
}
