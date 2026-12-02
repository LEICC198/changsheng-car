package com.changsheng.carlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VehicleSignalMonitor(
    private val context: Context,
    private val onSignalChanged: (handbrake: Boolean, headlight: Boolean, reverse: Boolean, logLine: String?) -> Unit
) {
    var handbrake: Boolean = false
        private set
    var headlight: Boolean = false
        private set
    var reverse: Boolean = false
        private set

    val logs = ArrayList<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    private val actions = listOf(
        "com.nwd.action.ACTION_CAR_BACK",
        "com.nwd.action.ACTION_BACKCAR_STATE",
        "com.nwd.action.ACTION_ILL_STATE",
        "com.nwd.action.ACTION_BRAKE_STATE",
        "com.nwd.action.ACTION_MCU_DATA",
        "com.nwd.action.ACTION_CAN_DATA",
        "android.intent.action.BACKCAR_STATE",
        "com.android.car.backcar",
        "com.tw.service.action.MCU_DATA",
        "com.xyauto.broadcast.canbus.RECEIVE"
    )

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val extras = intent.extras
            val summary = StringBuilder(action.substringAfterLast('.'))
            var changed = false

            fun extractBool(keys: List<String>): Boolean? {
                if (extras == null) return null
                for (k in keys) {
                    if (!extras.containsKey(k)) continue
                    val v = extras.get(k)
                    return when (v) {
                        is Boolean -> v
                        is Int -> v != 0
                        is String -> v == "1" || v.equals("true", true) || v.equals("on", true)
                        else -> null
                    }
                }
                return null
            }

            val lower = action.lowercase(Locale.ROOT)
            val bVal = extractBool(listOf("brake", "handbrake", "state", "status", "value", "extra_state"))
            val iVal = extractBool(listOf("ill", "light", "headlight", "backlight", "state", "status", "value"))
            val rVal = extractBool(listOf("back", "backcar", "reverse", "state", "status", "value"))

            when {
                lower.contains("brake") && bVal != null -> {
                    handbrake = bVal; changed = true; summary.append(" -> 手刹=").append(if (bVal) "拉起" else "放下")
                }
                (lower.contains("ill") || lower.contains("light")) && iVal != null -> {
                    headlight = iVal; changed = true; summary.append(" -> 大灯=").append(if (iVal) "开启" else "关闭")
                }
                (lower.contains("back") || lower.contains("reverse")) && rVal != null -> {
                    reverse = rVal; changed = true; summary.append(" -> 倒车=").append(if (rVal) "R档" else "退出")
                }
                else -> {
                    extractBool(listOf("brake", "handbrake"))?.let { handbrake = it; changed = true }
                    extractBool(listOf("ill", "headlight"))?.let { headlight = it; changed = true }
                    extractBool(listOf("backcar", "reverse"))?.let { reverse = it; changed = true }
                }
            }

            val line = addLog("广播 $summary")
            if (changed) onSignalChanged(handbrake, headlight, reverse, line)
        }
    }

    private val propPoller = object : Runnable {
        override fun run() {
            pollSystemProperties()
            handler.postDelayed(this, 600L)
        }
    }

    private fun getSysProp(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String)?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun isPropTruthy(keys: List<String>): Boolean? {
        for (k in keys) {
            val v = getSysProp(k)
            if (v.isNotEmpty()) {
                return v == "1" || v.equals("true", true) || v.equals("on", true)
            }
        }
        return null
    }

    private fun pollSystemProperties() {
        var changed = false
        var lastLine: String? = null
        isPropTruthy(listOf("sys.nwd.brake", "persist.sys.nwd.brake", "sys.car.brake"))?.let {
            if (it != handbrake) { handbrake = it; changed = true; lastLine = addLog("系统属性 手刹=$it") }
        }
        isPropTruthy(listOf("sys.nwd.ill", "persist.sys.nwd.ill", "sys.car.ill", "sys.nwd.backlight"))?.let {
            if (it != headlight) { headlight = it; changed = true; lastLine = addLog("系统属性 大灯=$it") }
        }
        isPropTruthy(listOf("sys.nwd.backcar", "persist.sys.nwd.backcar", "sys.car.reverse", "sys.backcar.state"))?.let {
            if (it != reverse) { reverse = it; changed = true; lastLine = addLog("系统属性 倒车=$it") }
        }
        if (changed) onSignalChanged(handbrake, headlight, reverse, lastLine)
    }

    fun manualToggle(type: String) {
        val line = when (type) {
            "brake" -> { handbrake = !handbrake; if (handbrake) reverse = false; addLog("手动测试 手刹=${if (handbrake) "拉起" else "放下"}") }
            "ill" -> { headlight = !headlight; addLog("手动测试 大灯=${if (headlight) "开启" else "关闭"}") }
            else -> { reverse = !reverse; if (reverse) handbrake = false; addLog("手动测试 倒车=${if (reverse) "R档" else "退出"}") }
        }
        onSignalChanged(handbrake, headlight, reverse, line)
    }

    private fun addLog(msg: String): String {
        val entry = "[${timeFmt.format(Date())}] $msg"
        logs.add(0, entry)
        if (logs.size > 20) logs.removeAt(logs.lastIndex)
        return entry
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter()
            actions.forEach { filter.addAction(it) }
            try {
                context.registerReceiver(receiver, filter)
                registered = true
                addLog("已注册诺威达 K4001 MCU/CAN 多通道监听")
            } catch (_: Exception) {}
        }
        handler.removeCallbacks(propPoller)
        handler.post(propPoller)
    }

    fun stop() {
        handler.removeCallbacks(propPoller)
        if (registered) {
            try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
            registered = false
        }
    }
}
