package com.videoguard.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * 守护引擎（不使用无障碍服务）：
 *  - 通过 UsageStatsManager 的使用事件识别前台应用；
 *  - 计时、跨应用共享每日额度、单次上限、强制休息、夜间禁用；
 *  - 到点后尝试拉起全屏 BlockActivity（把视频应用切到后台并暂停），
 *    同时用系统悬浮窗做兜底提示。
 *
 * 需要的普通权限：使用情况访问、显示在其他应用上层（OPPO 可能还需要“后台弹出界面”）。
 */
class GuardService : Service() {

    private data class Foreground(
        val pkg: String,
        val cls: String?,
        val finder: Boolean
    )

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var usm: UsageStatsManager
    private lateinit var wm: WindowManager

    private var lastQueryTime = 0L
    private var currentPkg: String? = null
    private var currentClass: String? = null

    private var currentDay: String = ""
    private var usedMs: Long = 0L
    private var sessionMs: Long = 0L
    private var restUntil: Long = 0L
    private var inControlled = false
    private var leftControlledAt = 0L
    private var lastTickMono = 0L
    private var lastPersistMono = 0L
    private var lastBlockMono = 0L
    private var lastLoggedFgPkg: String? = null
    private var lastLoggedControlled: Boolean? = null

    private var overlayView: View? = null
    private var overlayReason: BlockReason? = null

    private val ticker = object : Runnable {
        override fun run() {
            try {
                tick()
            } catch (t: Throwable) {
                Log.e(TAG, "tick failed", t)
            }
            handler.postDelayed(this, 500L)
        }
    }

    private val notificationUpdater = object : Runnable {
        override fun run() {
            updateNotification()
            handler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        wm = getSystemService(WindowManager::class.java)
        createChannel()
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed", t)
        }

        val rt = store.loadRuntime()
        currentDay = rt.day
        usedMs = rt.usedSec * 1000L
        sessionMs = 0L
        restUntil = rt.restUntil
        inControlled = false
        leftControlledAt = 0L
        seedForeground()

        instance = this
        liveRunning = true
        updateLive()

        lastTickMono = SystemClock.elapsedRealtime()
        lastPersistMono = lastTickMono
        handler.post(ticker)
        handler.post(notificationUpdater)
        Log.i(TAG, "service started day=$currentDay usedMs=$usedMs fg=$currentPkg")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        updateNotification()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        liveRunning = false
        liveUsedMs = -1L
        liveSessionMs = -1L
        liveRestUntil = 0L
        liveFgPkg = null
        liveFinder = false
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(notificationUpdater)
        handler.removeCallbacksAndMessages(null)
        persistNow()
        removeOverlay()
        instance = null
        super.onDestroy()
    }

    // ---------- 前台应用识别（UsageStats） ----------

    private fun isForegroundEvent(e: UsageEvents.Event): Boolean {
        return e.eventType == UsageEvents.Event.ACTIVITY_RESUMED
    }

    private fun seedForeground() {
        val now = System.currentTimeMillis()
        var latestTime = 0L
        try {
            val events = usm.queryEvents(now - 30 * 60 * 1000L, now)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (isForegroundEvent(e)) {
                    if (e.timeStamp >= latestTime) {
                        latestTime = e.timeStamp
                        currentPkg = e.packageName
                        currentClass = e.className
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "seedForeground queryEvents failed", t)
        }
        if (currentPkg == null) {
            try {
                val stats = usm.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY,
                    now - 12 * 60 * 60 * 1000L,
                    now
                )
                val latest = stats?.maxByOrNull { it.lastTimeUsed }
                if (latest != null) {
                    currentPkg = latest.packageName
                    currentClass = null
                }
            } catch (t: Throwable) {
                Log.w(TAG, "seedForeground queryUsageStats failed", t)
            }
        }
        lastQueryTime = now
    }

