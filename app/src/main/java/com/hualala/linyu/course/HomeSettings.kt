package com.hualala.linyu.course

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.*
import com.hualala.linyu.ui.theme.*

internal fun pickShortcut(current:List<String>, name:String):List<String> = when {
    name !in services -> current
    name in current -> if(current.size>1) current-name else current
    current.size<5 -> current+name
    else -> current
}

internal fun serviceHidden(name:String)="service:$name"
internal fun Options.serviceOrder()=if(!serviceOrderEdited && order==services)shortcutsOrder else order
internal fun moveService(list:List<String>,from:Int,to:Int):List<String> {
    if(from !in list.indices || to !in list.indices || from==to)return list
    return list.toMutableList().apply{add(to,removeAt(from))}
}
@OptIn(ExperimentalMaterial3Api::class,ExperimentalLayoutApi::class)
@Composable internal fun Desk.HomeSettings(close:()->Unit,order:()->Unit) {
    var quick by rememberSaveable {mutableStateOf(ArrayList(prototypeShortcuts(o.quick)))}
    var agenda by rememberSaveable {mutableStateOf("今日课程" !in o.hidden)}
    var balance by rememberSaveable {mutableStateOf("校园卡" !in o.hidden)}
    var sorted by rememberSaveable{mutableStateOf(ArrayList(o.serviceOrder()))}
    var disabled by rememberSaveable{mutableStateOf(ArrayList(sorted.filter{serviceHidden(it) in o.hidden && it !in quick}))}
    var hint by remember {mutableStateOf("")}
    val p=CumulusPalette
    fun saveSelection() {
        val hidden=(o.hidden-setOf("今日课程","校园卡","快捷入口")-services.map(::serviceHidden).toSet()).toMutableSet()
        hidden.addAll(disabled.map(::serviceHidden))
        if(!agenda)hidden.add("今日课程")
        if(!balance)hidden.add("校园卡")
        if("快捷入口" in o.hidden && quick==prototypeShortcuts(o.quick)) hidden.add("快捷入口")
        options(o.copy(quick=quick.toList(),hidden=hidden,order=sorted.toList(),serviceOrderEdited=true))
    }
    ModalBottomSheet(onDismissRequest=close, sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=p.surface,contentColor=p.ink,shape=Wishdrift.Hero) {
        Column(Modifier.fillMaxWidth().padding(horizontal=21.dp).padding(bottom=12.dp)){
        Column(Modifier.weight(1f,fill=false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(15.dp)) {
            Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
                Text(if(dialog=="服务排序")"常用服务管理" else "首页管理",style=Wishdrift.Section)
                IconButton(close,Modifier.align(Alignment.CenterEnd).semantics{contentDescription="取消修改"}){
                    WarmIcon(WarmGlyph.PLUS,p.ink,Modifier.size(19.dp).rotate(45f))
                }
            }
            Text("选取 1 到 5 个常用入口，按选择顺序排列。",style=Wishdrift.Body,color=p.secondary)
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                sorted.forEach { name->
                    val index=quick.indexOf(name)
                    val active=index>=0
                    Text((if(active)"${index+1} · " else "")+name,
                        Modifier.clip(Wishdrift.Pill).background(if(active)p.ink else p.surface)
                            .border(1.dp,if(active)p.ink else p.hairline,Wishdrift.Pill)
                            .toggleable(active,role=Role.Checkbox) {
                                val picked=pickShortcut(quick,name)
                                hint=when{
                                    picked!=quick->""
                                    active->"至少保留一个入口"
                                    else->"已选五个，请先取消一个再添加"
                                }
                                if(name in picked) disabled=ArrayList(disabled-name)
                                quick=ArrayList(picked)
                            }.padding(horizontal=14.dp,vertical=12.dp),
                        color=if(active)p.surface else p.ink,style=Wishdrift.RowTitle)
                }
            }
            if(hint.isNotEmpty())Text(hint,style=Wishdrift.Meta,color=AppColors.Warning)
            Column {
                HomeToggle("今日课程",WarmGlyph.CALENDAR,agenda){agenda=it}
                HorizontalDivider(color=p.hairline.copy(.45f))
                HomeToggle("校园卡余额",WarmGlyph.CARD,balance){balance=it}
                TextButton({saveSelection();order()}){Text("卡片排序与显示",style=Wishdrift.Meta)}
            }
            Text("校园服务",style=Wishdrift.Section)
            Text("长按左侧手柄拖动排序。隐藏服务会同步移出首页。",style=Wishdrift.Meta,color=p.secondary)
            ServiceEditor(sorted,disabled,{from,to->sorted=ArrayList(moveService(sorted,from,to))}) { name,show->
                when {
                    show -> disabled=ArrayList(disabled-name)
                    name in quick && quick.size==1 -> msg("首页至少需要一个常用服务")
                    else -> {disabled=ArrayList(disabled+name); quick=ArrayList(quick-name)}
                }
            }
        }
            Button({saveSelection();close()},Modifier.fillMaxWidth().height(56.dp),
                colors=ButtonDefaults.buttonColors(containerColor=Wishdrift.Action,contentColor=Color.White)){Text("完成")}
        }
    }
}
@Composable private fun HomeToggle(label:String,icon:WarmGlyph,checked:Boolean,set:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=58.dp).toggleable(checked,role=Role.Switch,onValueChange=set),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        WarmIcon(icon,CumulusPalette.ink,Modifier.size(20.dp))
        Text(label,Modifier.weight(1f),style=Wishdrift.RowTitle)
        Switch(checked,onCheckedChange=null)
    }
}

@Composable private fun ServiceEditor(items:List<String>,disabled:List<String>,move:(Int,Int)->Unit,toggle:(String,Boolean)->Unit) {
    val height=54.dp
    val pixels=with(LocalDensity.current){height.toPx()}
    val latest by rememberUpdatedState(items)
    val reorder by rememberUpdatedState(move)
    var held by remember{mutableStateOf<String?>(null)}
    var dy by remember{mutableFloatStateOf(0f)}
    Column {
        items.forEachIndexed{i,label->key(label){
            val raised=held==label
            Row(Modifier.fillMaxWidth().height(height).zIndex(if(raised)1f else 0f)
                .graphicsLayer { translationY=if(raised)dy else 0f }
                .background(if(raised)CumulusPalette.tile else CumulusPalette.surface,Wishdrift.Tile),
                verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).semantics {
                    contentDescription="调整"+label+"顺序"
                    customActions=listOf(CustomAccessibilityAction("上移"){ if(i>0){ move(i,i-1);true } else false },
                        CustomAccessibilityAction("下移"){ if(i<items.lastIndex){move(i,i+1);true} else false })
                }.pointerInput(label,pixels){
                    detectDragGesturesAfterLongPress(
                        onDragStart={held=label;dy=0f},
                        onDragEnd={held=null;dy=0f},
                        onDragCancel={held=null;dy=0f}
                    ){ change,delta->
                        change.consume()
                        val index=latest.indexOf(label)
                        if(index>=0) {
                            dy=(dy+delta.y).coerceIn(-index*pixels,(latest.lastIndex-index)*pixels)
                            val target=(index+(dy/pixels).roundToInt()).coerceIn(latest.indices)
                            if(index!=target){dy-=(target-index)*pixels;reorder(index,target)}
                        }
                    }
                },contentAlignment=Alignment.Center){Text("≡",fontSize=25.sp,color=AppColors.TextSecondary)}
                Text(label,Modifier.weight(1f),style=Wishdrift.RowTitle)
                Switch(label !in disabled,{toggle(label,it)},Modifier.semantics { contentDescription="显示"+label })
            }
        }}
    }
}
