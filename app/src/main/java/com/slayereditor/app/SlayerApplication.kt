package com.slayereditor.app

import android.app.Application

class SlayerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
    }
}
