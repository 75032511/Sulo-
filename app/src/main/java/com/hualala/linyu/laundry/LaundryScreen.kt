package com.hualala.linyu.laundry

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.course.SchoolLive
import com.hualala.linyu.ui.WarmGlyph
import com.hualala.linyu.ui.WarmIcon
import com.hualala.linyu.ui.cobaltHero
import com.hualala.linyu.ui.cumulusCard
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.CumulusPalette
import com.hualala.linyu.ui.theme.Wishdrift
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TimeHm = DateTimeFormatter.ofPattern("HH:mm", Locale.SIMPLIFIED_CHINESE)
private val DateTimeFmt = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.SIMPLIFIED_CHINESE)

@Composable
internal fun LaundryCardArt(modifier: Modifier = Modifier) {
    val dark = AppColors.isDark
    val bg = if (dark) listOf(Color(0xFF172742), Color(0xFF1F3A63))
    else listOf(Color(0xFFDCEBFF), Color(0xFFBDD9FF))
    val ring = if (dark) Color(0xFF7CB4FF) else Color(0xFF1B5CD6)
    val accent = if (dark) Color(0xFF4788F5) else Color(0xFF3E7BF0)
    Canvas(modifier.background(Brush.linearGradient(bg))) {
        val w = size.width
        val h = size.height
        val unit = minOf(w, h)
        val bodyW = unit * 0.62f
        val bodyH = unit * 0.72f
        val left = (w - bodyW) / 2f
        val top = (h - bodyH) / 2f
        drawRoundRect(
            color = if (dark) Color(0xFF223C66) else Color.White.copy(alpha = 0.88f),
            topLeft = Offset(left, top),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(unit * 0.12f, unit * 0.12f)
        )
        drawLine(
            color = accent.copy(alpha = 0.25f),
            start = Offset(left + bodyW * 0.12f, top + bodyH * 0.23f),
            end = Offset(left + bodyW * 0.88f, top + bodyH * 0.23f),
            strokeWidth = unit * 0.025f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = accent.copy(alpha = 0.7f),
            radius = unit * 0.032f,
            center = Offset(left + bodyW * 0.78f, top + bodyH * 0.12f)
        )
        val drumCenter = Offset(w / 2f, top + bodyH * 0.61f)
        val drumR = bodyW * 0.31f
        drawCircle(color = accent.copy(alpha = 0.14f), radius = drumR, center = drumCenter)
        drawCircle(
            color = ring,
            radius = drumR,
            center = drumCenter,
            style = Stroke(width = unit * 0.045f)
        )
        drawArc(
            color = accent,
            startAngle = 25f,
            sweepAngle = 135f,
            useCenter = false,
            topLeft = Offset(drumCenter.x - drumR * 0.56f, drumCenter.y - drumR * 0.56f),
            size = Size(drumR * 1.12f, drumR * 1.12f),
            style = Stroke(width = unit * 0.04f, cap = StrokeCap.Round)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LaundryScreen(activity: Activity) {
    val p = CumulusPalette
    val busVersion = LaundryStateBus.version
    var snapshot by remember(busVersion) { mutableStateOf(LaundryRepository.load(activity)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var subTab by rememberSaveable { mutableIntStateOf(0) }
    var listenerGranted by remember { mutableStateOf(LaundryNoticeBridge.isListenerEnabled(activity)) }
    var exactAlarmGranted by remember { mutableStateOf(SchoolLive.canSchedule(activity)) }

    var manualStartTarget by remember { mutableStateOf<PendingLaundryLaunch?>(null) }
    var dismissedPendingAt by rememberSaveable { mutableLongStateOf(0L) }
    val guidePrefs = remember(activity) {
        activity.getSharedPreferences("suli.onboarding", android.content.Context.MODE_PRIVATE)
    }
    var guideForeverClosed by remember { mutableStateOf(guidePrefs.getBoolean("laundryGuideForeverClosed", false)) }
    var guideDismissed by rememberSaveable { mutableStateOf(false) }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMs = System.currentTimeMillis()
                snapshot = LaundryRepository.load(activity)
                listenerGranted = LaundryNoticeBridge.isListenerEnabled(activity)
                exactAlarmGranted = SchoolLive.canSchedule(activity)
                LaundryIsland.sync(activity)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snapshot.activeOrders.isNotEmpty()) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(if (snapshot.activeOrders.isNotEmpty()) 1_000L else 15_000L)
        }
    }

    val activePending = snapshot.pendingLaunch?.takeIf {
        it.isFresh(nowMs) && it.launchedAtMs != dismissedPendingAt
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .padding(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        // Cobalt Hero Banner: 1-tap jump to Alipay U净生活 for scanning
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cobaltHero()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("U净生活 · 支付宝快捷入口", style = Wishdrift.Tag, color = Color.White.copy(alpha = 0.88f))
                Text(
                    if (snapshot.activeOrders.isEmpty()) "校园洗烘"
                    else "${snapshot.activeOrders.size} 台运行中",
                    style = Wishdrift.Display.copy(fontSize = 28.sp, lineHeight = 34.sp),
                    color = Color.White
                )
                Text(
                    if (snapshot.activeOrders.isEmpty()) "一键跳转支付宝 U净生活扫一扫付款，切回即可开启灵动岛倒计时"
                    else "支持多台并发计时 · 结束前 ${snapshot.leadAlertMinutes} 分钟提醒取衣",
                    style = Wishdrift.Meta,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .clip(Wishdrift.Pill)
                        .background(Color.White)
                        .clickable(role = Role.Button) { LaundryLauncher.openUjingHome(activity) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)
                ) {
                    WarmIcon(WarmGlyph.SCAN, Wishdrift.Action, Modifier.size(18.dp))
                    Text("去支付宝 U净 扫一扫", style = Wishdrift.RowTitle, color = Wishdrift.Action)
                }
                Box(
                    modifier = Modifier
                        .weight(0.8f)
                        .height(48.dp)
                        .clip(Wishdrift.Pill)
                        .background(Color.White.copy(alpha = 0.18f))
                        .clickable(role = Role.Button) {
                            manualStartTarget = PendingLaundryLaunch(
                                deviceCode = "",
                                deviceName = "",
                                qrUrl = "",
                                deviceType = LaundryDeviceType.WASHER,
                                launchedAtMs = System.currentTimeMillis()
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("直接计时", style = Wishdrift.RowTitle, color = Color.White)
                }
            }
        }

        // Concise Usage Guide (dismissible for session or permanently)
        if (!guideForeverClosed && !guideDismissed) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cumulusCard()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("洗烘使用说明", style = Wishdrift.RowTitle, color = p.ink)
                Text(
                    "1. 点「去支付宝 U净 扫一扫」下单，切回即可开启灵动岛倒计时。\n" +
                        "2. 也可点「直接计时」手动倒计时；开启通知监听可自动同步状态。",
                    style = Wishdrift.Meta,
                    color = p.secondary,
                    lineHeight = 19.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        guideForeverClosed = true
                        guidePrefs.edit().putBoolean("laundryGuideForeverClosed", true).apply()
                    }) {
                        Text("永久关闭", color = p.secondary, style = Wishdrift.Meta)
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { guideDismissed = true },
                        shape = Wishdrift.Pill,
                        colors = ButtonDefaults.buttonColors(containerColor = Wishdrift.Action, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text("我知道了", style = Wishdrift.Meta)
                    }
                }
            }
        }

        // Inline banner when returning from Alipay if sheet was dismissed or still pending
        if (snapshot.pendingLaunch?.isFresh(nowMs) == true) {
            val pending = snapshot.pendingLaunch!!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cumulusCard()
                    .clickable {
                        dismissedPendingAt = 0L
                        manualStartTarget = pending
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WarmIcon(WarmGlyph.WASHER, p.link, Modifier.size(22.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("刚在 U净生活 下单成功？", style = Wishdrift.RowTitle, color = p.ink)
                    Text("点此选档位开启灵动岛倒计时与取衣提醒", style = Wishdrift.Meta, color = p.secondary)
                }
                TextButton(onClick = { LaundryRepository.clearPendingLaunch(activity) }) {
                    Text("忽略", color = p.secondary, style = Wishdrift.Meta)
                }
            }
        }

        // Active Running Orders
        if (snapshot.activeOrders.isNotEmpty()) {
            Text("进行中", style = Wishdrift.Section, color = p.ink, modifier = Modifier.padding(start = 3.dp))
            snapshot.activeOrders.forEach { order ->
                ActiveLaundryCard(
                    order = order,
                    nowMs = nowMs,
                    onFinish = {
                        LaundryRepository.finishOrder(activity, order.id)
                        LaundryIsland.sync(activity)
                    },
                    onExtend = {
                        LaundryRepository.extendOrder(activity, order.id, 5)
                        LaundryIsland.sync(activity)
                        Toast.makeText(activity, "已延时 5 分钟", Toast.LENGTH_SHORT).show()
                    },
                    onOpenUjing = { LaundryLauncher.openUjingHome(activity) }
                )
            }
        }

        // Clean 2-tab switcher: 洗烘记录 / 同步与提醒
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(Wishdrift.Pill)
                .background(p.surface.copy(alpha = 0.94f))
                .selectableGroup()
                .padding(4.dp)
        ) {
            listOf(
                "洗烘订单 (${snapshot.historyOrders.size})",
                "灵动岛与通知同步"
            ).forEachIndexed { index, title ->
                val selected = subTab == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(Wishdrift.Pill)
                        .background(if (selected) p.tile else Color.Transparent)
                        .selectable(selected, role = Role.Tab) { subTab = index },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        title,
                        style = Wishdrift.Meta.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                        color = if (selected) p.link else p.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (subTab) {
            0 -> HistoryOrdersSection(
                orders = snapshot.historyOrders,
                onDelete = { LaundryRepository.deleteHistory(activity, it.id) }
            )
            else -> SyncAndAlertSettingsSection(
                snapshot = snapshot,
                listenerGranted = listenerGranted,
                exactAlarmGranted = exactAlarmGranted,
                onToggleAutoSync = { enable ->
                    if (enable && !listenerGranted) {
                        LaundryRepository.setAutoSyncEnabled(activity, true)
                        LaundryNoticeBridge.openListenerSettings(activity)
                        Toast.makeText(activity, "请在系统列表开启「Solu校园」通知使用权", Toast.LENGTH_LONG).show()
                    } else {
                        LaundryRepository.setAutoSyncEnabled(activity, enable)
                    }
                },
                onOpenListenerSettings = { LaundryNoticeBridge.openListenerSettings(activity) },
                onSetLeadMinutes = { mins ->
                    LaundryRepository.setLeadAlertMinutes(activity, mins)
                    LaundryIsland.sync(activity)
                },
                onTestIsland = {
                    LaundryRepository.startOrder(
                        ctx = activity,
                        deviceCode = "DEMO",
                        deviceName = "示例洗衣机",
                        qrUrl = "",
                        modeName = "快洗演示",
                        deviceType = LaundryDeviceType.WASHER,
                        durationMinutes = 5,
                        source = LaundrySource.MANUAL
                    )
                    LaundryIsland.sync(activity)
                    Toast.makeText(activity, "已开启 5 分钟示例灵动岛（点「已取衣」即可结束）", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    // Bottom Sheet: Confirm preset after returning from Alipay OR manual start
    val sheetTarget = manualStartTarget ?: activePending
    if (sheetTarget != null) {
        StartLaundrySheet(
            target = sheetTarget,
            onDismiss = {
                if (manualStartTarget != null) manualStartTarget = null
                else dismissedPendingAt = sheetTarget.launchedAtMs
            },
            onCancelPending = {
                manualStartTarget = null
                LaundryRepository.clearPendingLaunch(activity)
            },
            onConfirm = { machineLabel, modeName, minutes, amount, deviceType ->
                manualStartTarget = null
                LaundryRepository.startOrder(
                    ctx = activity,
                    deviceCode = "",
                    deviceName = machineLabel.trim().ifBlank { deviceType.label },
                    qrUrl = "",
                    modeName = modeName,
                    deviceType = deviceType,
                    durationMinutes = minutes,
                    amountYuan = amount,
                    source = LaundrySource.MANUAL
                )
                LaundryIsland.sync(activity)
                Toast.makeText(activity, "已开始计时，灵动岛已开启", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun ActiveLaundryCard(
    order: LaundryOrder,
    nowMs: Long,
    onFinish: () -> Unit,
    onExtend: () -> Unit,
    onOpenUjing: () -> Unit
) {
    val p = CumulusPalette
    val remMs = order.remainingMs(nowMs)
    val finished = remMs <= 0L
    val mins = (remMs / 60_000L).toInt()
    val secs = ((remMs % 60_000L) / 1_000L).toInt()
    val countdownText = if (finished) "已完成 · 请取衣" else String.format(Locale.US, "%02d:%02d", mins, secs)
    val endClock = Instant.ofEpochMilli(order.endsAtMs).atZone(ZoneId.systemDefault()).format(TimeHm)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cumulusCard()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(Wishdrift.Tile)
                    .background(p.tile),
                contentAlignment = Alignment.Center
            ) {
                WarmIcon(WarmGlyph.WASHER, if (finished) AppColors.Success else p.link, Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(order.deviceName, style = Wishdrift.RowTitle, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${order.modeName} · 预计 $endClock 完成 · ${order.source.label}",
                    style = Wishdrift.Meta,
                    color = p.secondary
                )
            }
            Text(
                countdownText,
                style = Wishdrift.Section.copy(fontSize = if (finished) 15.sp else 21.sp),
                color = if (finished) AppColors.Success else p.link
            )
        }

        LinearProgressIndicator(
            progress = { order.progress(nowMs) },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(Wishdrift.Pill),
            color = if (finished) AppColors.Success else Wishdrift.Action,
            trackColor = p.tile
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onFinish,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (finished) AppColors.Success else Wishdrift.Action,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(vertical = 10.dp)
            ) {
                Text("已取衣", style = Wishdrift.RowTitle)
            }
            OutlinedButton(
                onClick = onExtend,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text("+5分钟", style = Wishdrift.Meta, color = p.ink)
            }
            TextButton(onClick = onOpenUjing, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("U净", style = Wishdrift.Meta, color = p.link)
            }
        }
    }
}

@Composable
private fun HistoryOrdersSection(
    orders: List<LaundryOrder>,
    onDelete: (LaundryOrder) -> Unit
) {
    val p = CumulusPalette
    if (orders.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cumulusCard()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("暂无洗烘订单记录", style = Wishdrift.RowTitle, color = p.ink)
            Text("跳转支付宝 U净 付款后，切回点选档位即可记单并开启灵动岛倒计时。", style = Wishdrift.Meta, color = p.secondary)
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        orders.forEach { order ->
            val startStr = Instant.ofEpochMilli(order.startedAtMs).atZone(ZoneId.systemDefault()).format(DateTimeFmt)
            val endStr = Instant.ofEpochMilli(order.finishedAtMs ?: order.endsAtMs).atZone(ZoneId.systemDefault()).format(TimeHm)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cumulusCard()
                    .padding(horizontal = 15.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(order.deviceName, style = Wishdrift.RowTitle, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(order.modeName, style = Wishdrift.Meta, color = p.link)
                    }
                    Text(
                        "$startStr – $endStr · ${order.durationMinutes} 分钟 · ${order.source.label}",
                        style = Wishdrift.Meta,
                        color = p.secondary
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    order.amountYuan?.let { amt ->
                        Text(String.format(Locale.US, "¥%.2f", amt), style = Wishdrift.RowTitle, color = p.ink)
                    }
                    Text(
                        "删除",
                        style = Wishdrift.Meta,
                        color = p.secondary,
                        modifier = Modifier
                            .clip(Wishdrift.Pill)
                            .clickable { onDelete(order) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncAndAlertSettingsSection(
    snapshot: LaundrySnapshot,
    listenerGranted: Boolean,
    exactAlarmGranted: Boolean,
    onToggleAutoSync: (Boolean) -> Unit,
    onOpenListenerSettings: () -> Unit,
    onSetLeadMinutes: (Int) -> Unit,
    onTestIsland: () -> Unit
) {
    val p = CumulusPalette
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cumulusCard()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("通知自动同步", style = Wishdrift.RowTitle, color = p.ink)
                    Text(
                        if (listenerGranted) "通知使用权已授权" else "需在系统设置中开启通知使用权",
                        style = Wishdrift.Meta,
                        color = if (listenerGranted) AppColors.Success else p.secondary
                    )
                }
                Switch(checked = snapshot.autoSyncEnabled && listenerGranted, onCheckedChange = onToggleAutoSync)
            }
            Text(
                "仅在本地识别支付宝 / U净发出的洗烘进度通知（开始洗涤、剩余分钟、洗涤完成），不上传任何内容，用于自动启动或校准灵动岛倒计时并触发取衣提醒。",
                style = Wishdrift.Meta,
                color = p.secondary
            )
            if (!listenerGranted) {
                OutlinedButton(onClick = onOpenListenerSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("前往系统开启通知使用权", style = Wishdrift.RowTitle, color = p.link)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cumulusCard()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("取衣提前提醒", style = Wishdrift.RowTitle, color = p.ink)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "仅完成提醒", 3 to "提前 3 分钟", 5 to "提前 5 分钟").forEach { (mins, label) ->
                    val selected = snapshot.leadAlertMinutes == mins
                    Text(
                        label,
                        modifier = Modifier
                            .clip(Wishdrift.Pill)
                            .background(if (selected) p.ink else p.tile)
                            .clickable { onSetLeadMinutes(mins) }
                            .padding(horizontal = 13.dp, vertical = 9.dp),
                        style = Wishdrift.Meta,
                        color = if (selected) p.surface else p.ink
                    )
                }
            }
            Text(
                if (exactAlarmGranted) "精确闹钟权限已就绪，后台准点提醒可用。"
                else "尚未开启系统精确闹钟权限，后台提醒可能存在少量延迟。",
                style = Wishdrift.Meta,
                color = p.secondary
            )
            TextButton(onClick = onTestIsland, contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("发送一条 5 分钟示例洗烘灵动岛", style = Wishdrift.Meta, color = p.link)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StartLaundrySheet(
    target: PendingLaundryLaunch,
    onDismiss: () -> Unit,
    onCancelPending: () -> Unit,
    onConfirm: (machineLabel: String, modeName: String, minutes: Int, amountYuan: Double?, deviceType: LaundryDeviceType) -> Unit
) {
    val p = CumulusPalette
    var selectedPreset by remember { mutableStateOf(DefaultLaundryPresets[1]) }
    var machineLabel by remember { mutableStateOf("") }
    var customMinutes by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var deviceType by remember { mutableStateOf(target.deviceType) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = p.surface,
        contentColor = p.ink,
        shape = Wishdrift.Hero
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("开启洗烘计时与灵动岛", style = Wishdrift.Section, color = p.ink)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DefaultLaundryPresets.forEach { preset ->
                    val selected = customMinutes.isBlank() && selectedPreset == preset
                    Text(
                        "${preset.name} · ${preset.minutes}分",
                        modifier = Modifier
                            .clip(Wishdrift.Pill)
                            .background(if (selected) p.ink else p.tile)
                            .clickable {
                                selectedPreset = preset
                                deviceType = preset.type
                                customMinutes = ""
                            }
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        style = Wishdrift.RowTitle.copy(fontSize = 14.sp),
                        color = if (selected) p.surface else p.ink
                    )
                }
            }

            OutlinedTextField(
                value = machineLabel,
                onValueChange = { machineLabel = it.take(20) },
                label = { Text("机号备注(可选，如 2号洗衣机)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) customMinutes = it },
                    label = { Text("自定义分钟") },
                    placeholder = { Text("${selectedPreset.minutes}") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { s -> if (s.length <= 6 && s.all { it.isDigit() || it == '.' }) amountText = s },
                    label = { Text("金额(可选)") },
                    placeholder = { Text("元") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onCancelPending,
                    modifier = Modifier.weight(0.9f).height(50.dp)
                ) {
                    Text("暂不计时", color = p.secondary)
                }
                Button(
                    onClick = {
                        val mins = customMinutes.toIntOrNull()?.coerceIn(1, 360) ?: selectedPreset.minutes
                        val mode = if (customMinutes.isNotBlank()) "自定义 ${mins}分" else selectedPreset.name
                        val amt = amountText.toDoubleOrNull()?.takeIf { it > 0.0 }
                        onConfirm(machineLabel, mode, mins, amt, deviceType)
                    },
                    modifier = Modifier.weight(1.4f).height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Wishdrift.Action, contentColor = Color.White)
                ) {
                    Text("开始计时并开岛", style = Wishdrift.RowTitle)
                }
            }
        }
    }
}
