package com.hualala.linyu.course
import android.app.*
import android.appwidget.AppWidgetManager
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Icon
import android.os.*
import android.widget.RemoteViews
import java.time.*
import com.hualala.linyu.MainActivity
import com.hualala.linyu.R
import com.hualala.linyu.utils.IslandNotifier

const val OPEN="com.hualala.linyu.SCHOOL"
private const val RECEIVER="com.nebula.suli.SchoolReceiver"
private const val ID=30780
private const val WIDGET_ALARM_REQUEST=ID+40
private const val CHANNEL="school.live.v4"
private const val DISMISS="com.hualala.linyu.DISMISS_LESSON"
private const val FLAGS=PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
object SchoolLive {
    private val worker=java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r,"solu-school-live").apply { isDaemon=false } }
    internal fun acquireWakeLock(ctx:Context,tag:String="solu:course-alarm"):PowerManager.WakeLock?=runCatching {
        ctx.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,tag)
            ?.apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
    }.getOrNull()
    internal fun releaseWakeLock(lock:PowerManager.WakeLock?){
        if(lock!=null) runCatching { if(lock.isHeld) lock.release() }
    }
    private fun state(ctx:Context)=ctx.getSharedPreferences("course.occurrence",Context.MODE_PRIVATE)
    private const val CLOSED="closed"
    private val dismissed=androidx.compose.runtime.mutableStateOf<String?>(null)
    private fun receiver(ctx:Context)=if(ctx.packageName=="com.hualala.linyu")CourseAlarmReceiver::class.java.name else RECEIVER
    fun isClosed(ctx:Context,key:String):Boolean {
        val current=dismissed.value ?: state(ctx).getString(CLOSED,null)
        return current==key
    }
    @Synchronized fun close(ctx:Context,key:String){
        dismissed.value=key
        state(ctx).edit().putString(CLOSED,key).apply()
        ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }
    fun refreshAsync(ctx:Context,s:School){
        val app=ctx.applicationContext
        worker.execute {
            runCatching { refresh(app,s) }.onFailure {
                android.util.Log.w("SchoolLive","Async course refresh unavailable",it)
            }
        }
    }
    @JvmStatic fun update(ctx:Context,intent:Intent?) {
        val wakeLock=acquireWakeLock(ctx.applicationContext,"solu:course-update")
        try {
            val scheduledWake=intent?.action==null
            android.util.Log.i("SoluSchedule",if(scheduledWake)"scheduled wake" else "system or user event")
            val s=Store.load(ctx)
            if(intent?.action==DISMISS){
                val key=intent.getStringExtra("occurrence")
                if(key!=null){
                    val now=LocalDateTime.now()
                    val lesson=s.term.phase(now,s.options.advance)?.lesson
                    if(lesson!=null && key==s.occurrence(now.toLocalDate(),lesson)) close(ctx,key)
                }
            }
            refresh(ctx,s,scheduledWake=scheduledWake)
        }catch(e:Exception){android.util.Log.w("SchoolLive","Course refresh unavailable",e)}
        finally { releaseWakeLock(wakeLock) }
    }
    fun canSchedule(ctx:Context)=Build.VERSION.SDK_INT<31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms()==true
    fun isIgnoringBatteryOptimizations(ctx:Context)=
        ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName)==true
    @Synchronized fun refresh(ctx:Context,s:School,scheduledWake:Boolean=false){
        val now=LocalDateTime.now()
        val evalNow=reminderEvaluationTime(now,scheduledWake)
        val zone=ZoneId.systemDefault()
        val evalEpoch=evalNow.atZone(zone).toInstant().toEpochMilli()
        val o=s.options
        val phase=s.currentReminder(evalNow,state(ctx).getString(CLOSED,null),evalEpoch)
        val token=phase?.let{s.occurrence(evalNow.toLocalDate(),it.lesson)}.orEmpty()
        val busy=runCatching{notify(ctx,phase,token)}.onFailure{
            android.util.Log.w("SchoolLive","Could not publish lesson",it)
        }.getOrDefault(false)
        val widgets=runCatching{drawWidgets(ctx,s.term,o,evalNow)}.getOrDefault(false)
        val alarm=ctx.getSystemService(AlarmManager::class.java) ?: return
        val silent=o.silentUntil.takeIf{it>0}?.let{LocalDateTime.ofInstant(Instant.ofEpochMilli(it),zone)}
        val wakes=if(o.island) s.upcomingCourseWakes(evalNow,silent,if(busy && phase!=null)now.plusMinutes(2) else null)
            else s.upcomingWakes(evalNow,widgets,silent,null)
        var exact=useExactCourseAlarm(o.island,canSchedule(ctx))
        var clocks=0
        val intent=Intent().setClassName(ctx.packageName,receiver(ctx)).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        repeat(REMINDER_SLOTS) { slot ->
            // Retain the 4.1 request code for slot 0 to replace the previous one-hour window.
            val request=if(slot==0)ID else ID+20+slot
            val at=wakes.getOrNull(slot)
            if(at==null) {
                val existing=PendingIntent.getBroadcast(ctx,request,intent,PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                if(existing!=null){
                    runCatching { alarm.cancel(existing) }
                    existing.cancel()
                }
                return@repeat
            }
            val pending=PendingIntent.getBroadcast(ctx,request,intent,FLAGS)
            val ms=at.atZone(zone).toInstant().toEpochMilli()
            if(useAlarmClockForCourseSlot(slot,o.island,exact)){
                try {
                    alarm.setAlarmClock(AlarmManager.AlarmClockInfo(ms,tap(ctx)),pending)
                    clocks++
                    return@repeat
                }catch(_:SecurityException){exact=false}
            }
            if(exact){
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,pending)
                    return@repeat
                }catch(_:SecurityException){exact=false}
            }
            runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,ms,pending) }
        }
        val widgetAt=if(widgets && o.island) s.nextWidgetWake(evalNow)?.takeIf{it !in wakes} else null
        if(widgetAt==null){
            val existing=PendingIntent.getBroadcast(ctx,WIDGET_ALARM_REQUEST,intent,PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if(existing!=null){
                runCatching { alarm.cancel(existing) }
                existing.cancel()
            }
        } else {
            val widgetPending=PendingIntent.getBroadcast(ctx,WIDGET_ALARM_REQUEST,intent,FLAGS)
            val widgetMs=widgetAt.atZone(zone).toInstant().toEpochMilli()
            var widgetExact=canSchedule(ctx)
            if(widgetExact){
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,widgetMs,widgetPending)
                }catch(_:SecurityException){widgetExact=false}
            }
            if(!widgetExact){
                runCatching { alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,widgetMs,widgetPending) }
            }
        }
        android.util.Log.i("SoluSchedule","slots="+wakes.size+" clocks="+clocks+" exact="+exact+" exempt="+isIgnoringBatteryOptimizations(ctx)+" active="+(phase!=null)+" busy="+busy+" next="+(wakes.firstOrNull()?.toString()?:"none"))
    }
    fun yieldToService(ctx:Context){ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)}
    private fun tap(ctx:Context,id:String="",code:Int=ID)=PendingIntent.getActivity(ctx,code,
        Intent(ctx,MainActivity::class.java).setAction(OPEN).putExtra("lesson",id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),FLAGS)
    private fun notify(ctx:Context,p:Phase?,token:String):Boolean{
        val nm=ctx.getSystemService(NotificationManager::class.java)!!
        val busy=nm.activeNotifications.any{it.id==1001 || it.id in 1200..1201 || it.id==1203 || it.id==22460 || it.id==22470}
        if(p==null || !nm.areNotificationsEnabled() || busy){
            nm.cancel(ID)
            return busy
        }
        nm.createNotificationChannel(NotificationChannel(CHANNEL,"课表实时活动",NotificationManager.IMPORTANCE_DEFAULT).apply{
            setSound(null,null);enableVibration(false);setShowBadge(false)
        })
        val phaseLabel=when(p.title) { "课前" -> "即将上课"; else -> p.title }
        val title="$phaseLabel · ${p.lesson.name}"
        val detail=listOfNotNull(
            if(p.title=="上课中") "距下课" else "距上课",
            p.lesson.room.takeIf { it.isNotBlank() },
            p.next?.takeIf { p.title=="上课中" }?.let { "下节 ${listOf(it.name,it.room).filter(String::isNotBlank).joinToString(" ")}" }
        ).joinToString(" · ")
        val until=p.until.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val click=tap(ctx,p.lesson.id)
        val icon=R.drawable.ic_widget_clock
        val n=Notification.Builder(ctx,CHANNEL).setSmallIcon(icon).setContentTitle(title).setContentText(detail)
            .setContentIntent(click).setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setWhen(until).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setTimeoutAfter((until-System.currentTimeMillis()).coerceAtLeast(1L))
        val stop=PendingIntent.getBroadcast(ctx,ID+1,
            Intent(DISMISS).setClassName(ctx.packageName,receiver(ctx))
                .setData(android.net.Uri.Builder().scheme("solu").authority("lesson").appendPath(token).build())
                .putExtra("occurrence",token),FLAGS)
        val dismiss=Notification.Action.Builder(Icon.createWithResource(ctx,icon),"关闭本节",stop).build()
        n.addAction(dismiss)
        if(Build.VERSION.SDK_INT>=36)n.setShortCriticalText(if(p.title=="上课中")"上课中" else "待上课")
        if(Build.VERSION.SDK_INT<36 && (Build.MANUFACTURER.equals("xiaomi",true) || Build.MANUFACTURER.equals("redmi",true))){
            n.addExtras(IslandNotifier.lessonFocus(ctx,title,detail,phaseLabel,dismiss))
        }
        if(Build.VERSION.SDK_INT>=36)n.addExtras(Bundle().apply{
            putBoolean("android.requestPromotedOngoing",true)
            putCharSequence("android.title.expanded",title)
            putCharSequence("android.text.expanded",detail)
            if(IslandNotifier.usesOriginIsland()){
                putInt("notification.superx.operation",0)
                putBoolean("notification.superx.showNotify",true)
                putInt("notification.superx.template",1)
                putParcelable("notification.superx.clickResp",click)
                putString("notification.superx.scene","HEALTH_REGISTER")
                putBundle("notification.superx.baseInfos",Bundle().apply {
                    putParcelable("notification.superx.baseInfos.icon",IslandNotifier.brandIcon(ctx))
                    putCharSequence("notification.superx.baseInfos.title",title)
                    putCharSequence("notification.superx.baseInfos.content",detail)
                })
            }
        })
        nm.notify(ID,n.build())
        android.util.Log.i("SoluSchedule","course notification posted")
        return false
    }
    fun pinWidget(ctx:Context,kind:String):Boolean {
        if(Build.VERSION.SDK_INT<26)return false
        return runCatching {
            val manager=AppWidgetManager.getInstance(ctx)
            if(!manager.isRequestPinAppWidgetSupported)return false
            val component=ComponentName(ctx.packageName,RECEIVER+"$"+kind)
            manager.requestPinAppWidget(component,null,null)
        }.getOrDefault(false)
    }

    private fun drawWidgets(ctx:Context,t:Term,o:Options,now:LocalDateTime):Boolean{
        val manager=AppWidgetManager.getInstance(ctx)
        var any=false
        val today=now.toLocalDate()
        val dayModel=widgetDayModel(t,now)
        val dark=when(o.dark){1->false;2->true;else->(ctx.resources.configuration.uiMode and 48)==Configuration.UI_MODE_NIGHT_YES}
        val alpha=(255*o.opacity/100).coerceIn(0,255)
        val bgTop=if(dark)0xff1b2336.toInt() else 0xffffffff.toInt()
        val bgBot=if(dark)0xff11192b.toInt() else 0xfff3f6fe.toInt()
        val strokeCol=if(dark)0xff37445d.toInt() else 0xffcfd7e8.toInt()
        val ink=if(dark)0xfff4f7ff.toInt() else 0xff0d1017.toInt()
        val secondary=if(dark)0xffb0bad0.toInt() else 0xff6b7280.toInt()
        val mutedInk=if(dark)0xff8490ab.toInt() else 0xff8c94a4.toInt()
        val accent=if(dark)0xff90b9ff.toInt() else 0xff0b5be4.toInt()
        val badgeActiveBg=0xff0b5be4.toInt()
        val courseFills=if(dark) com.hualala.linyu.ui.theme.Wishdrift.CourseDark else com.hualala.linyu.ui.theme.Wishdrift.CourseLight
        val courseMarks=com.hualala.linyu.ui.theme.Wishdrift.CourseMark

        fun withAlpha(color:Int,a:Int)=(color and 0x00ffffff) or (a.coerceIn(0,255) shl 24)

        for(kind in listOf("Next","Today","Timeline","Week")){
            val component=ComponentName(ctx.packageName,RECEIVER+"$"+kind)
            for(id in manager.getAppWidgetIds(component)){
                any=true
                val size=manager.getAppWidgetOptions(id)
                val reportedSizes = if (Build.VERSION.SDK_INT >= 31) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        size.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                            ?.map { it.width.toInt() to it.height.toInt() }
                            .orEmpty()
                    }.getOrDefault(emptyList())
                } else emptyList()
                val (w, h) = widgetCanvasDp(
                    kind = kind,
                    minW = size.getInt("appWidgetMinWidth"),
                    maxW = size.getInt("appWidgetMaxWidth"),
                    minH = size.getInt("appWidgetMinHeight"),
                    maxH = size.getInt("appWidgetMaxHeight"),
                    reportedSizes = reportedSizes
                )
                val scale=if(w*h>75000)2f else 2.5f
                val bmp=Bitmap.createBitmap((w*scale).toInt(),(h*scale).toInt(),Bitmap.Config.ARGB_8888)
                val canvas=Canvas(bmp)
                canvas.scale(scale,scale)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG)
                val r=o.radius.toFloat().coerceIn(0f,minOf(w,h)/3f)

                // Wishdrift Cobalt gradient card + subtle hairline border
                val cardRect=RectF(0.75f,0.75f,w-0.75f,h-0.75f)
                paint.shader=LinearGradient(0f,0f,0f,h.toFloat(),withAlpha(bgTop,alpha),withAlpha(bgBot,alpha),Shader.TileMode.CLAMP)
                canvas.drawRoundRect(cardRect,r,r,paint)
                paint.shader=null
                if(alpha>30){
                    paint.style=Paint.Style.STROKE
                    paint.strokeWidth=1f
                    paint.color=withAlpha(strokeCol,(alpha*0.85f).toInt())
                    canvas.drawRoundRect(cardRect,r,r,paint)
                    paint.style=Paint.Style.FILL
                }

                fun ellipsize(s:String,maxW:Float,sz:Float,bold:Boolean=false):String {
                    if(s.isEmpty() || maxW<=4f)return ""
                    paint.textSize=sz
                    paint.isFakeBoldText=bold
                    val fit=paint.breakText(s,true,maxW,null)
                    if(fit>=s.length)return s
                    val cut=(fit-1).coerceAtLeast(1)
                    return s.substring(0,cut)+"…"
                }
                fun drawText(s:String,x:Float,y:Float,maxW:Float,sz:Float,color:Int,bold:Boolean=false,align:Paint.Align=Paint.Align.LEFT){
                    val clipped=ellipsize(s,maxW,sz,bold)
                    if(clipped.isEmpty())return
                    paint.color=color
                    paint.textSize=sz
                    paint.isFakeBoldText=bold
                    paint.textAlign=align
                    canvas.drawText(clipped,x,y,paint)
                    paint.textAlign=Paint.Align.LEFT
                }
                fun drawHeader(leftTitle:String,datePart:String,dowPart:String,pad:Float,sz:Float=11f) {
                    paint.textSize=sz
                    paint.isFakeBoldText=false
                    val dowW=paint.measureText(dowPart)
                    val dateW=paint.measureText(datePart)
                    val gap=3.5f
                    val rightTotal=dowW+gap+dateW
                    val leftMax=(w-pad*2-rightTotal-8f).coerceAtLeast(36f)
                    drawText(leftTitle,pad,pad+sz,leftMax,sz,secondary,false,Paint.Align.LEFT)
                    drawText(datePart,w-pad-dowW-gap,pad+sz,dateW+2f,sz,secondary,false,Paint.Align.RIGHT)
                    drawText(dowPart,w-pad,pad+sz,dowW+2f,sz,accent,true,Paint.Align.RIGHT)
                }
                fun drawLessonItem(item:WidgetLessonItem,x:Float,top:Float,itemW:Float,itemH:Float,lines:Int,compact:Boolean) {
                    val rawMark=(courseMarks[item.colorIndex % courseMarks.size].toInt()) or 0xff000000.toInt()
                    val markCol=if(item.ended)withAlpha(rawMark,115) else rawMark
                    val titleCol=if(item.ended)mutedInk else ink
                    val subCol=if(item.ended)withAlpha(secondary,155) else secondary
                    val barW=if(compact)2.6f else 3.2f
                    val tx=x+barW+6.5f
                    val tw=(itemW-barW-6.5f).coerceAtLeast(24f)

                    if(lines>=3) {
                        val tSz=if(compact)13f else 15.5f
                        val sSz=if(compact)10.8f else 12f
                        val y1=top+tSz
                        val y2=y1+(if(compact)15.5f else 19f)
                        val y3=y2+(if(compact)14.5f else 17.5f)
                        paint.color=markCol
                        canvas.drawRoundRect(RectF(x,top+2.5f,x+barW,y3+2f),barW/2f,barW/2f,paint)
                        drawText(item.name,tx,y1,tw,tSz,titleCol,true)
                        drawText(item.room.ifBlank{item.slotLabel},tx,y2,tw,sSz,subCol)
                        drawText(item.timeRange,tx,y3,tw,sSz,subCol)
                    } else if(lines==2) {
                        val tSz=if(compact)11f else 12.5f
                        val sSz=if(compact)9.5f else 10.5f
                        val y1=top+tSz
                        val y2=y1+(if(compact)12.5f else 14.5f)
                        paint.color=markCol
                        canvas.drawRoundRect(RectF(x,top+1.5f,x+barW,y2+1.5f),barW/2f,barW/2f,paint)
                        drawText(item.name,tx,y1,tw,tSz,titleCol,true)
                        val sub=if(item.room.isNotBlank())"${item.timeCompact} · ${item.room}" else item.timeRange
                        drawText(sub,tx,y2,tw,sSz,subCol)
                    } else {
                        val tSz=minOf(11f,(itemH*0.64f).coerceAtLeast(9f))
                        val baseline=top+(itemH+tSz)/2f-1.5f
                        paint.color=markCol
                        canvas.drawRoundRect(RectF(x,top+2f,x+barW,top+itemH-2f),barW/2f,barW/2f,paint)
                        paint.textSize=tSz-1f
                        paint.isFakeBoldText=false
                        val timeW=paint.measureText(item.beginText)
                        drawText(item.name,tx,baseline,(tw-timeW-5f).coerceAtLeast(20f),tSz,titleCol,true)
                        drawText(item.beginText,x+itemW,baseline,timeW+2f,tSz-1f,subCol,false,Paint.Align.RIGHT)
                    }
                }

                val pad=if(w<200)12f else 14f
                val innerW=w-pad*2
                val week=kind=="Week"
                val weekNum=t.week(today)
                val todayDow="周"+"一二三四五六日"[today.dayOfWeek.value-1]

                if(week){
                    drawHeader("昆明理工大学 · 第${weekNum}周",String.format("%02d.%02d",today.monthValue,today.dayOfMonth),todayDow,pad,11f)
                    val n=t.columns(today,o)
                    val col=innerW/n
                    val headerY=pad+22f
                    val gridTop=headerY+18f
                    val cell=(h-gridTop-pad)/t.slots.size.coerceAtLeast(1)
                    for(i in 0 until n){
                        val d=today.monday().plusDays(i.toLong())
                        val x=pad+i*col
                        val isToday=d==today
                        if(isToday){
                            paint.color=badgeActiveBg
                            canvas.drawRoundRect(RectF(x+2f,headerY-1f,x+col-2f,headerY+14.5f),7f,7f,paint)
                        }
                        drawText("一二三四五六日"[i].toString(),x+col/2f,headerY+10.5f,col-2f,10.5f,if(isToday)Color.WHITE else secondary,isToday,Paint.Align.CENTER)
                        t.stacks(d).forEach{stack->
                            val l=stack.primary
                            val blockTop=gridTop+cell*(l.first-1)+1f
                            val blockBot=gridTop+cell*l.last-1.5f
                            val ci=l.color.mod(courseFills.size)
                            paint.color=withAlpha(courseFills[ci].toInt(),(alpha.coerceAtLeast(210)))
                            val rect=RectF(x+1.5f,blockTop,x+col-1.5f,blockBot.coerceAtLeast(blockTop+14f))
                            canvas.drawRoundRect(rect,6f,6f,paint)
                            paint.color=courseMarks[ci].toInt() or 0xff000000.toInt()
                            canvas.drawRoundRect(RectF(rect.left,rect.top+2f,rect.left+2.5f,rect.bottom-2f),1.5f,1.5f,paint)
                            val tag=if(stack.items.size>1)"+${stack.items.size-1} " else ""
                            drawText(tag+l.name,rect.left+4.5f,rect.top+minOf(11.5f,cell*0.72f),rect.width()-6f,minOf(9.8f,cell*0.62f),ink,true)
                            if(rect.height()>=24f && l.room.isNotBlank()){
                                drawText(l.room,rect.left+4.5f,rect.top+minOf(22f,cell*1.45f),rect.width()-6f,minOf(8.8f,cell*0.56f),secondary)
                            }
                        }
                    }
                } else {
                    drawHeader("昆明理工大学",dayModel.dateText,dayModel.dowText,pad,11f)
                    val listTop=pad+24f
                    val footerY=h-pad+1f
                    val listBottom=footerY-18f
                    val availH=(listBottom-listTop).coerceAtLeast(40f)
                    val items=dayModel.items

                    if(items.isEmpty()){
                        drawText("今日暂无课程",w/2f,listTop+availH*0.44f,innerW,14.5f,ink,true,Paint.Align.CENTER)
                        drawText("第 $weekNum 周 · 享受轻松时光",w/2f,listTop+availH*0.44f+20f,innerW,11f,secondary,false,Paint.Align.CENTER)
                    } else if(kind=="Today" && items.size>=3 && w>=250) {
                        // Wide 4x2: clean 2-column grid showing all lessons of the day with color bars
                        val colGap=14f
                        val colW=(innerW-colGap)/2f
                        val rowsPerCol=((items.size+1)/2).coerceAtLeast(1)
                        val rowH=availH/rowsPerCol
                        val lines=if(rowH>=48f)3 else if(rowH>=28f)2 else 1
                        items.forEachIndexed { idx,item ->
                            val colIdx=idx%2
                            val rowIdx=idx/2
                            val cx=pad+colIdx*(colW+colGap)
                            val cy=listTop+rowIdx*rowH
                            drawLessonItem(item,cx,cy,colW,rowH-3f,lines,compact=rowsPerCol>=3)
                        }
                    } else {
                        // 2x2 ("Next") and 4x4 ("Timeline") — faithful to reference layout, showing ALL daily lessons
                        val count=items.size
                        val isTall=kind=="Timeline"
                        when {
                            count==1 -> {
                                drawLessonItem(items[0],pad,listTop+4f,innerW,availH,lines=3,compact=false)
                            }
                            count==2 -> {
                                val slotH=availH/2f
                                val lines=if(slotH>=52f)3 else 2
                                items.forEachIndexed { i,item ->
                                    drawLessonItem(item,pad,listTop+i*slotH+2f,innerW,slotH-4f,lines=lines,compact=!isTall)
                                }
                            }
                            else -> {
                                val slotH=availH/count
                                val lines=when {
                                    slotH>=50f -> 3
                                    slotH>=24.5f -> 2
                                    else -> 1
                                }
                                items.forEachIndexed { i,item ->
                                    drawLessonItem(item,pad,listTop+i*slotH+1f,innerW,slotH-2f,lines=lines,compact=true)
                                }
                            }
                        }
                    }
                    // Minimal centered footer matching reference ("今日还有1门课 >")
                    drawText(dayModel.footerText,w/2f,footerY,innerW,11.5f,secondary,false,Paint.Align.CENTER)
                }

                val rv=RemoteViews(ctx.packageName,R.layout.zz_school)
                rv.setImageViewBitmap(R.id.zz_school,bmp)
                val firstActiveId=dayModel.items.firstOrNull{!it.ended}?.id ?: dayModel.items.firstOrNull()?.id.orEmpty()
                rv.setOnClickPendingIntent(R.id.zz_school,tap(ctx,if(!week && !dayModel.isTomorrow)firstActiveId else "",ID+id))
                manager.updateAppWidget(id,rv)
            }
        }
        return any
    }
}

