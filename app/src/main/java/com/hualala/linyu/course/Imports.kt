package com.hualala.linyu.course
import com.google.gson.*
import java.io.*
import java.util.zip.ZipInputStream
import java.time.*
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.*

fun InputStream.limited(max:Int=4_000_000):ByteArray{
    val out=ByteArrayOutputStream()
    val buf=ByteArray(8192)
    while(true){
        val n=read(buf)
        if(n<0)break
        require(out.size()+n<=max){"文件过大，请仅导出本学期课表"}
        out.write(buf,0,n)
    }
    return out.toByteArray()
}
data class Feed(val source:String,val rows:List<Lesson>,val label:String="",val start:String="",val count:Int=0,
    val slots:List<String> = emptyList(),val remote:String="",val warning:String=""){
    fun applyTo(old:Term):Term{
        val t=old.merge(source,rows)
        val stamp=if(remote.isEmpty())"" else listOf(remote,start,label,count,slots).joinToString("|")
        if(remote.isNotBlank() && stamp==old.fingerprint && old.remote==remote)
            return t.copy(lastCheck=LocalDate.now().toString()).validate()
        val from=start.takeIf{it.isNotBlank()}?.let{LocalDate.parse(it).monday().toString()}?:t.start
        return t.copy(start=from,slots=slots.ifEmpty{t.slots},count=maxOf(count.takeIf{it>0}?:t.count,
            t.lessons.maxOf{it.weeks.maxOrNull()?:0}),name=label.ifBlank{t.name},
            fingerprint=stamp.ifBlank{t.fingerprint},remote=remote.ifBlank{t.remote},lastCheck=if(remote.isBlank())t.lastCheck else LocalDate.now().toString()).validate()
    }
}
fun Term.validate():Term{
    require(name.isNotBlank() && LocalDate.parse(start).dayOfWeek.value==1 && count in 1..53){"学期首日请填写第 1 周的周一，周数 1–53"}
    require(slots.size in 1..30)
    var prior=LocalTime.MIN
    slots.forEach{
        val a=LocalTime.parse(it.substringBefore("-"))
        val b=LocalTime.parse(it.substringAfter("-"))
        require(prior<=a && a<b){"请按时间顺序填写各节次，不可重叠"}
        prior=b
    }
    require(lessons.size<=2000 && lessons.distinctBy{it.id}.size==lessons.size)
    lessons.forEach{it.checkValid(count,slots.size)}
    tasks.forEach{LocalDateTime.parse(it.due);require(it.title.isNotBlank())}
    return this
}
object Imports {
    private fun JsonObject.s(k:String)=get(k)?.takeIf{it.isJsonPrimitive}?.asString.orEmpty().trim()
    private fun JsonObject.i(k:String)=s(k).toIntOrNull()?:0
    private fun JsonElement.objects()=asJsonArray.map{it.asJsonObject}
    private fun List<JsonObject>.times()=sortedBy{it.i("node")}.map{it.s("startTime")+"-"+it.s("endTime")}
    private fun feed(src:String,list:List<Lesson>):Feed{
        require(list.size in 1..2000){"未找到有效的课程安排"}
        val numbers=mutableMapOf<String,Int>()
        return Feed(src,list.sortedWith(compareBy({it.name},{it.day},{it.first},{it.room})).map{
            it.checkValid(53,30)
            val n=numbers.getOrDefault(it.name,0)
            numbers[it.name]=n+1
            it.copy(source=src,key=src+"|"+it.name+"|"+n,color=(it.name.hashCode() and Int.MAX_VALUE)%6)
        })
    }
    fun kust(text:String):Feed{
        val data=JsonParser.parseString(text).asJsonObject
        val cfg=data.get("config")?.takeIf{it.isJsonObject}?.asJsonObject?:JsonObject()
        val result=feed("教务",data.get("courses").objects().map{
            Lesson(name=it.s("name"),day=it.i("day"),first=it.i("startSection"),last=it.i("endSection"),
                weeks=it.getAsJsonArray("weeks").map{w->w.asInt}.distinct().sorted(),room=it.s("position"),teacher=it.s("teacher"))
        })
        return result.copy(label=data.s("label"),start=cfg.s("semesterStartDate"),count=cfg.i("semesterTotalWeeks"),
            slots=data.get("timeSlots")?.objects()?.times().orEmpty(),warning=data.s("warning"))
    }
    fun wake(text:String):Feed{
        val parts=text.trim().removePrefix("\uFEFF").lineSequence().filter{it.isNotBlank()}.map{JsonParser.parseString(it)}.toList()
        val arrays=parts.filter{it.isJsonArray}.map{it.objects()}
        val base=arrays.first{it.firstOrNull()?.has("courseName")==true}.associateBy{it.s("id")}
        val details=arrays.first{it.firstOrNull()?.has("startNode")==true}
        val cfg=parts.firstOrNull{it.isJsonObject && it.asJsonObject.has("startDate")}?.asJsonObject?:JsonObject()
        val times=arrays.firstOrNull{it.firstOrNull()?.has("startTime")==true}
        return feed("WakeUp",details.map{
            val name=base.getValue(it.s("id")).s("courseName")
            val parity=when(it.i("type")){0->"";1->"单";2->"双";else->error("不支持的周次")}
            Lesson(name=name,day=it.i("day"),first=it.i("startNode"),last=it.i("startNode")+it.i("step")-1,
                weeks=weeks(it.s("startWeek")+"-"+it.s("endWeek")+parity),room=it.s("room"),teacher=it.s("teacher"))
        }).copy(start=cfg.s("startDate"),label=cfg.s("name"),count=cfg.i("maxWeek"),slots=times?.times().orEmpty())
    }
    private fun Element.nodes(tag:String):List<Element>{
        val set=getElementsByTagName(tag)
        return (0 until set.length).map{set.item(it) as Element}
    }
    private fun xml(bytes:ByteArray):Element{
        val content=bytes.toString(Charsets.UTF_8)
        require(!content.contains("<!DOCTYPE",true) && !content.contains("<!ENTITY",true) && '\u0000' !in content)
        val builder=DocumentBuilderFactory.newInstance().newDocumentBuilder()
        builder.setEntityResolver{_,_->throw IOException()}
        return builder.parse(org.xml.sax.InputSource(StringReader(content))).documentElement
    }
    private fun xlsx(bytes:ByteArray):List<List<String>>{
        val entries=mutableMapOf<String,ByteArray>()
        ZipInputStream(bytes.inputStream()).use{zip->
            var left=8_000_000
            repeat(500){
                val e=zip.nextEntry?:return@use
                val data=zip.limited(left)
                left-=data.size
                if(e.name=="xl/sharedStrings.xml" || e.name=="xl/worksheets/sheet1.xml")entries[e.name]=data
            }
        }
        val strings=entries["xl/sharedStrings.xml"]?.let{xml(it).nodes("si").map{item->item.textContent}}.orEmpty()
        return xml(entries.getValue("xl/worksheets/sheet1.xml")).nodes("row").map{row->
            val cells=MutableList(32){""}
            row.nodes("c").forEachIndexed{i,c->
                val ref=c.getAttribute("r").takeWhile{it in 'A'..'Z'}
                val idx=if(ref.isEmpty())i else ref.fold(0){a,b->a*26+(b-'A')+1}-1
                val value=c.nodes("v").firstOrNull()?.textContent?:c.textContent
                if(idx in cells.indices)cells[idx]=if(c.getAttribute("t")=="s")strings[value.toInt()] else value.removeSuffix(".0")
            }
            cells
        }
    }
    private fun csv(line:String):List<String>{
        var quoted=false
        val cells=mutableListOf<String>()
        val value=StringBuilder()
        for(c in line)when{
            c=='"'->quoted=!quoted
            !quoted && c in ",\t"->{cells+=value.toString();value.clear()}
            else->value.append(c)
        }
        return cells+value.toString()
    }
    fun excel(bytes:ByteArray):Feed{
        val rows=if(bytes.take(2)==listOf(80.toByte(),75.toByte()))xlsx(bytes)
            else bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").lines().map{csv(it)}
        val data=rows.filter{r->r.any{it.isNotBlank()}}
        val headers=data.first().map{it.trim()}
        return feed("Excel",data.drop(1).map{r->
            fun value(vararg names:String)=r.getOrNull(headers.indexOfFirst{it in names})?.trim().orEmpty()
            val days=value("星期","星期几","周几").removePrefix("星期").removePrefix("周")
            val day=days.toIntOrNull()?:("一二三四五六日".indexOf(days.replace("天","日"))+1)
            val nodes=Regex("\\d+").findAll(value("节次","上课节次")).map{it.value.toInt()}.toList()
            Lesson(name=value("课程名称","课程名","课程"),day=day,
                first=nodes.firstOrNull()?:value("开始节次","开始节").toInt(),
                last=nodes.lastOrNull()?:value("结束节次","结束节").toInt(),
                weeks=weeks(value("周次","上课周次","周数")),room=value("教室","地点","上课地点"),teacher=value("教师","老师","任课教师"))
        })
    }
}
