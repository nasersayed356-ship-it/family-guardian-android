package com.familyguardian.child

/** Pure reducer for the union of foreground activity intervals. */
internal data class ForegroundUsageEvent(
    val timestamp: Long,
    val foreground: Boolean,
    val packageName: String,
    val activityName: String?
)

internal class ForegroundUsageEstimator(private val dayStart: Long, private val now: Long) {
    private val activeActivities = mutableSetOf<String>()
    private var intervalStart: Long? = null
    private var total = 0L

    init { require(now >= dayStart) }

    fun accept(event: ForegroundUsageEvent) {
        if (event.packageName.isBlank() || event.timestamp > now) return
        val activity = event.activityName?.takeIf { it.isNotBlank() } ?: "<unknown>"
        val identity = "${event.packageName}\u0000${activity}"
        if (event.timestamp < dayStart) {
            update(identity, event.foreground)
            return
        }
        if (intervalStart == null && activeActivities.isNotEmpty()) {
            intervalStart = dayStart
        }
        val wasActive = activeActivities.isNotEmpty()
        update(identity, event.foreground)
        val isActive = activeActivities.isNotEmpty()
        if (!wasActive && isActive) intervalStart = event.timestamp.coerceAtLeast(dayStart)
        else if (wasActive && !isActive) {
            intervalStart?.let { total += (event.timestamp - it).coerceAtLeast(0L) }
            intervalStart = null
        }
    }

    fun finish(): Long {
        if (activeActivities.isNotEmpty()) {
            total += (now - (intervalStart ?: dayStart)).coerceAtLeast(0L)
            intervalStart = null
        }
        return total.coerceIn(0L, (now - dayStart).coerceAtLeast(0L))
    }

    private fun update(identity: String, foreground: Boolean) {
        if (foreground) activeActivities.add(identity) else activeActivities.remove(identity)
    }
}
