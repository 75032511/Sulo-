package com.hualala.linyu.course

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.hualala.linyu.ui.cobaltHero
import com.hualala.linyu.ui.WishRing
import com.hualala.linyu.ui.WarmGlyph
import com.hualala.linyu.ui.WarmIcon
import com.hualala.linyu.ui.theme.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DateLabel = DateTimeFormatter.ofPattern("M月d日  E", Locale.SIMPLIFIED_CHINESE)
private val TimeLabel = DateTimeFormatter.ofPattern("HH:mm")
private val DefaultHome = listOf("下一节", "今日课程", "快捷入口", "校园卡")
private val OldShortcuts = listOf("校园卡", "校园卡账单", "洗澡", "吹风")
private val LegacyThreeSet = setOf("校园卡", "洗澡", "吹风")
private val DefaultShortcuts45 = listOf("校园卡", "洗澡", "吹风", "洗烘")
private val LegacyFourSet = setOf("校园卡", "洗澡", "吹风", "洗烘")
private val DefaultShortcuts47 = listOf("取件码", "校园卡", "洗澡", "吹风", "洗烘")
internal fun prototypeHomeOrder(config: List<String>, hidden: Set<String>): List<String> =
    (if (config == DefaultHome) listOf("下一节", "快捷入口", "今日课程", "校园卡") else config).filterNot(hidden::contains)
internal fun prototypeShortcuts(config: List<String>): List<String> {
    val distinct = config.distinct()
    return when {
        distinct == OldShortcuts -> DefaultShortcuts47
        distinct.size == 3 && distinct.toSet() == LegacyThreeSet -> distinct + listOf("洗烘", "取件码")
        distinct.size == 4 && distinct.toSet() == LegacyFourSet -> distinct + "取件码"
        else -> distinct.take(5).ifEmpty { listOf("取件码") }
    }
}
internal fun heroCourseTitleFontSp(title: String): Pair<Int, Int> =
    if (title.length > 7) 21 to 27 else 27 to 33

private fun Modifier.paper(shape: androidx.compose.ui.graphics.Shape, page: Color): Modifier =
    fillMaxWidth().shadow(3.dp, shape, ambientColor = Wishdrift.Shadow.copy(alpha = .45f), spotColor = Wishdrift.Shadow.copy(alpha = .45f))
        .clip(shape).background(page)

