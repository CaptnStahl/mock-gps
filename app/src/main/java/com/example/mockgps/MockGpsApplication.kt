package com.example.mockgps

import android.app.Application

class MockGpsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LocaleManager.initialize(this)
    }
}
