package de.gainsferatu.app

import android.app.Application

class GainsferatuApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RestAlarm.createChannels(this)
        TrackService.createChannel(this)
        UpdateJob.schedule(this)
    }
}
