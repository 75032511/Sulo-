package com.hualala.linyu.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.theme.LocalCumulusEnabled
import com.hualala.linyu.ui.theme.Wishdrift

@Composable
internal fun SuliGuestHome(onLogin: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = 15.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(Wishdrift.CardGap)) {
            WarmHero("校园热水", "安全 · 便捷 · 舒适", SuliService.SHOWER)
            WarmWaveCard {
                Text("趣智校园账号", color = AppColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("登录后查看设备和订单", color = AppColors.TextSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(2.dp))
                WarmAction("登录趣智校园", onClick = onLogin)
            }
        }
        WarmLink("扫一扫", "识别设备二维码", WarmGlyph.SCAN, onLogin)
        WarmLink("选择设备", "查看附近热水器", WarmGlyph.DEVICES, onLogin)
    }
}
