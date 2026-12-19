package com.hualala.linyu.ui

import com.hualala.linyu.course.pickShortcut
import org.junit.Assert.*
import org.junit.Test

class Navigation401Test {
    @Test fun noExtraDestination() {
        assertEquals(listOf("首页","课表","校园服务","账单","我的"),wishDockLabels)
    }
    @Test fun hitMappingIsMonotoneForEveryExpandedTab() {
        repeat(5){ selected ->
            val widths=List(5){if(it==selected)1.82f else 1f}
            val centers=List(5){(widths.take(it).sum()+widths[it]/2)/widths.sum()}
            centers.forEachIndexed{i,x->assertEquals(i.toDouble(),dockPosition(x,centers),.001)}
            val pos=(0..1000).map{dockPosition(it/1000f,centers)}
            assertEquals(0.0,pos.first(),.001)
            assertEquals(4.0,pos.last(),.001)
            assertTrue(pos.zipWithNext().all{it.first<=it.second})
        }
    }
    @Test fun quickOrderAndLimits() {
        val one=listOf("洗澡")
        assertEquals(one,pickShortcut(one,"洗澡"))
        val full=pickShortcut(pickShortcut(pickShortcut(pickShortcut(one,"吹风"),"洗烘"),"校园卡"),"取件码")
        assertEquals(full,pickShortcut(full,"导入课表"))
        assertEquals(listOf("洗澡","洗烘","校园卡","取件码","吹风"),pickShortcut(pickShortcut(full,"吹风"),"吹风"))
    }
    @Test fun neverDropDeviceSuffix() {
        assertEquals("怡园1栋 639",deviceTitle("呈贡校区昆明理工大学 怡园1栋 639"))
        assertEquals("校内饮水机 01",deviceTitle("校内饮水机 01"))
    }
}
