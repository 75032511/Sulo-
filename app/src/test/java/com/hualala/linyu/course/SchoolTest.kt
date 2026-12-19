package com.hualala.linyu.course
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class SchoolTest {
 @Test fun oddAndCustom() { assertEquals(listOf(1,3,5,8,11), weeks("1-6单,8,11")) }
 val monday=LocalDate.of(2026,9,7)
 val lesson=Lesson(name="电路",room="A",weeks=listOf(1,2))
 val term=Term(start=monday.toString(),lessons=listOf(lesson))
 @Test fun moveOnce(){
    val changed=term.change(lesson.id,1,lesson.copy(day=2,room="B"))
    assertTrue(changed.on(monday).isEmpty())
    assertEquals("B",changed.on(monday.plusDays(1)).single().room)
    assertEquals("A",changed.on(monday.plusDays(7)).single().room)
    assertTrue(changed.change(lesson.id,2,null).on(monday.plusDays(7)).isEmpty())
 }
 @Test fun previewPreservesManualAndLocalEdit(){
    val feed=lesson.copy(id=uid(),name="英语",source="教务",key="a")
    val first=term.merge("教务",listOf(feed))
    val second=first.merge("教务",listOf(feed.copy(room="C")))
    assertEquals(listOf("A","C"),second.lessons.map{it.room})
    assertEquals(second,second.merge("教务",listOf(feed.copy(room="C"))))
    assertEquals(listOf(lesson),second.change(feed.id,1,null).change(feed.id,2,null).merge("教务",listOf(feed)).lessons)
 }
 @Test fun isolated(){
    val a=School().update(term)
    val b=a.add("第二身份")
    assertTrue(b.term.lessons.isEmpty())
    assertEquals(term,b.copy(active=0).term)
 }
 @Test fun phase(){
    val t=term.copy(lessons=listOf(lesson,lesson.copy(id=uid(),first=3,last=4)))
    assertEquals("课前",t.phase(monday.atTime(7,55),10)?.title)
    assertEquals("上课中",t.phase(monday.atTime(8,0),10)?.title)
    assertEquals("课间",t.phase(monday.atTime(9,40),10)?.title)
    assertNull(t.phase(monday.atTime(12,0),10))
 }
 @Test fun wake(){
    val backup="""{"name":"秋","startDate":"2026-09-07"}
{}
[]
[{"id":2,"courseName":"英语"}]
[{"id":2,"day":3,"startNode":1,"step":2,"startWeek":1,"endWeek":6,"type":2,"room":"A"}]"""
    assertEquals(listOf(2,4,6),Imports.wake(backup).rows.single().weeks)
 }
 @Test fun schoolData(){
    val page="""{"courses":[{"name":"英语","day":2,"startSection":1,"endSection":2,"position":"教二","weeks":[1,3]}]}"""
    assertEquals("教二",Imports.kust(page).rows.single().room)
 }
 @Test fun sheet(){
    val data="课程名称,星期,节次,周次,教室,教师\n数学,星期五,3-4,2-16双,教一,张"
    assertEquals(5,Imports.excel(data.toByteArray()).rows.single().day)
 }
 @Test fun backupIsOffline(){
    val initial=School().update(term.copy(remote="1/21",tasks=listOf(TaskItem(title="实验",due="2026-12-15T08:00",file="content://files/1"))))
    assertEquals(initial,decode(encode(initial)))
    val rebuilt=decode(encode(initial),true)
    assertTrue(rebuilt.term.tasks.single().file.isBlank())
    assertTrue(rebuilt.term.remote.isBlank())
    assertNotEquals(initial.profile.id,rebuilt.profile.id)
 }
 @Test fun muteAndOverlap(){
    val muted=lesson.copy(mute=true)
    assertNull(term.copy(lessons=listOf(muted)).phase(monday.atTime(8,20),10))
    assertFalse(lesson.conflicts(lesson.copy(weeks=listOf(3))))
    assertTrue(lesson.conflicts(lesson.copy(first=2,last=3)))
 }
 @Test fun retainsCustomTimesOnUnchangedSync(){
    val row=lesson.copy(key="教务|电路|1",source="教务")
    val feed=Feed("教务",listOf(row),start=monday.toString(),count=18,slots=defaultSlots,remote="1/21")
    val baseline=feed.applyTo(Term())
    val modified=baseline.copy(name="自己选的学期",start="2026-09-14",count=20,slots=listOf("07:50-08:35")+defaultSlots.drop(1))
    assertEquals(modified,feed.copy(rows=listOf(row.copy(id=uid()))).applyTo(modified))
 }
 @Test fun nextAfterTerm(){
    assertNull(term.next(monday.plusWeeks(23).atTime(6,30)))
    assertEquals(lesson,term.next(monday.minusMonths(8).atTime(8,30))?.second)
 }
 @Test fun excelArchive(){
    val bytes=java.io.ByteArrayOutputStream()
    java.util.zip.ZipOutputStream(bytes).use{z->
        z.putNextEntry(java.util.zip.ZipEntry("xl/worksheets/sheet1.xml"))
        val rows=listOf(listOf("课程名称","星期","节次","周次","教室","教师"),listOf("数学","二","1-2","2-6双","B","赵"))
        val data=rows.joinToString(""){r->"<row>"+r.joinToString(""){"<c t='inlineStr'><is><t>"+it+"</t></is></c>"}+"</row>"}
        z.write(("<worksheet><sheetData>"+data+"</sheetData></worksheet>").toByteArray())
    }
    assertEquals(listOf(2,4,6),Imports.excel(bytes.toByteArray()).rows.single().weeks)
 }
 @Test fun bundledWorkbook(){
    val data=javaClass.getResourceAsStream("/demo.xlsx")!!.use{it.readBytes()}
    val feed=Imports.excel(data)
    assertEquals(3,feed.rows.size)
    assertEquals(listOf(1,2,3,4,5,6,8,10),feed.rows.single{it.name=="示例电路"}.weeks)
    val result=feed.applyTo(term)
    assertEquals(4,result.lessons.size)
    assertEquals(result,Imports.excel(data).applyTo(result))
 }
 @Test fun invalidDataRejected(){
    assertTrue(runCatching{Imports.kust("""{"courses":[]}""")}.isFailure)
    assertTrue(runCatching{weeks("18-2")}.isFailure)
    assertTrue(runCatching{term.copy(slots=listOf("08:00-09:00","08:50-09:35")).validate()}.isFailure)
    assertTrue(runCatching{decode("""{"profiles":[]}""",true)}.isFailure)
 }
 @Test fun phaseBoundaries(){
    val t=term.copy(lessons=listOf(lesson,lesson.copy(id=uid(),first=6,last=7)))
    assertNull(t.phase(monday.atTime(7,49),10))
    assertEquals("课前",t.phase(monday.atTime(7,50),10)?.title)
    assertNull(t.phase(monday.atTime(9,35),10))
    assertNull(t.phase(monday.atTime(12,40),10))
    assertNull(t.phase(monday.plusWeeks(2).atTime(8,1),10))
 }
}