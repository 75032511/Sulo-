package com.hualala.linyu.card

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hualala.linyu.BuildConfig
import com.hualala.linyu.ui.*
import com.hualala.linyu.ui.theme.*
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

private val accounts=listOf("校园卡","洗澡","吹风")
private val periods=listOf("近七天","近30天","近90天","日","周","月","年","自定义")
private fun dateText(d:LocalDate)="${d.monthValue}月${d.dayOfMonth}日"
internal fun ledgerWindow(i:Int,now:LocalDate):Window=when(i) {
    4->period(PeriodTab.WEEK,now,now)
    5->period(PeriodTab.MONTH,now,now)
    6->period(PeriodTab.YEAR,now,now)
    else->Window(PeriodTab.CUSTOM,Span(now.minusDays(when(i){0->6;1->29;2->89;else->0}),now))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun BillCenter(activity:Activity,vm:MainViewModel,source:Int,change:(Int)->Unit,
    shower:Boolean,wind:Boolean,launchService:(String)->Unit) {
    val p=CumulusPalette
    val now=LocalDate.now(zone)
    var kind by rememberSaveable{mutableIntStateOf(0)}
    var window by rememberSaveable { mutableStateOf(ledgerWindow(0,now).range.let { "${it.start}|${it.end}" }) }
    val range=remember(window){Span(LocalDate.parse(window.substringBefore('|')),LocalDate.parse(window.substringAfter('|')))}
    val selectedWindow=Window(ledgerWindow(kind,now).kind,range)
    fun switch(i:Int,span:Span){kind=i;window="${span.start}|${span.end}"}
    var picker by remember{mutableStateOf(false)}
    var refresh by remember{mutableIntStateOf(0)}
    var pages by remember{mutableIntStateOf(1)}
    var income by rememberSaveable(source){mutableStateOf(false)}
    var line by rememberSaveable(source){mutableStateOf(false)}
    var detail by remember(source,window,income){mutableStateOf<LedgerItem?>(null)}
    var picked by remember(source,kind,window,income){mutableIntStateOf(-1)}
    var all by remember(source,window,income){mutableStateOf(false)}
    val scroll=rememberLazyListState()
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var orders by remember(source){mutableStateOf<WindHistory?>(null)}
    var waiting by remember(source){mutableStateOf(false)}
    var failed by remember(source){mutableStateOf(false)}
    val card=remember(source){if(source==0)CardSession(activity.applicationContext,scope,1,true).also{it.book.window=selectedWindow} else null}
    DisposableEffect(owner,source){
        val flag=WindowManager.LayoutParams.FLAG_SECURE
        val added=!BuildConfig.ALLOW_SCREENSHOTS && activity.window.attributes.flags and flag==0
        if(added)activity.window.addFlags(flag)
        val obs=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME) {
                card?.resume()
                if(source==2)refresh++
            }
            if(event==Lifecycle.Event.ON_PAUSE) {
                card?.pause()
                if(source==2){orders=null;detail=null;all=false}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose{owner.lifecycle.removeObserver(obs);card?.dispose();if(added)activity.window.clearFlags(flag)}
    }
    LaunchedEffect(card?.logged){if(card?.logged==true)line=card.book.chartLine}
    LaunchedEffect(source,window){if(scroll.firstVisibleItemIndex>0)scroll.scrollToItem(0)}
    LaunchedEffect(source,window,refresh){
        if(card!=null){
            if(card.logged)card.bill(selectedWindow) else card.book.window=selectedWindow
        }
    }
    LaunchedEffect(source,shower,wind,pages,refresh){
        if(source==1 && shower){vm.loadBills();vm.loadUnpaidBills()}
        if(source==2 && wind){
            waiting=true
            failed=false
            try {
                orders=runInterruptible(Dispatchers.IO){WindOrders.read(pages)}
            } catch(e:CancellationException){throw e}
            catch(_:Exception){failed=true;orders=null}
            finally {waiting=false}
        }
    }
    val history=card?.book?.history ?: History()
    val logged=when(source){0->card?.logged==true;1->shower;else->wind}
    val loading=when(source){0->card?.loading==true || card?.book?.syncing==true;1->vm.isLoadingBills;else->waiting}
    val entries=remember(source,history,vm.billHistory,vm.unpaidBills,vm.unpaidVerified,orders,logged) {
        if(!logged) emptyList() else when(source){
            0->history.rows.map{it.asEntry()}
            1->{
                val unpaid=vm.unpaidConsumeDates
                vm.billHistory.mapNotNull{row->
                    val primary=vm.isDefaultProjectBill(row)
                    waterEntry(row,primary && row.consumeBillDTO.consumeDate in unpaid,primary && vm.unpaidVerified)
                }
            }
            else->orders?.rows.orEmpty()
        }
    }
    val rows=remember(entries,range,income){entries.filter{it.date in range && it.income==income}}
    val visible=rows.filter{it.counted && !it.pending}
    val groups=visible.groupBy{it.category}.mapValues{it.value.sumOf{e->e.cents?:0L}}.toList().sortedByDescending{it.second}
    val months=vm.verifiedBillMonths
    val badWater=source==1 && (vm.billRefreshFailed || vm.isLoadingBills || vm.billHistory.size!=entries.size)
    fun covers(span:Span)=logged && when(source){
        0->history.covers(span)
        1->!badWater && span.days<=124 && generateSequence(YearMonth.from(span.start)){it.plusMonths(1)}
            .takeWhile{it<=YearMonth.from(span.end)}.all{it in months}
        else->orders?.covers(span)==true
    }
    val complete=covers(range) && visible.none{it.cents==null}
    val known=complete || visible.any{it.cents!=null}
    val total=visible.sumOf{it.cents?:0L}
    val buckets=remember(kind,range,entries,months,badWater,orders,history,income,logged){
        ledgerBuckets(range,visible,groups.map{it.first},kind in 0..2,::covers)
    }
    val selection=buckets.getOrNull(picked)?.span
    var category by remember(source,window,income){mutableStateOf<String?>(null)}
    val display=rows.filter{(selection==null || it.date in selection) && (category==null || it.category==category)}
    val pending=rows.count{it.pending}
    val statusKnown=source!=1 || (vm.unpaidVerified && rows.all{it.water?.let(vm::isDefaultProjectBill)==true})
    val count=visible.size+pending
    val fraction=if(count>0 && statusKnown)(count-pending).coerceAtLeast(0).toFloat()/count else 0f
    val metric=if(count>0 && statusKnown) java.math.BigDecimal.valueOf((fraction*100).toDouble())
        .setScale(1,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+"%" else "—"
    val caption=when{income->"充值";source==0->"已入账";source==2->"已完成";!statusKnown->"待核实";else->"已结算"}
    val previous=selectedWindow.previous(now)
    val priorEntries=entries.filter{it.date in previous && it.income==income && !it.pending && it.counted}
    val comparisonText=if(complete && covers(previous) && priorEntries.none{it.cents==null})
        comparison(total,priorEntries.sumOf{it.cents?:0L}) else null
    val action=when(source){0->"校园卡账单";1->"洗澡账单";else->"吹风订单"}
    val label=if(income)"充值" else "消费"
    val rangeTitle=if(range.end==now)listOf("近七天","近30天","近90天","当日","当周","当月","当年","区间")[kind] else "所选时段"
    val notice=when{
        !logged && !loading->"登录${accounts[source]}后查看账单"
        source==0 && card?.book?.warning?.isNotBlank()==true -> card.book.warning
        failed->"暂时无法同步吹风订单，可打开原订单查看"
        badWater && !loading->"部分用水账单未能更新"
        !complete && !loading->"仅统计已获取的记录，缺失时段以横线标注"
        else->""
    }
    PullToRefreshBox(isRefreshing=loading && entries.isNotEmpty(),onRefresh={if(!loading)refresh++},
        modifier=Modifier.fillMaxSize()){
        LazyColumn(state=scroll,modifier=Modifier.fillMaxSize().padding(horizontal=18.dp),
            contentPadding=PaddingValues(top=12.dp,bottom=110.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            item {
                Column {
                    Row(horizontalArrangement=Arrangement.spacedBy(2.dp)){
                        accounts.forEachIndexed{i,title->
                            Text(title,Modifier.clip(Wishdrift.Pill).background(if(i==source)p.tile else Color.Transparent)
                                .clickable{if(i!=source) change(i)}.padding(horizontal=14.dp,vertical=9.dp),
                                style=Wishdrift.RowTitle,color=if(i==source)p.link else p.secondary)
                        }
                    }
                    Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically){
                        Text("账单中心",Modifier.weight(1f),style=Wishdrift.Display.copy(fontSize=29.sp))
                        Box {
                            Row(Modifier.shadow(6.dp,Wishdrift.Pill,spotColor=Wishdrift.Shadow.copy(.45f))
                                .background(p.surface).clickable{picker=true}.padding(horizontal=13.dp,vertical=10.dp),
                                horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically){
                                WarmIcon(WarmGlyph.CALENDAR,p.ink,Modifier.size(16.dp))
                                Text(periods[kind],style=Wishdrift.Tag)
                                WarmIcon(WarmGlyph.CHEV,p.ink,Modifier.size(13.dp).rotate(90f))
                            }
                            DropdownMenu(picker,{picker=false},containerColor=p.surface,shape=Wishdrift.Tile){
                                periods.forEachIndexed{i,title->DropdownMenuItem(text={Text(title)},onClick={
                                    picker=false
                                    if(i==7) pickDate(activity,range.start,null,now){a->
                                        pickDate(activity,maxOf(a,range.end),a,now){b->switch(7,Span(a,b))}
                                    } else switch(i,ledgerWindow(i,now).range)
                                })}
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().cobaltHero().padding(horizontal=20.dp,vertical=18.dp).heightIn(min=139.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
                        Text((if(complete)rangeTitle else if(known)"已加载" else rangeTitle)+label,style=Wishdrift.RowTitle,color=Color.White)
                        if(known) RollingFen(total) else Text("¥ —",style=Wishdrift.Display,color=Color.White)
                        val dates=if(range.start.year!=now.year)range.caption() else if(range.days==1L)dateText(range.start)
                            else dateText(range.start)+" – "+dateText(range.end)
                        RollingLabel(dates,340,5,Color.White,Wishdrift.Meta)
                        Text(if(!logged)"登录查看 ›" else if(!known)"查看明细 ›" else "共 ${rows.size} 笔"+(if(pending>0)" · ${pending} 笔待付" else "")+"  ›",
                            Modifier.clickable{if(logged)all=true else launchService(action)}.padding(vertical=4.dp),style=Wishdrift.RowTitle,color=Color.White)
                    }
                    WishRing(fraction,metric,caption)
                }
            }
            
            if(loading && entries.isEmpty())item{LinearProgressIndicator(Modifier.fillMaxWidth())}
            if(notice.isNotEmpty())item{
                Row(Modifier.fillMaxWidth().cumulusCard().padding(horizontal=14.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(notice,Modifier.weight(1f),style=Wishdrift.Meta,color=p.secondary)
                    TextButton({when{!logged || failed->launchService(action);source==2 && orders?.exhausted==false->pages++;else->refresh++}}){
                        Text(when{!logged->"登录";failed->"原订单";source==2->"加载更多";else->"刷新"})
                    }
                }
            }
            item(key="trend") {
                Column(Modifier.fillMaxWidth().cumulusCard().padding(horizontal=16.dp,vertical=12.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(label+"趋势",Modifier.weight(1f),style=Wishdrift.Section.copy(fontSize=18.sp))
                        TextButton({line=!line;card?.book?.selectLine(line)},contentPadding=PaddingValues(3.dp)){
                            Text(if(line)"折线图 ﹀" else "柱状图 ﹀",style=Wishdrift.RowTitle)
                        }
                    }
                    WishSpendingBars(buckets.map{it.bar},picked,line){picked=it}
                    RangePills(kind.takeIf {range.end==now} ?: -1){i->switch(i,ledgerWindow(i,now).range)}
                    if(selection!=null)Row(verticalAlignment=Alignment.CenterVertically){
                        Text(selection.caption(),Modifier.weight(1f),style=Wishdrift.Meta)
                        TextButton({all=true}){Text("明细")}
                        TextButton({picked=-1}){Text("清除")}
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().cumulusCard().padding(horizontal=16.dp,vertical=10.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(if(source==2)"按设备" else label+"分类",Modifier.weight(1f),style=Wishdrift.Section.copy(fontSize=18.sp))
                        TextButton({all=true},contentPadding=PaddingValues(3.dp)){Text("明细 ›",style=Wishdrift.RowTitle)}
                    }
                    if(groups.isEmpty())Text(if(loading)"同步中…" else if(complete)"本期没有$label" else "暂无可统计记录",
                        Modifier.padding(bottom=14.dp),style=Wishdrift.Body,color=p.secondary)
                    groups.take(5).forEachIndexed{i,(title,sum)->
                        Row(Modifier.fillMaxWidth().clickable{category=title;picked=-1;all=true}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(11.dp)){
                            if(source!=0) com.hualala.linyu.course.CampusArt(source-1,Modifier.size(39.dp).clip(Wishdrift.Tile))
                            else CumulusIconTile(when(title){"餐饮"->WarmGlyph.BOWL;"超市"->WarmGlyph.STORE;else->WarmGlyph.BAG})
                            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(7.dp)){
                                Row{Text(title,Modifier.weight(1f),style=Wishdrift.RowTitle,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    RollingLabel(money(sum),280,5,p.ink,Wishdrift.Meta)}
                                val ratio by animateFloatAsState(if(total>0)sum.toFloat()/total else 0f,
                                    spring(MorphMotion.uiRatio,MorphMotion.UiStiffness),label="占比$i")
                                Box(Modifier.fillMaxWidth().height(6.dp).background(p.tile,Wishdrift.Pill)){
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(ratio.coerceIn(0f,1f)).background(p.link,Wishdrift.Pill))
                                }
                            }
                        }
                    }
                }
            }
            if(comparisonText!=null)item {
                Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("较上期",style=Wishdrift.Meta,color=p.secondary)
                    RollingLabel(comparisonText,320,6,p.link,Wishdrift.Tag)
                }
            }
            if(source==0)item{
                Row(Modifier.fillMaxWidth().background(p.surface.copy(.6f),Wishdrift.Pill).padding(4.dp)){
                    listOf("消费","充值").forEachIndexed{i,name->Box(Modifier.weight(1f).clip(Wishdrift.Pill)
                        .background(if(income==(i==1))p.surface else Color.Transparent).clickable{income=i==1}.padding(9.dp),contentAlignment=Alignment.Center){
                        Text(name,color=if(income==(i==1))p.link else p.secondary,style=Wishdrift.RowTitle)
                    }}
                }
            }
            item {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    TextButton({switch(kind,selectedWindow.move(-1,now).range)}){Text("‹ 上期")}
                    TextButton({launchService(action)}){Text(when(source){0->"收支对比";1->"钱包与代扣";else->"订单操作"})}
                    TextButton({switch(kind,selectedWindow.move(1,now).range)},enabled=range.end<now){Text("下期 ›")}
                }
            }
            items(display.take(10)){entry->LedgerRow(entry){detail=entry}}
            if(display.size>10)item{TextButton({all=true}){Text("查看全部 ${display.size} 笔")}}
        }
    }
    if(all || detail!=null) ModalBottomSheet(onDismissRequest={all=false;detail=null;category=null},containerColor=p.surface) {
        val item=detail
        if(item==null){
            Text(category?.plus("明细") ?: "账单明细",Modifier.padding(horizontal=20.dp),style=Wishdrift.Section)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=520.dp).padding(horizontal=18.dp),contentPadding=PaddingValues(vertical=14.dp)){
                if(display.isEmpty())item{Text("该时段没有可显示的记录",style=Wishdrift.Body)}
                items(display){entry->LedgerRow(entry){detail=entry}}
            }
        } else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp).padding(bottom=24.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(13.dp)){
            Text("账单详情",style=Wishdrift.Section)
            CumulusIconTile(when(source){0->WarmGlyph.CARD;1->WarmGlyph.SHOWER;else->WarmGlyph.WIND})
            Text(item.name,style=Wishdrift.RowTitle)
            Text(entryMoney(item),style=Wishdrift.Display)
            Text(item.status,Modifier.background(if(item.pending)p.warnFill else p.tile,Wishdrift.Pill).padding(10.dp,5.dp),color=if(item.pending)AppColors.Warning else p.link)
            HorizontalDivider(color=p.hairline.copy(.4f))
            listOf("消费类型" to item.category,"所属账户" to accounts[source],"交易时间" to item.time,"订单号" to item.number).forEach{(k,v)->
                if(v.isNotBlank()) Row{Text(k,Modifier.weight(1f),style=Wishdrift.Meta,color=p.secondary);Text(v,style=Wishdrift.Meta)}
            }
            if(source==2 || item.pending) TextButton({launchService(action)}){Text(if(source==2)"打开订单操作" else "前往钱包处理")}
            Button({detail=null},Modifier.fillMaxWidth().height(52.dp)){Text(if(all)"返回明细" else "完成")}
        }
    }
}

private fun entryMoney(item:LedgerItem):String = item.cents?.let{
    (if(item.income)"+" else if(item.counted && !item.pending)"−" else "")+money(it)
} ?: "—"

@Composable private fun LedgerRow(item:LedgerItem,click:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(10.dp)){
        CumulusIconTile(WarmGlyph.BILL)
        Column(Modifier.weight(1f)){
            Text(item.name,style=Wishdrift.RowTitle,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text(item.time.take(16)+" · "+item.status,style=Wishdrift.Meta,color=if(item.pending)AppColors.Warning else AppColors.TextSecondary)
        }
        Text(entryMoney(item),style=Wishdrift.RowTitle)
        WarmIcon(WarmGlyph.CHEV,AppColors.TextSecondary,Modifier.size(14.dp))
    }
}

@Composable private fun RangePills(selected:Int,change:(Int)->Unit) {
    val p=CumulusPalette
    val offset by animateFloatAsState(selected.coerceIn(0,2).toFloat(),
        spring(MorphMotion.uiRatio,MorphMotion.UiStiffness),label="统计区间")
    Box(Modifier.fillMaxWidth().padding(top=4.dp),contentAlignment=Alignment.Center) {
        Box(Modifier.clip(Wishdrift.Pill).background(p.haze.copy(.58f)).padding(3.dp)){
            if(selected in 0..2) Box(Modifier.offset(x=60.dp*offset).size(60.dp,32.dp)
                .shadow(2.dp,Wishdrift.Pill).background(p.surface))
            Row {
                listOf("7 天","30 天","90 天").forEachIndexed{i,name->
                    Box(Modifier.size(60.dp,32.dp).clip(Wishdrift.Pill).clickable{change(i)},contentAlignment=Alignment.Center){
                        Text(name,style=Wishdrift.Tag,color=if(i==selected)p.link else p.secondary)
                    }
                }
            }
        }
    }
}
