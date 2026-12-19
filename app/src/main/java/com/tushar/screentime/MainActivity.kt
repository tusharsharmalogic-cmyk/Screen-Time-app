package com.tushar.screentime

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val BG = 0xFF121212.toInt()
    private val FG = 0xFFE0E0E0.toInt()
    private val DIM = 0xFF9E9E9E.toInt()

    private lateinit var db: Db
    private lateinit var etMin: EditText
    private lateinit var etMsg: EditText
    private lateinit var tvStatus: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvTotal: TextView
    private lateinit var tvHours: TextView
    private lateinit var graph: BarGraph
    private lateinit var list: LinearLayout

    private var dayOffset = 0
    private var byApp = false
    private val labels = HashMap<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db.get(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        try {
            ScreenService.start(this)
        } catch (e: Exception) {
        }
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        ScreenService.instance?.flush()
        render()
        Thread {
            try {
                UsageSync.sync(applicationContext)
            } catch (e: Exception) {
            }
            runOnUiThread { render() }
        }.start()
    }

    // ---------------------------------------------------------------- UI

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 14f, color: Int = FG): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.setPadding(0, dp(4), 0, dp(4))
        return t
    }

    private fun btn(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        return b
    }

    private fun row(vararg v: View): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        for (x in v) r.addView(x, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return r
    }

    private fun space(h: Int): View {
        val v = View(this)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(h))
        return v
    }

    private fun toast(m: String) {
        runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_SHORT).show() }
    }

    private fun buildUi() {
        val sv = ScrollView(this)
        sv.setBackgroundColor(BG)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(28), dp(16), dp(40))
        sv.addView(root)

        root.addView(tv("Screen Time Monitor", 22f))
        tvStatus = tv("", 12f, DIM)
        root.addView(tvStatus)
        root.addView(row(btn("Usage access") { openUsage() }, btn("Battery") { openBattery() }))

        root.addView(space(16))
        root.addView(tv("Settings", 16f))
        root.addView(tv("Notification har kitne minute (screen on) par aaye", 13f, DIM))
        etMin = EditText(this)
        etMin.inputType = InputType.TYPE_CLASS_NUMBER
        etMin.setText(P.get(this).getInt("min", 20).toString())
        etMin.setTextColor(FG)
        root.addView(etMin)
        root.addView(tv("Notification ka message  ({min} = upar wale minute)", 13f, DIM))
        etMsg = EditText(this)
        etMsg.setText(P.get(this).getString("msg", null) ?: ScreenService.DEFAULT_MSG)
        etMsg.setTextColor(FG)
        root.addView(etMsg)
        root.addView(btn("Save") { saveSettings() })
        root.addView(tv("Screen 2 minute se zyada band rahe to timer reset ho jata hai.", 12f, DIM))

        root.addView(space(16))
        root.addView(tv("Record", 16f))
        tvDate = tv("", 15f)
        tvDate.gravity = Gravity.CENTER
        root.addView(row(
            btn("<") { dayOffset--; render() },
            tvDate,
            btn(">") { if (dayOffset < 0) { dayOffset++; render() } }
        ))
        tvTotal = tv("", 18f)
        root.addView(tvTotal)
        graph = BarGraph(this)
        root.addView(graph, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
        root.addView(tv("Ghante-wise screen time", 13f, DIM))
        tvHours = tv("", 13f)
        root.addView(tvHours)

        root.addView(space(12))
        root.addView(tv("App usage", 16f))
        root.addView(row(
            btn("Timeline") { byApp = false; render() },
            btn("App-wise total") { byApp = true; render() }
        ))
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        root.addView(list)

        root.addView(space(20))
        root.addView(tv("Backup", 16f))
        root.addView(row(btn("Export") { doExport() }, btn("Import") { doImport() }))
        root.addView(btn("Purana data hatao") { doDelete() })

        setContentView(sv)
    }

    private fun note(t: String) = tv(t, 13f, DIM)
    private fun line(t: String) = tv(t, 13f)

    // ---------------------------------------------------------------- actions

    private fun saveSettings() {
        val m = etMin.text.toString().toIntOrNull()
        if (m == null || m < 1) {
            toast("Minute 1 ya usse zyada daalo")
            return
        }
        var msg = etMsg.text.toString()
        if (msg.isBlank()) {
            msg = ScreenService.DEFAULT_MSG
            etMsg.setText(msg)
        }
        P.get(this).edit().putInt("min", m).putString("msg", msg).apply()
        ScreenService.instance?.reschedule()
        toast("Save ho gaya")
    }

    private fun openUsage() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (e: Exception) {
            toast("Settings me 'Usage access' khud kholo")
        }
    }

    private fun openBattery() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                toast("Settings me battery optimization khud band karo")
            }
        }
    }

    private fun refreshStatus() {
        val u = if (UsageSync.hasAccess(this)) "ON" else "OFF"
        val pm = getSystemService(PowerManager::class.java)
        val b = if (pm.isIgnoringBatteryOptimizations(packageName)) "OK" else "Restricted"
        val n = if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) "OFF" else "ON"
        tvStatus.text = "Usage access: $u  |  Battery: $b  |  Notification: $n"
    }

    private fun doExport() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "screentime-backup-" + T.dayKey(System.currentTimeMillis()) + ".json")
        startActivityForResult(i, 10)
    }

    private fun doImport() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
        startActivityForResult(i, 11)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        Thread {
            try {
                if (requestCode == 10) {
                    contentResolver.openOutputStream(uri)?.use { it.write(db.exportJson().toByteArray()) }
                    toast("Backup save ho gaya")
                } else if (requestCode == 11) {
                    val txt = contentResolver.openInputStream(uri)?.use { String(it.readBytes()) } ?: ""
                    db.importJson(txt)
                    toast("Import ho gaya")
                    runOnUiThread { render() }
                }
            } catch (e: Exception) {
                toast("Error: " + e.message)
            }
        }.start()
    }

    private fun doDelete() {
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        et.setText("90")
        AlertDialog.Builder(this)
            .setTitle("Purana data hatao")
            .setMessage("Kitne din se purana data delete karna hai?")
            .setView(et)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                val d = et.text.toString().toIntOrNull()
                if (d != null && d >= 1) {
                    db.deleteOlder(T.startOfDay(System.currentTimeMillis()) - d * 86_400_000L)
                    render()
                    toast("Delete ho gaya")
                }
            }
            .show()
    }

    // ---------------------------------------------------------------- data

    private fun dayStart(): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = T.startOfDay(System.currentTimeMillis())
        c.add(Calendar.DAY_OF_YEAR, dayOffset)
        return c.timeInMillis
    }

    private fun dayEnd(ds: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ds
        c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    private fun label(p: String): String = labels.getOrPut(p) {
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString()
        } catch (e: Exception) {
            p
        }
    }

    private fun render() {
        val ds = dayStart()
        val de = dayEnd(ds)
        val key = T.dayKey(ds)
        val hrs = db.hourly(key)

        tvDate.text = key + (if (dayOffset == 0) "\n(aaj)" else "")
        tvTotal.text = "Screen on: " + T.fmt(hrs.sum())
        graph.data = hrs
        graph.invalidate()

        val sb = StringBuilder()
        for (i in 0 until 24) {
            if (hrs[i] >= 1000) {
                sb.append(String.format(Locale.US, "%02d:00 - %02d:00    %s\n", i, (i + 1) % 24, T.fmt(hrs[i])))
            }
        }
        tvHours.text = if (sb.isEmpty()) "Is din ka koi record nahi" else sb.toString().trimEnd()

        list.removeAllViews()
        if (!UsageSync.hasAccess(this)) {
            list.addView(note("App-wise record ke liye upar 'Usage access' ON karo."))
            return
        }
        val ses = db.sessions(ds, de)
        if (ses.isEmpty()) {
            list.addView(note("Is din ka koi app session nahi."))
            return
        }
        if (byApp) {
            val tot = HashMap<String, Long>()
            val cnt = HashMap<String, Int>()
            for (s in ses) {
                tot[s.first] = (tot[s.first] ?: 0L) + (s.third - s.second)
                cnt[s.first] = (cnt[s.first] ?: 0) + 1
            }
            for (en in tot.entries.sortedByDescending { it.value }) {
                list.addView(line(label(en.key) + "  -  " + T.fmt(en.value) + "  (" + cnt[en.key] + " baar)"))
            }
        } else {
            val f = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            for (s in ses) {
                list.addView(
                    line(f.format(Date(s.second)) + " - " + f.format(Date(s.third)) + "   " +
                        label(s.first) + "  (" + T.fmt(s.third - s.second) + ")")
                )
            }
        }
    }
}