@Composable
internal fun Desk.PrototypeHome(
    now: LocalDateTime,
    balance: String,
    refreshingCard: Boolean,
    refreshCard: () -> Unit,
    modifier: Modifier,
    manage: () -> Unit,
    openTimetable: () -> Unit,
    launch: (String) -> Unit
) {
    val p = CumulusPalette
    val today = now.toLocalDate()
    val visible = prototypeHomeOrder(o.home, o.hidden.toSet())
    val quick = prototypeShortcuts(o.quick)
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp).padding(top = 9.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Column(Modifier.padding(horizontal = 3.dp)) {
            Text("Solu校园", color = p.link, style = Wishdrift.Tag.copy(fontSize = 15.sp, lineHeight = 22.sp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val greeting = when (now.hour) { in 5..10 -> "上午好"; in 11..13 -> "中午好"; in 14..18 -> "下午好"; else -> "晚上好" }
                    Text(greeting, style = Wishdrift.Display.copy(fontSize = 30.sp, lineHeight = 36.sp), color = p.ink)
                    Text(today.format(DateLabel), style = Wishdrift.Meta, color = p.secondary)
                }
                IconButton(manage, Modifier.size(44.dp).shadow(4.dp, Wishdrift.Pill, ambientColor = Wishdrift.Shadow.copy(alpha = .4f), spotColor = Wishdrift.Shadow.copy(alpha = .4f))
                    .background(p.surface, Wishdrift.Pill).semantics { contentDescription = "首页管理" }) {
                    WarmIcon(WarmGlyph.ADJUST, p.ink, Modifier.size(20.dp))
                }
            }
        }
        com.hualala.linyu.ui.IslandGuideBanner()
        com.hualala.linyu.ui.CourseAlarmHint(o.island && t.lessons.isNotEmpty())
        visible.forEach { item ->
            when (item) {
                "下一节" -> PrototypeCourse(now, { launch("导入课表") }, openTimetable)
                "快捷入口" -> if (quick.isNotEmpty()) PrototypeQuick(quick, launch)
                "今日课程" -> PrototypeAgenda(today)
                "校园卡" -> {
                    val known = balance.startsWith("上次余额  ")
                    val amount = if (known) balance.removePrefix("上次余额  ").substringBefore("     今日消费") else null
                    Row(Modifier.paper(Wishdrift.Card, p.surface).heightIn(min = 74.dp)
                        .clickable(role = Role.Button) { launch("校园卡账单") }.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(if (refreshingCard) "正在刷新校园卡余额…" else "校园卡余额", style = Wishdrift.Meta, color = p.secondary)
                            Text(amount ?: balance, style = if (known) Wishdrift.Figure else Wishdrift.RowTitle, color = p.ink)
                        }
                        if (known) TextButton(refreshCard, enabled = !refreshingCard) {
                            Text(if (refreshingCard) "刷新中" else "刷新", color = p.secondary, style = Wishdrift.Meta)
                        }
                        TextButton({ launch("充值") }) { Text("充值", color = p.link, style = Wishdrift.RowTitle) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Desk.PrototypeCourse(now: LocalDateTime, import: () -> Unit, timetable: () -> Unit) {
    val p = CumulusPalette
    val current=remember(t,now,o.advance){t.phase(now,o.advance)?.takeIf{it.title=="上课中"}}
    val key=current?.let{school.occurrence(now.toLocalDate(),it.lesson)}
    val closed=key!=null && SchoolLive.isClosed(ctx,key)
    val phase=current.takeUnless{closed}
    val next = remember(t, now) { t.next(now) }
    val lesson = current?.lesson ?: next?.second
    val day = if (current != null) now.toLocalDate() else next?.first
    val available = t.lessons.isNotEmpty()
    val today = now.toLocalDate()
    val week = t.week(today)
    val inTerm = week in 1..t.count
    val minutes = phase?.let { ((Duration.between(now, it.until).seconds + 59) / 60).coerceAtLeast(0) }
    val progress = if (phase != null) phase.progress / 100f else if (inTerm && available) week.toFloat() / t.count else 0f
    Row(Modifier.fillMaxWidth().cobaltHero().clickable(role = Role.Button) {
        if (lesson != null && day != null) open(lesson, day) else if (available) timetable() else import()
    }.padding(horizontal = 20.dp, vertical = 18.dp).heightIn(min = 134.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(when { current != null -> "正在上课"; lesson != null -> "下一节课"; else -> "我的课表" },
                style = Wishdrift.RowTitle, color = Color.White)
            val heroTitle = lesson?.name ?: if (available) "暂无后续课程" else "导入课表"
            val (titleSp, lineSp) = heroCourseTitleFontSp(heroTitle)
            Text(
                heroTitle,
                style = Wishdrift.Display.copy(fontSize = titleSp.sp, lineHeight = lineSp.sp),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (lesson != null && day != null) {
                if (day != today) Text(day.format(DateLabel), style = Wishdrift.Meta, color = Color.White)
                Text(t.begin(lesson).format(TimeLabel) + " – " + t.end(lesson).format(TimeLabel), style = Wishdrift.Body, color = Color.White)
                if (lesson.room.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    WarmIcon(WarmGlyph.PIN, Color.White, Modifier.size(16.dp))
                    Text(" " + lesson.room, style = Wishdrift.Body, color = Color.White)
                }
            } else Text(if (available) "查看其他日期 ›" else "同步教务或手动添加 ›", style = Wishdrift.Meta, color = Color.White)
        }
        if(phase!=null && key!=null) {
            Column(Modifier.fillMaxWidth(.36f),horizontalAlignment=Alignment.CenterHorizontally) {
                WishRing(progress,minutes.toString(),"分钟后下课","${phase.progress}%",fullWidth=true)
                Text("关闭本节",Modifier.clip(Wishdrift.Pill).clickable(role=Role.Button){
                    SchoolLive.close(ctx,key)
                }.padding(horizontal=10.dp,vertical=9.dp),style=Wishdrift.Tag,color=Color.White)
            }
        } else if(inTerm && available) WishRing(progress,"第${week}周","学期进度")
        else WarmIcon(WarmGlyph.CALENDAR, Color.White.copy(.88f), Modifier.size(48.dp))
    }
}

private fun quickGlyph(label: String): WarmGlyph = when {
    "洗烘" in label -> WarmGlyph.WASHER
    "取件码" in label -> WarmGlyph.BAG
    "吹风" in label -> WarmGlyph.WIND
    "洗澡" in label -> WarmGlyph.SHOWER
    "卡" in label -> WarmGlyph.CARD
    "小组件" in label -> WarmGlyph.GRID
    else -> WarmGlyph.RECEIPT
}

@Composable
private fun PrototypeQuick(labels: List<String>, action: (String) -> Unit) {
    val p = CumulusPalette
    val featuredOrder = listOf("洗澡", "校园卡", "取件码")
    val featured = featuredOrder.filter { it in labels }
    val others = labels.filterNot { it in featuredOrder }
    Column(Modifier.paper(Wishdrift.Card, p.surface).padding(horizontal = 5.dp, vertical = 8.dp)) {
        if (featured.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                featured.forEachIndexed { i, label ->
                    if (i > 0) Box(Modifier.width(1.dp).height(46.dp).background(p.tile))
                    Column(
                        Modifier.weight(1f).heightIn(min = 72.dp).clip(Wishdrift.Tile)
                            .clickable(role = Role.Button) { action(label) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WarmIcon(quickGlyph(label), p.secondary, Modifier.size(26.dp))
                        Text(
                            label,
                            style = Wishdrift.Body.copy(fontSize = 14.sp),
                            color = p.ink,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        if (featured.isNotEmpty() && others.isNotEmpty()) {
            HorizontalDivider(color = p.tile, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }
        if (others.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                others.forEachIndexed { i, label ->
                    if (i > 0) Box(Modifier.width(1.dp).height(28.dp).background(p.tile))
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(Wishdrift.Tile)
                            .clickable(role = Role.Button) { action(label) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WarmIcon(quickGlyph(label), p.secondary, Modifier.size(20.dp))
                        Text(
                            label,
                            style = Wishdrift.Body.copy(fontSize = 13.sp),
                            color = p.ink,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Desk.PrototypeAgenda(today: LocalDate) {
    val p = CumulusPalette
    val lessons = t.on(today)
    Column(Modifier.paper(Wishdrift.Card, p.surface).padding(horizontal = 17.dp, vertical = 13.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("今日课程", Modifier.weight(1f), style = Wishdrift.Section.copy(fontSize = 17.sp), color = p.ink)
            Text(if (t.lessons.isEmpty()) "未导入" else "共 ${lessons.size} 节", style = Wishdrift.Meta, color = p.secondary)
        }
        if (lessons.isEmpty()) Text(if (t.lessons.isEmpty()) "还未导入课表" else if (t.week(today) in 1..t.count) "今天没有课程" else "今天不在学期内",
            Modifier.padding(top = 12.dp, bottom = 7.dp), style = Wishdrift.Meta, color = p.secondary)
        else lessons.forEachIndexed { index, lesson ->
            if (index > 0) HorizontalDivider(color = p.tile)
            Row(Modifier.fillMaxWidth().heightIn(min = 51.dp).clickable(role = Role.Button) { open(lesson, today) }
                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.begin(lesson).format(TimeLabel), Modifier.width(62.dp),
                    style = Wishdrift.RowTitle.copy(fontFeatureSettings = "tnum"), color = p.ink)
                Column(Modifier.weight(1f)) {
                    Text(lesson.name, style = Wishdrift.RowTitle, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val info = listOf(lesson.room, lesson.teacher, lesson.note).filter(String::isNotBlank).joinToString(" · ")
                    if (info.isNotBlank()) Text(info, style = Wishdrift.Meta, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (lessons.any { it.id != lesson.id && lesson.conflicts(it) })
                        Text("时间冲突", style = Wishdrift.Meta, color = p.alert)
                }
                WarmIcon(WarmGlyph.CHEV, p.ink, Modifier.size(15.dp))
            }
        }
    }
}
