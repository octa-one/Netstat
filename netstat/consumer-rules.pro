# Room entities
-keep class aam.netstat.internal.data.db.** { *; }

# Public API
-keep class aam.netstat.api.** { *; }

# Keep NetstatActivity for manifest reference
-keep class aam.netstat.internal.ui.NetstatActivity { *; }

# Keep BroadcastReceiver
-keep class aam.netstat.internal.notification.NetstatActionReceiver { *; }
