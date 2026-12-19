package com.hualala.linyu.course
import android.app.Activity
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hualala.linyu.ui.theme.AppColors
import kotlinx.coroutines.*
import java.time.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import com.hualala.linyu.card.CardSession
@Composable fun field(s:String)=remember{mutableStateOf(s)}
@Composable fun flag(b:Boolean)=remember{mutableStateOf(b)}
@Composable fun Desk.DeskDialogs(a:Activity){
    val scope=rememberCoroutineScope()
    var format by field("")
    var restore by remember{mutableStateOf<School?>(null)}
    val picker=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null){
            scope.launch{
                val key=t.id
                runCatching{
                    val bytes=withContext(Dispatchers.IO){requireNotNull(a.contentResolver.openInputStream(uri)).use{it.limited()}}
                    when(format){
                        "恢复"->{restore=withContext(Dispatchers.Default){decode(bytes.toString(Charsets.UTF_8),true)};dialog="确认恢复"}
                        else->{
                            val source=withContext(Dispatchers.Default){
                                if(format=="Excel")Imports.excel(bytes) else Imports.wake(bytes.toString(Charsets.UTF_8))
                            }
                            if(key==t.id)preview(source)
                        }
                    }
                }.onFailure{msg("无法读取，请核对文件类型、列名和周次。原课表未改动")}
            }
        }
    }
    val writer=rememberLauncherForActivityResult(CreateDocument("application/json")){uri->
        if(uri!=null)scope.launch{
            runCatching{
                val data=encode(school)
                require(data.toByteArray().size<=4000000)
                withContext(Dispatchers.IO){requireNotNull(a.contentResolver.openOutputStream(uri,"wt")).use{it.write(data.toByteArray())}}
            }.onSuccess{msg("备份已保存")}.onFailure{msg("备份未完成")}
        }
    }
    fun pick(name:String){format=name;picker.launch(arrayOf("*/*"))}
    if(dialog=="") return
    fun close(){dialog="";preview=null}
    if(dialog=="首页管理" || dialog=="服务排序") {
        HomeSettings(::close){dialog="卡片排序"}
        return
    }
    if(dialog=="关于") {
        com.hualala.linyu.ui.AuthorInfoSheet(license,::close)
        return
    }
    if(dialog in weekSheets){
        WeekSheets(::close,::pick)
        return
    }
    key(dialog){
        var error by field("")
        fun attempt(action:()->Unit){
            runCatching(action).onFailure{error=if(it is IllegalArgumentException && it !is NumberFormatException) it.message?:"请检查输入" else "格式有误，请核对日期、时间及数字"}
        }
        Dialog(onDismissRequest={close()},properties=DialogProperties(usePlatformDefaultWidth=false)){
            Surface(Modifier.fillMaxWidth().padding(14.dp).heightIn(max=680.dp).imePadding(),shape=RoundedCornerShape(20.dp),
                color=AppColors.SolidSurface,contentColor=AppColors.TextPrimary){
                Column(Modifier.padding(17.dp)){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text(dialog,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=20.sp)
                        Link("关闭"){close()}
                    }
                    if(error.isNotBlank())Text(error,color=AppColors.Danger)
                    Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                        val p=school.profile
                        when(dialog){
                            "昆工教务"->{
                                Hint("将导入到 "+p.label+" · "+t.name+"。导入其他学期前，建议先新建学期。")
                                Button({job=WebJob(0);close()}){Text("昆工本部 · 呈贡")}
                                Button({job=WebJob(1);close()}){Text("城市学院 · 迎新")}
                                Hint("仅在学校页面登录。选择学期后先预览，确认才写入。")
                            }
                            "核对导入"->preview?.let{before->
                                val result=before.after
                                val f=before.feed
                                val old=before.before.lessons
                                val new=result.lessons
                                val add=new.filter{n->old.none{it.id==n.id}}
                                val del=old.filter{n->new.none{it.id==n.id}}
                                val change=new.filter{n->old.any{it.id==n.id && it!=n}}
                                Text(f.source+" · "+result.name+"\n"+result.start+" 起，共 "+result.count+" 周")
                                Text("新增 "+add.size+"   更新 "+change.size+"   移除 "+del.size)
                                Hint("只替换同来源课程。手动课程和本地调整会保留。")
                                if(result.slots!=t.slots)Hint("同步作息，共 "+result.slots.size+" 节")
                                if(f.warning.isNotBlank())Text(f.warning,color=AppColors.Danger)
                                if(t.edits.isNotEmpty())Hint("本地优先的排课共 "+t.edits.size+" 条")
                                if(new.any{x->new.any{it.id!=x.id && it.conflicts(x)}})Text("存在时间冲突，请核对",color=AppColors.Danger)
                                Button({
                                    if(t==before.before){term(result);locate();status="已导入 "+f.rows.size+" 条安排";close();msg("课表已保存")}
                                    else error="课表已变化，请重新导入"
                                }){Text("确认写入当前学期")}
                                for(l in del+change+add)Text((if(l in del)"移除 " else if(l in add)"新增 " else "更新 ")+l.label()+" "+l.teacher+"\n周次 "+l.weeks.joinToString(","))
                            }
                            "确认删除","确认停课"->{
                                val l=selected
                                Text(if(dialog=="确认删除")"删除 "+l.label()+" 的全部周次？" else "仅取消 "+date+" 的 "+l.name+"？")
                                Button({attempt{
                                    term(if(dialog=="确认删除")t.copy(lessons=t.lessons-l,edits=if(l.key.isBlank())t.edits else t.edits+l.key) else t.change(l.id,t.week(date),null))
                                    close()
                                }}){Text("确认")}
                            }
                            "新增","编辑课程","单次调课"->Editor{close()}
                            "教务身份"->{
                                var name by field("")
                                Hint("每个身份有独立的教务网页登录环境、学期、课程和提醒设置。")
                                school.profiles.forEachIndexed{i,person->
                                    Link((if(i==school.active)"当前 · " else "切换 · ")+person.label){
                                        job=null;save(school.copy(active=i));locate();status="";close();check()
                                    }
                                }
                                Entry("身份名称",name){name=it}
                                Actions{
                                    Link("创建并切换"){attempt{
                                        require(name.isNotBlank() && school.profiles.none{it.label==name}){"请输入新的身份名称"}
                                        job=null;save(school.add(name));locate();status="";close()
                                    }}
                                    Link("重命名当前身份"){if(name.isNotBlank()){profile(p.copy(label=name));close()}}
                                }
                            }
                            "学期管理"->{
                                p.terms.forEachIndexed{i,v->
                                    Link((if(i==p.index)"当前  " else "切换  ")+v.name+" · "+v.start){
                                        job=null;profile(p.copy(index=i));locate();status="";close();check()
                                    }
                                }
                                Link("新建学期"){
                                    job=null;profile(p.copy(terms=p.terms+Term(name="学期 "+(p.terms.size+1)),index=p.terms.size))
                                    locate();status="";dialog="编辑学期"
                                }
                                Link("修改学期和作息"){dialog="编辑学期"}
                            }
                            "编辑学期"->{
                                var label by field(t.name)
                                var start by field(t.start)
                                var count by field(t.count.toString())
                                var slots by field(t.slots.joinToString("\n"))
                                Entry("学期名称",label){label=it}
                                Entry("第一周的周一 YYYY-MM-DD",start){start=it}
                                Entry("教学周数",count){count=it}
                                Entry("每行一节 HH:mm-HH:mm",slots,true){slots=it}
                                Button({attempt{
                                    term(t.copy(name=label,start=start,count=count.toInt(),slots=slots.lines().map{it.trim()}.filter{it.isNotBlank()}));locate();close()
                                }}){Text("保存")}
                            }
                            "卡片排序"->{
                                val items=prototypeHomeOrder(o.home,emptySet())
                                fun move(i:Int){
                                    val list=items.toMutableList()
                                    list.add(i-1,list.removeAt(i))
                                    options(o.copy(home=list))
                                }
                                items.forEachIndexed{i,v->
                                    Row(verticalAlignment=Alignment.CenterVertically){
                                        Text(v,Modifier.weight(1f))
                                        if(i>0)Link("上移"){move(i)}
                                        Checkbox(v !in o.hidden,{options(o.copy(hidden=if(it)o.hidden-v else o.hidden+v))})
                                    }
                                }

                            }
                            "课表设置"->{
                                Text("周末显示",fontWeight=FontWeight.SemiBold)
                                listOf("智能显示，有课时展开周末","始终显示七天","只显示工作日").forEachIndexed{i,label->
                                    val setMode={options(o.copy(weekMode=i,weekends=i!=2))}
                                    Row(Modifier.fillMaxWidth().clickable{setMode()},
                                        verticalAlignment=Alignment.CenterVertically){
                                        RadioButton(o.columnMode==i,onClick={setMode()})
                                        Text(label)
                                    }
                                }
                                Hint("双指张开放大课表，捏合恢复整周。左右滑动切换周次。")
                                Toggle("每日首次打开时检查教务更新",o.sync){if(!it)job=null;options(o.copy(sync=it))}
                                Link("修改学期和作息"){dialog="编辑学期"}
                                Hint("同步仅在已导入且登录有效时检查。更新需确认，取消后原课表保持不变。")
                            }
                            "原子岛与组件"->{
                                com.hualala.linyu.ui.IslandAccessSettings(a)
                                val ask=rememberLauncherForActivityResult(RequestPermission()){if(!it)msg("未获得通知权限");SchoolLive.refresh(ctx,school)}
                                Toggle("课表实时活动",o.island){
                                    options(o.copy(island=it))
                                    if(it && android.os.Build.VERSION.SDK_INT>=33)ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                }
                                if(o.island) com.hualala.linyu.ui.AlarmAccessSettings(a)
                                Toggle("仅周一至周五",o.schoolDays){options(o.copy(schoolDays=it))}
                                var lead by field(o.advance.toString())
                                Entry("提前分钟数 0–120",lead){lead=it}
                                Actions{
                                    Link("保存提前量"){attempt{val n=lead.toInt();require(n in 0..120){"可填 0–120"};options(o.copy(advance=n));msg("已保存")}}
                                    Link(if(o.silentUntil>System.currentTimeMillis())"解除静默" else "静默两小时"){
                                        options(o.copy(silentUntil=if(o.silentUntil>System.currentTimeMillis())0 else System.currentTimeMillis()+7200000))
                                    }
                                }
                                Hint("关闭本节仅影响这一次课程。系统回收后由闹钟唤醒，受限时请检查自启动与后台运行权限。")
                                HorizontalDivider()
                                WidgetSection(a)
                            }
                            "桌面小组件"->{
                                WidgetSection(a)
                            }
                            "数据管理"->{
                                Hint("备份为明文 JSON，包含全部身份的课程、偏好及旧版历史记录，不含学校登录凭证或附件本体。恢复后需重新关联教务同步和提醒。")
                                Link("导出课表备份"){writer.launch("Solu校园课表-"+LocalDate.now()+".json")}
                                Link("从备份恢复"){pick("恢复")}
                                Link("清理校园卡账单缓存"){
                                    scope.launch{
                                        runCatching{
                                            val session=CardSession(ctx,scope)
                                            session.book.restore();session.book.clear();msg(session.book.message)
                                        }.onFailure{msg("清理失败")}
                                    }
                                }
                            }
                            "确认恢复"->restore?.let{data->
                                Text("将用备份的 "+data.profiles.size+" 个身份替换本机全部教务数据。")
                                Button({job=null;save(data);restore=null;locate();status="";close()}){Text("确认替换")}
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable private fun Desk.WidgetSection(a:Activity) {
    Text("添加桌面小组件",fontWeight=FontWeight.SemiBold)
    Hint("一键添加到系统桌面；若桌面拦截，可长按桌面空白处搜索 Solu校园 添加。")
    listOf(
        Triple("Next","今日课表 · 2×2","展示当日全部课程、教室与时间，极简三段布局"),
        Triple("Today","今日课程 · 4×2","今日剩余课程时间与教室一览"),
        Triple("Timeline","课程时间轴 · 4×4","完整时段、教室与教师详情"),
        Triple("Week","本周课表 · 4×5","彩色圆角整周课表网格")
    ).forEach { (kind,title,desc) ->
        Row(
            Modifier.fillMaxWidth()
                .background(com.hualala.linyu.ui.theme.CumulusPalette.tile.copy(alpha=0.55f),RoundedCornerShape(14.dp))
                .clickable{
                    val ok=SchoolLive.pinWidget(a,kind)
                    msg(if(ok)"请在系统桌面确认添加「$title」" else "当前桌面暂不支持直添，请长按桌面空白处搜索 Solu校园 添加")
                }
                .padding(horizontal=13.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                Hint(desc)
            }
            Text("添加",color=com.hualala.linyu.ui.theme.Wishdrift.Action,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
        }
    }
    HorizontalDivider()
    Text("小组件外观 · Wishdrift 钴蓝风格",fontWeight=FontWeight.SemiBold)
    Actions{listOf("跟随系统","浅色","深色").forEachIndexed{i,name->Link((if(o.dark==i)"✓ " else "")+name){options(o.copy(dark=i))}}}
    var alpha by remember{mutableFloatStateOf(o.opacity.toFloat())}
    var radius by remember{mutableFloatStateOf(o.radius.toFloat())}
    Hint("背景不透明度 "+alpha.toInt()+"%")
    Slider(alpha,{alpha=it},valueRange=0f..100f,onValueChangeFinished={options(o.copy(opacity=alpha.toInt()))})
    Hint("圆角 "+radius.toInt()+" dp")
    Slider(radius,{radius=it},valueRange=0f..42f,onValueChangeFinished={options(o.copy(radius=radius.toInt()))})
}

@Composable fun Desk.Editor(close:()->Unit){
    val old=selected
    val single=dialog=="单次调课"
    val add=dialog=="新增"
    var name by field(old.name)
    var teacher by field(old.teacher)
    var room by field(old.room)
    var day by field(old.day.toString())
    var first by field(old.first.toString())
    var last by field(old.last.toString())
    var range by field(if(single)t.week(date).toString() else old.weeks.joinToString(","))
    var note by field(old.note)
    var hidden by flag(old.hidden)
    var mute by flag(old.mute)
    var color by remember{mutableIntStateOf(old.color)}
    var failure by field("")
    Entry("课程名称",name){name=it}
    Entry("教室",room){room=it}
    Entry("教师",teacher){teacher=it}
    Entry("星期 1–7",day){day=it}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Box(Modifier.weight(1f)){Entry("开始节",first){first=it}}
        Box(Modifier.weight(1f)){Entry("结束节",last){last=it}}
    }
    Entry(if(single)"调到第几周" else "周次，如 1-16单,18",range){range=it}
    Entry("备注",note,true){note=it}
    Actions{(if(com.hualala.linyu.ui.theme.LocalCumulusEnabled.current)
                                com.hualala.linyu.ui.theme.Wishdrift.CourseMark else colors).forEachIndexed{i,c->
        Box(Modifier.padding(5.dp).size(32.dp).background(Color(c),RoundedCornerShape(12.dp)).clickable{color=i},contentAlignment=Alignment.Center){
            if(i==color)Text("✓",color=Color.White)
        }
    }}
    Toggle("隐藏时段",hidden){hidden=it}
    Toggle("此时段静默",mute){mute=it}
    val l=runCatching{
        old.copy(name=name.trim(),teacher=teacher,room=room,day=day.toInt(),first=first.toInt(),last=last.toInt(),
            weeks=weeks(range),note=note,color=color,hidden=hidden,mute=mute).also{
                it.checkValid(t.count,t.slots.size);require(!single || it.weeks.size==1)
            }
    }.getOrNull()
    val conflicts=t.lessons.filter{other->l!=null && (other.id!=l.id || (single && t.week(date) !in l.weeks)) && l.conflicts(other)}
    if(conflicts.isNotEmpty())Text("冲突 · "+conflicts.joinToString{it.label()},color=AppColors.Danger)
    if(failure!="")Text(failure,color=AppColors.Danger)
    Button({
        if(l==null)failure="请检查课程名称、星期、节次和周次，单次调课只能选一周"
        else {
            val local=l.key!="" && old.copy(color=l.color,note=l.note,hidden=l.hidden,mute=l.mute)!=l
            val result=when{
                single->{
                    val moved=t.change(old.id,t.week(date),null)
                    moved.copy(lessons=moved.lessons+l.copy(id=uid(),source="调课",key=""))
                }
                add->t.copy(lessons=t.lessons+l)
                else->t.copy(lessons=t.lessons.map{if(it.id==old.id)l else it},edits=if(local)t.edits+l.key else t.edits)
            }
            runCatching{term(result);close()}.onFailure{failure="请检查课程和学期范围"}
        }
    }){Text(if(conflicts.isEmpty())"保存" else "仍然保存")}
}