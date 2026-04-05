package aam.netstat.api

import android.app.NotificationManager

class NetstatConfig {
    var maxBodySize: Long = 250_000L
    var redactHeaders: Set<String> = emptySet()
    var retentionPeriod: RetentionPeriod = RetentionPeriod.ONE_DAY
    var showNotification: Boolean = true
    var notificationImportance: Int = NotificationManager.IMPORTANCE_LOW
    var errorOnlyNotification: Boolean = false
    var skipPaths: List<Regex> = emptyList()
    var skipDomains: List<Regex> = emptyList()
    var tagRules: List<TagRule> = emptyList()

    fun maxBodySize(size: Long) { maxBodySize = size }
    fun redactHeaders(vararg headers: String) { redactHeaders = headers.toSet() }
    fun retention(period: RetentionPeriod) { retentionPeriod = period }
    fun showNotification(show: Boolean) { showNotification = show }
    fun notificationImportance(importance: Int) { notificationImportance = importance }
    fun errorOnlyNotification(errorOnly: Boolean) { errorOnlyNotification = errorOnly }
    fun skipPaths(vararg patterns: Regex) { skipPaths = patterns.toList() }
    fun skipDomains(vararg patterns: Regex) { skipDomains = patterns.toList() }
    fun addTagRule(rule: TagRule) { tagRules = tagRules + rule }
}
