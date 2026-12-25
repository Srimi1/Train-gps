package com.railtrace.app

import android.app.Application
import com.railtrace.app.tracking.TrackingController

class RailTraceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        TrackingController.init(this)
    }
}
