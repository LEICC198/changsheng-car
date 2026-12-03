package com.changsheng.carlauncher

import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast

object ZlinkConnector {

    private val handler = Handler(Looper.getMainLooper())

    private fun isHeadUnitHotspotOn(wifiManager: WifiManager?): Boolean {
        if (wifiManager == null) return false
        return try {
            val method = wifiManager.javaClass.getDeclaredMethod("isWifiApEnabled")
            method.isAccessible = true
            (method.invoke(wifiManager) as? Boolean) == true
        } catch (_: Exception) {
            false
        }
    }

    fun prepareAndLaunch(context: Context, zlinkPkg: String?) {
        if (zlinkPkg.isNullOrBlank()) {
            Toast.makeText(context, "未检测到 ZLINK 应用", Toast.LENGTH_SHORT).show()
            return
        }

        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val btAdapter = BluetoothAdapter.getDefaultAdapter()

        // Step 1: Check if head unit's OWN Personal Hotspot is ON (Android 8.1 blocks silent AP off)
        if (isHeadUnitHotspotOn(wifiMgr)) {
            AlertDialog.Builder(context)
                .setTitle("检测到车机热点已开启")
                .setMessage("车机个人热点会占用 Wi-Fi 芯片，导致 ZLINK 无线 CarPlay 连不上。建议先关闭热点再连接。")
                .setPositiveButton("去关闭热点") { _, _ ->
                    try { context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } catch (_: Exception) {}
                }
                .setNegativeButton("仍直接进入 ZLINK") { _, _ ->
                    executeSwitchAndLaunch(context, wifiMgr, btAdapter, zlinkPkg)
                }
                .show()
            return
        }

        executeSwitchAndLaunch(context, wifiMgr, btAdapter, zlinkPkg)
    }

    @Suppress("DEPRECATION")
    private fun executeSwitchAndLaunch(
        context: Context,
        wifiMgr: WifiManager?,
        btAdapter: BluetoothAdapter?,
        zlinkPkg: String
    ) {
        val actionsTaken = mutableListOf<String>()
        var needWait = false

        // Step 2: Ensure Bluetooth is ON for CarPlay initial handshake
        try {
            if (btAdapter != null && !btAdapter.isEnabled) {
                btAdapter.enable()
                actionsTaken.add("已开启蓝牙")
                needWait = true
            }
        } catch (_: Exception) {}

        // Step 3: Ensure Wi-Fi radio is ON, and disconnect from external Wi-Fi / iPhone hotspot so ZLINK can grab Wi-Fi Direct
        try {
            if (wifiMgr != null) {
                if (!wifiMgr.isWifiEnabled) {
                    wifiMgr.isWifiEnabled = true
                    actionsTaken.add("已就绪Wi-Fi")
                    needWait = true
                }
                val info = wifiMgr.connectionInfo
                if (info != null && info.networkId != -1) {
                    wifiMgr.disconnect()
                    actionsTaken.add("已断开外部热点")
                    needWait = true
                }
            }
        } catch (_: Exception) {}

        // Step 4: Broadcast ZLINK reconnect/show intent (common on NWD / Zjinnova ZLINK builds)
        try {
            val zlinkCmd = Intent("com.zjinnova.zlink.action.BACKCAR_STOP")
            context.sendBroadcast(zlinkCmd)
            val showCmd = Intent("com.zjinnova.zlink")
            showCmd.putExtra("command", "REQ_SPEC_FUNC_CMD")
            showCmd.putExtra("specFuncCode", 126) // Standard ZLINK CarPlay foreground trigger
            context.sendBroadcast(showCmd)
        } catch (_: Exception) {}

        val toastMsg = if (actionsTaken.isNotEmpty()) {
            "${actionsTaken.joinToString("、")}，正在切换至 CarPlay..."
        } else {
            "蓝牙与通道已就绪，正在进入 CarPlay..."
        }
        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()

        val delayMs = if (needWait) 650L else 120L
        handler.postDelayed({
            try {
                val launch = context.packageManager.getLaunchIntentForPackage(zlinkPkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    context.startActivity(launch)
                } else {
                    Toast.makeText(context, "无法启动 ZLINK", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(context, "拉起 ZLINK 失败", Toast.LENGTH_SHORT).show()
            }
        }, delayMs)
    }
}
