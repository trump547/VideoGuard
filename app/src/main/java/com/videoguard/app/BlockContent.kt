package com.videoguard.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

enum class BlockReason { NIGHT, DAILY, SESSION, PREVIEW }

/**
 * 全屏拦截页的界面（BlockActivity 与悬浮窗兜底共用同一套文案和样式）。
 */
object BlockViewFactory {
    fun build(context: Context, reason: BlockReason, store: Store, onHome: () -> Unit): View {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = FrameLayout(context)
        root.setBackgroundColor(Color.parseColor("#FF1B1F2E"))
        root.isClickable = true
        root.setOnClickListener { }

        val box = LinearLayout(context)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(8), dp(8), dp(8), dp(8))

        val badge = TextView(context).apply {
            text = "VIDEO GUARD"
            setTextColor(Color.parseColor("#7FB0FF"))
            textSize = 13f
            letterSpacing = 0.2f
            gravity = Gravity.CENTER
        }
        box.addView(badge)

        val title = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(12))
        }
        val body = TextView(context).apply {
            setTextColor(Color.parseColor("#C7D2E5"))
            textSize = 16f
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.35f)
        }

        when (reason) {
            BlockReason.NIGHT -> {
                title.text = "现在是禁看时段"
                body.text = "夜间 ${Store.formatMinuteOfDay(store.nightStartMinOfDay)} – ${Store.formatMinuteOfDay(store.nightEndMinOfDay)} 禁止观看视频。\n${Store.formatMinuteOfDay(store.nightEndMinOfDay)} 后恢复正常使用。"
            }
            BlockReason.DAILY -> {
                title.text = "今日视频额度已用完"
                body.text = "今天已累计观看 ${store.dailyLimitMin} 分钟。\n明天 0 点恢复额度，去做点别的事吧。"
            }
            BlockReason.SESSION -> {
                title.text = "休息一下"
                body.text = "本次连续观看已达 ${store.sessionLimitMin} 分钟。\n视频应用已切到后台，强制休息 ${store.restMin} 分钟后可再观看。"
            }
            BlockReason.PREVIEW -> {
                title.text = "拦截效果预览"
                body.text = "真正超限时，视频应用会被切到后台并暂停，\n然后显示这张全屏提醒。"
            }
        }
        box.addView(title)
        box.addView(body)

        val btn = Button(context).apply {
            text = "回到桌面"
            textSize = 16f
            setAllCaps(false)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3B82F6"))
                cornerRadius = 26f * density
            }
            setPadding(dp(28), dp(12), dp(28), dp(12))
            setOnClickListener { onHome() }
            val btnLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            btnLp.topMargin = dp(30)
            layoutParams = btnLp
        }
        box.addView(btn)

        val hint = TextView(context).apply {
            text = "视频守卫 · 自律给你自由"
            setTextColor(Color.parseColor("#7B8AA3"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
        }
        box.addView(hint)

        root.addView(
            box,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                leftMargin = dp(32)
                rightMargin = dp(32)
            }
        )
        return root
    }
}
