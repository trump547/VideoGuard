package com.videoguard.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

private object Palette {
    val BG = Color.parseColor("#F5F7FB")
    val CARD_STROKE = Color.parseColor("#E7ECF5")
    val TEXT = Color.parseColor("#1B2430")
    val SECONDARY = Color.parseColor("#667085")
    val ACCENT = Color.parseColor("#2563EB")
    val ACCENT_SOFT = Color.parseColor("#EAF1FF")
    val SUCCESS = Color.parseColor("#15803D")
    val DANGER = Color.parseColor("#DC2626")
    val WARN = Color.parseColor("#B45309")
}

class MainActivity : Activity() {

    private data class AppEntry(val pkg: String, val label: String, val icon: Drawable?)

    private lateinit var store: Store
    private val handler = Handler(Looper.getMainLooper())
    private val appEntries = LinkedHashMap<String, AppEntry>()
    private val appSwitches = ArrayList<Switch>()
    private var unlocked = false

    private lateinit var statusUsedTv: TextView
    private lateinit var statusLeftTv: TextView
    private lateinit var statusSessionTv: TextView
    private lateinit var statusStateTv: TextView

    private lateinit var usageStatusTv: TextView
    private lateinit var overlayStatusTv: TextView
    private lateinit var notifStatusTv: TextView
    private lateinit var batteryStatusTv: TextView
    private lateinit var serviceStatusTv: TextView

    private lateinit var dailyEdit: EditText
    private lateinit var sessionEdit: EditText
    private lateinit var graceEdit: EditText
    private lateinit var restEdit: EditText
    private lateinit var nightSwitch: Switch
    private lateinit var nightStartTv: TextView
    private lateinit var nightEndTv: TextView
    private lateinit var saveSettingsBtn: Button
    private lateinit var moreAppsBtn: Button
    private lateinit var finderSwitch: Switch

    private lateinit var pinRow: LinearLayout
    private lateinit var pinEdit: EditText
    private lateinit var pinStatusTv: TextView
    private lateinit var setPinBtn: Button
    private lateinit var clearPinBtn: Button
    private lateinit var debugTv: TextView

    private var nightStartMin = 60
    private var nightEndMin = 360

