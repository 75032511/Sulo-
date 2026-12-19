package com.hualala.linyu.course
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.theme.*
import com.hualala.linyu.ui.WishDock
import com.hualala.linyu.ui.WarmGlyph
import com.hualala.linyu.ui.cumulusCard
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import kotlinx.coroutines.*
import java.time.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.card.CardSession
import com.hualala.linyu.ui.dryerSnapshot

val colors=listOf(0xffae4f22,0xff387069,0xff775aa3,0xff315c9e,0xff9e455e,0xff81621e)
@Composable fun Block(heading:String,body:@Composable ColumnScope.()->Unit){
    val cumulus = LocalCumulusEnabled.current
    Column(Modifier.fillMaxWidth()
        .then(if (cumulus) Modifier.cumulusCard() else Modifier.background(AppColors.SolidSurface,RoundedCornerShape(18.dp)))
        .padding(if (cumulus) Wishdrift.CardPadding else 15.dp),
        verticalArrangement=Arrangement.spacedBy(if (cumulus) Wishdrift.CardGap else 7.dp)){
        if (cumulus) Text(heading,style=Wishdrift.Section) else Text(heading,fontSize=17.sp,fontWeight=FontWeight.Bold)
        body()
    }
}
@Composable fun Hint(text:String)=Text(text,fontSize=13.sp,color=AppColors.TextSecondary)
@Composable fun Actions(body:@Composable RowScope.()->Unit){
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically,content=body)
}
@Composable fun Link(s:String,click:()->Unit)=TextButton(click,contentPadding=PaddingValues(horizontal=9.dp,vertical=4.dp)){Text(s)}
@Composable fun Entry(label:String,v:String,multi:Boolean=false,change:(String)->Unit){
    OutlinedTextField(v,change,label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=!multi,maxLines=if(multi)12 else 1)
}
@Composable fun Toggle(title:String,on:Boolean,set:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable{set(!on)},verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f));Switch(on,set)
    }
}
@Composable fun Buttons(list:List<String>,click:(String)->Unit){
    val cumulus = LocalCumulusEnabled.current
    list.chunked(if (cumulus) 2 else 3).forEach{row->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            row.forEach{label->
                if (cumulus) {
                    Row(Modifier.weight(1f).heightIn(min = 54.dp)
                        .background(CumulusPalette.tile, Wishdrift.Tile)
                        .clickable { click(label) }.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        com.hualala.linyu.ui.WarmIcon(serviceGlyph(label), CumulusPalette.link, Modifier.size(18.dp))
                        Text(label, style = Wishdrift.Body, fontWeight = FontWeight.SemiBold)
                    }
                } else Box(Modifier.weight(1f).background(AppColors.ActiveBg,RoundedCornerShape(12.dp))
                    .clickable{click(label)}.padding(vertical=15.dp),contentAlignment=Alignment.Center){
                    Text(label,fontSize=14.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
    }
}
internal fun homeQuickActions(cumulus: Boolean, sectionVisible: Boolean, items: List<String>): Pair<String?, List<String>> =
    if (cumulus && sectionVisible && items.isNotEmpty()) items.first() to items.drop(1) else null to items

private fun serviceGlyph(label: String): WarmGlyph = when {
    "洗烘" in label -> WarmGlyph.WASHER
    "取件码" in label -> WarmGlyph.BAG
    "吹风" in label || label == "风设置" -> WarmGlyph.DRYER
    "洗澡" in label || label == "水设置" -> WarmGlyph.SHOWER
    "卡" in label -> WarmGlyph.CARD
    "小组件" in label -> WarmGlyph.GRID
    "课" in label -> WarmGlyph.RECEIPT
    else -> WarmGlyph.DEVICES
}

@OptIn(ExperimentalMaterial3Api::class) @Composable internal fun SchoolHub(a:Activity,tab:Int,choose:(Int)->Unit,shower:Boolean,request:String?,consume:()->Unit,vm:com.hualala.linyu.ui.MainViewModel,billSource:Int,setSource:(Int)->Unit,launch:(String)->Unit){
    val desk=remember{runCatching{Desk(a,Store.load(a))}.getOrNull()}
    if(desk==null){
        Column(Modifier.statusBarsPadding().padding(16.dp)){Text("课表存储暂不可用，原数据已保留");Buttons(services.take(6),launch)}
        return
    }
    with(desk){
        val owner=androidx.lifecycle.compose.LocalLifecycleOwner.current
        var now by remember{mutableStateOf(LocalDateTime.now())}
        var dryer by remember{mutableStateOf(dryerSnapshot(a))}
        val scope=rememberCoroutineScope()
        var balance by remember{mutableStateOf("正在读取…")}
        val summarySession=remember { CardSession(ctx,scope) }
        var resumeTick by remember { mutableIntStateOf(0) }
        var refreshingCard by remember { mutableStateOf(false) }
        val balanceVersion = com.hualala.linyu.card.CardBalanceBus.version
        LaunchedEffect(balanceVersion) {
            balance = withContext(Dispatchers.IO) { runCatching { summarySession.summary() }.getOrDefault(balance) }
        }
        LaunchedEffect(tab, resumeTick){
            if(tab!=3){
                balance=withContext(Dispatchers.IO){runCatching{summarySession.summary()}.getOrDefault("请打开校园卡查看")}
                balance=withContext(Dispatchers.IO){runCatching{summarySession.refreshSummaryLive(force = tab == 0)}.getOrDefault(balance)}
            }
            if(tab==2 && shower){
                vm.refreshWallet()
                vm.loadCampusBalance()
            }
        }
        fun refreshCardBalanceNow() {
            if (refreshingCard) return
            refreshingCard = true
            scope.launch {
                try {
                    balance = withContext(Dispatchers.IO) { runCatching { summarySession.refreshSummaryLive(force = true) }.getOrDefault(balance) }
                } finally {
                    refreshingCard = false
                }
            }
        }
        LaunchedEffect(Unit){
            while(true){now=LocalDateTime.now();delay(15000)}
        }
        DisposableEffect(owner){
            val observer=LifecycleEventObserver{_,e->if(e==Lifecycle.Event.ON_RESUME){
                dryer=dryerSnapshot(a);check();SchoolLive.refreshAsync(ctx,school);resumeTick++
            } else if(e==Lifecycle.Event.ON_STOP && o.island){
                // Re-arm on leaving foreground, before the task can be removed. Do not replace a service island.
                SchoolLive.refreshAsync(ctx,school)
            }}
            owner.lifecycle.addObserver(observer)
            onDispose{owner.lifecycle.removeObserver(observer)}
        }
        LaunchedEffect(request){
            if(request!=null){
                job=null;dialog="";choose(1);locate()
                t.lessons.firstOrNull{it.id==request}?.let{open(it,LocalDate.now())}
                consume()
            }
        }
        var recharge by remember { mutableStateOf(false) }
        fun action(label:String){
            when(label) {
                "导入课表" -> dialog=label
                "桌面小组件" -> dialog=label
                "充值" -> recharge=true
                "账单" -> choose(3)
                in billRoutes -> { setSource(billRoutes.indexOf(label)); choose(3) }
                else -> launch(label)
            }
        }
        CompositionLocalProvider(LocalContentColor provides AppColors.TextPrimary){
            val web=job
            if(web!=null)key(web,school.profile.id){CampusImport(a,web)}
            if(web==null || web.quiet){
                BackHandler(tab!=0 && dialog==""){choose(0)}
                if(recharge) com.hualala.linyu.card.RechargeHint { recharge=false }
                val states=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                val arrival=remember { Animatable(1f) }
                var lastTab by remember { mutableIntStateOf(tab) }
                LaunchedEffect(tab) {
                    if(lastTab!=tab) {
                        lastTab=tab
                        arrival.snapTo(0f)
                        arrival.animateTo(1f,spring(23f/(2*kotlin.math.sqrt(130f)),130f))
                    }
                }
                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        // A property-only translation avoids relaying out the whole page on every frame.
                        translationY=(1f-arrival.value)*9.dp.toPx()
                    }){
                        key(tab,school.profile.id) {
                            states.SaveableStateProvider("page-$tab-${school.profile.id}") {
                                when(tab) {
                                    0 -> key(t.id) { PrototypeHome(now,balance,refreshingCard,::refreshCardBalanceNow,Modifier.fillMaxSize(),
                                        {dialog="首页管理"},{locate();choose(1)},::action) }
                                    1 -> key(t.id) { WeekScreen(now,Modifier.fillMaxSize().padding(bottom=88.dp)) }
                                    2 -> CampusPages(false,balance,shower,dryer.getBoolean("signedIn"),vm.campusBalance ?: vm.walletBalance,::action)
                                    4 -> CampusPages(true,balance,shower,dryer.getBoolean("signedIn"),vm.campusBalance ?: vm.walletBalance,::action)
                                    3 -> com.hualala.linyu.card.BillCenter(a,vm,billSource,setSource,shower,dryer.getBoolean("signedIn"),launch)
                                }
                            }
                        }
                    }
                    WishDock(tab,{if(it==1) locate();choose(it)},Modifier.align(Alignment.BottomCenter))
                }
                DeskDialogs(a)
            }
        }
    }
}