internal data class WidgetLessonItem(
    val id:String,
    val name:String,
    val room:String,
    val teacher:String,
    val slotLabel:String,
    val beginText:String,
    val timeRange:String,
    val timeCompact:String,
    val ended:Boolean,
    val active:Boolean,
    val colorIndex:Int
)

internal data class WidgetDayModel(
    val dateText:String,
    val dowText:String,
    val isTomorrow:Boolean,
    val items:List<WidgetLessonItem>,
    val remainingCount:Int,
    val footerText:String
)

internal fun widgetDayModel(t:Term,now:LocalDateTime):WidgetDayModel {
    val today=now.toLocalDate()
    val todayLessons=t.on(today)
    val tomorrow=today.plusDays(1)
    val tomorrowLessons=t.on(tomorrow)
    val useTomorrow=todayLessons.isEmpty() && tomorrowLessons.isNotEmpty()
    val targetDate=if(useTomorrow)tomorrow else today
    val raw=if(useTomorrow)tomorrowLessons else todayLessons
    val dateText=String.format("%02d.%02d",targetDate.monthValue,targetDate.dayOfMonth)
    val dowText="周"+"一二三四五六日"[targetDate.dayOfWeek.value-1]
    val nowTime=now.toLocalTime()
    val items=raw.map { l ->
        val begin=t.begin(l)
        val end=t.end(l)
        val ended=!useTomorrow && end<=nowTime
        val active=!useTomorrow && begin<=nowTime && nowTime<end
        val slot=if(l.first==l.last)"第${l.first}节" else "第${l.first}-${l.last}节"
        WidgetLessonItem(
            id=l.id,
            name=l.name,
            room=l.room,
            teacher=l.teacher,
            slotLabel=slot,
            beginText=begin.toString(),
            timeRange="$begin - $end",
            timeCompact="$begin-$end",
            ended=ended,
            active=active,
            colorIndex=l.color.mod(6)
        )
    }
    val remaining=if(useTomorrow)items.size else items.count{!it.ended}
    val footer=when {
        items.isEmpty() -> "今日无课 · 查看课表 >"
        useTomorrow -> "明日共有${items.size}门课 >"
        remaining>0 -> "今日还有${remaining}门课 >"
        else -> "今日${items.size}门课已结束 >"
    }
    return WidgetDayModel(dateText,dowText,useTomorrow,items,remaining,footer)
}

