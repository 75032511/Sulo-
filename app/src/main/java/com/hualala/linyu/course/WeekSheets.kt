package com.hualala.linyu.course

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal val weekSheets=setOf("导入课表","课程详情","跳转","搜索课程")
private val shortDate=DateTimeFormatter.ofPattern("M月d日")

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Desk.WeekSheets(close:()->Unit, pick:(String)->Unit) {
    key(dialog) {
        ModalBottomSheet(
            onDismissRequest=close,
            sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
            containerColor=weekPaper(),contentColor=weekInk(),
            scrimColor=Color(0xff192833).copy(alpha=.28f)
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max=580.dp)
                .verticalScroll(rememberScrollState()).padding(start=20.dp,end=20.dp,bottom=24.dp)) {
                when(dialog){
                    "导入课表" -> AddCourses(close,pick)
                    "跳转" -> WeekChooser(close)
                    "课程详情" -> Details()
                    "搜索课程" -> FindLesson()
                }
            }
        }
    }
}

@Composable private fun Heading(title:String,detail:String=""){
    Text(title,fontSize=21.sp,fontWeight=FontWeight.Bold,color=weekInk())
    if(detail.isNotEmpty()) Text(detail,Modifier.padding(top=4.dp),fontSize=13.sp,color=weekQuiet())
    Spacer(Modifier.height(13.dp))
}

@Composable private fun Choice(icon:ImageVector,title:String,hint:String,action:()->Unit){
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick=action)
        .padding(vertical=11.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(39.dp).background(weekAccent().copy(alpha=.09f),RoundedCornerShape(12.dp)),
            contentAlignment=Alignment.Center){Icon(icon,null,Modifier.size(21.dp),tint=weekAccent())}
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)){
            Text(title,fontWeight=FontWeight.Medium,fontSize=16.sp)
            Text(hint,fontSize=12.sp,lineHeight=17.sp,color=weekQuiet())
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=weekQuiet())
    }
}

@Composable private fun Desk.AddCourses(close:()->Unit,pick:(String)->Unit) {
    Heading("添加课程",school.profile.label+"  ·  "+t.name)
    Choice(Icons.Default.DateRange,"从昆工教务导入","呈贡本部、迎新城市学院"){dialog="昆工教务"}
    Choice(Icons.Default.Add,"手动添加课程","设置上课时间、地点和周次"){
        selected=Lesson(day=date.dayOfWeek.value,weeks=(1..t.count).toList(),last=minOf(2,t.slots.size))
        dialog="新增"
    }
    Choice(Icons.Default.AccountBox,"从 Excel 导入","支持 .xlsx 和 UTF-8 CSV"){
        close();pick("Excel")
    }
    Choice(Icons.Default.Refresh,"从 WakeUp 导入","选择分行 JSON 课表备份"){
        close();pick("WakeUp")
    }
}

@Composable private fun Desk.WeekChooser(close:()->Unit){
    val current=t.week(LocalDate.now())
    val chosen=t.week(date)
    Heading("选择教学周",t.name+"  ·  共 "+t.count+" 周")
    (1..t.count).chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            for(n in row){
                val accent=weekAccent()
                val bg=when(n){
                    chosen->accent
                    current->accent.copy(alpha=.13f)
                    else->weekQuiet().copy(alpha=.07f)
                }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(bg)
                    .clickable { date=t.date(n,1);close() }.padding(vertical=10.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(if(n==current)"本周" else "第"+n+"周",fontSize=14.sp,fontWeight=FontWeight.SemiBold,
                        color=if(n==chosen)weekPaper() else if(n==current)accent else weekInk())
                    Text(t.date(n,1).format(shortDate),fontSize=10.sp,
                        color=if(n==chosen)weekPaper() else weekQuiet())
                }
            }
            repeat(4-row.size){Spacer(Modifier.weight(1f))}
        }
    }
}

@Composable private fun Desk.FindLesson(){
    var search by remember { mutableStateOf("") }
    Heading("搜索课程")
    OutlinedTextField(value=search,onValueChange={search=it},modifier=Modifier.fillMaxWidth(),
        singleLine=true,placeholder={Text("课程名、教师或教室")},shape=RoundedCornerShape(14.dp),
        leadingIcon={Icon(Icons.Default.Search,null)})
    Spacer(Modifier.height(10.dp))
    val hits=remember(t,search){
        t.lessons.filter{ (it.name+" "+it.teacher+" "+it.room).contains(search.trim(),ignoreCase=true) }
            .sortedWith(compareBy({it.name},{it.day},{it.first}))
    }
    if(hits.isEmpty()) Text("没有匹配的课程",Modifier.padding(vertical=18.dp),color=weekQuiet())
    hits.forEach { l ->
        val w=t.week(date)
        val week=if(w in l.weeks)w else l.weeks.firstOrNull{it>=w}?:l.weeks.first()
        Row(Modifier.fillMaxWidth().clickable{open(l,t.date(week,l.day))}.padding(vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.size(5.dp,35.dp).background(blockInk(l),RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)){
                Text(l.name+(if(l.hidden)" · 已隐藏" else ""),fontWeight=FontWeight.SemiBold)
                Text("周"+"一二三四五六日"[l.day-1]+" "+l.first+"–"+l.last+" 节   "+l.room+"  "+l.teacher,
                    color=weekQuiet(),fontSize=13.sp)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=weekQuiet())
        }
    }
}

