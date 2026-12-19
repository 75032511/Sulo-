package com.hualala.linyu.course

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.*
import com.hualala.linyu.ui.theme.*

internal val shortcutsOrder = listOf("取件码","校园卡","洗澡","吹风","洗烘","洗澡钱包","校园卡账单","洗澡账单","吹风订单","桌面小组件","导入课表")
internal val billRoutes = listOf("校园卡账单","洗澡账单","吹风订单")
private fun art(label:String) = when {
    label.startsWith("洗澡") -> 0
    label.startsWith("吹风") -> 1
    label.startsWith("校园卡") -> 2
    else -> 3
}
@Composable private fun SettingRow(label:String, subtitle:String="", glyph:WarmGlyph?=null, click:()->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=if(glyph==null) 64.dp else 54.dp).clickable(onClick=click),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        if(glyph==null) CampusArt(art(label),Modifier.size(46.dp,36.dp).clip(Wishdrift.Shapes.extraSmall))
        else WarmIcon(glyph,AppColors.TextPrimary,Modifier.size(19.dp))
        Text(label,Modifier.weight(1f),style=Wishdrift.RowTitle)
        if(subtitle.isNotBlank()) Text(subtitle,style=Wishdrift.Meta,color=AppColors.TextSecondary)
        WarmIcon(WarmGlyph.CHEV,AppColors.TextSecondary,Modifier.size(15.dp))
    }
}
@Composable private fun Group(title:String="", content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().cumulusCard().padding(horizontal=18.dp,vertical=6.dp)){
        if(title.isNotEmpty()) Text(title,Modifier.padding(top=10.dp,bottom=4.dp),style=Wishdrift.Section.copy(fontSize=18.sp))
        content()
    }
}
@Composable private fun Rule() = HorizontalDivider(color=CumulusPalette.hairline.copy(.45f),thickness=.7.dp)

