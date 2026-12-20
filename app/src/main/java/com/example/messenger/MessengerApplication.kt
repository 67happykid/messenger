package com.example.messenger

import android.app.Application
import android.content.pm.ApplicationInfo

class MessengerApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        container.startMessages()
    }

    val container: AppContainer by lazy {
        AppContainer(
            context = this,
            // Токен для второго аккаунта для проверки обмена сообщениями
            // demoToken = "demo-peer-token",
            enableNetworkLogging =
                (applicationInfo.flags and
                        ApplicationInfo.FLAG_DEBUGGABLE) != 0
        )
    }
}