package com.hualala.linyu.course

import androidx.compose.foundation.*
import com.hualala.linyu.ui.cumulusCard
import com.hualala.linyu.ui.Orb
import com.hualala.linyu.ui.WarmGlyph
import com.hualala.linyu.ui.theme.Wishdrift
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.theme.AppColors
import com.hualala.linyu.ui.cumulusSky
import java.time.*
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

// Muted backgrounds are paired with separate text inks for legibility.
internal val daylight = listOf(0xfffce6d7,0xffd5f1e6,0xffebe4fc,0xffdceafb,0xfff9dfe8,0xfff8efcc)
internal val inks = listOf(0xff833d1e,0xff145e50,0xff574084,0xff26518b,0xff8a3657,0xff705614)
private val ruler = 30.dp
private val weekdays = "一二三四五六日"
@Composable internal fun weekPaper() = if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.Background else if(AppColors.isDark) Color(0xff171d24) else Color(0xfffcfdff)
@Composable internal fun weekInk() = if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.TextPrimary else if(AppColors.isDark) Color(0xffe8edf3) else Color(0xff1b2b3c)
@Composable internal fun weekQuiet() = if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.TextSecondary else if(AppColors.isDark) Color(0xffa9b5c3) else Color(0xff657386)
@Composable internal fun weekAccent() = if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.Accent else if(AppColors.isDark) Color(0xff8be1cd) else Color(0xff117668)
@Composable internal fun blockInk(l:Lesson) =
    if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.TextPrimary
    else Color((if(AppColors.isDark)daylight else inks)[l.color])

