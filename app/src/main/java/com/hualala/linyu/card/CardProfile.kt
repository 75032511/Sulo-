package com.hualala.linyu.card

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.AppColors
import java.math.BigDecimal

@Composable private fun Setting(label: String, value: String) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),fontSize=14.sp,color=AppColors.TextSecondary)
        Text(value,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
    }
}

@Composable internal fun CardProfile(activity: Activity, s: CardSession, disabled: Boolean) {
    val book = s.book
    var action by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    val card = s.card
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=17.dp),
        contentPadding=PaddingValues(top=6.dp,bottom=18.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Panel {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("我的校园卡",Modifier.weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold)
                Text(card?.state ?: if (s.logged) "已登录" else "未登录",color=AppColors.Accent)
            }
            if (card != null) {
                Setting("姓名",card.name)
                Setting("学号",card.student)
                Setting("卡账户",hiddenNumber(card.account))
                Setting("有效期",card.expiry.ifBlank { "未提供" })
            } else if (!s.logged) Major("校园统一认证登录") { s.login() }
            else Minor("返回首页刷新卡片") { s.home() }
        } }
        if (s.logged) item { Panel {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("低余额提醒",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                Switch(book.alerts, { book.configure(it,book.limit) })
            }
            if (book.alerts) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("低于 "+money(book.limit)+" 时",Modifier.weight(1f))
                    Minor("修改金额") {
                        input = BigDecimal.valueOf(book.limit,2).stripTrailingZeros().toPlainString()
                        action = "提醒金额"
                    }
                }
                Text("余额恢复前只提醒一次。仅在更新余额时检查。",color=AppColors.TextSecondary,fontSize=13.sp)
            }
            HorizontalDivider(color=AppColors.Border)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("账单图表",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                Choice(listOf("柱状图","折线图"),if(book.chartLine) 1 else 0) { book.selectLine(it==1) }
            }
        } }
        item { Panel {
            Setting("原子岛",if (disabled) "实时活动未开启" else "实时活动已开启")
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                Minor("原子岛设置") {
                    runCatching { activity.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE,activity.packageName)) }
                        .onFailure { book.message = "请在系统通知设置中查看实时活动" }
                }
                Minor("模拟消费") { s.simulate() }
            }
            HorizontalDivider(color=AppColors.Border)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                Minor("添加到桌面") { pinCard(activity) }
                Minor("脱机码 · 原卡包") { openOriginal(activity) }
            }
        } }
        if (s.logged) item { Panel {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                Minor("清除账单缓存") { action = "清除账单缓存" }
                TextButton({ action = "退出登录" }) { Text("退出登录",color=AppColors.Danger) }
            }
            if (book.message.isNotBlank()) Text(book.message,color=AppColors.TextSecondary,fontSize=13.sp)
        } }
    }
    if (action.isNotEmpty()) {
        val editing = action=="提醒金额"
        val amount = thresholdCents(input)
        AlertDialog(onDismissRequest={action=""},title={Text(action)},text={
            if (editing) OutlinedTextField(input,{ if (it.length<=9) input=it },singleLine=true,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
                label={Text("金额（元）")},isError=amount==null,
                supportingText={ Text("请输入正数，最多两位小数") })
            else Text(if(action=="退出登录") "退出校园卡并清除当前账号的本地账单缓存？"
                else "只清除本机保存的账单，学校的交易记录不会改变。")
        },confirmButton={
            TextButton(onClick={
                when(action) {
                    "提醒金额" -> book.configure(true,requireNotNull(amount))
                    "退出登录" -> s.logout()
                    else -> book.clear()
                }
                action=""
            },enabled=!editing || amount!=null) { Text(if(editing) "保存" else "确认") }
        },dismissButton={TextButton({action=""}) { Text("取消") }})
    }
}
