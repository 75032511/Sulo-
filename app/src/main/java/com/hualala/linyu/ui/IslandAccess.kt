package com.hualala.linyu.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.CumulusPalette
import com.hualala.linyu.ui.theme.Wishdrift

internal enum class IslandStep { REQUEST, NOTIFICATION_SETTINGS, LIVE_SETTINGS, READY }

internal fun islandStep(sdk: Int, enabled: Boolean, granted: Boolean, live: Boolean): IslandStep = when {
    sdk >= 33 && !granted -> IslandStep.REQUEST
    !enabled -> IslandStep.NOTIFICATION_SETTINGS
    sdk >= 36 && !live -> IslandStep.LIVE_SETTINGS
    else -> IslandStep.READY
}

internal fun showIslandIntro(seen: Boolean, home: Boolean, step: IslandStep) =
    !seen && home && step != IslandStep.READY

internal fun showIslandReenableAfterUpdate(
    seen: Boolean,
    home: Boolean,
    step: IslandStep,
    wasReady: Boolean,
    promptedVersion: Int,
    currentVersion: Int,
    lastTrackedVersion: Int = currentVersion,
) = seen && home && promptedVersion < currentVersion && (
    (wasReady && (step == IslandStep.LIVE_SETTINGS || step == IslandStep.NOTIFICATION_SETTINGS)) ||
        (lastTrackedVersion == 0 && step == IslandStep.LIVE_SETTINGS)
)

private fun Activity.islandAccess(): IslandStep {
    val nm = getSystemService(NotificationManager::class.java)
    val granted = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val live = Build.VERSION.SDK_INT < 36 || runCatching {
        nm?.canPostPromotedNotifications() == true
    }.getOrDefault(false)
    return islandStep(Build.VERSION.SDK_INT, nm?.areNotificationsEnabled() == true, granted, live)
}

