package com.tushar.screentime

import android.content.Context
import java.util.Calendar
import java.util.Locale

object P {
    fun get(c: Context) = c.getSharedPreferences("st", Context.MODE_PRIVATE)
}

object T {
    fun dayKey(t: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        return String.format(
            Locale.US, "%04d-%02d-%02d",
            c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun startOfDay(t: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    fun fmt(ms: Long): String {
        val s = ms / 1000
        return when {
            s >= 3600 -> "${s / 3600}h ${(s % 3600) / 60}m"
            s >= 60 -> "${s / 60}m ${s % 60}s"
            else -> "${s}s"
        }
    }

    /** Adds [start, end) to the hourly buckets, splitting at hour boundaries. */
    fun addUsage(db: Db, start: Long, end: Long) {
        var t = start
        while (t < end) {
            val c = Calendar.getInstance()
            c.timeInMillis = t
            val hour = c.get(Calendar.HOUR_OF_DAY)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            c.add(Calendar.HOUR_OF_DAY, 1)
            val next = minOf(end, c.timeInMillis)
            if (next <= t) break
            db.addHourly(dayKey(t), hour, next - t)
            t = next
        }
    }
}
