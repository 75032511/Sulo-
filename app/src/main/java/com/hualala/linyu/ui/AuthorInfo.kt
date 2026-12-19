package com.hualala.linyu.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.hualala.linyu.R
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.ui.theme.*

@Composable internal fun AuthorIdentity(){
    val ctx=LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=16.dp),
        horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(8.dp)){
        Image(painterResource(R.drawable.app_logo),"Solu校园",Modifier.size(84.dp).clip(Wishdrift.Tile))
        Text("Solu校园",style=Wishdrift.Section)
        Text("版本 "+BuildConfig.VERSION_NAME,style=Wishdrift.Meta,color=AppColors.TextSecondary)
        HorizontalDivider(Modifier.padding(vertical=8.dp),color=AppColors.Border)
        Row(Modifier.fillMaxWidth()){Text("作者",Modifier.weight(1f),color=AppColors.TextSecondary);Text("Holy",style=Wishdrift.RowTitle)}
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Text("开源仓库",Modifier.weight(1f),color=AppColors.TextSecondary)
            TextButton({
                ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("GitHub Repo","https://github.com/75032511/Sulo-"))
                if(android.os.Build.VERSION.SDK_INT<33)Toast.makeText(ctx,"已复制仓库地址",Toast.LENGTH_SHORT).show()
            }){Text("GitHub  ·  复制",style=Wishdrift.RowTitle)}
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun AuthorInfoSheet(license:String,close:()->Unit){
    var more by remember{mutableStateOf(false)}
    ModalBottomSheet(onDismissRequest=close,containerColor=AppColors.SolidSurface,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)){
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=26.dp),
            horizontalAlignment=Alignment.CenterHorizontally){
            Text("作者信息",style=Wishdrift.Section)
            AuthorIdentity()
            TextButton({more=!more}){Text(if(more)"收起开源许可" else "开源许可与致谢")}
            if(more){
                Text("昆工教务适配基于拾光课程表开源项目 ShiGuangSchedule/shiguang_warehouse。",style=Wishdrift.Meta)
                Text(license,style=Wishdrift.Meta,color=AppColors.TextSecondary)
            }
            Button(close,Modifier.fillMaxWidth().height(52.dp)){Text("完成")}
        }
    }
}
