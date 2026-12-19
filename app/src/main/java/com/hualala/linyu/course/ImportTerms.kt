package com.hualala.linyu.course

import com.google.gson.JsonArray

internal data class ImportSemester(val id: String, val label: String)

internal class ImportTerms private constructor(
    val items: List<ImportSemester>,
    val current: ImportSemester
) {
    fun select(id: String) = ImportTerms(items, items.first { it.id == id })

    companion object {
        private val validId = Regex("[1-9][0-9]{0,15}")

        fun parse(input: JsonArray): ImportTerms {
            val options = linkedMapOf<String, ImportSemester>()
            var preferred: ImportSemester? = null
            for (item in input) {
                if (!item.isJsonObject) continue
                val term = item.asJsonObject
                val id = term["id"]?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: continue
                val label = term["label"]?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: continue
                if (!validId.matches(id) || label.isEmpty()) continue
                val choice = options.getOrPut(id) { ImportSemester(id, label) }
                if (preferred == null && term["selected"]?.takeIf { it.isJsonPrimitive }?.asBoolean == true)
                    preferred = choice
            }
            require(options.isNotEmpty()) { "未找到可导入的学期" }
            return ImportTerms(options.values.toList(), preferred ?: options.values.first())
        }
    }
}