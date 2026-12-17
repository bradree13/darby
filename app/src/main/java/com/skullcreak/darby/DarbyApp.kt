package com.skullcreak.darby

import android.app.Application
import com.skullcreak.darby.di.AppContainer

class DarbyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
