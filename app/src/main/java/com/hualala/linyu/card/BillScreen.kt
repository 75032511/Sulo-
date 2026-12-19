package com.hualala.linyu.card

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.*
import java.time.*
import java.time.format.DateTimeFormatter

internal fun pickDate(ctx: Context, initial: LocalDate, earliest: LocalDate?, latest: LocalDate, accept:(LocalDate)->Unit) {
    DatePickerDialog(ctx,{_,y,m,d -> accept(LocalDate.of(y,m+1,d)) },
        initial.year,initial.monthValue-1,initial.dayOfMonth).apply {
        datePicker.maxDate = latest.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (earliest!=null) datePicker.minDate = earliest.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        setTitle(if (earliest==null) "选择开始日期" else "选择结束日期")
    }.show()
}

@Composable private fun PeriodPicker(s: CardSession, today: LocalDate) {
    val ctx = LocalContext.current
    val w = s.book.window
    Choice(PeriodTab.entries.map { it.title },w.kind.ordinal,true) { index ->
        val kind = PeriodTab.entries[index]
        if(kind==PeriodTab.CUSTOM) {
            pickDate(ctx,w.range.start,null,today) { first ->
                pickDate(ctx,maxOf(first,w.range.end),first,today) { last ->
                    s.bill(Window(kind,Span(first,last)))
                }
            }
        } else if (kind!=w.kind) s.bill(period(kind,today,today))
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        IconButton({s.bill(w.move(-1,today))},Modifier.semantics { contentDescription="上一期" }) {
            Text("‹",fontSize=27.sp)
        }
        Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
            Text(w.label(),fontWeight=FontWeight.SemiBold,fontSize=if(w.label().length>15) 13.sp else 17.sp)
        }
        IconButton({s.bill(w.move(1,today))},Modifier.semantics { contentDescription="下一期" },
            enabled=w.range.end<today) { Text("›",fontSize=27.sp) }
    }
}

@Composable private fun Metric(title:String, value:String, modifier: Modifier) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(title,fontSize=12.sp,color=AppColors.TextSecondary)
        Text(value,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
    }
}