    private fun pollEvents(now: Long): Foreground? {
        val start = (lastQueryTime - 1000L).coerceAtLeast(0L)
        try {
            val events = usm.queryEvents(start, now)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (isForegroundEvent(e)) {
                    val p = e.packageName
                    if (!p.isNullOrEmpty()) {
                        currentPkg = p
                        currentClass = e.className
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "pollEvents failed", t)
        }
        lastQueryTime = now

        val pkg = currentPkg ?: return null
        val cls = currentClass
        var finder = false
        if (pkg == Store.WECHAT_PKG && store.wechatFinderEnabled) {
            finder = !cls.isNullOrEmpty() && cls.contains("finder", ignoreCase = true)
        }
        return Foreground(pkg, cls, finder)
    }

    private fun isControlled(fg: Foreground): Boolean {
        if (fg.pkg == packageName) return false
        if (store.controlledPackages().contains(fg.pkg)) return true
        return fg.pkg == Store.WECHAT_PKG && fg.finder
    }

    // ---------- 计时 / 限额 ----------

    private fun tick() {
        val now = System.currentTimeMillis()
        val mono = SystemClock.elapsedRealtime()
        val delta = if (lastTickMono == 0L) 0L else (mono - lastTickMono).coerceIn(0L, 1200L)
        lastTickMono = mono

        val today = Store.todayKey(now)
        if (today != currentDay) {
            currentDay = today
            usedMs = 0L
            sessionMs = 0L
            restUntil = 0L
            inControlled = false
            leftControlledAt = 0L
            persistNow(mono)
            Log.i(TAG, "new day=$today, runtime reset")
        }
        if (restUntil != 0L && now >= restUntil) {
            restUntil = 0L
            sessionMs = 0L
            persistNow(mono)
        }

        val interactive = isInteractiveAndUnlocked()
        val fg = if (interactive) pollEvents(now) else null
        if (fg != null) {
            liveFgPkg = fg.pkg
            liveFinder = fg.finder
        } else {
            liveFgPkg = null
            liveFinder = false
        }

        val controlled = fg != null && isControlled(fg)
        if (fg?.pkg != lastLoggedFgPkg) {
            lastLoggedFgPkg = fg?.pkg
            Log.i(TAG, "FG pkg=${fg?.pkg} cls=${fg?.cls} finder=${fg?.finder} interactive=$interactive")
        }
        if (controlled != lastLoggedControlled) {
            lastLoggedControlled = controlled
            Log.i(TAG, "CONTROLLED=$controlled fg=${fg?.pkg} usedMs=$usedMs sessionMs=$sessionMs")
        }
        if (!controlled) {
            handleNotControlled(mono)
            if (overlayView != null) removeOverlay()
            updateLive()
            maybePersist(mono)
            return
        }

        inControlled = true
        leftControlledAt = 0L

        if (store.isNightNow(now)) {
            triggerBlock(BlockReason.NIGHT, fg)
            updateLive()
            maybePersist(mono)
            return
        }
        if (usedMs >= store.dailyLimitMin * 60_000L) {
            triggerBlock(BlockReason.DAILY, fg)
            updateLive()
            maybePersist(mono)
            return
        }
        if (restUntil > now) {
            triggerBlock(BlockReason.SESSION, fg)
            updateLive()
            maybePersist(mono)
            return
        }

        usedMs += delta
        sessionMs += delta

        val dailyMs = store.dailyLimitMin * 60_000L
        val sessionLimitMs = store.sessionLimitMin * 60_000L
        if (usedMs >= dailyMs) {
            persistNow(mono)
            triggerBlock(BlockReason.DAILY, fg)
        } else if (sessionMs >= sessionLimitMs) {
            restUntil = now + store.restMin * 60_000L
            sessionMs = 0L
            persistNow(mono)
            triggerBlock(BlockReason.SESSION, fg)
        }

        updateLive()
        maybePersist(mono)
    }

    private fun handleNotControlled(mono: Long) {
        if (inControlled) {
            inControlled = false
            leftControlledAt = mono
        } else if (leftControlledAt == 0L) {
            leftControlledAt = mono
        }
        if (leftControlledAt != 0L && mono - leftControlledAt >= store.graceSec * 1000L) {
            if (sessionMs != 0L) {
                sessionMs = 0L
                persistNow(mono)
            }
            leftControlledAt = 0L
        }
    }

    private fun isInteractiveAndUnlocked(): Boolean {
        return try {
            val pm = getSystemService(PowerManager::class.java)
            val km = getSystemService(KeyguardManager::class.java)
            pm.isInteractive && !km.isKeyguardLocked
        } catch (t: Throwable) {
            true
        }
    }

    // ---------- 拦截 ----------

    private fun triggerBlock(reason: BlockReason, fg: Foreground) {
        val mono = SystemClock.elapsedRealtime()
        if (mono - lastBlockMono < 1500L) return
        lastBlockMono = mono
        Log.i(
            TAG,
            "BLOCK reason=$reason pkg=${fg.pkg} cls=${fg.cls} usedMs=$usedMs sessionMs=$sessionMs restUntil=$restUntil"
        )
        liveLastBlock = reason.name
        if (overlayView == null || overlayReason != reason) {
            showBlockOverlay(reason)
        }
        launchBlockActivity(reason)
    }

    private fun showBlockOverlay(reason: BlockReason) {
        if (!canDrawOverlays(this)) {
            Log.w(TAG, "overlay permission missing")
            return
        }
        removeOverlay()
        val view = BlockViewFactory.build(this, reason, store) {
            removeOverlay()
            goHome()
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        try {
            wm.addView(view, lp)
            overlayView = view
            overlayReason = reason
        } catch (t: Throwable) {
            Log.e(TAG, "overlay add failed", t)
        }
    }

    private fun removeOverlay() {
        val v = overlayView ?: return
        overlayView = null
        overlayReason = null
        try {
            wm.removeView(v)
        } catch (t: Throwable) {
            Log.w(TAG, "overlay remove failed", t)
        }
    }

    private fun launchBlockActivity(reason: BlockReason) {
        if (!canDrawOverlays(this)) {
            Log.w(TAG, "skip BlockActivity: overlay permission missing")
            return
        }
        val i = Intent(this, BlockActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            .putExtra(BlockActivity.EXTRA_REASON, reason.name)
        try {
            startActivity(i)
        } catch (t: Throwable) {
            Log.e(TAG, "launch BlockActivity failed", t)
        }
    }

    private fun goHome() {
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            Log.w(TAG, "goHome failed", t)
        }
    }

    fun onBlockUiShown() {
        removeOverlay()
    }

    // ---------- 运行数据 ----------

    private fun updateLive() {
        liveRunning = true
        liveUsedMs = usedMs
        liveSessionMs = sessionMs
        liveRestUntil = restUntil
    }

    private fun maybePersist(mono: Long) {
        if (mono - lastPersistMono >= 5000L) persistNow(mono)
    }

    private fun persistNow(mono: Long = SystemClock.elapsedRealtime()) {
        if (!::store.isInitialized) return
        store.persistRuntime(usedMs / 1000L, sessionMs / 1000L, restUntil, currentDay)
        lastPersistMono = mono
    }

    // ---------- 通知 ----------

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(
            CHANNEL_ID,
            "视频守卫运行状态",
            NotificationManager.IMPORTANCE_LOW
        )
        ch.description = "显示今日视频额度剩余情况"
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val now = System.currentTimeMillis()
        val title: String
        val text: String
        if (!hasUsageAccess(this)) {
            title = "视频守卫未获权限"
            text = "请打开视频守卫并授权“使用情况访问”"
        } else if (!canDrawOverlays(this)) {
            title = "视频守卫缺少显示权限"
            text = "请授权“显示在其他应用上层”以弹出拦截页"
        } else if (store.isNightNow(now)) {
            title = "夜间禁看时段"
            text = "${Store.formatMinuteOfDay(store.nightStartMinOfDay)}–${Store.formatMinuteOfDay(store.nightEndMinOfDay)} 禁止观看视频"
        } else {
            val dailyMs = store.dailyLimitMin * 60_000L
            val remain = (dailyMs - usedMs).coerceAtLeast(0L)
            if (remain == 0L) {
                title = "今日额度已用完"
                text = "明天 0 点恢复额度"
            } else {
                title = "视频守卫运行中"
                text = "今日已用 ${usedMs / 60_000L} 分钟，剩余 ${(remain + 59_999L) / 60_000L} 分钟"
            }
        }

        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_guard)
            .setContentIntent(pi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (t: Throwable) {
            Log.w(TAG, "notify failed", t)
        }
    }

    companion object {
        private const val TAG = "VideoGuardSvc"
        private const val CHANNEL_ID = "guard_status"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var instance: GuardService? = null

        @Volatile
        var liveRunning: Boolean = false

        @Volatile
        var liveUsedMs: Long = -1L

        @Volatile
        var liveSessionMs: Long = -1L

        @Volatile
        var liveRestUntil: Long = 0L

        @Volatile
        var liveFgPkg: String? = null

        @Volatile
        var liveFinder: Boolean = false

        @Volatile
        var liveLastBlock: String? = null

        fun start(context: Context) {
            try {
                context.startForegroundService(Intent(context, GuardService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "start failed", t)
            }
        }
    }
}
