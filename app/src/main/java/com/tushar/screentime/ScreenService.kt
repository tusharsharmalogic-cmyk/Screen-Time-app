package com.tushar.screentime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import java.util.concurrent.Executors

class ScreenService : Service() {

    companion object {
        @Volatile
        var instance: ScreenService? = null

        const val GAP = 2 * 60_000L          // screen off longer than this = reset
        private const val CH_SVC = "svc"
        private const val CH_ALERT = "alert"
        const val DEFAULT_MSG = "{min} minute ho gaye"

        fun start(c: Context) {
            c.startForegroundService(Intent(c, ScreenService::class.java))
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private var acc = 0L          // screen-on time counted towards the next reminder
    private var onSince = 0L      // elapsedRealtime when screen turned on
    private var offAt = 0L        // elapsedRealtime when screen turned off
    private var screenOn = false
    private var logged = 0L       // wall-clock time up to which usage is saved in hourly record

    private val fire = object : Runnable {
        override fun run() {
            onFire()
        }
    }

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> handleOn()
                Intent.ACTION_SCREEN_OFF -> handleOff()
            }
        }
    }

    private fun limit(): Long = P.get(this).getInt("min", 20).coerceAtLeast(1) * 60_000L

    override fun onCreate() {
        super.onCreate()
        instance = this

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SVC, "Background monitor", NotificationManager.IMPORTANCE_MIN)
        )
        val alert = NotificationChannel(CH_ALERT, "Reminders", NotificationManager.IMPORTANCE_HIGH)
        alert.enableVibration(true)
        nm.createNotificationChannel(alert)

        val n = Notification.Builder(this, CH_SVC)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Screen Time chal raha hai")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }

        registerReceiver(rx, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })

        val pm = getSystemService(PowerManager::class.java)
        if (pm.isInteractive) {
            val stored = P.get(this).getLong("logged", 0L)
            handleOn()
            // service was killed while screen was on: keep the unsaved part
            if (stored > 0L && System.currentTimeMillis() - stored < 6 * 3600_000L) {
                logged = stored
                P.get(this).edit().putLong("logged", stored).apply()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            unregisterReceiver(rx)
        } catch (e: Exception) {
        }
        h.removeCallbacksAndMessages(null)
        flush()
        instance = null
        io.shutdown()
        super.onDestroy()
    }

    private fun handleOn() {
        val now = SystemClock.elapsedRealtime()
        if (offAt != 0L && now - offAt > GAP) acc = 0L
        onSince = now
        screenOn = true
        logged = System.currentTimeMillis()
        P.get(this).edit().putLong("logged", logged).apply()
        h.removeCallbacks(fire)
        h.postDelayed(fire, (limit() - acc).coerceAtLeast(1000L))
        syncLater(0)
    }

    private fun handleOff() {
        val now = SystemClock.elapsedRealtime()
        if (screenOn) {
            acc += now - onSince
            flush()
        }
        screenOn = false
        offAt = now
        h.removeCallbacks(fire)
        P.get(this).edit().putLong("logged", 0L).apply()
        syncLater(2500)   // give Android a moment to write the last "app closed" events
    }

    private fun onFire() {
        val now = SystemClock.elapsedRealtime()
        acc = 0L
        onSince = now
        flush()
        notifyUser()
        h.postDelayed(fire, limit())
    }

    /** Saves screen-on time since last save into the hourly record. */
    fun flush() {
        if (!screenOn) return
        val now = System.currentTimeMillis()
        if (now > logged) {
            T.addUsage(Db.get(this), logged, now)
            logged = now
            P.get(this).edit().putLong("logged", now).apply()
        }
    }

    /** Called after the user saves new settings. */
    fun reschedule() {
        h.post {
            if (!screenOn) return@post
            val now = SystemClock.elapsedRealtime()
            acc += now - onSince
            onSince = now
            h.removeCallbacks(fire)
            h.postDelayed(fire, (limit() - acc).coerceAtLeast(1000L))
        }
    }

    private fun syncLater(delayMs: Long) {
        val ctx = applicationContext
        h.postDelayed({
            try {
                io.execute {
                    try {
                        UsageSync.sync(ctx)
                    } catch (e: Exception) {
                    }
                }
            } catch (e: Exception) {
            }
        }, delayMs)
    }

    private fun notifyUser() {
        val p = P.get(this)
        val min = p.getInt("min", 20)
        val raw = p.getString("msg", null)
        val msg = (if (raw.isNullOrBlank()) DEFAULT_MSG else raw).replace("{min}", min.toString())
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Screen Time")
            .setContentText(msg)
            .setStyle(Notification.BigTextStyle().bigText(msg))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(2, n)
    }
}