@Composable private fun DayRow(r: Record) {
    Row(Modifier.fillMaxWidth().background(AppColors.SolidSurface,RoundedCornerShape(15.dp))
        .padding(13.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=8.dp)) {
            Text(r.detail,maxLines=2,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium,fontSize=15.sp)
            val type = when { r.expense -> "消费"; r.recharge -> "充值"; else -> "其他 · 不计入收支" }
            Text(r.time.drop(11).take(8)+"   "+type,fontSize=12.sp,color=AppColors.TextSecondary)
        }
        val sign = when { r.expense -> "−"; r.recharge -> "+"; else -> "" }
        Text(sign+money(r.cents),fontWeight=FontWeight.Bold,
            color=if (r.recharge && LocalCumulusEnabled.current) AppColors.Accent
                    else if(r.recharge) AppColors.Success else AppColors.TextPrimary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun BillScreen(s: CardSession) {
    val book = s.book
    val w = book.window
    val history = book.history
    val today = LocalDate.now(zone)
    val view = remember(w,history,today) { Overview(w,history,today) }
    var mode by remember { mutableIntStateOf(0) }
    var filter by remember { mutableIntStateOf(0) }
    var picked by remember(w) { mutableStateOf<Span?>(null) }
    val selected = picked
    val groups = remember(view,filter,selected) {
        view.rows.filter { row ->
            (selected==null || row.date in selected) &&
                (filter==0 || filter==1 && row.expense || filter==2 && row.recharge)
        }.groupBy { it.date }
    }
    val known = view.complete || view.rows.isNotEmpty()
    val state = rememberLazyListState()
    LaunchedEffect(w) { state.scrollToItem(0) }
    PullToRefreshBox(isRefreshing=book.syncing && history.updated!=0L,
        onRefresh={ if(!book.syncing) s.bill() },modifier=Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal=if(LocalCumulusEnabled.current) Wishdrift.Margin else 14.dp),state=state,
            contentPadding=PaddingValues(top=4.dp,bottom=18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item { PeriodPicker(s,today) }
            if (book.syncing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (book.warning.isNotBlank() || book.message.isNotBlank()) item {
                val time = Instant.ofEpochMilli(history.updated).atZone(zone)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                Text(listOfNotNull(book.warning.takeIf { it.isNotEmpty() },
                    if(history.updated>0 && book.warning.isNotBlank()) "上次更新 $time" else null,
                    book.message.takeIf { it.isNotEmpty() }).joinToString(" · "),fontSize=13.sp,color=AppColors.Warning)
            }
            item { Panel {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (view.complete) "总消费" else "已加载消费",fontSize=14.sp,color=AppColors.TextSecondary)
                        Text(if(known) money(view.sum.spent) else "—",
                            style=Wishdrift.Display.copy(fontFeatureSettings="tnum"),color=AppColors.TextPrimary)
                    }
                    Column(horizontalAlignment=Alignment.End) {
                        Text("较上期",fontSize=12.sp,color=AppColors.TextSecondary)
                        Text(view.change ?: "暂无对比",fontSize=14.sp,fontWeight=FontWeight.Medium)
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                    Metric("总充值",if(known) money(view.sum.added) else "—",Modifier.weight(1.2f))
                    Metric("日均消费",if(view.complete) money(view.sum.average(view.range.days)) else "—",Modifier.weight(1.2f))
                    Metric("消费笔数",if(known) view.sum.count.toString() else "—",Modifier.weight(.85f))
                }
                if (!view.complete) Text(if (book.syncing) "正在获取账单，统计尚未完成"
                    else "明细未取全，仅统计已加载部分。缺失日期用短横线标示。",fontSize=12.sp,color=AppColors.Warning)
                HorizontalDivider(color=AppColors.Background)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("收支趋势",Modifier.weight(1f),fontWeight=FontWeight.Bold)
                    Choice(listOf("柱状图","折线图"),if(book.chartLine) 1 else 0) { book.selectLine(it==1) }
                }
                Choice(listOf("消费","充值","收支对比"),mode,true) { mode=it }
                if (history.updated != 0L) {
                    if (LocalCumulusEnabled.current && !book.chartLine && mode != 2) {
                        val bars = remember(view.points, mode) {
                            view.points.map { point ->
                                val record = point.sum
                                com.hualala.linyu.ui.MorphBar(point.label, point.span.caption(),
                                    if (record == null) emptyList()
                                    else listOf(if (mode == 0) record.spent else record.added))
                            }
                        }
                        com.hualala.linyu.ui.WishSpendingBars(bars, view.points.indexOfFirst { it.span == selected }) {
                            picked = view.points.getOrNull(it)?.span
                        }
                    } else {
                        Trend(view.points,mode,book.chartLine,selected) { picked=if(it==picked) null else it }
                    }
                    if (selected!=null) {
                        val value = view.points.first { it.span==selected }.sum
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(selected.caption(),fontSize=12.sp)
                                Text(if (value==null) "数据不完整" else "消费 "+money(value.spent)+"  充值 "+money(value.added),
                                    fontSize=13.sp,color=AppColors.Accent)
                            }
                            Minor("清除选择") { picked=null }
                        }
                    }
                } else Text(if (book.syncing) "正在同步账单…" else "暂无本地账单",fontSize=14.sp)
            } }
            if (!book.syncing && (book.warning.isNotEmpty() || !history.covers(view.previous) || !view.complete)) item {
                Minor(if(book.warning.isNotEmpty()) "重新同步" else "继续加载历史账单") { s.bill() }
            }
            item {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("账单明细",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=17.sp)
                    Choice(listOf("全部","消费","充值"),filter) { filter=it }
                }
            }
            if (groups.isEmpty() && !book.syncing) item {
                Text(if (view.complete) "这段时间暂无符合条件的账单" else "已加载范围内暂无匹配记录",
                    color=AppColors.TextSecondary,fontSize=14.sp)
            }
            groups.forEach { (date,rows) ->
                item(key=date.toString()) {
                    val daily = amounts(rows)
                    Column(Modifier.fillMaxWidth().padding(top=6.dp)) {
                        Text(date.toString(),fontWeight=FontWeight.Medium,fontSize=14.sp)
                        Text("小计  消费 "+money(daily.spent)+"   充值 "+money(daily.added),
                            fontSize=12.sp,color=AppColors.TextSecondary)
                    }
                }
                items(rows) { DayRow(it) }
            }
            if (history.updated!=0L && !book.syncing) item {
                Text("仅展示学校可查询的记录 · 下拉刷新",fontSize=12.sp,color=AppColors.TextSecondary)
            }
        }
    }
}
