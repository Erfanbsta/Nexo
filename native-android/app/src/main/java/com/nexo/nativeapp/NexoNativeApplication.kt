package com.nexo.nativeapp
import android.app.Application
class NexoNativeApplication : Application() {
    lateinit var container: NexoAppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = NexoAppContainer(this)
    }
}
