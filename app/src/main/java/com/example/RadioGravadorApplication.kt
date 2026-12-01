package com.example

import android.app.Application
import com.example.data.local.PresetStations
import com.example.data.local.RadioDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RadioGravadorApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            RadioDatabase.getInstance(applicationContext)
                .radioDao()
                .insertStationsIgnore(PresetStations.defaults)
        }
    }
}
