package com.tushar.screentime

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/** Copies app open/close events from Android's UsageStats into our own database. */
object UsageSync {

    @Suppress("DEPRECATION")
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private const val RESUMED = 1          // ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
    private const val PAUSED = 2           // ACTIVITY_PAUSED / MOVE_TO_BACKGROUND
    private const val SCREEN_OFF = 16      // SCREEN_NON_INTERACTIVE
    private const val MERGE_GAP = 3000L
    private const val MIN_SESSION = 1000L

    @Synchronized
    fun sync(ctx: Context) {
        if (!hasAccess(ctx)) return
        val p = P.get(ctx)
        val now = System.currentTimeMillis()
        var from = p.getLong("last_sync", 0L)
        if (from <= 0L) from = T.startOfDay(now)

        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val ev = usm.queryEvents(from, now) ?: return
        val e = UsageEvents.Event()

        val depth = HashMap<String, Int>()
        val start = HashMap<String, Long>()
        val spans = HashMap<String, ArrayList<LongArray>>()

        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            if (e.eventType == SCREEN_OFF) {
                // screen went off: everything still open ends here
                for ((k, s) in start) spans.getOrPut(k) { ArrayList() }.add(longArrayOf(s, e.timeStamp))
                start.clear()
                depth.clear()
                continue
            }
            val pkg = e.packageName ?: continue
            if (pkg == ctx.packageName) continue
            when (e.eventType) {
                RESUMED -> {
                    val d = (depth[pkg] ?: 0) + 1
                    depth[pkg] = d
                    if (d == 1) start[pkg] = e.timeStamp
                }
                PAUSED -> {
                    val d = depth[pkg] ?: 0
                    if (d == 1) {
                        val s = start[pkg]
                        if (s != null) spans.getOrPut(pkg) { ArrayList() }.add(longArrayOf(s, e.timeStamp))
                        depth.remove(pkg)
                        start.remove(pkg)
                    } else if (d > 1) {
                        depth[pkg] = d - 1
                    }
                }
            }
        }

        val db = Db.get(ctx)
        for ((pkg, list) in spans) {
            if (list.isEmpty()) continue
            var cs = list[0][0]
            var ce = list[0][1]
            for (i in 1 until list.size) {
                val a = list[i]
                if (a[0] - ce <= MERGE_GAP) {
                    ce = maxOf(ce, a[1])
                } else {
                    if (ce - cs >= MIN_SESSION) db.addSession(pkg, cs, ce)
                    cs = a[0]
                    ce = a[1]
                }
            }
            if (ce - cs >= MIN_SESSION) db.addSession(pkg, cs, ce)
        }

        // next time start from the oldest still-open session (so it is not lost)
        val openMin = start.values.minOrNull()
        val next = if (openMin == null) now else maxOf(openMin, now - 12 * 3600_000L)
        p.edit().putLong("last_sync", next).apply()
    }
}
