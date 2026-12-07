package com.example.messenger

import android.app.Application
import android.content.pm.ApplicationInfo

class MessengerApplication : Application() {

    val container: AppContainer by lazy {
        AppContainer(
            enableNetworkLogging =
                (applicationInfo.flags and
                        ApplicationInfo.FLAG_DEBUGGABLE) != 0
        )
    }
}