internal fun widgetCanvasDp(
    kind: String,
    minW: Int,
    maxW: Int,
    minH: Int,
    maxH: Int,
    reportedSizes: List<Pair<Int, Int>> = emptyList()
): Pair<Int, Int> {
    val defW = if (kind == "Next") 172 else 336
    val defH = when (kind) {
        "Next" -> 172
        "Today" -> 168
        "Timeline" -> 336
        else -> 410
    }
    val bestReported = reportedSizes
        .filter { it.first > 40 && it.second > 40 }
        .maxByOrNull { it.first * it.second }
    val baseW = bestReported?.first ?: maxOf(minW, maxW)
    val baseH = bestReported?.second ?: maxOf(minH, maxH)
    if (kind == "Next") {
        // 2x2 desktop slot on 4-column launchers (e.g., OriginOS) is square; OriginOS often reports a pinched minWidth (~125dp).
        val h = (if (baseH > 40) baseH else defH).coerceIn(156, 260)
        val w = maxOf(if (baseW > 40) baseW else defW, h).coerceIn(156, 360)
        return w to h
    }
    val w = (if (baseW > 40) baseW else defW).coerceIn(220, 440)
    val h = (if (baseH > 40) baseH else defH).coerceIn(140, 520)
    return w to h
}

class CourseAlarmReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent) {
        val work=goAsync()
        val app=context.applicationContext
        val wakeLock=SchoolLive.acquireWakeLock(app,"solu:course-receiver")
        Thread({
            try { SchoolLive.update(app,intent) } finally {
                SchoolLive.releaseWakeLock(wakeLock)
                work.finish()
            }
        },"course-alarm").start()
    }
}
