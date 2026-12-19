package com.hualala.linyu.course
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID

fun weeks(value:String): List<Int> {
    val normalized=value.replace(Regex("[周第()（）\\s]"),"").replace("至","-")
    return normalized.split(',', '，','、',';','；').flatMap {
        val m=requireNotNull(Regex("(\\d{1,2})(?:[-~－—](\\d{1,2}))?([单双]?)").matchEntire(it)){"周次格式示例 1-16单,18"}
        val a=m.groupValues[1].toInt()
        val b=m.groupValues[2].toIntOrNull()?:a
        require(a in 1..b && b<=53){"周次应在 1–53 之间"}
        (a..b).filter { n -> when(m.groupValues[3]){"单"->n%2==1;"双"->n%2==0;else->true} }
    }.distinct().sorted().also{require(it.isNotEmpty()){"周次为空"}}
}
fun uid()=UUID.randomUUID().toString()
val defaultSlots="08:00-08:45 08:50-09:35 09:50-10:35 10:40-11:25 11:30-12:15 13:30-14:15 14:20-15:05 15:10-15:55 16:10-16:55 17:00-17:45 17:50-18:35 19:30-20:15 20:20-21:05".split(" ")
fun LocalDate.monday()=with(java.time.DayOfWeek.MONDAY)
data class Lesson(val id:String=uid(), val name:String="", val day:Int=1, val first:Int=1,val last:Int=2,
    val weeks:List<Int> = (1..16).toList(),val room:String="",val teacher:String="",val note:String="",
    val color:Int=0, val hidden:Boolean=false,val mute:Boolean=false,val source:String="手动",val key:String=""){
    fun label()="周"+"一二三四五六日"[day-1]+" $first–$last 节  $name  $room"
    fun conflicts(other:Lesson)=day==other.day && first<=other.last && last>=other.first && weeks.any{it in other.weeks}
    fun checkValid(count:Int,slots:Int){
        require(day in 1..7 && weeks.isNotEmpty() && weeks.all{it in 1..count} && first in 1..last &&
                last<=slots && name.isNotBlank() && color in 0..5 && id.isNotBlank()){"请核对课程名、周次、星期及节次范围"}
    }
}
data class TaskItem(val id:String=uid(),val title:String="",val due:String="",val exam:Boolean=false,
    val done:Boolean=false,val subject:String="",val file:String="",val description:String="")
data class Term(val id:String=uid(),val name:String="当前学期",val start:String=LocalDate.now().monday().toString(),
    val count:Int=20,val slots:List<String> = defaultSlots,val lessons:List<Lesson> = emptyList(),
    val tasks:List<TaskItem> = emptyList(),val attendance:Map<String,String> = emptyMap(),
    val remote:String="",val fingerprint:String="",val lastCheck:String="",val edits:Set<String> = emptySet(),
    val priority:List<String> = emptyList()){
    fun date(week:Int,day:Int)=LocalDate.parse(start).plusWeeks(week.toLong()-1).plusDays(day.toLong()-1)
    fun week(date:LocalDate)=ChronoUnit.WEEKS.between(LocalDate.parse(start),date.monday()).toInt()+1
    fun on(date:LocalDate,all:Boolean=false)=lessons.filter{it.day==date.dayOfWeek.value && week(date) in it.weeks && (all||!it.hidden)}.sortedBy{it.first}
    fun begin(l:Lesson)=LocalTime.parse(slots[l.first-1].substringBefore("-"))
    fun end(l:Lesson)=LocalTime.parse(slots[l.last-1].substringAfter("-"))
    fun change(id:String,week:Int,replacement:Lesson?):Term{
        val l=lessons.first{it.id==id}
        require(week in l.weeks)
        val rest=l.weeks-week
        val kept=lessons.filterNot{it.id==id}+listOfNotNull(l.copy(weeks=rest).takeIf{rest.isNotEmpty()})
        return copy(lessons=kept+listOfNotNull(replacement?.copy(id=uid(),weeks=listOf(week),source="调课",key="")),
            edits=if(l.key.isEmpty()) edits else edits+l.key)
    }
}
data class Options(
    val daily:Boolean=false,val weekends:Boolean=true,val height:Int=60,
    val island:Boolean=true,val advance:Int=10,val schoolDays:Boolean=false,val silentUntil:Long=0,
    val opacity:Int=92,val radius:Int=20,val dark:Int=0,val sync:Boolean=true,
    val home:List<String> = listOf("下一节","今日课程","快捷入口","校园卡"),
    val quick:List<String> = services.take(5),val order:List<String> = services,
    val hidden:Set<String> = emptySet(),
    val weekMode:Int=0, val serviceOrderEdited:Boolean=false
)
val services=listOf("取件码","校园卡","洗澡","吹风","洗烘","洗澡钱包","校园卡账单","洗澡账单","吹风订单","桌面小组件","导入课表")
data class Profile(val label:String="我的教务",val id:String=uid(),val terms:List<Term> = listOf(Term()),val index:Int=0,val options:Options=Options())
data class School(val profiles:List<Profile> = listOf(Profile()),val active:Int=0){
    val profile get()=profiles[active]
    val term get()=profile.terms[profile.index]
    val options get()=profile.options
    fun replace(p:Profile)=copy(profiles=profiles.toMutableList().apply{set(active,p)})
    fun update(t:Term)=replace(profile.copy(terms=profile.terms.toMutableList().apply{set(profile.index,t)}))
    fun add(label:String)=copy(profiles=profiles+Profile(label),active=profiles.size)
}
fun Term.merge(source:String,incoming:List<Lesson>):Term{
    require(incoming.isNotEmpty() && incoming.all{it.source==source && it.key.isNotEmpty()})
    val old=lessons.associateBy{it.key}
    val rebuilt=incoming.filterNot{it.key in edits}.map{n->
        old[n.key]?.let{n.copy(id=it.id,note=it.note,color=it.color,mute=it.mute,hidden=it.hidden)}?:n
    }
    return copy(lessons=lessons.filter{it.source!=source || it.key in edits}+rebuilt)
}
data class Phase(val title:String,val lesson:Lesson,val until:LocalDateTime,val progress:Int=0,val next:Lesson?=null)
fun Term.phase(now:LocalDateTime,lead:Int):Phase?{
    val today=now.toLocalDate()
    val items=on(today).filterNot{it.mute}
    val time=now.toLocalTime()
    val current=items.firstOrNull{time<end(it)}?:return null
    val start=today.atTime(begin(current))
    val stop=today.atTime(end(current))
    if(now>=start) return Phase("上课中",current,stop,
        (100*Duration.between(start,now).seconds/Duration.between(start,stop).seconds).toInt(),
        items.firstOrNull{begin(it)>=end(current)})
    val prev=items.lastOrNull{end(it)<=time}
    if(prev!=null && Duration.between(end(prev),begin(current)).toMinutes()<=30)
        return Phase("课间",current,start)
    return if(now>=start.minusMinutes(lead.toLong())) Phase("课前",current,start) else null
}
fun Term.next(now:LocalDateTime):Pair<LocalDate,Lesson>? {
    val current=week(now.toLocalDate())
    return lessons.asSequence().filterNot{it.hidden}.mapNotNull{l->
        val w=l.weeks.filter{it>=current && date(it,l.day).atTime(end(l))>now}.minOrNull()?:return@mapNotNull null
        date(w,l.day) to l
    }.minByOrNull{(d,l)->d.atTime(begin(l))}
}