private fun Activity.openIslandSettings(step: IslandStep) {
    if (step == IslandStep.READY) return
    val intents = mutableListOf<Intent>()
    if (step == IslandStep.LIVE_SETTINGS && Build.VERSION.SDK_INT >= 36) {
        intents += Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    }
    intents += Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    intents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    for (intent in intents) {
        if (runCatching { startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(this, "请在系统设置中打开Solu校园的通知与实时活动", Toast.LENGTH_LONG).show()
}

// One choice per app installation, shared across teaching profiles and upgrades.
// If a system update or APK overwrite revokes a previously granted Live/notification permission,
// offer a single-tap recovery prompt once per app version.
@Composable
internal fun IslandIntro(activity: Activity, normalHome: Boolean) {
    val prefs = remember(activity) {
        activity.getSharedPreferences("suli.onboarding", Context.MODE_PRIVATE)
    }
    val key = "islandIntroSeen"
    val readyKey = "islandWasReady"
    val promptVerKey = "islandPromptVersion"
    val lastVerKey = "islandLastVersion"
    val foreverKey = "islandPromptForeverClosed"
    var seen by remember { mutableStateOf(prefs.getBoolean(key, false)) }
    var foreverClosed by remember { mutableStateOf(prefs.getBoolean(foreverKey, false)) }
    var sessionDismissed by remember { mutableStateOf(false) }
    var wasReady by remember { mutableStateOf(prefs.getBoolean(readyKey, false)) }
    var promptedVersion by remember { mutableIntStateOf(prefs.getInt(promptVerKey, 0)) }
    val lastTrackedVersion = remember { prefs.getInt(lastVerKey, 0) }
    var step by remember(activity) { mutableStateOf(activity.islandAccess()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) step = activity.islandAccess()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(step) {
        if (step == IslandStep.READY && !wasReady) {
            wasReady = true
            prefs.edit().putBoolean(readyKey, true).apply()
        }
        if (prefs.getInt(lastVerKey, 0) != BuildConfig.VERSION_CODE) {
            prefs.edit().putInt(lastVerKey, BuildConfig.VERSION_CODE).apply()
        }
    }
    fun finishIntro(permanent: Boolean = false) {
        seen = true
        if (permanent) foreverClosed = true
        prefs.edit().apply {
            putBoolean(key, true)
            if (permanent) putBoolean(foreverKey, true)
        }.apply()
    }
    fun dismissUpdatePrompt(permanent: Boolean = false) {
        promptedVersion = BuildConfig.VERSION_CODE
        if (permanent) foreverClosed = true
        prefs.edit().apply {
            putInt(promptVerKey, promptedVersion)
            if (permanent) putBoolean(foreverKey, true)
        }.apply()
    }
    // Keep this launcher registered after the explanation closes, including across recreation.
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) {
            val next = activity.islandAccess()
            if (next == IslandStep.LIVE_SETTINGS || next == IslandStep.NOTIFICATION_SETTINGS) {
                activity.openIslandSettings(next)
            }
        }
    }
    if (foreverClosed || sessionDismissed) return
    if (showIslandReenableAfterUpdate(seen, normalHome, step, wasReady, promptedVersion, BuildConfig.VERSION_CODE, lastTrackedVersion)) {
        val isLive = step == IslandStep.LIVE_SETTINGS
        AlertDialog(
            onDismissRequest = { sessionDismissed = true },
            title = { Text(if (isLive) "开启灵动岛通知" else "开启系统通知") },
            text = {
                Text(
                    if (isLive) "更新后需重新在系统设置中开启「显示实时活动」，以显示用水、吹风和课表倒计时。"
                    else "更新后需重新允许通知，以显示用水、吹风和课表倒计时。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dismissUpdatePrompt(permanent = false)
                    activity.openIslandSettings(activity.islandAccess())
                }) { Text("我知道了") }
            },
            dismissButton = {
                TextButton(onClick = { dismissUpdatePrompt(permanent = true) }) { Text("永久关闭") }
            }
        )
        return
    }
    if (seen || !normalHome) return
    if (!showIslandIntro(seen, normalHome, step)) {
        LaunchedEffect(Unit) { finishIntro() }
        return
    }
    val modern = Build.VERSION.SDK_INT >= 36
    AlertDialog(
        onDismissRequest = { sessionDismissed = true },
        title = { Text(if (modern) "开启灵动岛通知" else "开启系统通知") },
        text = {
            Text(when {
                step == IslandStep.LIVE_SETTINGS ->
                    "请在系统设置中开启「显示实时活动」，即可在灵动岛查看用水、吹风和课表倒计时。"
                modern ->
                    "开启通知与「显示实时活动」后，可在灵动岛实时查看用水、吹风和课表倒计时。"
                else -> "开启通知后，可查看用水计时、吹风状态和课表提醒。"
            })
        },
        confirmButton = {
            TextButton(onClick = {
                sessionDismissed = true
                when (val current = activity.islandAccess()) {
                    IslandStep.REQUEST -> request.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> activity.openIslandSettings(current)
                }
            }) { Text("我知道了") }
        },
        dismissButton = {
            TextButton(onClick = { finishIntro(permanent = true) }) { Text("永久关闭") }
        }
    )
}

@Composable
internal fun IslandAccessSettings(activity: Activity) {
    var step by remember(activity) { mutableStateOf(activity.islandAccess()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) step = activity.islandAccess()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val modern = Build.VERSION.SDK_INT >= 36
    Text(when (step) {
        IslandStep.LIVE_SETTINGS -> "已允许通知，尚未开启灵动岛实时活动"
        IslandStep.READY -> if (modern) "已允许通知和灵动岛实时活动" else "已允许通知"
        else -> "尚未允许Solu校园发送通知"
    })
    TextButton(onClick = {
        val current = activity.islandAccess()
        activity.openIslandSettings(if (current == IslandStep.READY) IslandStep.NOTIFICATION_SETTINGS else current)
    }) {
        Text(when (step) {
            IslandStep.LIVE_SETTINGS -> "开启灵动岛实时活动"
            IslandStep.READY -> "系统通知设置"
            else -> "开启通知"
        })
    }
}

private fun openExactAlarmSettings(ctx: Context) {
    val intents = mutableListOf<Intent>()
    if (Build.VERSION.SDK_INT >= 31) {
        intents += Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", ctx.packageName, null))
        intents += Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
    }
    intents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    for (intent in intents) {
        if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(ctx, "请在系统设置的闹钟和提醒中允许 Solu校园", Toast.LENGTH_LONG).show()
}

private fun openBatteryOptimizationSettings(ctx: Context) {
    val intents = listOf(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", ctx.packageName, null)),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    )
    for (intent in intents) {
        if (ctx !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { ctx.startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(ctx, "请在系统设置的电池管理中允许 Solu校园 后台无限制运行", Toast.LENGTH_LONG).show()
}

@Composable internal fun AlarmAccessSettings(activity: Activity) {
    val lifecycle=LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(com.hualala.linyu.course.SchoolLive.canSchedule(activity)) }
    var batteryExempt by remember { mutableStateOf(com.hualala.linyu.course.SchoolLive.isIgnoringBatteryOptimizations(activity)) }
    DisposableEffect(lifecycle,activity) {
        val observer=LifecycleEventObserver{_,e->
            if(e==Lifecycle.Event.ON_RESUME) {
                allowed=com.hualala.linyu.course.SchoolLive.canSchedule(activity)
                batteryExempt=com.hualala.linyu.course.SchoolLive.isIgnoringBatteryOptimizations(activity)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose{lifecycle.lifecycle.removeObserver(observer)}
    }
    Text(if(allowed)"已允许精确课程提醒" else "当前使用普通闹钟，系统省电时提醒可能延迟。")
    if(!allowed && Build.VERSION.SDK_INT>=31) TextButton({
        openExactAlarmSettings(activity)
    }){Text("允许精确提醒")}
    Text(if(batteryExempt)"已允许后台无限制运行（忽略电池优化）" else "未忽略电池优化，系统冻结后台会清除后续课程闹钟。")
    if(!batteryExempt) TextButton({
        openBatteryOptimizationSettings(activity)
    }){Text("允许忽略电池优化")}
    TextButton({
        runCatching{activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package",activity.packageName,null)))}.onFailure{
            Toast.makeText(activity,"请在应用详情检查后台运行设置",Toast.LENGTH_SHORT).show()
        }
    }){Text("查看自启动与后台运行设置")}
}

@Composable internal fun CourseAlarmHint(enabled:Boolean){
    if(!enabled)return
    val ctx=LocalContext.current
    val owner=LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(com.hualala.linyu.course.SchoolLive.canSchedule(ctx)) }
    var batteryExempt by remember { mutableStateOf(com.hualala.linyu.course.SchoolLive.isIgnoringBatteryOptimizations(ctx)) }
    DisposableEffect(owner,ctx) {
        val observer=LifecycleEventObserver { _,event->
            if(event==Lifecycle.Event.ON_RESUME) {
                allowed=com.hualala.linyu.course.SchoolLive.canSchedule(ctx)
                batteryExempt=com.hualala.linyu.course.SchoolLive.isIgnoringBatteryOptimizations(ctx)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {owner.lifecycle.removeObserver(observer)}
    }
    if(!allowed && Build.VERSION.SDK_INT>=31) {
        WarmLink("开启精确课程提醒","普通闹钟可能延迟，点此允许闹钟和提醒",WarmGlyph.BELL){
            openExactAlarmSettings(ctx)
        }
    } else if(!batteryExempt) {
        WarmLink("允许后台无限制运行","防止系统冻结课程闹钟，点此忽略电池优化",WarmGlyph.BELL){
            openBatteryOptimizationSettings(ctx)
        }
    }
}

private data class BrandIslandGuide(
    val key: String,
    val brand: String,
    val subtitle: String,
    val steps: String,
)

private fun brandGuides(): List<BrandIslandGuide> = listOf(
    BrandIslandGuide(
        key = "vivo",
        brand = "vivo / iQOO（OriginOS 原子岛）",
        subtitle = "原子岛 · 实时活动",
        steps = "打开系统「设置 → 通知与状态栏 → 通知管理 → Solu校园」，开启「允许通知」与「原子岛 / 显示实时活动」。"
    ),
    BrandIslandGuide(
        key = "xiaomi",
        brand = "小米 / Redmi（HyperOS 超级岛）",
        subtitle = "焦点通知 · 实时活动",
        steps = "打开系统「设置 → 通知与控制中心 → 通知管理 → Solu校园」，开启「允许通知」与「焦点通知 / 显示实时活动」。"
    ),
    BrandIslandGuide(
        key = "oppo",
        brand = "OPPO / 一加 / 真我（ColorOS 流体云）",
        subtitle = "流体云 · 实况通知",
        steps = "打开系统「设置 → 通知与状态栏 → 应用通知管理 → Solu校园」，开启「允许通知」与「流体云 / 实况通知」。"
    ),
    BrandIslandGuide(
        key = "huawei",
        brand = "华为 / 荣耀（HarmonyOS / MagicOS 实况窗）",
        subtitle = "实况窗 · 实时通知",
        steps = "打开系统「设置 → 通知和状态栏 → Solu校园」，开启「允许通知」与「实况窗」权限。"
    ),
    BrandIslandGuide(
        key = "other",
        brand = "其他机型 / 原生 Android 16+",
        subtitle = "显示实时活动",
        steps = "打开系统「设置 → 应用 → Solu校园 → 通知」，开启「允许通知」并打开「显示实时活动」。"
    ),
)

private fun detectBrandKey(): String {
    val m = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
    return when {
        "vivo" in m || "iqoo" in m -> "vivo"
        "xiaomi" in m || "redmi" in m || "poco" in m -> "xiaomi"
        "oppo" in m || "oneplus" in m || "realme" in m -> "oppo"
        "huawei" in m || "honor" in m -> "huawei"
        else -> "other"
    }
}

@Composable
internal fun IslandGuideBanner() {
    val activity = LocalContext.current as? Activity ?: return
    val p = CumulusPalette
    var showDetail by rememberSaveable { mutableStateOf(false) }
    var step by remember(activity) { mutableStateOf(activity.islandAccess()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) step = activity.islandAccess()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    if (showDetail) {
        IslandGuideDetailDialog(activity = activity, onDismiss = { showDetail = false })
    }
    if (step == IslandStep.READY) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Wishdrift.Card)
            .background(Wishdrift.Action.copy(alpha = 0.12f))
            .border(1.dp, Wishdrift.Action.copy(alpha = 0.35f), Wishdrift.Card)
            .clickable { showDetail = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(Wishdrift.Pill)
                .background(Wishdrift.Action),
            contentAlignment = Alignment.Center
        ) {
            WarmIcon(WarmGlyph.BELL, Color.White, Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                if (step == IslandStep.LIVE_SETTINGS) "灵动岛实时活动未开启" else "灵动岛通知未开启",
                style = Wishdrift.RowTitle.copy(fontSize = 14.sp),
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "点击查看首次授权、更新重开及分品牌教程",
                style = Wishdrift.Meta,
                color = p.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .clip(Wishdrift.Pill)
                .background(Wishdrift.Action)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text("去开启", style = Wishdrift.Meta, color = Color.White)
        }
    }
}

@Composable
private fun IslandGuideDetailDialog(activity: Activity, onDismiss: () -> Unit) {
    val p = CumulusPalette
    val currentBrand = remember { detectBrandKey() }
    val guides = remember(currentBrand) {
        val all = brandGuides()
        val matched = all.firstOrNull { it.key == currentBrand }
        if (matched != null) listOf(matched) + all.filterNot { it.key == currentBrand } else all
    }
    var step by remember(activity) { mutableStateOf(activity.islandAccess()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) step = activity.islandAccess()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .warmBackdrop()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = AppColors.TextPrimary)
                }
                Text("灵动岛使用说明", style = Wishdrift.Section, color = AppColors.TextPrimary)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().cumulusCard().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("灵动岛能做什么", style = Wishdrift.RowTitle, color = p.ink)
                    Text(
                        "支持在灵动岛 / 实时活动胶囊中查看：洗澡实时计时、吹风倒计时、U净洗烘倒计时与取衣提醒、校园卡刷码余额变动及当前课程进度。",
                        style = Wishdrift.Meta,
                        color = p.secondary,
                        lineHeight = 19.sp
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth().cumulusCard().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("首次授权与更新后重开", style = Wishdrift.RowTitle, color = p.ink)
                    Text(
                        "1. 首次使用：请先允许「通知权限」，再在系统设置中开启「显示实时活动 / 原子岛 / 流体云」。\n" +
                            "2. 更新后重开：通过软件内或浏览器覆盖安装新版后，部分系统会自动重置「显示实时活动」权限，如灵动岛不显示，点下方按钮重新开启一次即可（洗烘监听会自动重绑）。",
                        style = Wishdrift.Meta,
                        color = p.secondary,
                        lineHeight = 19.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when (step) {
                                IslandStep.READY -> "当前状态：已开启"
                                IslandStep.LIVE_SETTINGS -> "当前状态：未开启实时活动"
                                else -> "当前状态：未开启通知"
                            },
                            style = Wishdrift.Meta,
                            color = if (step == IslandStep.READY) AppColors.Success else p.link
                        )
                        Button(
                            onClick = {
                                val current = activity.islandAccess()
                                activity.openIslandSettings(if (current == IslandStep.READY) IslandStep.NOTIFICATION_SETTINGS else current)
                            },
                            shape = Wishdrift.Pill,
                            colors = ButtonDefaults.buttonColors(containerColor = Wishdrift.Action, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(if (step == IslandStep.READY) "查看系统设置" else "前往一键开启", style = Wishdrift.Meta)
                        }
                    }
                }

                Text("分品牌设置指引", style = Wishdrift.Section, color = p.ink, modifier = Modifier.padding(top = 4.dp, start = 2.dp))
                guides.forEach { guide ->
                    val isCurrent = guide.key == currentBrand
                    Column(
                        modifier = Modifier.fillMaxWidth().cumulusCard().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(guide.brand, style = Wishdrift.RowTitle, color = p.ink, modifier = Modifier.weight(1f))
                            if (isCurrent) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(p.tile)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("当前机型", style = Wishdrift.Meta, color = p.link)
                                }
                            }
                        }
                        Text(guide.subtitle, style = Wishdrift.Meta, color = p.link)
                        Text(guide.steps, style = Wishdrift.Meta, color = p.secondary, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}
