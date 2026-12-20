package com.techenglish.app

import android.app.Application

class TechEnglishApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
