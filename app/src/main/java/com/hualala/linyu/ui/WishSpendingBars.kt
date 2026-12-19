package com.hualala.linyu.ui

import androidx.compose.animation.core.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.TextStyle
import java.math.BigDecimal
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.hualala.linyu.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun WishSpendingBars(
    bars: List<MorphBar>, selected: Int, line:Boolean=false, onSelect: (Int) -> Unit
) {
    if (bars.isEmpty()) return
    val p = CumulusPalette
    val onPick by rememberUpdatedState(onSelect)
    val highlighted = bars.getOrNull(selected)
    val best=morphPeak(bars)
    val peak = bars.maxOf { it.total ?: 0L }.coerceAtLeast(1L)
    val motion = android.animation.ValueAnimator.areAnimatorsEnabled()
    val heights = remember(bars.size) { List(bars.size) { Animatable(0f) } }
    val segments=remember(bars.size){List(bars.size){List(4){Animatable(0f)}}}
    val emphasis=remember(bars.size){List(bars.size){Animatable(0f)}}
    LaunchedEffect(selected,best,motion,bars.size) {
        emphasis.forEachIndexed{i,v->launch{
            val end=if(i==(selected.takeIf{it in bars.indices} ?: best))1f else 0f
            if(motion)v.animateTo(end,spring(MorphMotion.uiRatio,MorphMotion.UiStiffness)) else v.snapTo(end)
        }}
    }
    LaunchedEffect(bars, motion) {
        heights.forEachIndexed { index, value ->
            launch {
                val target = ((bars[index].total ?: 0L).toDouble() / peak).toFloat().coerceIn(0f, 1f)
                if(motion)delay(MorphMotion.StaggerMs * index)
                val fractions=bars[index].fractions
                segments[index].forEachIndexed { j,v->
                    val part=if(j==3)fractions.drop(3).sum() else fractions.getOrNull(j)?:0f
                    if(part!=0f || v.value!=0f)launch{
                        if(motion)v.animateTo(part,spring(MorphMotion.barRatio,MorphMotion.BarStiffness))
                        else v.snapTo(part)
                    }
                }
                if (motion) {
                    value.animateTo(target, spring(MorphMotion.barRatio, MorphMotion.BarStiffness))
                } else value.snapTo(target)
            }
        }
    }
    val focus = remember { Animatable(0f) }
    val column = selected.takeIf { it in bars.indices }
    LaunchedEffect(column, bars.size, motion) {
        if (column != null) {
            if (!motion) focus.snapTo(column.toFloat())
            else focus.animateTo(column.toFloat(), spring(MorphMotion.uiRatio, MorphMotion.UiStiffness))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available=maxWidth
        val plot = if (bars.size <= 7) 91.dp else 124.dp
        val slotDp = maxWidth / bars.size
        val bubbleWidth = minOf(maxWidth,130.dp)
        val ticks=morphTicks(bars.size, (maxWidth.value / if(bars.size<=7)32 else 47).toInt().coerceAtLeast(1))
        Column {
        Canvas(Modifier.fillMaxWidth().height(plot)
            .semantics {
                contentDescription = "每日消费柱状图"
                customActions = listOf(
                    CustomAccessibilityAction("上一天") {
                        onPick((selected - 1).coerceIn(bars.indices)); true
                    },
                    CustomAccessibilityAction("下一天") {
                        onPick((selected + 1).coerceIn(bars.indices)); true
                    }
                )
            }
            .pointerInput(bars.size) {
                detectTapGestures { at -> onPick(morphHit(at.x, size.width, bars.size)) }
            }
            .pointerInput(bars.size) {
                var x = 0f
                detectHorizontalDragGestures(onDragStart = { at ->
                    x = at.x
                    onPick(morphHit(x, size.width, bars.size))
                }) { change, delta ->
                    change.consume()
                    x += delta
                    onPick(morphHit(x, size.width, bars.size))
                }
            }) {
            val slot = size.width / bars.size
            val barW = (slot * .9f).coerceAtMost(48.dp.toPx())
            val top = 22.dp.toPx()
            val bottom = 3.dp.toPx()
            val floor = 3.dp.toPx()
            var last:Offset?=null
            bars.forEachIndexed { index, bar ->
                val h = (heights[index].value.coerceIn(0f,1f) * (size.height-top-bottom)).coerceAtLeast(floor)
                val x=(index+.5f)*slot
                val y=size.height-bottom-h
                val highlight=index==(column ?: best)
                val base=when {
                    column!=null->p.tile
                    index==bars.lastIndex->p.link.copy(.41f)
                    else->p.tile
                }
                if(bar.total==null) {
                    drawLine(p.tertiary,Offset(x-slot*.18f,y),Offset(x+slot*.18f,y),2.dp.toPx(),StrokeCap.Round)
                    last=null
                } else if(line) {
                    val dot=Offset(x,y)
                    last?.let{drawLine(p.link,it,dot,2.dp.toPx(),StrokeCap.Round)}
                    drawCircle(if(highlight)p.link else p.surface,if(highlight)5.dp.toPx() else 3.dp.toPx(),dot)
                    drawCircle(p.link,2.dp.toPx(),dot)
                    last=dot
                } else {
                    val left=x-barW/2
                    val radius=CornerRadius(minOf(10.dp.toPx(),barW/2,h/2))
                    val clip=Path().apply{addRoundRect(RoundRect(Rect(Offset(left,y),Size(barW,h)),radius))}
                    clipPath(clip){
                        val intensity=emphasis[index].value.coerceIn(0f,1f)
                        val stops=Wishdrift.HeroStops.map{androidx.compose.ui.graphics.lerp(base,it,intensity)}
                        drawRect(Brush.verticalGradient(stops,y,y+h),Offset(left,y),Size(barW,h))
                        var lower=y+h
                        val sum=segments[index].sumOf{it.value.coerceAtLeast(0f).toDouble()}.toFloat().coerceAtLeast(.001f)
                        segments[index].forEachIndexed { j,anim ->
                            val segment=h*anim.value.coerceAtLeast(0f)/sum
                            if(j>0 && segment>0f && lower<y+h) {
                                drawRect((if(highlight) Color.White else p.link).copy(.10f+(j%4)*.07f),
                                    Offset(left,lower-segment),Size(barW,segment))
                                drawLine(p.surface.copy(.89f),Offset(left,lower),Offset(left+barW,lower),2.dp.toPx())
                            }
                            lower-=segment
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(23.dp)){
            ticks.forEach{i->
                val w=minOf(available,if(bars.size<=7)slotDp else 46.dp)
                Box(Modifier.offset(x=(slotDp*(i+.5f)-w/2).coerceIn(0.dp,available-w)).width(w),contentAlignment=Alignment.Center){
                    RollingLabel(bars[i].label,260,0,p.secondary,MaterialThemeAxisLabel)
                }
            }
        }
        }
        if(column==null && bars.size<=7) bars.forEachIndexed { i,b ->
            val label=b.total?.let{BigDecimal.valueOf(it,2).stripTrailingZeros().toPlainString()} ?: "—"
            Box(Modifier.offset(x=slotDp*i,y=(plot-25.dp)*(1f-heights[i].value.coerceIn(0f,1f))).width(slotDp),
                contentAlignment=Alignment.Center) {
                Text(label,color=if(i==best)p.link else p.ink,style=Wishdrift.Tag.copy(fontSize=if(label.length>=5)10.sp else 12.sp),maxLines=1)
            }
        }
        if(highlighted!=null) {
            val shift=(slotDp*(focus.value+.5f)-bubbleWidth/2).coerceIn(0.dp,maxWidth-bubbleWidth)
            val rise=remember{Animatable(0f)}
            var prior by remember{mutableStateOf(bars)}
            LaunchedEffect(bars,selected,motion){
                val target=((highlighted.total ?: 0L).toDouble()/peak).toFloat()
                val changed=prior!=bars
                prior=bars
                if(!motion)rise.snapTo(target)
                else if(changed){
                    delay(selected*MorphMotion.StaggerMs)
                    rise.animateTo(target,spring(MorphMotion.barRatio,MorphMotion.BarStiffness))
                }else rise.animateTo(target,spring(MorphMotion.uiRatio,MorphMotion.UiStiffness))
            }
            Box(Modifier.offset(x=shift,y=(plot-30.dp)*(1f-rise.value.coerceIn(0f,1f))).width(bubbleWidth).clip(Wishdrift.Pill).background(p.ink).padding(vertical=5.dp),
                contentAlignment=Alignment.Center){
                RollingLabel(highlighted.label+" · "+(highlighted.total?.let(::morphMoney) ?: "数据不完整"),300,6,p.surface,Wishdrift.Tag)
            }
        }
    }
}
private val MaterialThemeAxisLabel = Wishdrift.Tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal)

@Composable internal fun RollingLabel(value:String,ms:Int,dy:Int,ink:Color,style:TextStyle) {
    val travel=with(androidx.compose.ui.platform.LocalDensity.current){dy.dp.roundToPx()}
    val easing=Easing { MorphMotion.easeOut(it) }
    AnimatedContent(value,transitionSpec={
        (fadeIn(tween(ms,easing=easing))+slideInVertically(tween(ms,easing=easing)){travel})
            .togetherWith(fadeOut(tween(ms,easing=easing))+slideOutVertically(tween(ms,easing=easing)){-travel})
    },label="数值滚动"){Text(it,style=style,color=ink,maxLines=1)}
}
@Composable internal fun RollingFen(fen:Long) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val text=morphMoney(fen)
        val font=(maxWidth.value/(text.length*.6f)).coerceIn(16f,41f)
        RollingLabel(text,380,14,Color.White,Wishdrift.HeroFigure.copy(fontSize=font.sp,lineHeight=(font+5).sp))
    }
}
