package com.tushar.screentime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "st.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE hourly(day TEXT, hour INTEGER, ms INTEGER, PRIMARY KEY(day, hour))")
        db.execSQL("CREATE TABLE sessions(pkg TEXT, s INTEGER, e INTEGER, PRIMARY KEY(pkg, s))")
        db.execSQL("CREATE INDEX idx_sessions_s ON sessions(s)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    @Synchronized
    fun addHourly(day: String, hour: Int, ms: Long) {
        val d = writableDatabase
        d.execSQL("INSERT OR IGNORE INTO hourly(day,hour,ms) VALUES(?,?,0)", arrayOf<Any>(day, hour))
        d.execSQL("UPDATE hourly SET ms = ms + ? WHERE day=? AND hour=?", arrayOf<Any>(ms, day, hour))
    }

    @Synchronized
    fun hourly(day: String): LongArray {
        val a = LongArray(24)
        readableDatabase.rawQuery("SELECT hour,ms FROM hourly WHERE day=?", arrayOf(day)).use {
            while (it.moveToNext()) {
                val h = it.getInt(0)
                if (h in 0..23) a[h] = it.getLong(1)
            }
        }
        return a
    }

    @Synchronized
    fun addSession(pkg: String, s: Long, e: Long) {
        writableDatabase.execSQL("INSERT OR IGNORE INTO sessions(pkg,s,e) VALUES(?,?,?)", arrayOf<Any>(pkg, s, e))
    }

    @Synchronized
    fun sessions(from: Long, to: Long): List<Triple<String, Long, Long>> {
        val out = ArrayList<Triple<String, Long, Long>>()
        readableDatabase.rawQuery(
            "SELECT pkg,s,e FROM sessions WHERE s>=? AND s<? ORDER BY s",
            arrayOf(from.toString(), to.toString())
        ).use {
            while (it.moveToNext()) out.add(Triple(it.getString(0), it.getLong(1), it.getLong(2)))
        }
        return out
    }

    @Synchronized
    fun deleteOlder(cutoff: Long) {
        val d = writableDatabase
        d.execSQL("DELETE FROM hourly WHERE day < ?", arrayOf<Any>(T.dayKey(cutoff)))
        d.execSQL("DELETE FROM sessions WHERE s < ?", arrayOf<Any>(cutoff))
    }

    @Synchronized
    fun exportJson(): String {
        val o = JSONObject()
        o.put("v", 1)
        val h = JSONArray()
        readableDatabase.rawQuery("SELECT day,hour,ms FROM hourly ORDER BY day,hour", null).use {
            while (it.moveToNext()) h.put(JSONArray().put(it.getString(0)).put(it.getInt(1)).put(it.getLong(2)))
        }
        val s = JSONArray()
        readableDatabase.rawQuery("SELECT pkg,s,e FROM sessions ORDER BY s", null).use {
            while (it.moveToNext()) s.put(JSONArray().put(it.getString(0)).put(it.getLong(1)).put(it.getLong(2)))
        }
        o.put("hourly", h)
        o.put("sessions", s)
        return o.toString()
    }

    @Synchronized
    fun importJson(text: String) {
        val o = JSONObject(text)
        val d = writableDatabase
        d.beginTransaction()
        try {
            val h = o.optJSONArray("hourly")
            if (h != null) for (i in 0 until h.length()) {
                val r = h.getJSONArray(i)
                val day = r.getString(0)
                val hour = r.getInt(1)
                val ms = r.getLong(2)
                d.execSQL("INSERT OR IGNORE INTO hourly(day,hour,ms) VALUES(?,?,0)", arrayOf<Any>(day, hour))
                d.execSQL("UPDATE hourly SET ms = MAX(ms, ?) WHERE day=? AND hour=?", arrayOf<Any>(ms, day, hour))
            }
            val s = o.optJSONArray("sessions")
            if (s != null) for (i in 0 until s.length()) {
                val r = s.getJSONArray(i)
                d.execSQL(
                    "INSERT OR IGNORE INTO sessions(pkg,s,e) VALUES(?,?,?)",
                    arrayOf<Any>(r.getString(0), r.getLong(1), r.getLong(2))
                )
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    companion object {
        @Volatile
        private var inst: Db? = null

        fun get(c: Context): Db = inst ?: synchronized(this) {
            inst ?: Db(c).also { inst = it }
        }
    }
}
