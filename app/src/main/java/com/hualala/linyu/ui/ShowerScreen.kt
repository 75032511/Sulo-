package com.hualala.linyu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.LocalCumulusEnabled
import com.hualala.linyu.ui.theme.Wishdrift
import com.hualala.linyu.utils.PrefsHelper

@Composable
fun ShowerScreen(
    emoji: String,
    statusText: String,
    location: String,
    remaining: String,
    elapsedSec: Int,
    isUsing: Boolean,
    autoDisConSec: Int = 0,
    isStopping: Boolean = false,
    closeUnconfirmed: Boolean = false,
    onStopClick: () -> Unit,
    onMinimizeClick: () -> Unit = {}
) {
    val keepScreenOnInstalled = com.hualala.linyu.data.InstalledPlugins.KEEP_SCREEN_ON in installedPluginIds()
    val keepScreenOn = keepScreenOnInstalled && PrefsHelper.keepScreenOnDuringUse
    KeepScreenOnDuringUse(isUsing && keepScreenOn)
    BackHandler(onBack = onMinimizeClick)
    val timeText = "%02d:%02d".format(java.util.Locale.ROOT, elapsedSec / 60, elapsedSec % 60)
    val cumulus = LocalCumulusEnabled.current
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = if (cumulus) Wishdrift.Margin else 15.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMinimizeClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回（不结束用水）",
                    tint = AppColors.TextPrimary)
            }
            Text("用水详情", style = Wishdrift.Section, color = AppColors.TextPrimary)
        }
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(Wishdrift.CardGap)) {
            WarmHero(if (isUsing) "正在用水" else statusText, location.substringAfter("大学").trim().ifEmpty { location }, SuliService.SHOWER, height = 160)
            WarmWaveCard {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("已用时间", color = AppColors.TextSecondary, fontSize = 14.sp)
                    if (cumulus) Text(timeText, color = AppColors.TextPrimary, style = Wishdrift.Wordmark.copy(fontFeatureSettings = "tnum"))
                    else Text(timeText, color = AppColors.TextPrimary, fontSize = 51.sp, lineHeight = 59.sp,
                        fontWeight = FontWeight.ExtraBold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                    if (isUsing) Text("$emoji  $statusText", color = AppColors.Accent, fontSize = 14.sp)
                }
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = AppColors.ActiveBg) {
                    Column(Modifier.padding(horizontal = 15.dp, vertical = 12.dp)) {
                        Text("已预扣 ¥$remaining", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                        Text("费用以实际结算为准", color = AppColors.TextSecondary, fontSize = 12.sp)
                    }
                }
                if (keepScreenOnInstalled) {
                    Surface(shape = RoundedCornerShape(12.dp), color = AppColors.ActiveBg) {
                        Text(
                            if (keepScreenOn) "屏幕常亮：已开启" else "屏幕常亮：已关闭",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            fontSize = 12.sp,
                            color = AppColors.TextSecondary
                        )
                    }
                }
                if (autoDisConSec > 0) {
                    val dMin = autoDisConSec / 60
                    val dSec = autoDisConSec % 60
                    val countdown = if (dMin > 0) "${dMin}分${dSec}秒" else "${dSec}秒"
                    Text("闲置约 $countdown 后自动关闭", fontSize = 13.sp, color = AppColors.Warning)
                }
                if (closeUnconfirmed) {
                    Surface(shape = RoundedCornerShape(14.dp), color = AppColors.ActiveBg) {
                        Column(Modifier.padding(14.dp)) {
                            Text("关水未确认", color = AppColors.TextPrimary, fontWeight = FontWeight.Bold)
                            Text("设备可能仍在出水，请确认现场状态。", color = AppColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                WarmAction(when {
                    isStopping -> "正在关闭…"
                    closeUnconfirmed -> "重试关水"
                    else -> "结束用水"
                }, onClick = onStopClick, enabled = !isStopping, stop = true)
                if (location.isNotBlank()) {
                    Text("设备 · ${location.takeLast(6)}", Modifier.align(Alignment.CenterHorizontally),
                        fontSize = 11.sp, color = AppColors.TextSecondary)
                }
            }
        }
    }
}

/** 使用页退出组合或进入后台时释放；不唤醒屏幕，也不干预电源键锁屏。 */
@Composable
internal fun KeepScreenOnDuringUse(enabled: Boolean) {
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle, enabled) {
        val previous = view.keepScreenOn
        fun update() {
            view.keepScreenOn = enabled && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            view.keepScreenOn = previous
        }
    }
}
