package com.hualala.linyu.ui

import com.hualala.linyu.api.BackendAnnouncement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendOverlaysTest {
    private fun ann(
        id: String,
        title: String,
        content: String,
        isPopup: Boolean = true,
        acked: Boolean = false,
    ) = BackendAnnouncement(
        id = id,
        title = title,
        content = content,
        type = "important",
        isPopup = isPopup,
        allowDismiss = true,
        linkUrl = null,
        acked = acked,
    )

    @Test
    fun legacyV460InstallPromptIsNeverStandalonePopup() {
        val installTip = ann(
            id = "cmxq151q9006nnw01r42naufy",
            title = "v4.6.0 安装提示",
            content = "若在软件内点击「立即安装」无反应，请点击下方按钮前往官网下载最新版本覆盖安装。",
        )
        assertFalse(shouldShowPopupAnnouncement(installTip, versionCode = 460))
        assertFalse(shouldShowPopupAnnouncement(installTip, versionCode = 472))
    }

    @Test
    fun legacyV460UpdateNoticeSuppressedAbove460ButFutureNoticeAllowed() {
        val v460Notice = ann(
            id = "cmxq0tefb006gnw01y1n23e3d",
            title = "v4.6.0 强制更新说明",
            content = "1. 修复昆工统一认证输入法光标异常及登录键盘遮挡",
        )
        val futureNotice = ann(
            id = "future_ann_480",
            title = "v4.8.0 重要公告",
            content = "寒假服务维护通知",
        )
        assertTrue(shouldShowPopupAnnouncement(v460Notice, versionCode = 460))
        assertFalse(shouldShowPopupAnnouncement(v460Notice, versionCode = 472))
        assertTrue(shouldShowPopupAnnouncement(futureNotice, versionCode = 472))
    }

    @Test
    fun updateDialogNotesMergesInstallTipOnlyUpTo460WithoutDuplication() {
        val mergedAt460 = formatUpdateDialogNotes("修复若干已知问题", currentVersionCode = 460)
        assertTrue(mergedAt460.contains("修复若干已知问题"))
        assertTrue(mergedAt460.contains(LEGACY_V460_INSTALL_TIP))

        val alreadyHasTip = "1. 优化体验\n※ 若旧版内点立即安装无反应，请前往官网 https://your-solu-backend.example.com 下载覆盖安装"
        assertEquals(alreadyHasTip, formatUpdateDialogNotes(alreadyHasTip, currentVersionCode = 460))

        assertEquals("优化课程提醒", formatUpdateDialogNotes("优化课程提醒", currentVersionCode = 472))
    }
}
