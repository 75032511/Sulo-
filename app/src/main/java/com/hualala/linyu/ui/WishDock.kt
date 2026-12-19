package com.hualala.linyu.ui

import android.animation.ValueAnimator
import kotlinx.coroutines.channels.Channel
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.theme.*
import kotlin.math.abs

internal val wishDockLabels = listOf("首页", "课表", "校园服务", "账单", "我的")
private val symbols = listOf(WarmGlyph.HOME, WarmGlyph.CALENDAR, WarmGlyph.GRID, WarmGlyph.BILL, WarmGlyph.PERSON)

/** Pointer coordinates are mapped against a snapshot of the five visible hit targets. */
internal fun dockPosition(fraction:Float, centers:List<Float>):Double {
    val right=centers.indexOfFirst{it>=fraction}
    if(right<0)return centers.lastIndex.toDouble()
    if(right==0)return 0.0
    val start=centers[right-1]
    return right-1.0+(fraction-start)/(centers[right]-start)
}

internal fun dockHit(x:Float,widths:List<Float>,sum:Float=widths.sum()):Int {
    val px=x.coerceIn(0f,1f)*sum
    var right=0f
    for(i in widths.indices){
        right+=widths[i]
        if(px<right)return i
    }
    return widths.lastIndex
}

@Composable internal fun WishDock(tab:Int, choose:(Int)->Unit, modifier:Modifier=Modifier) {
    val palette=CumulusPalette
    val ink=if(AppColors.isDark)palette.secondary else Color(0xFF62718B)
    val chooseNow by rememberUpdatedState(choose)
    val motion=remember{LiquidDockMotion(tab)}
    val animate=ValueAnimator.areAnimatorsEnabled()
    val wakeups=remember{Channel<Unit>(Channel.CONFLATED)}
    val position=remember{mutableFloatStateOf(tab.toFloat())}
    val lift=remember{mutableFloatStateOf(0f)}
    val speed=remember{mutableFloatStateOf(0f)}
    fun publish(){
        position.floatValue=motion.selection.x.toFloat()
        speed.floatValue=motion.selection.v.toFloat()
        lift.floatValue=motion.lift.x.toFloat()
    }
    fun wake(){ wakeups.trySend(Unit) }
    LaunchedEffect(tab,animate) {
        motion.select(tab)
        wake()
    }
    // A conflated wake-up cannot be lost when a second tap arrives on the settle frame.
    LaunchedEffect(motion,animate){
        for(signal in wakeups) {
            if(!animate){motion.finish();publish();continue}
            var last=withFrameNanos{it}
            while(!motion.settled){
                val now=withFrameNanos{it}
                motion.advance((now-last)/1e9)
                publish()
                last=now
            }
            motion.finish()
            publish()
        }
    }
    val widths=remember(tab){ List(5){ if(it==tab)1.82f else 1f } }
    val total=widths.sum()
    val centers=remember(tab){ widths.indices.map{(widths.take(it).sum()+widths[it]/2f)/total} }
    val current by rememberUpdatedState(centers)
    val night=AppColors.isDark
    val film=remember(night,palette){
        Brush.verticalGradient(listOf(palette.surface.copy(.98f),palette.surface.copy(.99f),palette.skyMid.copy(.98f)))
    }
    val edge=remember(night,palette){
        Brush.verticalGradient(listOf(Color.White.copy(if(night).27f else .95f),palette.link.copy(.06f),palette.surface.copy(.53f)))
    }
    Box(modifier.fillMaxWidth().padding(horizontal=19.dp,vertical=10.dp).height(64.dp)
        .shadow(11.dp,Wishdrift.Pill,clip=false,ambientColor=Wishdrift.Shadow.copy(.45f),spotColor=Wishdrift.Shadow.copy(.54f))
        .pointerInput(motion,animate,tab){
            var marks=current
            fun pos(x:Float)=dockPosition(x/size.width.coerceAtLeast(1),marks)
            var fraction=0f
            val totalWeight=widths.sum()
            fun track(px:Float) {
                fraction=(px/size.width.coerceAtLeast(1)).coerceIn(0f,1f)
                motion.drag(pos(px))
                wake()
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart={marks=current;motion.begin(pos(it.x));track(it.x)},
                    onDragEnd={
                        val value=dockHit(fraction,widths,totalWeight)
                        motion.select(value)
                        wake()
                        chooseNow(value)
                    },
                    onDragCancel={motion.release(false);wake()}
                ){change,_ -> change.consume();track(change.position.x)}
            } finally {
                if(motion.dragging){motion.release(false);wake()}
            }
        }) {
        Box(Modifier.matchParentSize().clip(Wishdrift.Pill).background(film)
            .border(1.dp,edge,Wishdrift.Pill))
        Canvas(Modifier.matchParentSize().graphicsLayer()){
            val x=position.floatValue.coerceIn(0f,4f)
            val start=x.toInt().coerceAtMost(3)
            val t=x-start
            val v=speed.floatValue
            val press=lift.floatValue.coerceIn(0f,1.15f)
            val center=(centers[start]+(centers[start+1]-centers[start])*t)*size.width
            val slot=(1.82f-.58f*press)*size.width/total
            val w=((slot-7.dp.toPx())*(1+.34f*press)*(1+minOf(.5f,abs(v)*.055f))).coerceIn(1f,minOf(size.width,size.width*2.12f/total).coerceAtLeast(1f))
            val h=((size.height-14.dp.toPx())*(1+.52f*press)*(1-minOf(.14f,abs(v)*.014f))).coerceIn(1f,(size.height-3.dp.toPx()).coerceAtLeast(1f))
            val left=(center-w/2+(v*.02f).coerceIn(-1f,1f)*3.dp.toPx()).coerceIn(0f,size.width-w)
            val top=((size.height-h)/2-1.5.dp.toPx()*press).coerceAtLeast(0f)
            val xy=Offset(left,top)
            val dims=Size(w,h)
            val r=CornerRadius(h/2)
            drawRoundRect(palette.link.copy(.08f),xy+Offset(0f,1.5.dp.toPx()),dims,r)
            drawRoundRect(Brush.linearGradient(listOf(palette.tile, palette.link.copy(if(night).27f else .16f),palette.tile),xy,xy+Offset(w,h)),xy,dims,r)
            if(press>.01f) {
                val shine=Offset(left+w*(.48f+.27f*(v*.03f).coerceIn(-1f,1f)),top)
                drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(.42f*press),Color.Transparent),shine,w*.57f),xy,dims,r)
            }
            drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(if(night).30f else .90f),Color.Transparent),top,top+h*.5f),
                xy,dims,r,style=Stroke(1.dp.toPx()))
        }
        Row(Modifier.fillMaxSize().selectableGroup(),verticalAlignment=Alignment.CenterVertically){
            wishDockLabels.forEachIndexed{i,name->
                val selected=i==tab
                val color=if(selected)palette.link else ink
                Row(Modifier.weight(widths[i]).fillMaxHeight().clip(Wishdrift.Pill)
                    .selectable(selected,role=Role.Tab,onClick={chooseNow(i)})
                    .semantics{if(!selected)contentDescription=name},
                    horizontalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterHorizontally),
                    verticalAlignment=Alignment.CenterVertically) {
                    WarmIcon(symbols[i],color,Modifier.size(21.dp).graphicsLayer{
                        val scale=1+.3f*lift.floatValue*(1-abs(position.floatValue-i)).coerceIn(0f,1f)
                        scaleX=scale;scaleY=scale
                    })
                    if(selected) {
                        val small=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<370 || androidx.compose.ui.platform.LocalDensity.current.fontScale>1.15f
                        val label=if(i==2 && small)"服务" else name
                        Text(label,style=Wishdrift.RowTitle.copy(fontSize=if(i==2)13.sp else 14.sp),color=color,maxLines=1,softWrap=false)
                    }
                }
            }
        }
    }
}
