package com.hualala.linyu.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.api.BackendAnnouncement
import com.hualala.linyu.api.BackendUpdateResult
import com.hualala.linyu.api.SoluBackendApi
import com.hualala.linyu.utils.ApkDownloadState
import com.hualala.linyu.utils.ApkInstallResult
import com.hualala.linyu.utils.ApkUpdater
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

internal const val LEGACY_V460_VERSION_CODE = 460
internal const val LEGACY_V460_INSTALL_TIP =
    "若在软件内点击「立即安装」无反应，请前往官网（https://your-solu-backend.example.com）下载最新版本覆盖安装。"

internal fun isLegacyV460InstallPrompt(ann: BackendAnnouncement): Boolean {
    val title = ann.title.trim()
    val content = ann.content.trim()
    return ann.id == "cmxq151q9006nnw01r42naufy" ||
        (title.contains("4.6.0") && title.contains("安装提示")) ||
        (content.contains("点击「立即安装」无反应") && content.contains("官网下载最新版本覆盖安装"))
}

internal fun isLegacyV460UpdateNotice(ann: BackendAnnouncement): Boolean {
    val title = ann.title.trim()
    return isLegacyV460InstallPrompt(ann) ||
        ann.id == "cmxq0tefb006gnw01y1n23e3d" ||
        (title.contains("4.6.0") && (title.contains("更新说明") || title.contains("强制更新")))
}

internal fun shouldShowPopupAnnouncement(ann: BackendAnnouncement, versionCode: Int): Boolean {
    if (!ann.isPopup || ann.acked) return false
    // The v4.6.0 install tip is merged into the update dialog, never a standalone popup.
    if (isLegacyV460InstallPrompt(ann)) return false
    if (versionCode > LEGACY_V460_VERSION_CODE && isLegacyV460UpdateNotice(ann)) return false
    return true
}

internal fun formatUpdateDialogNotes(releaseNotes: String, currentVersionCode: Int): String {
    val base = releaseNotes.trim()
    if (currentVersionCode > LEGACY_V460_VERSION_CODE) return base
    if (base.contains("立即安装") && base.contains("官网")) return base
    return if (base.isEmpty()) LEGACY_V460_INSTALL_TIP else "$base\n\n$LEGACY_V460_INSTALL_TIP"
}

@Composable
fun BackendStartupOverlay(
    context: Context,
    projectId: String?,
    userId: String?,
) {
    val scope = rememberCoroutineScope()
    var updatePrompt by remember { mutableStateOf<BackendUpdateResult?>(null) }
    var activeAnnouncement by remember { mutableStateOf<BackendAnnouncement?>(null) }

    LaunchedEffect(Unit) {
        val appCtx = context.applicationContext
        launch { SoluBackendApi.syncTelemetry(appCtx, isLaunch = true) }
        val updateJob = async { SoluBackendApi.checkUpdate() }
        val annJob = async { SoluBackendApi.fetchAnnouncements(appCtx, projectId) }

        val upd = updateJob.await()
        if (upd?.hasUpdate == true && upd.latestVersion != null) {
            updatePrompt = upd
        }

        val anns = annJob.await()
        val firstUnread = anns.firstOrNull {
            shouldShowPopupAnnouncement(it, com.hualala.linyu.BuildConfig.VERSION_CODE)
        }
        if (firstUnread != null) {
            activeAnnouncement = firstUnread
        }
    }

    val upd = updatePrompt
    val release = upd?.latestVersion
    if (upd != null && release != null) {
        val dlState = ApkUpdater.state
        var installError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = {
                if (!upd.forceUpdate) updatePrompt = null
            },
            title = {
                Text("发现新版本 v${release.versionName}", fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    val displayNotes = formatUpdateDialogNotes(
                        release.releaseNotes,
                        com.hualala.linyu.BuildConfig.VERSION_CODE
                    )
                    if (displayNotes.isNotBlank()) {
                        Text(displayNotes, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (com.hualala.linyu.BuildConfig.VERSION_CODE <= LEGACY_V460_VERSION_CODE) {
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SoluBackendApi.BASE_URL)))
                            }
                        }) {
                            Text("前往官网下载覆盖安装")
                        }
                    }
                    when (dlState) {
                        is ApkDownloadState.Running -> Text("正在下载：${dlState.percent}%")
                        is ApkDownloadState.Done -> Text(installError ?: "下载完成，点击立即安装")
                        is ApkDownloadState.Failed -> Text("下载失败：${dlState.message}")
                        else -> Unit
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    installError = null
                    if (dlState is ApkDownloadState.Done) {
                        when (val res = ApkUpdater.installApk(context, dlState.file)) {
                            ApkInstallResult.Installing -> Unit
                            ApkInstallResult.NeedPermission ->
                                Toast.makeText(context, "请先允许「安装未知应用」权限后重试", Toast.LENGTH_LONG).show()
                            is ApkInstallResult.Error -> {
                                installError = res.message
                                Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    } else if (dlState !is ApkDownloadState.Running) {
                        ApkUpdater.start(
                            context = context,
                            url = release.downloadUrl,
                            fileName = "solu-${release.versionName}.apk",
                            expectedSize = release.apkSize,
                            releaseTag = null,
                            expectedSha256 = release.apkSha256,
                        )
                    }
                }) {
                    Text(
                        when (dlState) {
                            is ApkDownloadState.Running -> "下载中 ${dlState.percent}%"
                            is ApkDownloadState.Done -> "立即安装"
                            else -> "立即更新"
                        }
                    )
                }
            },
            dismissButton = if (!upd.forceUpdate) {
                {
                    TextButton(onClick = { updatePrompt = null }) {
                        Text("稍后再说")
                    }
                }
            } else null,
        )
    } else {
        val ann = activeAnnouncement
        if (ann != null) {
            AlertDialog(
                onDismissRequest = {
                    if (ann.allowDismiss) {
                        activeAnnouncement = null
                    }
                },
                title = {
                    Text(ann.title, fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(ann.content, fontSize = 14.sp)
                },
                confirmButton = {
                    Button(onClick = {
                        scope.launch {
                            SoluBackendApi.ackAnnouncement(context.applicationContext, ann.id, userId)
                        }
                        if (!ann.linkUrl.isNullOrBlank()) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ann.linkUrl)))
                            }
                        }
                        activeAnnouncement = null
                    }) {
                        Text(if (!ann.linkUrl.isNullOrBlank()) "查看详情" else "我知道了")
                    }
                },
                dismissButton = if (ann.allowDismiss) {
                    {
                        TextButton(onClick = {
                            scope.launch {
                                SoluBackendApi.ackAnnouncement(context.applicationContext, ann.id, userId)
                            }
                            activeAnnouncement = null
                        }) {
                            Text("不再提示")
                        }
                    }
                } else null,
            )
        }
    }
}