    private val statusTicker = object : Runnable {
        override fun run() {
            refreshStatus()
            refreshPermissions()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        loadInstalledApps()
        buildUi()
        refreshPermissions()
        refreshStatus()
        refreshLockState()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        refreshStatus()
        refreshLockState()
        if (hasUsageAccess(this) && canDrawOverlays(this)) {
            GuardService.start(this)
        }
        handler.removeCallbacks(statusTicker)
        handler.post(statusTicker)
    }

    override fun onPause() {
        handler.removeCallbacks(statusTicker)
        if (::store.isInitialized) {
            if (store.hasPin) {
                unlocked = false
                if (::pinEdit.isInitialized) pinEdit.setText("")
            }
            if (::saveSettingsBtn.isInitialized) refreshLockState()
        }
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATION) {
            refreshPermissions()
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                GuardService.start(this)
            }
        }
    }

    // ---------- UI 基础 ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    private fun text(
        s: CharSequence,
        sizeSp: Float,
        color: Int = Palette.TEXT,
        bold: Boolean = false
    ): TextView {
        val tv = TextView(this)
        tv.text = s
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        tv.setTextColor(color)
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD)
        tv.setLineSpacing(0f, 1.15f)
        return tv
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(16), dp(16), dp(16), dp(16))
        c.background = GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dpF(18f)
            setStroke(dp(1), Palette.CARD_STROKE)
        }
        c.elevation = dpF(1f)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(14)
        c.layoutParams = lp
        return c
    }

    private fun cardTitle(card: LinearLayout, title: String, desc: String? = null) {
        card.addView(text(title, 18f, Palette.TEXT, true))
        if (desc != null) {
            card.addView(text(desc, 13f, Palette.SECONDARY).apply {
                setPadding(0, dp(6), 0, 0)
            })
        }
    }

    private fun button(label: String, primary: Boolean = false, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.textSize = 14f
        b.setAllCaps(false)
        if (primary) {
            b.setTextColor(Color.WHITE)
            b.background = GradientDrawable().apply {
                setColor(Palette.ACCENT)
                cornerRadius = dpF(12f)
            }
        } else {
            b.setTextColor(Palette.ACCENT)
            b.background = GradientDrawable().apply {
                setColor(Palette.ACCENT_SOFT)
                cornerRadius = dpF(12f)
            }
        }
        b.setPadding(dp(14), dp(8), dp(14), dp(8))
        b.minimumHeight = 0
        b.minimumWidth = 0
        b.setOnClickListener { onClick() }
        return b
    }

    private fun wrapLp(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

    private fun rowLp(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(10)
        }

    private fun statusRow(): Pair<LinearLayout, TextView> {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val tv = text("", 14f, Palette.TEXT)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row to tv
    }

    // ---------- 构建界面 ----------

    private fun buildUi() {
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Palette.BG)
        scroll.isFillViewport = true
        scroll.setPadding(dp(16), dp(8), dp(16), dp(24))
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(
                    dp(16) + bars.left,
                    dp(8) + bars.top,
                    dp(16) + bars.right,
                    dp(24) + bars.bottom
                )
            } else {
                @Suppress("DEPRECATION")
                val top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                val bottom = insets.systemWindowInsetBottom
                @Suppress("DEPRECATION")
                val left = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                val right = insets.systemWindowInsetRight
                v.setPadding(
                    dp(16) + left,
                    dp(8) + top,
                    dp(16) + right,
                    dp(24) + bottom
                )
            }
            insets
        }

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        scroll.addView(
            content,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        setContentView(scroll)

        content.addView(text("视频守卫", 28f, Palette.TEXT, true))
        content.addView(text("今天少刷一点，把时间还给自己。", 14f, Palette.SECONDARY).apply {
            setPadding(0, dp(4), 0, dp(4))
        })

        content.addView(buildStatusCard())
        content.addView(buildPermissionsCard())
        content.addView(buildSettingsCard())
        content.addView(buildAppsCard())
        content.addView(buildPinCard())
        content.addView(buildUtilityCard())
    }

    private fun buildStatusCard(): LinearLayout {
        val c = card()
        cardTitle(c, "今日概览")
        statusUsedTv = text("", 22f, Palette.TEXT, true)
        statusUsedTv.setPadding(0, dp(10), 0, 0)
        c.addView(statusUsedTv)
        statusLeftTv = text("", 15f, Palette.SECONDARY)
        statusLeftTv.setPadding(0, dp(6), 0, 0)
        c.addView(statusLeftTv)
        statusSessionTv = text("", 14f, Palette.SECONDARY)
        statusSessionTv.setPadding(0, dp(10), 0, 0)
        c.addView(statusSessionTv)
        statusStateTv = text("", 14f, Palette.ACCENT, true)
        statusStateTv.setPadding(0, dp(8), 0, 0)
        c.addView(statusStateTv)
        return c
    }

    private fun buildPermissionsCard(): LinearLayout {
        val c = card()
        cardTitle(c, "必要权限", "全部在本机离线处理，不联网、不上传数据；不读取屏幕内容。")

        val r1 = statusRow()
        usageStatusTv = r1.second
        r1.first.addView(button("去授权") { openUsageSettings() }, wrapLp())
        c.addView(r1.first, rowLp())

        val r2 = statusRow()
        overlayStatusTv = r2.second
        r2.first.addView(button("去授权") { openOverlaySettings() }, wrapLp())
        c.addView(r2.first, rowLp())

        val r3 = statusRow()
        notifStatusTv = r3.second
        r3.first.addView(button("去允许") { requestNotificationPermission() }, wrapLp())
        c.addView(r3.first, rowLp())

        val r4 = statusRow()
        batteryStatusTv = r4.second
        r4.first.addView(button("去设置") { requestIgnoreBatteryOptimization() }, wrapLp())
        c.addView(r4.first, rowLp())

        val r5 = statusRow()
        serviceStatusTv = r5.second
        r5.first.addView(button("启动") { startGuardService() }, wrapLp())
        c.addView(r5.first, rowLp())

        c.addView(
            button("打开应用信息（耗电管理 / 后台弹出界面 / 自启动）") { openAppDetails() },
            rowLp()
        )

        c.addView(
            text(
                "重要：OPPO / ColorOS 必须在“应用信息 → 耗电管理”里选择“完全允许后台行为”，否则系统会冻结守护服务、计时会停；还需在“权限管理 → 特殊应用权限”里允许“后台弹出界面”，否则到点时拦截页可能弹不出来（由全屏悬浮窗兜底）。建议同时在应用信息里允许“自启动”和“后台运行”。",
                12f,
                Palette.WARN
            ).apply { setPadding(0, dp(10), 0, 0) }
        )
        return c
    }

    private fun addNumberRow(
        parent: LinearLayout,
        label: String,
        hint: String
    ): EditText {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(10), 0, 0)
        val tv = text(label, 15f, Palette.TEXT)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER
        et.textSize = 16f
        et.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        et.setSelectAllOnFocus(true)
        et.setSingleLine(true)
        et.hint = hint
        row.addView(et, LinearLayout.LayoutParams(dp(88), ViewGroup.LayoutParams.WRAP_CONTENT))
        parent.addView(row)
        return et
    }

    private fun buildSettingsCard(): LinearLayout {
        val c = card()
        cardTitle(
            c,
            "观看额度设置",
            "所有受控视频应用共享每日额度。修改设置需要先解锁（若设置了 PIN）。"
        )

        dailyEdit = addNumberRow(c, "每日总额度（分钟）", "1-1440")
        sessionEdit = addNumberRow(c, "单次连续观看上限（分钟）", "1-1440")
        graceEdit = addNumberRow(c, "离开后宽限（秒）", "5-600")
        restEdit = addNumberRow(c, "单次超限后强制休息（分钟）", "1-240")

        dailyEdit.setText(store.dailyLimitMin.toString())
        sessionEdit.setText(store.sessionLimitMin.toString())
        graceEdit.setText(store.graceSec.toString())
        restEdit.setText(store.restMin.toString())

        nightSwitch = Switch(this).apply {
            text = "开启夜间禁用时段"
            textSize = 15f
            setTextColor(Palette.TEXT)
            isChecked = store.nightEnabled
            setPadding(0, dp(12), 0, 0)
        }
        c.addView(nightSwitch)

        nightStartMin = store.nightStartMinOfDay
        nightEndMin = store.nightEndMinOfDay

        val timeRow = LinearLayout(this)
        timeRow.orientation = LinearLayout.HORIZONTAL
        timeRow.setPadding(0, dp(6), 0, 0)
        nightStartTv = button("开始  " + Store.formatMinuteOfDay(nightStartMin)) { showTimePicker(true) }
        nightEndTv = button("结束  " + Store.formatMinuteOfDay(nightEndMin)) { showTimePicker(false) }
        timeRow.addView(nightStartTv, wrapLp())
        timeRow.addView(nightEndTv, wrapLp().apply { leftMargin = dp(10) })
        c.addView(timeRow)

        c.addView(
            text(
                "夜间时段内打开任何受控视频应用都会被立即退回桌面。默认 01:00 – 06:00。",
                12f,
                Palette.SECONDARY
            ).apply { setPadding(0, dp(8), 0, 0) }
        )

        saveSettingsBtn = button("保存设置", primary = true) { saveSettings() }
        c.addView(saveSettingsBtn, rowLp())
        return c
    }

    private fun buildAppsCard(): LinearLayout {
        val c = card()
        cardTitle(
            c,
            "受控应用",
            "勾选要限制的视频应用，仅列出已安装的常用应用。每日额度为所有受控应用共享。"
        )
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        c.addView(box)
        populateCommonApps(box)

        finderSwitch = Switch(this).apply {
            text = "限制微信视频号（实验性）"
            textSize = 15f
            setTextColor(Palette.TEXT)
            isChecked = store.wechatFinderEnabled
            setPadding(0, dp(14), 0, 0)
            setOnCheckedChangeListener { _, checked ->
                if (!canEdit()) {
                    isChecked = !checked
                    return@setOnCheckedChangeListener
                }
                store.wechatFinderEnabled = checked
            }
        }
        c.addView(finderSwitch)
        appSwitches.add(finderSwitch)

        c.addView(
            text(
                "微信聊天不计入额度，只对系统使用事件里类名包含“Finder”的微信页面计时（实验性，仅当系统上报视频号类名时有效；不读取屏幕内容）。若识别失效，可先关闭发现页入口：我 → 设置 → 通用 → 发现页管理 → 关闭“视频号”，并可在微信“青少年模式”中限制视频号。",
                12f,
                Palette.SECONDARY
            ).apply { setPadding(0, dp(6), 0, 0) }
        )

        moreAppsBtn = button("更多应用…") { showMoreAppsDialog() }
        c.addView(moreAppsBtn, rowLp())
        return c
    }

    private fun buildPinCard(): LinearLayout {
        val c = card()
        cardTitle(
            c,
            "防绕过 PIN",
            "设置 PIN 后，修改额度、时段和受控应用前必须先输入 PIN。PIN 只保存加盐哈希，请把明文记在电脑上或交给信任的人。"
        )
        pinStatusTv = text("", 14f, Palette.SECONDARY)
        pinStatusTv.setPadding(0, dp(10), 0, 0)
        c.addView(pinStatusTv)

        pinRow = LinearLayout(this)
        pinRow.orientation = LinearLayout.HORIZONTAL
        pinRow.gravity = Gravity.CENTER_VERTICAL
        pinRow.setPadding(0, dp(10), 0, 0)

        pinEdit = EditText(this)
        pinEdit.hint = "输入 PIN"
        pinEdit.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        pinEdit.textSize = 16f
        pinEdit.setSingleLine(true)
        pinRow.addView(pinEdit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pinRow.addView(button("解锁", primary = true) { tryUnlock() }, wrapLp().apply {
            leftMargin = dp(8)
        })
        c.addView(pinRow)

        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.setPadding(0, dp(10), 0, 0)
        setPinBtn = button("设置 PIN") { showSetPinDialog() }
        clearPinBtn = button("取消 PIN") { confirmClearPin() }
        btnRow.addView(setPinBtn, wrapLp())
        btnRow.addView(clearPinBtn, wrapLp().apply { leftMargin = dp(10) })
        c.addView(btnRow)
        return c
    }

    private fun buildUtilityCard(): LinearLayout {
        val c = card()
        cardTitle(c, "测试与说明")
        debugTv = text("", 12f, Palette.SECONDARY)
        c.addView(debugTv)
        c.addView(button("预览拦截效果（会回到桌面）") {
            startActivity(
                Intent(this, BlockActivity::class.java)
                    .putExtra(BlockActivity.EXTRA_REASON, BlockReason.PREVIEW.name)
            )
        }, rowLp())
        c.addView(
            text(
                "• 每天 0 点重置每日额度；夜间禁用时段内不计时，直接拦截。\n" +
                    "• 受控应用在前台且屏幕点亮解锁时才计时，锁屏自动暂停。\n" +
                    "• 离开受控应用超过宽限时间后，单次连续计时清零。\n" +
                    "• 达到单次上限会强制休息；每日额度用完后当天不可再使用受控应用。\n" +
                    "• 到点后系统会把全屏拦截页切到前台，视频应用随之进入后台并暂停；再次打开会立刻再被拦截。\n" +
                    "• 本应用完全离线，不申请网络权限，不收集或上传任何数据。",
                13f,
                Palette.SECONDARY
            ).apply { setPadding(0, dp(10), 0, 0) }
        )
        return c
    }

    private fun loadInstalledApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (t: Throwable) {
            emptyList<ResolveInfo>()
        }
        for (ri in resolved) {
            val pkg = ri.activityInfo.packageName
            if (appEntries.containsKey(pkg)) continue
            val label = try {
                ri.loadLabel(pm).toString()
            } catch (t: Throwable) {
                pkg
            }
            val icon = try {
                ri.loadIcon(pm)
            } catch (t: Throwable) {
                null
            }
            appEntries[pkg] = AppEntry(pkg, label, icon)
        }
    }

    private fun populateCommonApps(box: LinearLayout) {
        val controlled = store.controlledPackages().toMutableSet()
        for (pkg in Store.COMMON_VIDEO_PACKAGES) {
            val entry = appEntries[pkg] ?: continue
            box.addView(buildAppRow(entry, controlled))
        }
    }

    private fun buildAppRow(entry: AppEntry, controlled: MutableSet<String>): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(10), 0, 0)
        if (entry.icon != null) {
            val iv = ImageView(this)
            iv.setImageDrawable(entry.icon)
            val lp = LinearLayout.LayoutParams(dp(36), dp(36))
            lp.rightMargin = dp(12)
            row.addView(iv, lp)
        }
        row.addView(
            text(entry.label, 15f, Palette.TEXT),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val sw = Switch(this)
        sw.isChecked = controlled.contains(entry.pkg)
        sw.setOnCheckedChangeListener { _, checked ->
            if (!canEdit()) {
                sw.isChecked = !checked
                return@setOnCheckedChangeListener
            }
            val set = store.controlledPackages().toMutableSet()
            if (checked) set.add(entry.pkg) else set.remove(entry.pkg)
            store.setControlledPackages(set)
        }
        appSwitches.add(sw)
        row.addView(sw)
        return row
    }

    // ---------- 权限与状态 ----------

    private fun refreshPermissions() {
        val usageOk = hasUsageAccess(this)
        usageStatusTv.text = "使用情况访问：" + if (usageOk) "已授权 ✓" else "未授权 ✗"
        usageStatusTv.setTextColor(if (usageOk) Palette.SUCCESS else Palette.DANGER)

        val overlayOk = canDrawOverlays(this)
        overlayStatusTv.text = "显示在其他应用上层：" + if (overlayOk) "已授权 ✓" else "未授权 ✗"
        overlayStatusTv.setTextColor(if (overlayOk) Palette.SUCCESS else Palette.DANGER)

        val notifOk = areNotificationsEnabled(this)
        notifStatusTv.text = "通知权限：" + if (notifOk) "已允许 ✓" else "未允许 ✗"
        notifStatusTv.setTextColor(if (notifOk) Palette.SUCCESS else Palette.WARN)

        val batteryOk = isIgnoringBatteryOptimizations(this)
        batteryStatusTv.text = "电池优化白名单：" + if (batteryOk) "已加入 ✓" else "未加入 ✗"
        batteryStatusTv.setTextColor(if (batteryOk) Palette.SUCCESS else Palette.WARN)

        val svcOk = GuardService.liveRunning
        serviceStatusTv.text = "守护服务：" + if (svcOk) "运行中 ✓" else "未运行 ✗"
        serviceStatusTv.setTextColor(if (svcOk) Palette.SUCCESS else Palette.WARN)
    }

    private fun refreshStatus() {
        val now = System.currentTimeMillis()
        val live = GuardService.liveRunning
        val rt = store.loadRuntime(now)
        val usedMs = if (live && GuardService.liveUsedMs >= 0) {
            GuardService.liveUsedMs
        } else {
            rt.usedSec * 1000L
        }
        val sessionMs = if (live && GuardService.liveSessionMs >= 0) {
            GuardService.liveSessionMs
        } else {
            rt.sessionSec * 1000L
        }
        val restUntil = if (live) GuardService.liveRestUntil else rt.restUntil
        val dailyMs = store.dailyLimitMin * 60_000L
        val sessionLimitMs = store.sessionLimitMin * 60_000L

        statusUsedTv.text = "今日已用  ${fmt(usedMs)} / ${fmt(dailyMs)}"
        statusLeftTv.text = "今日剩余  ${fmt((dailyMs - usedMs).coerceAtLeast(0L))}"
        statusSessionTv.text = "本次连续观看  ${fmt(sessionMs)} / ${fmt(sessionLimitMs)}"

        val parts = ArrayList<String>()
        if (live) {
            val pkg = GuardService.liveFgPkg
            val label = when {
                pkg == null -> "桌面或其他应用"
                pkg.contains("launcher", ignoreCase = true) -> "桌面"
                pkg == packageName -> "视频守卫"
                pkg == Store.WECHAT_PKG && GuardService.liveFinder -> "微信视频号"
                pkg == Store.WECHAT_PKG -> "微信"
                else -> appEntries[pkg]?.label ?: pkg
            }
            parts.add("当前：$label")
        } else {
            parts.add("守护服务未运行")
        }
        if (store.isNightNow(now)) {
            parts.add("夜间禁用中（${Store.formatMinuteOfDay(store.nightEndMinOfDay)} 解禁）")
        } else if (restUntil > now) {
            parts.add("强制休息中 " + fmt(restUntil - now))
        } else if (usedMs >= dailyMs) {
            parts.add("今日额度已用完")
        }
        statusStateTv.text = parts.joinToString(" ｜ ")

        debugTv.text = if (live) {
            val pkg = GuardService.liveFgPkg ?: "-"
            "服务运行中 ｜ 前台包名：$pkg ｜ 视频号识别：${if (GuardService.liveFinder) "是" else "否"}"
        } else {
            "守护服务未运行"
        }
    }

    private fun fmt(ms: Long): String {
        val totalSec = ms.coerceAtLeast(0L) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    // ---------- 权限跳转 ----------

    private fun openUsageSettings() {
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (t: Throwable) {
            toast("无法打开使用情况访问设置：${t.message}")
        }
    }

    private fun openOverlaySettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (t: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (t2: Throwable) {
                toast("无法打开“显示在其他应用上层”设置：${t2.message}")
            }
        }
    }

    private fun openAppDetails() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (t: Throwable) {
            toast("无法打开应用信息：${t.message}")
        }
    }

    private fun startGuardService() {
        if (!hasUsageAccess(this)) {
            toast("请先授权“使用情况访问”")
            return
        }
        if (!canDrawOverlays(this)) {
            toast("请先授权“显示在其他应用上层”")
            return
        }
        GuardService.start(this)
        toast("守护服务已启动")
        handler.postDelayed({
            refreshPermissions()
            refreshStatus()
        }, 700)
    }

    private fun requestNotificationPermission() {
        if (areNotificationsEnabled(this)) {
            toast("通知权限已允许")
            return
        }
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATION)
        } else {
            try {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            } catch (t: Throwable) {
                toast("无法打开通知设置")
            }
        }
    }

    private fun requestIgnoreBatteryOptimization() {
        if (isIgnoringBatteryOptimizations(this)) {
            toast("已在电池优化白名单中")
            return
        }
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (t: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (t2: Throwable) {
                toast("无法打开电池优化设置")
            }
        }
    }

    // ---------- 设置 ----------

    private fun canEdit(): Boolean {
        if (store.hasPin && !unlocked) {
            toast("请先输入 PIN 解锁设置")
            return false
        }
        return true
    }

    private fun showTimePicker(isStart: Boolean) {
        if (!canEdit()) return
        val cur = if (isStart) nightStartMin else nightEndMin
        TimePickerDialog(this, { _, h, m ->
            if (isStart) {
                nightStartMin = h * 60 + m
                nightStartTv.text = "开始  " + Store.formatMinuteOfDay(nightStartMin)
            } else {
                nightEndMin = h * 60 + m
                nightEndTv.text = "结束  " + Store.formatMinuteOfDay(nightEndMin)
            }
        }, cur / 60, cur % 60, true).show()
    }

    private fun saveSettings() {
        if (!canEdit()) return
        val daily = dailyEdit.text.toString().trim().toIntOrNull()
        val session = sessionEdit.text.toString().trim().toIntOrNull()
        val grace = graceEdit.text.toString().trim().toIntOrNull()
        val rest = restEdit.text.toString().trim().toIntOrNull()
        if (daily == null || daily !in 1..1440) {
            toast("每日总额度请输入 1~1440 的整数分钟")
            return
        }
        if (session == null || session !in 1..1440) {
            toast("单次上限请输入 1~1440 的整数分钟")
            return
        }
        if (grace == null || grace !in 5..600) {
            toast("离开宽限请输入 5~600 的整数秒")
            return
        }
        if (rest == null || rest !in 1..240) {
            toast("强制休息请输入 1~240 的整数分钟")
            return
        }
        if (nightStartMin == nightEndMin) {
            toast("夜间禁用时段的开始和结束时间不能相同")
            return
        }
        store.dailyLimitMin = daily
        store.sessionLimitMin = session
        store.graceSec = grace
        store.restMin = rest
        store.nightEnabled = nightSwitch.isChecked
        store.nightStartMinOfDay = nightStartMin
        store.nightEndMinOfDay = nightEndMin
        toast("设置已保存")
    }

    private fun showMoreAppsDialog() {
        if (!canEdit()) return
        val excluded = Store.COMMON_VIDEO_PACKAGES.toSet() + Store.WECHAT_PKG + packageName
        val others = appEntries.values
            .filter { it.pkg !in excluded }
            .sortedBy { it.label }
        if (others.isEmpty()) {
            toast("没有更多可添加的应用")
            return
        }
        val current = store.controlledPackages()
        val labels = Array<CharSequence>(others.size) { others[it].label }
        val checked = BooleanArray(others.size) { current.contains(others[it].pkg) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("选择更多受控应用")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val set = store.controlledPackages().toMutableSet()
                for (i in others.indices) {
                    if (checked[i]) set.add(others[i].pkg) else set.remove(others[i].pkg)
                }
                store.setControlledPackages(set)
                dialog.dismiss()
                toast("已更新受控应用")
            }
        }
        dialog.show()
    }

    // ---------- PIN ----------

    private fun refreshLockState() {
        val hasPin = store.hasPin
        if (!hasPin) unlocked = false
        val editable = !hasPin || unlocked

        dailyEdit.isEnabled = editable
        sessionEdit.isEnabled = editable
        graceEdit.isEnabled = editable
        restEdit.isEnabled = editable
        nightSwitch.isEnabled = editable
        nightStartTv.isEnabled = editable
        nightEndTv.isEnabled = editable
        saveSettingsBtn.isEnabled = editable
        moreAppsBtn.isEnabled = editable
        for (sw in appSwitches) sw.isEnabled = editable

        pinRow.visibility = if (hasPin && !unlocked) View.VISIBLE else View.GONE
        setPinBtn.visibility = if (!hasPin || unlocked) View.VISIBLE else View.GONE
        setPinBtn.text = if (hasPin) "修改 PIN" else "设置 PIN"
        clearPinBtn.visibility = if (hasPin && unlocked) View.VISIBLE else View.GONE
        pinStatusTv.text = when {
            !hasPin -> "当前未设置 PIN，可直接修改设置。"
            unlocked -> "已解锁：本次可以修改设置，离开本页面后会自动重新锁定。"
            else -> "设置已锁定：请输入 PIN 解锁后才能修改额度、时段或受控应用。"
        }
        pinStatusTv.setTextColor(if (hasPin && !unlocked) Palette.WARN else Palette.SECONDARY)

        val alpha = if (editable) 1f else 0.45f
        saveSettingsBtn.alpha = alpha
        moreAppsBtn.alpha = alpha
    }

    private fun tryUnlock() {
        val pin = pinEdit.text.toString().trim()
        if (pin.isEmpty()) {
            toast("请输入 PIN")
            return
        }
        if (store.verifyPin(pin)) {
            unlocked = true
            pinEdit.setText("")
            toast("已解锁，可以修改设置了")
            refreshLockState()
        } else {
            toast("PIN 不正确")
        }
    }

    private fun showSetPinDialog() {
        if (!canEdit()) return
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "4~12 位数字 PIN"
            textSize = 18f
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(
                input,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("设置 PIN")
            .setMessage("PIN 只保存加盐哈希，不会有明文。请把 PIN 记在电脑上或交给信任的人。")
            .setView(container)
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = input.text.toString().trim()
                if (pin.length !in 4..12 || pin.any { !it.isDigit() }) {
                    toast("请输入 4~12 位数字 PIN")
                    return@setOnClickListener
                }
                store.setPin(pin)
                unlocked = false
                dlg.dismiss()
                refreshLockState()
                toast("PIN 已设置，请记住它")
            }
        }
        dlg.show()
    }

    private fun confirmClearPin() {
        if (!canEdit()) return
        AlertDialog.Builder(this)
            .setTitle("取消 PIN")
            .setMessage("取消后任何人都可以直接修改设置。确定取消 PIN 吗？")
            .setPositiveButton("确定取消") { _, _ ->
                store.clearPin()
                unlocked = false
                refreshLockState()
                toast("已取消 PIN")
            }
            .setNegativeButton("再想想", null)
            .show()
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val REQ_NOTIFICATION = 100
    }
}
