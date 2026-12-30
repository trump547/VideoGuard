package com.videoguard.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * 到点后会被守护服务从后台拉起的全屏拦截页。
 * 它成为前台 Activity 后，视频应用会被系统切到后台并暂停播放。
 */
class BlockActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showReason(reasonFrom(intent))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showReason(reasonFrom(intent))
    }

    private fun showReason(reason: BlockReason) {
        setContentView(
            BlockViewFactory.build(this, reason, Store(this)) { goHome() }
        )
    }

    private fun reasonFrom(intent: Intent?): BlockReason {
        val name = intent?.getStringExtra(EXTRA_REASON)
        return try {
            BlockReason.valueOf(name ?: "")
        } catch (t: Throwable) {
            BlockReason.DAILY
        }
    }

    override fun onResume() {
        super.onResume()
        GuardService.instance?.onBlockUiShown()
    }

    override fun onPause() {
        super.onPause()
        if (!isFinishing) finish()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        goHome()
    }

    private fun goHome() {
        try {
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            // 忽略；用户还可以按主页键
        }
        finish()
    }

    companion object {
        const val EXTRA_REASON = "reason"
    }
}
