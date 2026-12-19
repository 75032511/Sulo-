package com.hualala.linyu.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import com.hualala.linyu.utils.acceptPermissionResult
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.ui.theme.*

internal enum class SuliService(val title: String) {
    DRYER("吹风"),
    SHOWER("洗澡"),
    LAUNDRY("洗烘"),
    CARD("校园卡"),
    EXPRESS("取件码")
}

@Composable
internal fun SuliHeader(
    service: SuliService,
    onService: (SuliService) -> Unit,
    onOrders: (() -> Unit)?,
    onAccount: (() -> Unit)?=null,
    onWallet: (() -> Unit)?=null,
    showBack: Boolean = false,
    onBack: () -> Unit = {}
) {
    val p=CumulusPalette
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=16.dp,vertical=5.dp),
        verticalArrangement=Arrangement.spacedBy(7.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(showBack)Orb("返回",WarmGlyph.PREV,onBack)
            Text(service.title,Modifier.weight(1f).padding(start=5.dp),style=Wishdrift.Section.copy(fontSize=23.sp,lineHeight=29.sp),color=AppColors.TextPrimary)
            if(onWallet!=null)Orb("洗澡钱包",WarmGlyph.CARD,onWallet)
            if(onOrders!=null)Orb("订单",WarmGlyph.BILL,onOrders)
            if(onAccount!=null)Orb("账号与设置",WarmGlyph.ADJUST,onAccount)
        }
        if(showBack)Row(Modifier.fillMaxWidth().clip(Wishdrift.Pill).background(p.surface.copy(.91f))
            .selectableGroup().padding(4.dp)){
            listOf(SuliService.EXPRESS,SuliService.SHOWER,SuliService.DRYER,SuliService.LAUNDRY,SuliService.CARD).forEach { item->
                val selected=item==service
                Box(Modifier.weight(1f).heightIn(min=38.dp).clip(Wishdrift.Pill)
                    .background(if(selected)p.tile else Color.Transparent)
                    .selectable(selected,role=Role.Tab,onClick={onService(item)}),
                    contentAlignment=Alignment.Center){
                    Text(item.title,style=Wishdrift.RowTitle.copy(fontSize=13.sp),color=if(selected)p.link else p.secondary,maxLines=1,softWrap=false)
                }
            }
        }
    }
}

internal fun openDryerPage(activity: Activity, action: String) {
    val opened = runCatching {
        Class.forName("com.nebula.suli.DryerGateway")
            .getMethod("open", Activity::class.java, String::class.java)
            .invoke(null, activity, action) as Boolean
    }.onFailure { Log.e("SuliHome", "The requested dryer page could not open.", it) }.getOrDefault(false)
    if (!opened) Toast.makeText(activity, "暂时无法打开，请稍后重试", Toast.LENGTH_SHORT).show()
}

internal fun dryerSnapshot(activity: Activity): Bundle = runCatching {
    Class.forName("com.nebula.suli.DryerGateway")
        .getMethod("snapshot", Activity::class.java).invoke(null, activity) as Bundle
}.onFailure { Log.e("SuliHome", "Could not load dryer homepage state.", it) }.getOrDefault(Bundle())

private fun dryerPermissions(page: String): Array<String> = when (page) {
    "scan" -> arrayOf(Manifest.permission.CAMERA)
    "nearby" -> arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
    else -> emptyArray()
}

@Composable
internal fun SuliDryerHome(activity: Activity, personal: Boolean, orders: () -> Unit) {
    var snapshot by remember(activity) { mutableStateOf(dryerSnapshot(activity)) }
    var pendingPage by rememberSaveable { mutableStateOf<String?>(null) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) snapshot = dryerSnapshot(activity)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { verdict ->
        val page = pendingPage
        pendingPage = null
        if (page != null) {
            val required = dryerPermissions(page)
            val granted = required.all {
                ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED
            }
            if (acceptPermissionResult(verdict, required.toList(), granted)) openDryerPage(activity, page)
            else Toast.makeText(activity, "未获得所需权限；可在系统设置中授权后重试", Toast.LENGTH_SHORT).show()
        }
    }
    val signedIn = snapshot.getBoolean("signedIn")
    val hasRecent = snapshot.getBoolean("hasRecent")
    val campus = snapshot.getString("campus").orEmpty()
    val number = snapshot.getString("number").orEmpty()
    val address = snapshot.getString("address").orEmpty()
    fun launch(page: String) {
        if(page=="orders"){orders();return}
        val request = if (!snapshot.getBoolean("signedIn")) emptyArray() else dryerPermissions(page)
        if (request.any { ContextCompat.checkSelfPermission(activity, it) != PackageManager.PERMISSION_GRANTED }) {
            pendingPage = page
            permissions.launch(request)
        } else openDryerPage(activity, page)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 15.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Wishdrift.CardGap)) {
            WarmHero(if (personal) "吹风账户" else "校园吹风机",
                campus, SuliService.DRYER, height=146)
            WarmWaveCard {
                val title = when {
                    personal || !signedIn -> "吹风账号"
                    hasRecent -> "最近使用"
                    else -> "常用设备"
                }
                val detail = when {
                    !signedIn -> "登录后选择设备和查看订单"
                    personal -> "已登录"
                    hasRecent -> if (number.isBlank()) "吹风机" else "吹风机 $number"
                    else -> "暂无常用设备"
                }
                Surface(shape = CircleShape, color = AppColors.Accent.copy(alpha = .11f)) {
                    Text(title, Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        color = AppColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(detail, color = AppColors.TextPrimary, fontSize = if (hasRecent && !personal) 25.sp else 19.sp,
                    fontWeight = FontWeight.Bold)
                if (hasRecent && !personal && address.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WarmIcon(WarmGlyph.PIN, AppColors.Accent, Modifier.size(16.dp))
                        Text(address, Modifier.padding(start = 5.dp), color = AppColors.TextSecondary, fontSize = 15.sp)
                    }
                }
                val action = when {
                    !signedIn -> "login"
                    personal -> "orders"
                    hasRecent -> "recent"
                    else -> null
                }
                if (action != null) {
                    Spacer(Modifier.height(2.dp))
                    WarmAction(when (action) {
                        "recent" -> "立即使用"
                        "orders" -> "查看吹风记录"
                        else -> "登录吹风账号"
                    }, onClick = { launch(action) }, glyph = if (action == "recent") WarmGlyph.PLAY else null)
                }
            }
        }
        if (!personal) {
            WarmLink("扫一扫", "识别设备二维码", WarmGlyph.SCAN) { launch("scan") }
            WarmLink("选择设备", "查找附近吹风机", WarmGlyph.WIND) { launch("nearby") }
            WarmLink("吹风账单", "消费记录与设备统计", WarmGlyph.BILL) { orders() }
        }
    }
}
