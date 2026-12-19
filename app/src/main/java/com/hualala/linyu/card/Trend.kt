package com.hualala.linyu.card

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hualala.linyu.ui.theme.*
import kotlin.math.*

@Composable internal fun Choice(labels: List<String>, selected: Int, expand: Boolean=false, choose: (Int)->Unit) {
    val cumulus = LocalCumulusEnabled.current
    val segment = if (cumulus) Wishdrift.Pill else RoundedCornerShape(15.dp)
    Row((if (expand) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState()))
        .background(if(cumulus) AppColors.ActiveBg else AppColors.Background,segment).padding(3.dp),
        verticalAlignment=Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Box((if (expand) Modifier.weight(1f) else Modifier)
                .heightIn(min = if(cumulus) 48.dp else 36.dp)
                .background(if (on) AppColors.SolidSurface else Color.Transparent,segment)
                .semantics { this.selected=on }
                .clickable(role=Role.Tab) { choose(index) }
                .padding(horizontal=if (expand) 2.dp else 9.dp,vertical=9.dp),
                contentAlignment=Alignment.Center) {
                Text(label,fontSize=13.sp,fontWeight=if(on) FontWeight.Bold else FontWeight.Medium,
                    color=if(on) AppColors.Accent else AppColors.TextSecondary)
            }
        }
    }
}

private fun axisTop(cents: Long): Double {
    val maxY = (cents/100.0).coerceAtLeast(1.0)
    val unit = 10.0.pow(floor(log10(maxY)))
    return ceil(maxY / unit * 2) * unit / 2
}

@Composable internal fun Trend(points: List<Bucket>, mode: Int, line: Boolean, selected: Span?, onPick:(Span?)->Unit) {
    val cumulus = LocalCumulusEnabled.current
    val palette = CumulusPalette
    val expense = if(cumulus) Wishdrift.Data else AppColors.Accent
    val income = if(cumulus) palette.ink else AppColors.Success
    val label = AppColors.TextSecondary
    val background = AppColors.ActiveBg
    val colors = when(mode) { 0 -> listOf(expense); 1 -> listOf(income); else -> listOf(expense,income) }
    val data = remember(points,mode) {
        colors.indices.map { k -> points.map { b -> b.sum?.let {
            if (mode==1 || k==1) it.added else it.spent
        } } }
    }
    val ceiling = axisTop(data.flatten().filterNotNull().maxOrNull() ?: 0L)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("金额（元）",fontSize=12.sp,color=label,modifier=Modifier.weight(1f))
        if(mode!=1) Text("● 消费",color=expense,fontSize=12.sp)
        if(mode!=0) Text("● 充值",color=income,fontSize=12.sp)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minWidth = if(mode==2) 28 else 22
        val w = maxOf(maxWidth, (points.size * minWidth).dp)
        val scroll = rememberScrollState()
        LaunchedEffect(points.first().span,points.last().span) { scroll.scrollTo(scroll.maxValue) }
        Row(Modifier.horizontalScroll(scroll)) {
            Canvas(Modifier.width(w).height(176.dp)
                .semantics { contentDescription = "消费趋势图，点击日期可筛选明细" }
                .pointerInput(points) {
                    detectTapGestures { tap ->
                        val b = points[(tap.x/size.width*points.size).toInt().coerceIn(points.indices)]
                        onPick(b.span)
                    }
                }) {
                val step = size.width / points.size
                val top = 18.dp.toPx()
                val bottom = size.height-27.dp.toPx()
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = label.toArgb()
                    textSize = 11.sp.toPx()
                }
                fun x(i: Int) = step*(i+.5f)
                fun y(v: Long) = bottom - (bottom-top)*(v/100.0/ceiling).toFloat()
                for (tick in 0..2) {
                    val at = bottom-(bottom-top)*tick/2
                    drawLine(label.copy(alpha=.15f),Offset(0f,at),Offset(size.width,at),1.dp.toPx(),
                        pathEffect = if(cumulus) PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(),5.dp.toPx())) else null)
                    if (tick>0) {
                        val value = java.math.BigDecimal.valueOf(ceiling*tick/2).stripTrailingZeros().toPlainString()
                        drawContext.canvas.nativeCanvas.drawText(value,1f,at-4.dp.toPx(),paint)
                    }
                }
                paint.textAlign = android.graphics.Paint.Align.CENTER
                val skip = ceil((if(points.any { it.label.length>3 }) 47.dp else 32.dp).toPx()/step).toInt().coerceAtLeast(1)
                points.forEachIndexed { i,b ->
                    if (selected==b.span) drawRoundRect(background.copy(alpha=.68f),
                        Offset(step*i,top), Size(step,bottom-top),CornerRadius(6.dp.toPx()))
                    if (b.sum==null) drawLine(label.copy(alpha=.4f), Offset(x(i)-3.dp.toPx(),bottom-4.dp.toPx()),
                        Offset(x(i)+3.dp.toPx(),bottom-4.dp.toPx()),1.dp.toPx())
                    if ((points.lastIndex-i)%skip==0) {
                        val margin = paint.measureText(b.label)/2+1
                        drawContext.canvas.nativeCanvas.drawText(b.label,x(i).coerceIn(margin,size.width-margin),
                            size.height-6.dp.toPx(),paint)
                    }
                }
                data.forEachIndexed { k,series ->
                    val color = colors[k]
                    var prior: Offset? = null
                    series.forEachIndexed { i,v ->
                        if(v==null) { prior=null; return@forEachIndexed }
                        val cy = y(v)
                        if (line) {
                            val dot = Offset(x(i),cy)
                            prior?.let { previous ->
                                if(cumulus) {
                                    val mid = (previous.x + dot.x) / 2
                                    val curve = Path().apply {
                                        moveTo(previous.x, previous.y)
                                        cubicTo(mid, previous.y, mid, dot.y, dot.x, dot.y)
                                    }
                                    val area = Path().apply {
                                        addPath(curve)
                                        lineTo(dot.x, bottom)
                                        lineTo(previous.x, bottom)
                                        close()
                                    }
                                    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha=.18f), Color.Transparent),
                                        startY=top, endY=bottom))
                                    drawPath(curve, color, style=androidx.compose.ui.graphics.drawscope.Stroke(
                                        3.dp.toPx(), cap=StrokeCap.Round))
                                } else drawLine(color,previous,dot,2.3.dp.toPx(),StrokeCap.Round)
                            }
                            val highlight = points[i].span==selected || i==points.lastIndex
                            if(cumulus && highlight) {
                                drawCircle(color.copy(alpha=.16f), 10.dp.toPx(),dot)
                                drawCircle(palette.ink, 5.dp.toPx(),dot)
                                drawCircle(Color.White, 3.dp.toPx(),dot)
                            } else drawCircle(color,if(points[i].span==selected) 5.dp.toPx() else 3.dp.toPx(),dot)
                            prior=dot
                        } else if (v>0L) {
                            val bar = min(19.dp.toPx(),step*.68f/colors.size)
                            val shift = if(colors.size==1) 0f else (k-.5f)*(bar+2.dp.toPx())
                            drawRoundRect(color,Offset(x(i)+shift-bar/2,cy),Size(bar,bottom-cy),
                                CornerRadius(min(bar/3,4.dp.toPx())))
                        }
                    }
                }
            }
        }
    }
    if (selected==null) {
        Text("点选日期查看明细"+if(points.size>11) " · 左右滑动查看更多" else "",
            color=label,fontSize=12.sp)
    }
}
