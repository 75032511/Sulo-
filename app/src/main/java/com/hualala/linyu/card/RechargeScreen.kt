package com.hualala.linyu.card

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.hualala.linyu.ui.theme.AppColors

@Composable internal fun RechargeHint(dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("校园卡充值") },
        text = { Text("请前往微信搜索「昆工校园卡」小程序，自行完成充值。") },
        confirmButton = {
            TextButton(onClick = dismiss) { Text("知道了", color = AppColors.Accent) }
        }
    )
}
