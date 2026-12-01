package com.lcw.daissue

fun relativeTime(time: Long, now: Long = System.currentTimeMillis()): String {
    if (time <= 0) return "시간 기록 없음"
    val minutes = ((now - time) / 60_000).coerceAtLeast(0)
    if (minutes < 1) return "방금 전"
    val zone = java.time.ZoneId.systemDefault()
    fun day(value: Long) = java.time.Instant.ofEpochMilli(value).atZone(zone).toLocalDate()
    val days = java.time.temporal.ChronoUnit.DAYS.between(day(time), day(now))
    return when {
        days == 1L -> "어제"
        days > 1 -> "${days}일 전"
        minutes >= 60 -> "${minutes / 60}시간 전"
        else -> "${minutes}분 전"
    }
}
