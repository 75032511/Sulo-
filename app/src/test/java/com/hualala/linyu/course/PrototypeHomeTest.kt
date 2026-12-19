package com.hualala.linyu.course

import org.junit.Assert.assertEquals
import org.junit.Test

class PrototypeHomeTest {
    @Test fun factoryOrderMatchesPrototypeAndHidesConfiguredCards() {
        val original = listOf("下一节", "今日课程", "快捷入口", "校园卡")
        assertEquals(listOf("下一节", "快捷入口", "今日课程", "校园卡"), prototypeHomeOrder(original, emptySet()))
        assertEquals(listOf("下一节", "快捷入口", "校园卡"), prototypeHomeOrder(original, setOf("今日课程")))
        assertEquals(listOf("取件码", "校园卡", "洗澡", "吹风", "洗烘"), prototypeShortcuts(listOf("校园卡", "校园卡账单", "洗澡", "吹风")))
        assertEquals(listOf("洗澡", "吹风", "校园卡", "洗烘", "取件码"), prototypeShortcuts(listOf("洗澡", "吹风", "校园卡")))
        assertEquals(listOf("校园卡", "吹风", "洗澡", "洗烘", "取件码"), prototypeShortcuts(listOf("校园卡", "吹风", "洗澡", "洗烘")))
    }

    @Test fun personalizedOrderAndExtraShortcutsAreNotChanged() {
        val order = listOf("校园卡", "快捷入口", "下一节", "今日课程")
        val shortcuts = listOf("吹风订单", "校园卡账单", "洗澡")
        assertEquals(order, prototypeHomeOrder(order, emptySet()))
        assertEquals(shortcuts, prototypeShortcuts(shortcuts))
    }

    @Test fun longCourseTitleUsesCompactTypographyAndServicesOrderMatches471() {
        assertEquals(27 to 33, heroCourseTitleFontSp("高等数学"))
        assertEquals(21 to 27, heroCourseTitleFontSp("习近平新时代中国特色社会主义思想概论"))
        assertEquals(
            listOf("取件码", "校园卡", "洗澡", "吹风", "洗烘", "洗澡钱包", "校园卡账单", "洗澡账单", "吹风订单", "桌面小组件", "导入课表"),
            shortcutsOrder
        )
        val legacy = School(profiles = listOf(Profile(options = Options(quick = listOf("校园卡", "吹风", "洗澡"), serviceOrderEdited = true))))
        val migrated = migrateTo471(migrateTo450(legacy))
        assertEquals(listOf("校园卡", "吹风", "洗澡", "洗烘", "取件码"), migrated.options.quick)
        assertEquals(shortcutsOrder, migrated.options.order)
        assertEquals("取件码", migrated.options.order.first())
    }

    @Test fun next2x2WidgetFillsSquareEvenWhenLauncherReportsPinchedMinWidth() {
        val (w, h) = widgetCanvasDp("Next", minW = 125, maxW = 125, minH = 160, maxH = 160)
        assertEquals(160, h)
        assertEquals(160, w)
        val (wideW, wideH) = widgetCanvasDp("Today", minW = 280, maxW = 340, minH = 140, maxH = 172)
        assertEquals(340, wideW)
        assertEquals(172, wideH)
    }
}
