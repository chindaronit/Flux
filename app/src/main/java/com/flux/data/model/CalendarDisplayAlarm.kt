package com.flux.data.model

import java.time.Duration
import java.time.Instant

data class CalendarDisplayAlarm(
    val relative: Duration?,
    val absolute: Instant?,
    val relatedToEnd: Boolean,
    val description: String,
    val repeat: Int,
    val interval: Duration,
) {
    internal fun nextAfter(from: Instant, base: Instant): Instant? {
        if (base > from) return base
        if ((repeat <= 0) || (interval.seconds <= 0)) return null
        val next = Duration.between(base, from).seconds / interval.seconds + 1
        return if (next <= repeat.toLong()) base + interval.multipliedBy(next) else null
    }
}

