package com.tushar.screentime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        try {
            ScreenService.start(c)
        } catch (e: Exception) {
        }
    }
}
