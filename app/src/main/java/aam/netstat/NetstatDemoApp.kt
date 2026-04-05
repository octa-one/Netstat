package aam.netstat

import aam.netstat.api.Netstat
import aam.netstat.api.RetentionPeriod
import android.app.Application

class NetstatDemoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Netstat.init(this) {
            maxBodySize(500_000)
            redactHeaders("Authorization", "Cookie")
            retention(RetentionPeriod.ONE_DAY)
            showNotification(true)
        }
    }
}
