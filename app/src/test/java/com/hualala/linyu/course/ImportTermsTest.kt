package com.hualala.linyu.course

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class ImportTermsTest {
    private fun terms(s:String) = ImportTerms.parse(JsonParser.parseString(s).asJsonArray)

    @Test fun onlyTermIsReadyWithoutExtraTap(){
        val options=terms("""[{"id":"21","label":"2026-2027-1"}]""")
        assertEquals("21",options.current.id)
        assertEquals("2026-2027-1",options.current.label)
    }

    @Test fun followSchoolSelectionEvenWhenNotFirst(){
        val options=terms("""[{"id":"20","label":"春季"},{"id":"21","label":"秋季","selected":true}]""")
        assertEquals("21",options.current.id)
        assertEquals("20",options.select("20").current.id)
        assertEquals("21",options.current.id)
    }

    @Test fun noFlagUsesFirstUsableTerm(){
        val options=terms("""[{"id":"00","label":"请选择"},{"id":"3","label":"甲"},{"id":"4","label":"乙"}]""")
        assertEquals("3",options.current.id)
    }

    @Test fun invalidListNeverTriggersAnImport(){
        assertTrue(runCatching{terms("[]")}.isFailure)
        assertTrue(runCatching{terms("""[{"id":"invalid","label":"bad"},{"id":"4","label":" "}]""")}.isFailure)
    }
}