package com.tushar.screentime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** 24 bars, one per hour. Full bar = 60 minutes of screen time in that hour. */
class BarGraph(ctx: Context) : View(ctx) {
    var data = LongArray(24)

    private val dens = ctx.resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF26A69A.toInt() }
    private val track = Paint().apply { color = 0xFF2A2A2A.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9E9E9E.toInt()
        textSize = 11f * dens
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val top = 4f * dens
        val bottom = h - 18f * dens
        val slot = w / 24f
        for (i in 0 until 24) {
            val l = i * slot + slot * 0.15f
            val r = (i + 1) * slot - slot * 0.15f
            c.drawRect(l, top, r, bottom, track)
            val f = (data[i].toFloat() / 3_600_000f).coerceIn(0f, 1f)
            if (f > 0f) c.drawRect(l, bottom - (bottom - top) * f, r, bottom, bar)
            if (i % 3 == 0) c.drawText(i.toString(), i * slot + slot / 2f, h - 3f * dens, txt)
        }
    }
}