@Composable private fun InfoRow(label:String, value:String) {
    if(value.isBlank())return
    Row(Modifier.fillMaxWidth().padding(vertical=5.dp)){
        Text(label,Modifier.width(56.dp),color=weekQuiet(),fontSize=14.sp)
        Text(value,Modifier.weight(1f),fontSize=15.sp)
    }
}
@Composable private fun Desk.Details(){
    val l=selected
    val group=remember(t,date,l.id){t.stacks(date).firstOrNull{stack->stack.items.any{it.id==l.id}}}
    val w=t.week(date)
    val valid=w in l.weeks && date.dayOfWeek.value==l.day
    var menu by remember(l.id){mutableStateOf(false)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.width(5.dp).height(28.dp).background(blockInk(l),RoundedCornerShape(4.dp)))
        Text(l.name,Modifier.weight(1f).padding(horizontal=10.dp),
            fontSize=21.sp,lineHeight=27.sp,fontWeight=FontWeight.Bold)
        Box {
            IconButton({menu=true}){Icon(Icons.Default.MoreVert,"课程管理",Modifier.rotate(90f))}
            DropdownMenu(expanded=menu,onDismissRequest={menu=false},containerColor=weekPaper(),shape=RoundedCornerShape(14.dp)){
                val actions=buildList {
                    add("编辑课程");add("添加时段")
                    if(valid){add("单次调课");add("本次停课");add("补课")}
                    add("删除时段")
                }
                actions.forEach { action ->
                    DropdownMenuItem(
                        text={Text(action,color=if(action=="删除时段")MaterialTheme.colorScheme.error else weekInk())},
                        onClick={
                            menu=false
                            when(action){
                                "添加时段" -> {selected=l.copy(id=uid(),key="",source="手动");dialog="新增"}
                                "补课" -> {selected=l.copy(id=uid(),key="",source="补课",weeks=listOf(w));dialog="新增"}
                                "本次停课" -> dialog="确认停课"
                                "删除时段" -> dialog="确认删除"
                                else -> dialog=action
                            }
                        }
                    )
                }
            }
        }
    }
    val dateLabel=if(valid)date.format(shortDate)+"   " else ""
    Text(dateLabel+"周"+"一二三四五六日"[l.day-1]+"   第 "+l.first+"–"+l.last+" 节   "+t.begin(l)+"–"+t.end(l),
        color=blockInk(l),fontWeight=FontWeight.Medium,fontSize=14.sp,modifier=Modifier.padding(vertical=10.dp))
    InfoRow("教室",l.room.ifBlank{"待定"})
    InfoRow("教师",l.teacher)
    InfoRow("周次",l.weeks.joinToString("、"))
    InfoRow("备注",l.note)
    if(l.hidden || l.mute)InfoRow("状态",listOfNotNull("已隐藏".takeIf{l.hidden},"静默".takeIf{l.mute}).joinToString(" · "))
    if(group!=null && group.items.size>1){
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color=weekQuiet().copy(alpha=.15f))
        Text("时间重叠 · "+group.items.size+" 门课程",Modifier.padding(top=14.dp,bottom=5.dp),
            fontWeight=FontWeight.Bold,fontSize=16.sp)
        group.items.forEach { candidate ->
            val first=candidate.id==group.primary.id
            val chosen=candidate.id==l.id
            Row(Modifier.fillMaxWidth().padding(vertical=3.dp).clip(RoundedCornerShape(12.dp))
                .background(if(chosen)weekAccent().copy(alpha=.07f) else Color.Transparent)
                .clickable {selected=candidate}.padding(start=10.dp,end=4.dp,top=6.dp,bottom=6.dp),
                verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(candidate.name,fontWeight=FontWeight.Medium,maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text(candidate.first.toString()+"–"+candidate.last+" 节  "+candidate.room,
                        color=weekQuiet(),fontSize=12.sp,lineHeight=16.sp)
                }
                if(first) Text("优先显示",color=weekAccent(),fontSize=13.sp,modifier=Modifier.padding(horizontal=9.dp))
                else TextButton(onClick={term(t.prefer(candidate.id));selected=candidate}) {
                    Text("设为优先",color=weekAccent(),fontSize=13.sp)
                }
            }
        }
    }
}