internal fun Desk.refreshTable() {
    if (job != null) { msg("教务正在同步"); return }
    if(t.remote.isBlank()) dialog="导入课表"
    else job=WebJob(t.remote.first().digitToInt(),t.remote.substringAfter("/"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Desk.WeekScreen(now:LocalDateTime, modifier:Modifier) {
    val today=now.toLocalDate()
    val current=t.week(today)
    val requested=t.week(date).coerceIn(1,t.count)
    val pager=rememberPagerState(initialPage=requested-1) { t.count }
    var zoom by remember { mutableFloatStateOf(1f) }
    var optionsOpen by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    LaunchedEffect(requested) {
        if (pager.currentPage != requested-1) pager.scrollToPage(requested-1)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            if(page in 0 until t.count && page+1!=t.week(date)) date=t.date(page+1,1)
        }
    }
    val week=(pager.currentPage+1).coerceIn(1,t.count)
    val monday=t.date(week,1)
    val month=if(week==current) today.monthValue else monday.monthValue
    val ink=weekInk()
    val accent=weekAccent()
    val cumulus = com.hualala.linyu.ui.theme.LocalCumulusEnabled.current
    CompositionLocalProvider(LocalContentColor provides ink) {
        Column(if(cumulus) modifier.padding(horizontal=16.dp) else modifier.background(weekPaper())) {
            Row(Modifier.fillMaxWidth().padding(horizontal=3.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable {
                    date=t.date(week,1)
                    dialog="跳转"
                }) {
                    Text("${month} 月",Modifier.padding(start=2.dp,top=3.dp),style=Wishdrift.RowTitle,color=accent,maxLines=1)
                    Spacer(Modifier.height(9.dp))
                    Text("第 $week 周",fontSize=if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<365)23.sp else 28.sp,lineHeight=36.sp,fontWeight=FontWeight.Bold,maxLines=1)
                }
                Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(week!=current && current in 1..t.count) {
                            TextButton({scope.launch{pager.animateScrollToPage(current-1)}},contentPadding=PaddingValues(3.dp)) {
                                Text("本周",fontSize=12.sp,color=accent)
                            }
                        }
                Box {
                    Orb("课表更多操作",WarmGlyph.MORE){optionsOpen=true}
                    DropdownMenu(expanded=optionsOpen,onDismissRequest={optionsOpen=false},
                        containerColor=if(cumulus) AppColors.SolidSurface else weekPaper(),
                        shape=if(cumulus) com.hualala.linyu.ui.theme.Wishdrift.Card else RoundedCornerShape(16.dp)) {
                        listOf("刷新课表" to Icons.Default.Refresh,"搜索课程" to Icons.Default.Search,
                            "学期管理" to Icons.Default.DateRange,"课表设置" to Icons.Default.Settings,
                            "原子岛与组件" to Icons.Default.Notifications).forEach { (name,icon) ->
                            DropdownMenuItem(text={Text(name)},leadingIcon={Icon(icon,null,tint=accent)},
                                onClick={
                                    optionsOpen=false
                                    if(name=="刷新课表")refreshTable() else dialog=name
                                })
                        }
                    }
                }
                    Orb("添加或导入课程",WarmGlyph.PLUS){dialog="导入课表"}
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        Orb("上一周",WarmGlyph.PREV){scope.launch{pager.animateScrollToPage((week-2).coerceAtLeast(0))}}
                        Orb("下一周",WarmGlyph.CHEV){scope.launch{pager.animateScrollToPage(week.coerceAtMost(t.count-1))}}
                    }
                }
            }
            if(current !in 1..t.count) {
                Text(if(current<1)"本学期将于 "+t.start+" 开始" else "本学期已结束",
                    Modifier.padding(start=16.dp,bottom=5.dp),fontSize=12.sp,color=weekQuiet())
            }
            PullToRefreshBox(isRefreshing=job?.quiet==true,onRefresh={refreshTable()},
                modifier=Modifier.fillMaxWidth().weight(1f).then(if(cumulus) Modifier.cumulusCard().padding(vertical=12.dp) else Modifier)) {
                HorizontalPager(state=pager,modifier=Modifier.fillMaxSize(),key={it}) { page ->
                    val start=t.date(page+1,1)
                    val days=t.columns(start,o)
                    Column(Modifier.fillMaxSize().padding(start=3.dp,end=6.dp,bottom=5.dp)) {
                        DayLabels(start,days,today)
                        WeekGrid(start,days,now,zoom,{zoom=it},Modifier.fillMaxWidth().weight(1f))
                    }
                }
                if(t.lessons.isEmpty()) {
                    Surface(Modifier.align(Alignment.Center).padding(16.dp),shape=RoundedCornerShape(18.dp),
                        color=weekPaper(),shadowElevation=3.dp) {
                        Column(Modifier.padding(horizontal=24.dp,vertical=18.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            Text("还没有课程",fontSize=17.sp,fontWeight=FontWeight.Bold,color=ink)
                            Text("点右上角 ＋ 导入或添加课程",fontSize=13.sp,color=weekQuiet())
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun DayLabels(start:LocalDate, days:Int, today:LocalDate) {
    val accent=weekAccent()
    Row(Modifier.fillMaxWidth().height(62.dp),verticalAlignment=Alignment.CenterVertically) {
        Spacer(Modifier.width(ruler))
        repeat(days) { i ->
            val day=start.plusDays(i.toLong())
            val chosen=day==today
            Column(Modifier.weight(1f).padding(horizontal=1.dp).fillMaxHeight()
                .background(if(chosen)accent else Color.Transparent,RoundedCornerShape(13.dp)),
                verticalArrangement=Arrangement.spacedBy(3.dp,Alignment.CenterVertically),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Text(weekdays[i].toString(),color=if(chosen)weekPaper() else weekQuiet(),fontSize=13.sp)
                Text(day.dayOfMonth.toString(),fontSize=14.sp,fontWeight=FontWeight.Bold,color=if(chosen)weekPaper() else weekInk())
            }
        }
    }
}

// Consume only two-finger gestures, before the pager or vertical scroll can claim them.
private fun Modifier.pinch(scale:(Float,Float)->Unit) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
        var multiple=false
        do {
            val event=awaitPointerEvent(PointerEventPass.Initial)
            val fingers=event.changes.count { it.pressed }
            if(fingers>=2){
                multiple=true
                val center=event.calculateCentroid(useCurrent=false)
                val delta=event.calculateZoom()
                if(center!=Offset.Unspecified && delta!=1f) scale(delta,center.y)
            }
            if(multiple) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

// Let the unscaled viewport determine row height. Native scroll is enabled only
// after magnification, and the weekday header stays outside the scroll area.
@Composable private fun Desk.WeekGrid(
    start:LocalDate, days:Int, now:LocalDateTime, zoom:Float,
    setZoom:(Float)->Unit, modifier:Modifier
) {
    val term=t
    val today=now.toLocalDate()
    val dayIndex=if(today.monday()==start) today.dayOfWeek.value-1 else -1
    val marker=if(dayIndex in 0 until days)term.marker(now.toLocalTime()) else null
    val scroll=rememberScrollState()
    val scale by rememberUpdatedState(zoom)
    val scope=rememberCoroutineScope()
    val accent=weekAccent()
    val ink=weekInk()
    val muted=weekQuiet()
    val line=muted.copy(alpha=0.12f)
    val columns=remember(term,start,days){List(days){term.stacks(start.plusDays(it.toLong()))}}
    BoxWithConstraints(modifier.pinch{ratio,focus->
        val old=scale
        val next=zoomBy(old,ratio)
        if(next!=old){
            val offset=((scroll.value+focus)*next/old-focus).toInt().coerceAtLeast(0)
            setZoom(next)
            scope.launch {
                withFrameNanos { }
                scroll.scrollTo(offset)
            }
        }
    }) {
        val total=maxHeight*zoom
        val row=total/term.slots.size
        val width=(maxWidth-ruler)/days
        val labelSize=if(row>=58.dp)13 else 11
        Box(Modifier.fillMaxSize().verticalScroll(scroll,enabled=zoom>1f)){
            Box(Modifier.fillMaxWidth().height(total)) {
                if(dayIndex in 0 until days) Box(Modifier.offset(x=ruler+width*dayIndex).width(width)
                    .fillMaxHeight().background(accent.copy(alpha=.045f),RoundedCornerShape(9.dp)))
                Canvas(Modifier.fillMaxSize()){
                    val dy=size.height/term.slots.size
                    for(index in term.slots.indices){
                        val at=dy*index
                        drawLine(line,Offset(0f,at),Offset(size.width,at),1.dp.toPx())
                    }
                    for(index in 0 until days){
                        val left=ruler.toPx()+width.toPx()*index
                        drawLine(line.copy(alpha=.055f),Offset(left,0f),Offset(left,size.height),1.dp.toPx())
                    }
                }
                term.slots.forEachIndexed { index,slot ->
                    val onNow=marker!=null && now.toLocalTime()>=LocalTime.parse(slot.substringBefore('-')) &&
                        now.toLocalTime()<LocalTime.parse(slot.substringAfter('-'))
                    Column(Modifier.offset(y=row*index).size(ruler,row),verticalArrangement=Arrangement.Center,
                        horizontalAlignment=Alignment.CenterHorizontally) {
                        Text((index+1).toString(),fontSize=labelSize.sp,lineHeight=(labelSize+2).sp,
                            color=if(onNow)accent else ink,fontWeight=FontWeight.SemiBold,maxLines=1)
                        if(row>=28.dp && zoom>1.05f) Text(slot.substringBefore('-'),fontSize=9.sp,lineHeight=12.sp,
                            color=if(onNow)accent else muted,maxLines=1)
                        if(row>=43.dp && zoom>1.05f) Text(slot.substringAfter('-'),fontSize=9.sp,lineHeight=11.sp,
                            color=muted,maxLines=1)
                    }
                }
                columns.forEachIndexed { i,stacks ->
                    val day=start.plusDays(i.toLong())
                    for(stack in stacks){
                        val lesson=stack.primary
                        val first=row*(lesson.first-1)
                        val height=row*(lesson.last-lesson.first+1)
                        val left=ruler+width*i
                        val active=day==today && now.toLocalTime()>=term.begin(lesson) && now.toLocalTime()<term.end(lesson)
                        val past=day.atTime(term.end(lesson))<=now
                        val click={ open(lesson,day) }
                        // A translucent extension marks time covered only by the other
                        // entries of a partially overlapping group.
                        if(stack.first!=lesson.first || stack.last!=lesson.last) {
                            Box(Modifier.offset(left,row*(stack.first-1)).size(width,row*(stack.last-stack.first+1))
                                .padding(1.5.dp).clip(RoundedCornerShape(8.dp))
                                .background(blockInk(lesson).copy(alpha=.09f)).clickable(onClick=click))
                        }
                        CourseTile(lesson,stack.items.size-1,active || day==today,past,height,width,zoom,
                            term.begin(lesson).toString()+"–"+term.end(lesson),
                            Modifier.offset(left,first).size(width,height),click)
                    }
                }
                if(marker!=null){
                    val tint=if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) AppColors.Accent
                        else if(AppColors.isDark)Color(0xffff9a83) else Color(0xffe55743)
                    Canvas(Modifier.fillMaxSize()) {
                        val y=marker*size.height/term.slots.size
                        val x=ruler.toPx()+width.toPx()*dayIndex
                        drawLine(tint,Offset(x,y),Offset(x+width.toPx(),y),1.6.dp.toPx())
                        drawCircle(tint,3.dp.toPx(),Offset(x,y))
                    }
                }
            }
        }
    }
}

@Composable private fun CourseTile(
    l:Lesson, others:Int, active:Boolean, past:Boolean, height:Dp, width:Dp,
    zoom:Float, time:String, modifier:Modifier, click:()->Unit
){
    val dark=AppColors.isDark
    val paper=weekPaper()
    val ink=blockInk(l)
    val tint=if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current) {
        val dial = com.hualala.linyu.ui.theme.Wishdrift
        Color((if(dark) dial.CourseDark else dial.CourseLight)[l.color])
    } else Color((if(dark)inks else daylight)[l.color])
    val background=if(past)lerp(tint,paper,.38f) else tint
    val content=if(past)lerp(ink,weekQuiet(),.52f) else ink
    val shape=RoundedCornerShape(11.dp)
    val compact=width<53.dp
    val font=when { compact -> 11; zoom>1.55f -> 14; else -> 12 }
    val line=font+3
    val padding=if(compact) 3.dp else 5.dp
    val badgeHeight=if(others>0) 15 else 0
    val space=(height.value-10-badgeHeight).coerceAtLeast(0f)/LocalDensity.current.fontScale
    val showRoom=l.room.isNotBlank() && space>=line+12
    val showTeacher=zoom>1.08f && space>=line*4+25 && l.teacher.isNotBlank()
    val showTime=zoom>1.12f && space>=line*5+30
    val roomLines=if(space>=line*3+24)2 else 1
    val extra=(if(showRoom)roomLines*12+2 else 0)+(if(showTeacher)14 else 0)+(if(showTime)26 else 0)
    val lines=((space-extra)/line).toInt().coerceIn(1,5)
    val outline=if(active) Modifier.border(1.4.dp,weekAccent(),shape) else Modifier
    Box(modifier.padding(1.5.dp).clip(shape).background(background).then(outline)
        .semantics{contentDescription=l.label()+" "+time+if(others>0)"，另有 "+others+" 门重叠课程" else ""}
        .clickable(onClick=click).padding(horizontal=padding,vertical=3.dp)){
        Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
            if(others>0) Text("+$others",Modifier.align(Alignment.End).background(content.copy(alpha=.13f),
                RoundedCornerShape(5.dp)).padding(horizontal=4.dp),fontSize=10.sp,fontWeight=FontWeight.Bold,
                lineHeight=13.sp,color=content,maxLines=1)
            Text(l.name,color=content,textAlign=TextAlign.Center,fontSize=font.sp,lineHeight=line.sp,fontWeight=FontWeight.SemiBold,
                maxLines=lines,overflow=TextOverflow.Ellipsis)
            if(showRoom) Text(l.room,Modifier.padding(top=2.dp),color=content.copy(alpha=.88f),
                fontSize=10.sp,lineHeight=12.sp,maxLines=roomLines,overflow=TextOverflow.Ellipsis)
            if(showTeacher) Text(l.teacher,color=content,fontSize=10.sp,lineHeight=13.sp,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            if(showTime) Text(if(compact || width<70.dp)time.replace("–","\n") else time,
                color=content,fontSize=10.sp,lineHeight=12.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
    }
}
