package com.changsheng.carlauncher

import android.Manifest
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity(), LocationListener {

    private lateinit var repo: AppRepository
    private lateinit var parkingManager: ParkingManager
    private lateinit var audioManager: AudioManager
    private lateinit var signalMonitor: VehicleSignalMonitor

    private lateinit var rootContainer: View
    private lateinit var catStageView: RunningCatStageView
    private lateinit var tvSpeedValue: TextView
    private lateinit var tvCatMood: TextView
    private lateinit var badgeHandbrake: TextView
    private lateinit var badgeHeadlight: TextView
    private lateinit var badgeReverse: TextView

    private lateinit var tvClock: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvLunar: TextView

    private lateinit var cardParking: LinearLayout
    private lateinit var tvParkBadge: TextView
    private lateinit var btnParkToggle: TextView
    private lateinit var tvParkTimer: TextView
    private lateinit var tvParkLatest: TextView
    private lateinit var runningOrangeBorder: RunningOrangeBorderDrawable

    private lateinit var bannerCountdown: View
    private lateinit var tvCountdownText: TextView
    private lateinit var switchAutoZlink: Switch
    private lateinit var rvDock: RecyclerView
    private lateinit var tvVolValue: TextView

    private var allApps: List<AppItem> = emptyList()
    private var dockAdapter: DockAdapter? = null
    private var lastGpsCoord: String = "离线 GPS 待定位"
    private var lastSpeedKmh: Int = 0
    private var countdownSec: Int = 3
    private var isLightWall: Boolean = false

    private val handler = Handler(Looper.getMainLooper())
    private val clockFmt = SimpleDateFormat("HH:mm", Locale.CHINA)
    private val dateFmt = SimpleDateFormat("yyyy年MM月dd日 EEEE", Locale.CHINA)

    private val wallpapers = listOf(
        Pair(R.drawable.bg_wall_titanium, false),
        Pair(R.drawable.bg_wall_glacier, false),
        Pair(R.drawable.bg_wall_aurora, false),
        Pair(R.drawable.bg_wall_sunset, false),
        Pair(R.drawable.bg_wall_mint, true),
        Pair(R.drawable.bg_wall_silver, true)
    )

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClock()
            updateParkingUI()
            updateVolumeDisplay()
            handler.postDelayed(this, 1000L)
        }
    }

    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (countdownSec <= 0) {
                bannerCountdown.visibility = View.GONE
                launchZlink()
            } else {
                tvCountdownText.text = "${countdownSec} 秒后自动进入 ZLINK 互联..."
                countdownSec--
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Eliminate any white flash & cover native Android 8.1 status bar immediately
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        applyImmersiveFullscreen()
        setContentView(R.layout.activity_main)

        repo = AppRepository(this)
        parkingManager = ParkingManager(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        bindViews()
        setupRunningBorder()
        applyWallpaper(repo.wallpaperIndex)
        loadAppsAndDock()
        setupClickListeners()

        signalMonitor = VehicleSignalMonitor(this) { brake, light, rev, _ ->
            runOnUiThread { applyVehicleSignals(brake, light, rev) }
        }
        signalMonitor.start()

        // Settle active parking if device rebooted while parking
        if (parkingManager.isParkingActive() && repo.shouldRunBootCountdown()) {
            val rec = parkingManager.finishParking()
            if (rec != null) {
                Toast.makeText(this, "上次停车已自动结算：${ParkingManager.formatDuration(rec.durationSec)}", Toast.LENGTH_LONG).show()
            }
        }

        if (repo.autoZlinkEnabled && repo.shouldRunBootCountdown()) {
            repo.consumeBootCountdown()
            startBootCountdown()
        }

        startGpsTracking()
        updateClock()
        updateParkingUI()
        updateVolumeDisplay()
        applyVehicleSignals(signalMonitor.handbrake, signalMonitor.headlight, signalMonitor.reverse)
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        runningOrangeBorder.stop()
        signalMonitor.stop()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveFullscreen() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    private fun bindViews() {
        rootContainer = findViewById(R.id.rootContainer)
        catStageView = findViewById(R.id.catStageView)
        tvSpeedValue = findViewById(R.id.tvSpeedValue)
        tvCatMood = findViewById(R.id.tvCatMood)
        badgeHandbrake = findViewById(R.id.badgeHandbrake)
        badgeHeadlight = findViewById(R.id.badgeHeadlight)
        badgeReverse = findViewById(R.id.badgeReverse)

        tvClock = findViewById(R.id.tvClock)
        tvDate = findViewById(R.id.tvDate)
        tvLunar = findViewById(R.id.tvLunar)

        cardParking = findViewById(R.id.cardParking)
        tvParkBadge = findViewById(R.id.tvParkBadge)
        btnParkToggle = findViewById(R.id.btnParkToggle)
        tvParkTimer = findViewById(R.id.tvParkTimer)
        tvParkLatest = findViewById(R.id.tvParkLatest)

        bannerCountdown = findViewById(R.id.bannerCountdown)
        tvCountdownText = findViewById(R.id.tvCountdownText)
        switchAutoZlink = findViewById(R.id.switchAutoZlink)
        rvDock = findViewById(R.id.rvDock)
        tvVolValue = findViewById(R.id.tvVolValue)

        switchAutoZlink.isChecked = repo.autoZlinkEnabled
    }

    private fun setupRunningBorder() {
        val radiusPx = 20f * resources.displayMetrics.density
        runningOrangeBorder = RunningOrangeBorderDrawable(radiusPx, Color.parseColor("#191E29"))
    }

    private fun setupClickListeners() {
        val connOpener = View.OnClickListener { showConnectivityDialog() }
        findViewById<View>(R.id.btnQuickWifi).setOnClickListener(connOpener)
        findViewById<View>(R.id.btnQuickHotspot).setOnClickListener(connOpener)
        findViewById<View>(R.id.btnQuickBluetooth).setOnClickListener(connOpener)

        findViewById<View>(R.id.btnCanSignal).setOnClickListener { showCanDiagnosticsDialog() }
        findViewById<View>(R.id.btnCycleWallpaper).setOnClickListener {
            val next = (repo.wallpaperIndex + 1) % wallpapers.size
            repo.wallpaperIndex = next
            applyWallpaper(next)
        }
        findViewById<View>(R.id.btnOpenSettings).setOnClickListener { showSettingsDialog() }

        // Tap Cat -> Playful hop + chime
        catStageView.setOnClickListener {
            catStageView.triggerHop()
            ChimePlayer.playParkingChime(true)
        }

        // Tap Vehicle Signal Badges -> Manual test toggle (live MCU signals still override automatically)
        badgeHandbrake.setOnClickListener { signalMonitor.manualToggle("brake") }
        badgeHeadlight.setOnClickListener { signalMonitor.manualToggle("ill") }
        badgeReverse.setOnClickListener { signalMonitor.manualToggle("reverse") }

        // Tap Clock -> Offline Calendar
        findViewById<View>(R.id.cardClock).setOnClickListener { showCalendarDialog() }

        // Amap Mini-Window
        findViewById<View>(R.id.btnLaunchAmap).setOnClickListener { launchNavigation() }
        findViewById<View>(R.id.btnSwitchAmap).setOnClickListener { showNavPickerDialog() }

        // Parking Timer
        btnParkToggle.setOnClickListener { toggleParking() }
        findViewById<View>(R.id.btnParkHistory).setOnClickListener { showParkingHistoryDialog() }

        // ZLINK
        findViewById<View>(R.id.btnLaunchZlink).setOnClickListener { launchZlink() }
        findViewById<View>(R.id.btnCancelCountdown).setOnClickListener { cancelBootCountdown() }
        switchAutoZlink.setOnCheckedChangeListener { _, isChecked -> repo.autoZlinkEnabled = isChecked }

        // Media Keys
        findViewById<View>(R.id.btnMediaPrev).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        findViewById<View>(R.id.btnMediaPlay).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) }
        findViewById<View>(R.id.btnMediaNext).setOnClickListener { sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT) }

        // Bottom Bar: Brand / Drawer / Chunky [-] [+] Volume Buttons
        findViewById<View>(R.id.btnBrandHome).setOnClickListener {
            Toast.makeText(this, "长生车机 v8.0 · 8英寸奔跑橘猫版", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.btnAppDrawer).setOnClickListener { showAppDrawerDialog(null) }
        findViewById<View>(R.id.btnVolDown).setOnClickListener {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            updateVolumeDisplay()
        }
        findViewById<View>(R.id.btnVolUp).setOnClickListener {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            updateVolumeDisplay()
        }
    }

    private fun applyVehicleSignals(brake: Boolean, light: Boolean, rev: Boolean) {
        catStageView.handbrakeOn = brake
        catStageView.headlightOn = light
        catStageView.reverseOn = rev
        catStageView.speedKmh = if (brake) 0 else lastSpeedKmh

        badgeHandbrake.setBackgroundResource(if (brake) R.drawable.bg_badge_red else R.drawable.bg_badge_inactive)
        badgeHandbrake.setTextColor(if (brake) Color.parseColor("#FECACA") else Color.parseColor("#9CA3AF"))

        badgeHeadlight.setBackgroundResource(if (light) R.drawable.bg_badge_green else R.drawable.bg_badge_inactive)
        badgeHeadlight.setTextColor(if (light) Color.parseColor("#A7F3D0") else Color.parseColor("#9CA3AF"))

        badgeReverse.setBackgroundResource(if (rev) R.drawable.bg_badge_amber else R.drawable.bg_badge_inactive)
        badgeReverse.setTextColor(if (rev) Color.parseColor("#FDE68A") else Color.parseColor("#9CA3AF"))

        val showSpd = if (brake) 0 else lastSpeedKmh
        tvSpeedValue.text = showSpd.toString()
        tvCatMood.text = when {
            brake -> "(P) 手刹已拉起 · 橘猫原地小憩中"
            rev -> "R 倒车信号已触发 · 尾部雷达波待命"
            showSpd >= 65 -> "高速疾跑中 · 橘猫开启琥珀流光"
            showSpd > 0 -> "轻快小跑中 · GPS 实时测速"
            else -> "离线 GPS 待机 · 轻点橘猫互动"
        }
    }

    private fun applyWallpaper(idx: Int) {
        val safeIdx = idx.coerceIn(0, wallpapers.lastIndex)
        val (resId, light) = wallpapers[safeIdx]
        isLightWall = light
        rootContainer.setBackgroundResource(resId)
        catStageView.lightMode = light

        val cardBg = if (light) R.drawable.bg_card_plan2_light else R.drawable.bg_card_plan2_dark
        val primaryText = if (light) Color.parseColor("#0F172A") else Color.WHITE
        val secondaryText = if (light) Color.parseColor("#475569") else Color.parseColor("#9CA3AF")

        listOf(R.id.cardLeftCat, R.id.cardClock, R.id.cardAmap, R.id.cardZlink, R.id.cardAudio).forEach {
            findViewById<View>(it).setBackgroundResource(cardBg)
        }
        tvClock.setTextColor(primaryText)
        tvDate.setTextColor(primaryText)
        tvLunar.setTextColor(secondaryText)
        tvSpeedValue.setTextColor(primaryText)
        tvParkTimer.setTextColor(primaryText)
        findViewById<TextView>(R.id.tvBrandName).setTextColor(primaryText)
        runningOrangeBorder.setInteriorColor(if (light) Color.WHITE else Color.parseColor("#191E29"))
        updateParkingUI()
    }

    private fun updateClock() {
        val now = Date()
        tvClock.text = clockFmt.format(now)
        tvDate.text = dateFmt.format(now)
        tvLunar.text = LunarCalendar.formatOfflineLunar(now)
    }

    private fun updateVolumeDisplay() {
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        tvVolValue.text = cur.toString()
    }

    private fun toggleParking() {
        if (parkingManager.isParkingActive()) {
            val rec = parkingManager.finishParking()
            ChimePlayer.playParkingChime(false)
            if (rec != null) {
                Toast.makeText(this, "停车结束：共 ${ParkingManager.formatDuration(rec.durationSec)}", Toast.LENGTH_SHORT).show()
            }
        } else {
            parkingManager.startParking("当前车位", lastGpsCoord)
            ChimePlayer.playParkingChime(true)
            Toast.makeText(this, "已开始停车计时", Toast.LENGTH_SHORT).show()
        }
        updateParkingUI()
    }

    private fun updateParkingUI() {
        if (parkingManager.isParkingActive()) {
            val sec = ((System.currentTimeMillis() - parkingManager.getActiveStartTs()) / 1000L).coerceAtLeast(0L)
            cardParking.background = runningOrangeBorder
            runningOrangeBorder.start()
            tvParkBadge.setBackgroundResource(R.drawable.bg_squircle_orange)
            btnParkToggle.text = "结束计时"
            tvParkTimer.text = ParkingManager.formatHMS(sec)
            tvParkLatest.text = "正在计时 · ${parkingManager.getActiveSpot()}（断电自动结算）"
        } else {
            runningOrangeBorder.stop()
            cardParking.setBackgroundResource(R.drawable.bg_park_card_idle)
            tvParkBadge.setBackgroundResource(R.drawable.bg_squircle_green)
            btnParkToggle.text = "开始计时"
            tvParkTimer.text = "00:00:00"
            val latest = parkingManager.getHistory().firstOrNull()
            tvParkLatest.text = if (latest != null) {
                "最近记录：${latest.spot} · ${ParkingManager.formatDuration(latest.durationSec)}"
            } else {
                "就绪 · 点击开始带提示音，断电自动结算"
            }
        }
    }

    private fun loadAppsAndDock() {
        allApps = repo.loadAllLaunchableApps()
        val dockPkgs = repo.getDockPackages(allApps)
        val dockItems = dockPkgs.mapNotNull { pkg -> allApps.find { it.packageName == pkg } }

        rvDock.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        dockAdapter = DockAdapter(
            dockItems,
            onClick = { item -> launchPackage(item.packageName) },
            onLongClick = { position, _ -> showAppDrawerDialog(position) }
        )
        rvDock.adapter = dockAdapter
    }

    private fun launchPackage(pkg: String) {
        if (pkg.lowercase(Locale.ROOT).contains("zlink") || pkg.lowercase(Locale.ROOT).contains("carplay")) {
            ZlinkConnector.prepareAndLaunch(this, pkg)
            return
        }
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "无法启动应用：$pkg", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchNavigation() {
        val pkg = repo.getBoundNavPackage(allApps)
        if (pkg != null) launchPackage(pkg)
        else Toast.makeText(this, "未找到高德地图，请点右上角换版本绑定", Toast.LENGTH_SHORT).show()
    }

    private fun launchZlink() {
        val pkg = repo.findZlinkPackage(allApps)
        ZlinkConnector.prepareAndLaunch(this, pkg)
    }

    private fun startBootCountdown() {
        countdownSec = 3
        bannerCountdown.visibility = View.VISIBLE
        handler.removeCallbacks(countdownRunnable)
        handler.post(countdownRunnable)
    }

    private fun cancelBootCountdown() {
        handler.removeCallbacks(countdownRunnable)
        bannerCountdown.visibility = View.GONE
    }

    private fun sendMediaKey(keyCode: Int) {
        val down = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val up = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        audioManager.dispatchMediaKeyEvent(down)
        audioManager.dispatchMediaKeyEvent(up)
    }

    private fun startGpsTracking() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 101)
            return
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 1f, this)
        } catch (_: Exception) {}
    }

    override fun onLocationChanged(location: Location) {
        val kmh = (location.speed * 3.6f).toInt().coerceAtLeast(0)
        lastSpeedKmh = kmh
        lastGpsCoord = String.format(Locale.US, "%.4f°N, %.4f°E", location.latitude, location.longitude)
        if (kmh >= 8 && parkingManager.isParkingActive()) {
            parkingManager.finishParking()
            ChimePlayer.playParkingChime(false)
            updateParkingUI()
        }
        applyVehicleSignals(signalMonitor.handbrake, signalMonitor.headlight, signalMonitor.reverse)
    }

    private fun showCanDiagnosticsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_can_signals, null)
        val dlg = AlertDialog.Builder(this).setView(view).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val btnBrake = view.findViewById<TextView>(R.id.btnDiagBrake)
        val btnLight = view.findViewById<TextView>(R.id.btnDiagLight)
        val btnRev = view.findViewById<TextView>(R.id.btnDiagReverse)
        val tvLogs = view.findViewById<TextView>(R.id.tvCanLogs)

        fun refresh() {
            btnBrake.text = "(P) 手刹：${if (signalMonitor.handbrake) "已拉起" else "未拉起"}"
            btnLight.text = "大灯：${if (signalMonitor.headlight) "已开启" else "关闭"}"
            btnRev.text = "R 倒车：${if (signalMonitor.reverse) "倒车中" else "未触发"}"
            tvLogs.text = if (signalMonitor.logs.isEmpty()) "等待实车 MCU/CAN 广播..." else signalMonitor.logs.joinToString("\n")
        }
        refresh()

        btnBrake.setOnClickListener { signalMonitor.manualToggle("brake"); refresh() }
        btnLight.setOnClickListener { signalMonitor.manualToggle("ill"); refresh() }
        btnRev.setOnClickListener { signalMonitor.manualToggle("reverse"); refresh() }
        view.findViewById<View>(R.id.btnCloseCanDiag).setOnClickListener { dlg.dismiss() }
        dlg.show()
    }

    private fun showConnectivityDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_connectivity, null)
        val dlg = AlertDialog.Builder(this).setView(view).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val wifiMgr = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val btAdapter = BluetoothAdapter.getDefaultAdapter()

        view.findViewById<TextView>(R.id.btnConnWifi)?.apply {
            text = if (wifiMgr?.isWifiEnabled == true) "WLAN / Wi-Fi：已开启（点此关闭）" else "WLAN / Wi-Fi：已关闭（点此开启）"
            setOnClickListener {
                try { @Suppress("DEPRECATION") wifiMgr?.isWifiEnabled = !(wifiMgr?.isWifiEnabled ?: false) } catch (_: Exception) {}
                dlg.dismiss()
            }
        }
        view.findViewById<TextView>(R.id.btnConnHotspot)?.setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } catch (_: Exception) {}
            dlg.dismiss()
        }
        view.findViewById<TextView>(R.id.btnConnBt)?.apply {
            text = if (btAdapter?.isEnabled == true) "车载蓝牙：已开启（点此关闭）" else "车载蓝牙：已关闭（点此开启）"
            setOnClickListener {
                try { if (btAdapter?.isEnabled == true) btAdapter.disable() else btAdapter?.enable() } catch (_: Exception) {}
                dlg.dismiss()
            }
        }
        view.findViewById<View>(R.id.btnConnSysWifi)?.setOnClickListener {
            try { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } catch (_: Exception) {}
            dlg.dismiss()
        }
        dlg.show()
    }

    private fun showCalendarDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_calendar, null)
        val dlg = AlertDialog.Builder(this).setView(view).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        view.findViewById<TextView>(R.id.tvCalHeader)?.text = "${dateFmt.format(Date())} · ${LunarCalendar.formatOfflineLunar()}"
        dlg.show()
    }

    private fun showParkingHistoryDialog() {
        val hist = parkingManager.getHistory()
        val lines = if (hist.isEmpty()) arrayOf("暂无历史停车记录")
        else hist.map { "${it.spot}  |  ${it.startStr} → ${it.endStr}  (${ParkingManager.formatDuration(it.durationSec)})" }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("停车历史记录")
            .setItems(lines, null)
            .setNegativeButton("清空记录") { _, _ -> parkingManager.clearHistory(); updateParkingUI() }
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun showNavPickerDialog() {
        val navCandidates = allApps.filter {
            val s = (it.label + it.packageName).lowercase(Locale.ROOT)
            s.contains("amap") || s.contains("autonavi") || s.contains("高德") || s.contains("map") || s.contains("导航")
        }.ifEmpty { allApps }

        val labels = navCandidates.map { "${it.label} (${it.packageName})" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择绑定的主导航应用")
            .setItems(labels) { _, which ->
                val chosen = navCandidates[which]
                repo.setBoundNavPackage(chosen.packageName)
                Toast.makeText(this, "已绑定：${chosen.label}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showSettingsDialog() {
        val options = arrayOf(
            "切换壁纸主题（6 套深浅方案）",
            "原车信号自检（手刹 / 大灯 / 倒车）",
            "绑定主导航版本（高德地图）",
            "打开「原车功能」",
            "打开诺威达工厂设置（密码 1617）",
            "安卓原生系统设置（蓝牙 / 默认桌面 / 存储）"
        )
        AlertDialog.Builder(this)
            .setTitle("长生车机设置 · v8.0")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { val n = (repo.wallpaperIndex + 1) % wallpapers.size; repo.wallpaperIndex = n; applyWallpaper(n) }
                    1 -> showCanDiagnosticsDialog()
                    2 -> showNavPickerDialog()
                    3 -> {
                        val carApp = repo.findAppByKeywords(allApps, listOf("原车", "carinfo", "carsetting", "canbus"))
                        if (carApp != null) launchPackage(carApp.packageName)
                        else Toast.makeText(this, "未找到原车功能应用", Toast.LENGTH_SHORT).show()
                    }
                    4 -> {
                        val fac = repo.findAppByKeywords(allApps, listOf("factory", "工厂", "car.setting"))
                        if (fac != null) launchPackage(fac.packageName)
                        else startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                    5 -> startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showAppDrawerDialog(replaceDockSlot: Int?) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_app_drawer, null)
        val dlg = AlertDialog.Builder(this).setView(view).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val rv = view.findViewById<RecyclerView>(R.id.rvDrawer)
        val tvTitle = view.findViewById<TextView>(R.id.tvDrawerTitle)
        val btnToggleHidden = view.findViewById<TextView>(R.id.btnToggleHidden)
        var showingHidden = false
        var hideMode = false

        tvTitle.text = if (replaceDockSlot != null) "选择替换第 ${replaceDockSlot + 1} 个 Dock 图标" else "全部应用（长按可隐藏）"
        rv.layoutManager = GridLayoutManager(this, 5)

        fun filteredList(): List<AppItem> {
            val hidden = repo.getHiddenPackages()
            return if (showingHidden) allApps.filter { hidden.contains(it.packageName) }
            else allApps.filter { !hidden.contains(it.packageName) }
        }

        var adapter: AppDrawerAdapter? = null
        adapter = AppDrawerAdapter(
            filteredList(),
            repo.getHiddenPackages(),
            onClick = { item ->
                if (replaceDockSlot != null) {
                    val pkgs = repo.getDockPackages(allApps)
                    if (replaceDockSlot in pkgs.indices) pkgs[replaceDockSlot] = item.packageName
                    repo.saveDockPackages(pkgs)
                    loadAppsAndDock()
                    dlg.dismiss()
                } else if (hideMode || showingHidden) {
                    repo.toggleHiddenPackage(item.packageName)
                    adapter?.update(filteredList(), repo.getHiddenPackages())
                } else {
                    dlg.dismiss()
                    launchPackage(item.packageName)
                }
            },
            onLongClick = { item ->
                repo.toggleHiddenPackage(item.packageName)
                adapter?.update(filteredList(), repo.getHiddenPackages())
            }
        )
        rv.adapter = adapter

        btnToggleHidden?.setOnClickListener {
            showingHidden = !showingHidden
            btnToggleHidden.text = if (showingHidden) "返回全部" else "查看隐藏"
            adapter?.update(filteredList(), repo.getHiddenPackages())
        }
        dlg.show()
    }
}