@Composable internal fun Desk.CampusPages(personal:Boolean,balance:String,water:Boolean,wind:Boolean,showerBalance:Double?=null,action:(String)->Unit) {
    val p=CumulusPalette
    val card=balance.startsWith("上次余额")
    val identity = if(t.remote.isNotBlank()) "已关联教务" else school.profile.label
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var appearance by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=18.dp)
        .padding(top=if(personal) 22.dp else 12.dp,bottom=102.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        if(!personal) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            Row(Modifier.weight(1f).clickable{dialog="教务身份"},verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(43.dp).background(p.tile,Wishdrift.Pill),contentAlignment=Alignment.Center) {
                    WarmIcon(WarmGlyph.SCHOOL,p.link,Modifier.size(24.dp))
                }
                Identity(identity)
            }
            Orb("原子岛与组件",WarmGlyph.BELL){dialog="原子岛与组件"}
            Orb("导入课表",WarmGlyph.PLUS){dialog="导入课表"}
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=3.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(if(personal)"我的" else "校园服务",Modifier.weight(1f),style=Wishdrift.Display.copy(fontSize=30.sp))
            if(personal) Orb("外观与个性化",WarmGlyph.ADJUST){appearance=true}
        }
        if(personal) {
            Row(Modifier.fillMaxWidth().cumulusCard().clickable{dialog="教务身份"}.padding(17.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                CampusArt(2,Modifier.size(60.dp).clip(Wishdrift.Pill))
                Box(Modifier.weight(1f)){Identity(identity)}
                WarmIcon(WarmGlyph.CHEV,p.secondary,Modifier.size(16.dp))
            }
            Group("服务账号"){
                SettingRow("洗澡",if(water)"已登录" else "未登录"){action("水设置")}
                Rule()
                SettingRow("吹风",if(wind)"已登录" else "未登录"){action("风设置")}
                Rule()
                SettingRow("校园卡",if(card)"已关联" else "查看账号"){action("卡设置")}
            }
            Group("课表与提醒"){
                SettingRow("学期管理",glyph=WarmGlyph.CALENDAR){dialog="学期管理"}
                Rule()
                SettingRow("课表设置",glyph=WarmGlyph.ADJUST){dialog="课表设置"}
                Rule()
                SettingRow("原子岛与组件",glyph=WarmGlyph.DEVICES){dialog="原子岛与组件"}
            }
            Group {
                SettingRow("外观与个性化",glyph=WarmGlyph.MOON){appearance=true}
                Rule()
                SettingRow("备份、恢复与缓存",glyph=WarmGlyph.GRID){dialog="数据管理"}
                Rule()
                SettingRow("作者信息",com.hualala.linyu.BuildConfig.VERSION_NAME,WarmGlyph.SCHOOL){dialog="关于"}
            }
        } else {
            Row(Modifier.fillMaxWidth().cumulusCard().padding(horizontal=17.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)){
                CumulusIconTile(WarmGlyph.LINK)
                Column(Modifier.weight(1f)){
                    Text("常用服务",style=Wishdrift.RowTitle)
                    Hint("自定义快捷入口")
                }
                Button({dialog="服务排序"},colors=ButtonDefaults.buttonColors(containerColor=Wishdrift.Action,contentColor=Color.White),
                    contentPadding=PaddingValues(horizontal=16.dp,vertical=6.dp)){Text("管理",style=Wishdrift.RowTitle)}
            }
            val ordered=o.serviceOrder().filterNot { it in billRoutes || serviceHidden(it) in o.hidden }
            val lifeServices=listOf("取件码","校园卡","洗澡","吹风","洗烘","洗澡钱包")
            val eduServices=listOf("桌面小组件","导入课表")
            val laundryTick = com.hualala.linyu.laundry.LaundryStateBus.version
            val laundryState = remember(laundryTick) { com.hualala.linyu.laundry.LaundryRepository.load(ctx) }
            LaunchedEffect(ordered){ if(filter!=0 && ordered.none { when(filter){1->it in lifeServices;else->it in eduServices} })filter=0 }
            fun group(i:Int)=ordered.filter{when(i){1->it in lifeServices;3->it in eduServices;else->true}}
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                listOf(0 to "全部",1 to "生活",3 to "教务").forEach{(i,name)->
                    Text("$name "+group(i).size,Modifier.clip(Wishdrift.Pill).background(if(filter==i)p.ink else p.surface)
                        .border(1.dp,if(filter==i)p.ink else p.hairline.copy(.58f),Wishdrift.Pill)
                        .clickable{filter=i}.padding(horizontal=12.dp,vertical=9.dp),color=if(filter==i)p.surface else p.ink,style=Wishdrift.Meta)
                }
            }
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                group(filter).chunked(2).forEach { row ->
                    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        row.forEach { label ->
                            val active=label in prototypeShortcuts(o.quick)
                            Column(Modifier.weight(1f).cumulusCard().clickable{action(label)}.padding(8.dp)) {
                                Box {
                                    ServiceCardArt(label, Modifier.fillMaxWidth().aspectRatio(1.4f).clip(Wishdrift.Tile))
                                    Box(Modifier.align(Alignment.TopEnd).size(44.dp).clickable{
                                        val old=prototypeShortcuts(o.quick)
                                        when {
                                            active && old.size==1 -> msg("至少保留一个常用入口")
                                            !active && old.size==5 -> dialog="首页管理"
                                            else -> options(o.copy(quick=if(active)old-label else old+label, hidden=o.hidden-"快捷入口"-serviceHidden(label)))
                                        }
                                    }.semantics { contentDescription=if(active)"从首页移除$label" else "添加到首页 $label" },
                                        contentAlignment=Alignment.Center){
                                        Box(Modifier.size(30.dp).shadow(4.dp,Wishdrift.Pill).background(p.surface),contentAlignment=Alignment.Center){
                                            Text(if(active)"✓" else "+",color=if(active)AppColors.Success else p.link,fontSize=19.sp)
                                        }
                                    }
                                }
                                Column(Modifier.padding(start=7.dp,top=10.dp,bottom=8.dp)){
                                    Text(label,style=Wishdrift.RowTitle)
                                    val detail=when(label){
                                        "洗澡"-> if(water && showerBalance!=null) "余额 " + com.hualala.linyu.data.BalanceEstimator.format(showerBalance) else if(water) "已登录 · 灵动岛" else "登录后使用"
                                        "吹风"->"智能吹风 · 灵动岛"
                                        "导入课表"->"教务系统"
                                        "洗烘"-> {
                                            val activeLaundry = laundryState.activeOrders.minByOrNull { it.endsAtMs }
                                            if (activeLaundry != null) {
                                                val mins = activeLaundry.remainingMinutesCeil(System.currentTimeMillis())
                                                if (mins <= 0) "已完成 · 请取衣" else "运行中 · 剩 ${mins} 分钟"
                                            } else "U净直达 · 灵动岛"
                                        }
                                        "洗澡钱包"-> if(water && showerBalance!=null) "余额 " + com.hualala.linyu.data.BalanceEstimator.format(showerBalance) else if(water) "钱包与代扣" else "登录后查看"
                                        "桌面小组件"->"添加课表组件"
                                        "取件码"->"拼多多 · 京东"
                                        "校园卡"-> if(card) balance.substringBefore("     ").replace("上次余额  ","余额 ") else "查看余额"
                                        else->"查看明细"
                                    }
                                    Text(detail,style=Wishdrift.Meta,color=p.secondary,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if(row.size==1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    val reveal=LocalThemeReveal.current
    val activeThemeMode by LocalThemeMode.current
    var center by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    if(appearance) AlertDialog(onDismissRequest={appearance=false},title={Text("外观与个性化")},
        text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){CumulusAppearanceControl()
            Text("深浅色模式",style=Wishdrift.Meta,color=AppColors.TextSecondary)
            Row(Modifier.fillMaxWidth().onGloballyPositioned{center=it.boundsInRoot()},horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(ThemeMode.SYSTEM to "跟随系统", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色").forEach { (mode, label) ->
                    val selected = activeThemeMode == mode
                    Text(
                        text = (if(selected) "✓ " else "") + label,
                        modifier = Modifier.clip(Wishdrift.Pill)
                            .background(if(selected) p.ink else p.tile)
                            .clickable { appearance=false; reveal.select(mode, center) }
                            .padding(horizontal=12.dp,vertical=8.dp),
                        color = if(selected) p.surface else p.ink,
                        style = Wishdrift.Meta
                    )
                }
            }
            TextButton({appearance=false;dialog="首页管理"}){Text("首页管理")}
            TextButton({appearance=false;action("水设置")}){Text("背景与主题设置")}
        }},confirmButton={TextButton({appearance=false}){Text("完成")}})
}
@Composable private fun Identity(detail:String){
    Column{Text("昆明理工大学",style=Wishdrift.RowTitle)
        Text(detail,style=Wishdrift.Meta,color=AppColors.TextSecondary,maxLines=1,overflow=TextOverflow.Ellipsis)}
}
