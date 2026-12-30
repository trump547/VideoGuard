package com.videoguard.app

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 所有配置和运行数据的本地存储。纯 SharedPreferences，不联网、不上传。
 */
class Store(context: Context) {
    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("guard_prefs", Context.MODE_PRIVATE)

    init {
        if (!prefs.contains(KEY_CONTROLLED)) {
            prefs.edit().putStringSet(KEY_CONTROLLED, DEFAULT_CONTROLLED.toSet()).apply()
        }
    }

    var dailyLimitMin: Int
        get() = prefs.getInt(KEY_DAILY_LIMIT, 60).coerceIn(1, 1440)
        set(value) {
            prefs.edit().putInt(KEY_DAILY_LIMIT, value.coerceIn(1, 1440)).apply()
        }

    var sessionLimitMin: Int
        get() = prefs.getInt(KEY_SESSION_LIMIT, 20).coerceIn(1, 1440)
        set(value) {
            prefs.edit().putInt(KEY_SESSION_LIMIT, value.coerceIn(1, 1440)).apply()
        }

    var graceSec: Int
        get() = prefs.getInt(KEY_GRACE_SEC, 30).coerceIn(5, 600)
        set(value) {
            prefs.edit().putInt(KEY_GRACE_SEC, value.coerceIn(5, 600)).apply()
        }

    var restMin: Int
        get() = prefs.getInt(KEY_REST_MIN, 5).coerceIn(1, 240)
        set(value) {
            prefs.edit().putInt(KEY_REST_MIN, value.coerceIn(1, 240)).apply()
        }

    var nightEnabled: Boolean
        get() = prefs.getBoolean(KEY_NIGHT_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NIGHT_ENABLED, value).apply()
        }

    var nightStartMinOfDay: Int
        get() = prefs.getInt(KEY_NIGHT_START, 60).coerceIn(0, 1439)
        set(value) {
            prefs.edit().putInt(KEY_NIGHT_START, value.coerceIn(0, 1439)).apply()
        }

    var nightEndMinOfDay: Int
        get() = prefs.getInt(KEY_NIGHT_END, 360).coerceIn(0, 1439)
        set(value) {
            prefs.edit().putInt(KEY_NIGHT_END, value.coerceIn(0, 1439)).apply()
        }

    var wechatFinderEnabled: Boolean
        get() = prefs.getBoolean(KEY_WECHAT_FINDER, true)
        set(value) {
            prefs.edit().putBoolean(KEY_WECHAT_FINDER, value).apply()
        }

    fun controlledPackages(): Set<String> =
        (prefs.getStringSet(KEY_CONTROLLED, DEFAULT_CONTROLLED) ?: DEFAULT_CONTROLLED).toSet()

    fun setControlledPackages(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_CONTROLLED, packages.toSet()).apply()
    }

    data class RuntimeState(
        val day: String,
        val usedSec: Long,
        val sessionSec: Long,
        val restUntil: Long
    )

    /**
     * 读取当日运行数据；若跨过自然日（0 点），重置当日用量。
     */
    fun loadRuntime(now: Long = System.currentTimeMillis()): RuntimeState {
        val today = todayKey(now)
        if (prefs.getString(KEY_USED_DATE, "") != today) {
            persistRuntime(0, 0, 0, today)
            return RuntimeState(today, 0, 0, 0)
        }
        return RuntimeState(
            today,
            prefs.getLong(KEY_USED_SEC, 0),
            prefs.getLong(KEY_SESSION_SEC, 0),
            prefs.getLong(KEY_REST_UNTIL, 0)
        )
    }

    fun persistRuntime(usedSec: Long, sessionSec: Long, restUntil: Long, day: String) {
        prefs.edit()
            .putLong(KEY_USED_SEC, usedSec)
            .putLong(KEY_SESSION_SEC, sessionSec)
            .putLong(KEY_REST_UNTIL, restUntil)
            .putString(KEY_USED_DATE, day)
            .apply()
    }

    fun isNightNow(now: Long = System.currentTimeMillis()): Boolean {
        if (!nightEnabled) return false
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val start = nightStartMinOfDay
        val end = nightEndMinOfDay
        if (start == end) return false
        return if (start < end) {
            minute in start until end
        } else {
            minute >= start || minute < end
        }
    }

    val hasPin: Boolean
        get() = !prefs.getString(KEY_PIN_HASH, "").isNullOrEmpty()

    fun verifyPin(pin: String): Boolean {
        val salt = prefs.getString(KEY_PIN_SALT, "") ?: return false
        val hash = prefs.getString(KEY_PIN_HASH, "") ?: return false
        return hash == hashPin(pin, salt)
    }

    fun setPin(pin: String) {
        val salt = newSalt()
        prefs.edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hashPin(pin, salt))
            .apply()
    }

    fun clearPin() {
        prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).apply()
    }

    private fun hashPin(pin: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest((salt + ":" + pin).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { ((it.toInt() and 0xFF) or 0x100).toString(16).substring(1) }
    }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { ((it.toInt() and 0xFF) or 0x100).toString(16).substring(1) }
    }

    companion object {
        /** 微信包名——微信只对“视频号”页面做识别，不整体受控 */
        const val WECHAT_PKG = "com.tencent.mm"

        /** 常用主流视频应用（按用户要求：所有受控 App 共享每日额度） */
        val COMMON_VIDEO_PACKAGES: List<String> = listOf(
            "com.ss.android.ugc.aweme",          // 抖音
            "com.ss.android.ugc.aweme.lite",     // 抖音极速版
            "com.ss.android.ugc.live",           // 抖音火山版
            "com.smile.gifmaker",                // 快手
            "com.kuaishou.nebula",               // 快手极速版
            "tv.danmaku.bili",                   // 哔哩哔哩
            "com.tencent.qqlive",                // 腾讯视频
            "com.qiyi.video",                    // 爱奇艺
            "com.youku.phone",                   // 优酷
            "com.hunantv.imgo.activity",         // 芒果TV
            "com.xingin.xhs",                    // 小红书
            "com.sina.weibo",                    // 微博
            "com.ss.android.article.video",      // 西瓜视频
            "com.baidu.haokan",                  // 好看视频
            "com.tencent.weishi",                // 微视
            "com.google.android.youtube",        // YouTube
            "com.zhiliaoapp.musically",          // TikTok
            "com.ss.android.ugc.trill"           // TikTok（部分区域）
        )

        val DEFAULT_CONTROLLED: Set<String> = COMMON_VIDEO_PACKAGES.toSet()

        fun todayKey(now: Long = System.currentTimeMillis()): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

        fun formatMinuteOfDay(m: Int): String =
            String.format(Locale.US, "%02d:%02d", (m / 60) % 24, m % 60)

        private const val KEY_CONTROLLED = "controlled_packages"
        private const val KEY_DAILY_LIMIT = "daily_limit_min"
        private const val KEY_SESSION_LIMIT = "session_limit_min"
        private const val KEY_GRACE_SEC = "grace_sec"
        private const val KEY_REST_MIN = "rest_min"
        private const val KEY_NIGHT_ENABLED = "night_enabled"
        private const val KEY_NIGHT_START = "night_start_min"
        private const val KEY_NIGHT_END = "night_end_min"
        private const val KEY_WECHAT_FINDER = "wechat_finder_enabled"
        private const val KEY_USED_SEC = "used_sec"
        private const val KEY_SESSION_SEC = "session_sec"
        private const val KEY_REST_UNTIL = "rest_until"
        private const val KEY_USED_DATE = "used_date"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
    }
}
