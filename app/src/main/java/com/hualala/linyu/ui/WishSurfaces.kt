package com.hualala.linyu.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.theme.*

internal fun Modifier.cobaltHero() = shadow(15.dp, Wishdrift.Hero, ambientColor = Wishdrift.Action.copy(.6f),
    spotColor = Wishdrift.Action.copy(.78f)).clip(Wishdrift.Hero).background(Brush.linearGradient(Wishdrift.HeroStops))
    .drawBehind {
        drawCircle(Color.White.copy(.082f),size.width*.33f, Offset(size.width*.88f,-size.height*.06f))
        drawRect(Brush.linearGradient(listOf(Color.White.copy(.135f),Color.Transparent), end=Offset(size.width*.48f,size.height*.38f)))
        drawLine(Color.White.copy(.42f),Offset.Zero,Offset(size.width,0f),2.dp.toPx())
    }

@Composable internal fun WishRing(value: Float, number: String, caption: String, foot: String = "",fullWidth:Boolean=false) {
    val t by animateFloatAsState(value.coerceIn(0f,1f),spring(MorphMotion.uiRatio,MorphMotion.UiStiffness),label="圆环")
    BoxWithConstraints(Modifier.fillMaxWidth(if(fullWidth)1f else .34f).widthIn(max=112.dp).aspectRatio(1f),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.minDimension*.09f
            val d = androidx.compose.ui.geometry.Size(size.width-w,size.height-w)
            drawCircle(Color.White.copy(.22f),d.width/2,style=Stroke(w))
            if (t > 0f) drawArc(Color.White,-90f,360f*t.coerceAtMost(1f),false,Offset(w/2,w/2),d,style=Stroke(w,cap=StrokeCap.Round))
        }
        val captionSize=(maxWidth.value/9).coerceAtMost(12f).sp
        val font = (maxWidth.value / (if(number.length>4) 5.8f else if(number.length>2) 4.8f else 3.6f)).coerceAtMost(30f)
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Text(number, color=Color.White, fontWeight=FontWeight.ExtraBold,fontSize=font.sp,lineHeight=(font+2).sp,maxLines=1)
            Text(caption,color=Color.White,fontSize=captionSize,lineHeight=15.sp,maxLines=1)
            if(foot.isNotEmpty()) Text(foot,color=Color.White,style=Wishdrift.Tag)
        }
    }
}
@Composable internal fun Orb(label:String, icon:WarmGlyph, onTap:()->Unit) {
    val p=CumulusPalette
    IconButton(onTap,Modifier.size(44.dp).shadow(6.dp,Wishdrift.Pill,ambientColor=Wishdrift.Shadow.copy(.4f),spotColor=Wishdrift.Shadow.copy(.36f))
        .background(p.surface.copy(.96f),Wishdrift.Pill).semantics{contentDescription=label}) {
        WarmIcon(icon,p.ink,Modifier.size(20.dp))
    }
}
