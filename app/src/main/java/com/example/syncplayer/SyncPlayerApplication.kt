package com.example.syncplayer

import android.app.Application
import com.example.syncplayer.data.device.IntifaceDeviceRepository

class SyncPlayerApplication : Application() {
    val deviceRepository: IntifaceDeviceRepository by lazy { IntifaceDeviceRepository() }
}
