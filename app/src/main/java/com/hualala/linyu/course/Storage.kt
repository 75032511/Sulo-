package com.hualala.linyu.course
import android.content.*
import androidx.security.crypto.*
import com.google.gson.Gson
import java.time.LocalDate
import androidx.compose.runtime.*
import android.widget.Toast

private val gson=Gson()
fun encode(s:School)=gson.toJson(s)
fun decode(json:String,backup:Boolean=false):School{
    val s=gson.fromJson(json,School::class.java)
    require(s.profiles.isNotEmpty() && s.profiles.distinctBy{it.id}.size==s.profiles.size && s.active in s.profiles.indices)
    return s.copy(profiles=s.profiles.map{p->
        require(p.id.matches(Regex("[0-9a-f-]{36}")) && p.label.isNotBlank() && p.index in p.terms.indices)
        // 3.0.4 stored menu labels alongside each identity. Retire the entries
        // without discarding the corresponding private historical records.
        val old=p.options
        val keptOrder=(old.order-"学习管理").filter { it in services }.distinct()
        val mergedOrder=keptOrder+services.filterNot { it in keptOrder }
        val o=old.copy(
            daily=false,
            order=mergedOrder,
            home=old.home-"学习待办",
            hidden=old.hidden-"学习待办",
            quick=(old.quick-"学习管理").filter { it in services }
        )
        require(o.weekMode in 0..2 && o.advance in 0..120 && o.height in 36..150 && o.opacity in 0..100 && o.radius in 0..80)
        require(o.order.toSet()==services.toSet() && o.quick.all{it in services} && o.home.toSet()==Options().home.toSet())
        p.copy(id=if(backup)uid() else p.id,options=if(backup)o.copy(island=false) else o,terms=p.terms.map{t->
            require(t.remote.isEmpty() || t.remote.matches(Regex("[01]/[0-9]{1,16}")))
            t.validate()
            if(backup)t.copy(remote="",lastCheck="",tasks=t.tasks.map{it.copy(file="")}) else t
        })
    })
}
object Store {
    private var prefs:SharedPreferences?=null
    @Synchronized private fun prefs(ctx:Context):SharedPreferences{
        val c=ctx.applicationContext
        return prefs?:EncryptedSharedPreferences.create(c,"suli_school_3",
            MasterKey.Builder(c,"suli.school.master").setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM).also{prefs=it}
    }
    @Synchronized fun load(ctx:Context):School {
        val db=prefs(ctx)
        val raw=db.getString("school",null)
        var current=raw?.let{decode(it)} ?: School()
        var dirty=false
        val editor=db.edit()
        if(!(db.getBoolean("course.enabled.migrated.410",false) && raw!=null)) {
            current=current.withInitialReminders()
            editor.putBoolean("course.enabled.migrated.410",true)
            dirty=true
        }
        if(!db.getBoolean("solu.v450.home.service.migrated",false)) {
            current=migrateTo450(current)
            editor.putBoolean("solu.v450.home.service.migrated",true)
            dirty=true
        }
        if(!db.getBoolean("solu.v471.express.home.migrated",false)) {
            current=migrateTo471(current)
            editor.putBoolean("solu.v471.express.home.migrated",true)
            dirty=true
        }
        if(dirty) check(editor.putString("school",encode(current)).commit())
        return current
    }
    fun save(ctx:Context,s:School){prefs(ctx).edit().putString("school",encode(s)).apply()}
}
internal fun migrateTo450(school:School):School = school.copy(
    profiles=school.profiles.map { p ->
        val old=p.options
        val baseQuick=prototypeShortcuts(old.quick)
        val nextQuick=if("洗烘" !in baseQuick && baseQuick.size<4) baseQuick+"洗烘" else baseQuick
        p.copy(options=old.copy(
            quick=nextQuick,
            order=shortcutsOrder,
            serviceOrderEdited=false,
            hidden=old.hidden-serviceHidden("洗烘")
        ))
    }
)
internal fun migrateTo471(school:School):School = school.copy(
    profiles=school.profiles.map { p ->
        val old=p.options
        val baseQuick=prototypeShortcuts(old.quick)
        val nextQuick=if("取件码" !in baseQuick && baseQuick.size<5) baseQuick+"取件码" else baseQuick
        val baseOrder=old.serviceOrder()
        val nextOrder=listOf("取件码")+baseOrder.filterNot { it=="取件码" }
        p.copy(options=old.copy(
            quick=nextQuick,
            order=nextOrder,
            hidden=old.hidden-serviceHidden("取件码")
        ))
    }
)
data class WebJob(val campus:Int,val termId:String="",val quiet:Boolean=false)
data class Preview(val feed:Feed,val before:Term,val after:Term)
class Desk(val ctx:Context,initial:School){
    var school by mutableStateOf(initial)
    val t get()=school.term
    val o get()=school.options
    var dialog by mutableStateOf("")
    var date by mutableStateOf(LocalDate.now())
    var selected by mutableStateOf(Lesson())
    var query by mutableStateOf("")
    var job by mutableStateOf<WebJob?>(null)
    var preview by mutableStateOf<Preview?>(null)
    var status by mutableStateOf("")
    fun msg(text:String){Toast.makeText(ctx,text,Toast.LENGTH_SHORT).show()}
    fun save(s:School){
        Store.save(ctx,s)
        school=s
        SchoolLive.refresh(ctx,s)
    }
    fun profile(p:Profile)=save(school.replace(p))
    fun options(options:Options)=profile(school.profile.copy(options=options))
    fun term(term:Term)=save(school.update(term.validate()))
    fun locate(){
        date=t.currentDay(LocalDate.now())
        query=""
    }
    fun open(l:Lesson,at:LocalDate=date){
        selected=l
        date=at
        dialog="课程详情"
    }
    fun preview(feed:Feed,quiet:Boolean=false){
        job=null
        runCatching{
            val result=feed.applyTo(t)
            if(result==t && quiet) {status="今天已检查，课表无变化";return}
            if(quiet && dialog.isNotBlank()){status="教务有更新，请手动同步确认";return}
            preview=Preview(feed,t,result)
            dialog="核对导入"
        }.onFailure{status=it.message?:"请检查文件或学期设置";if(!quiet)msg(status)}
    }
    fun check(){
        val today=LocalDate.now().toString()
        if(job!=null || dialog!="" || !o.sync || t.remote.isEmpty() || t.lastCheck==today)return
        term(t.copy(lastCheck=today))
        job=WebJob(t.remote.take(1).toInt(),t.remote.substringAfter("/"),true)
    }
}
