package com.hualala.linyu.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.hualala.linyu.ui.theme.Wishdrift
import com.hualala.linyu.ui.theme.cumulusColors
import com.hualala.linyu.course.homeQuickActions
import org.junit.Assert.*
import org.junit.Test

class CumulusTokensTest {
    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x,y) + .05f) / (minOf(x,y) + .05f)
    }

    @Test fun primaryControlRetainsSkyBlueAndReadableText() {
        assertEquals(Color(0xFF0B5BE4), Wishdrift.Action)
        assertTrue(contrast(Wishdrift.Action, Wishdrift.OnAction) >= 4.5f)
    }
    @Test fun normalTextIsReadableOnCardsInBothModes() {
        for (dark in listOf(false,true)) {
            val skin = cumulusColors(dark)
            assertEquals(dark, skin.isDark)
            assertTrue(contrast(skin.TextPrimary, skin.SolidSurface) >= 4.5f)
            assertTrue(contrast(skin.TextSecondary, skin.SolidSurface) >= 4.5f)
        }
    }
    @Test fun warningTextIsReadableInBothModes() {
        for (dark in listOf(false,true)) {
            val skin = cumulusColors(dark)
            for (warning in listOf(skin.Success, skin.Warning, skin.Danger))
                assertTrue(contrast(warning, skin.SolidSurface) >= 4.5f)
        }
    }
    @Test fun shortcutHeadingDoesNotDuplicateOrDropActions() {
        val actions = listOf("校园卡", "洗澡", "吹风", "导入课表")
        val (primary, rest) = homeQuickActions(cumulus = true, sectionVisible = true, items = actions)
        assertEquals(actions, listOfNotNull(primary) + rest)
        assertNull(homeQuickActions(true, false, actions).first)
        assertNull(homeQuickActions(true, true, emptyList()).first)
        assertEquals(null to actions, homeQuickActions(false, true, actions))
    }
    @Test fun timetableRetainsSixDistinctColourChoices() {
        assertEquals(6, Wishdrift.CourseLight.toSet().size)
        assertEquals(6, Wishdrift.CourseDark.toSet().size)
    }
}
