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

            // Views this app's own traffic is usually inspected through, available from the first
            // launch. Read-only in the UI — they live here, not in the user's saved presets.
            preset("Failures", "error=true")
            preset("GraphQL", "protocol=graphql")
            preset("Streams", "protocol=sse")
            preset("Slow calls", "dur>1s")
        }
    }
}
