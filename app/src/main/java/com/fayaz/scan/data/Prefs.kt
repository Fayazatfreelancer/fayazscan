package com.fayaz.scan.data

import android.content.Context

enum class SortOrder(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name A–Z") }

/** Small settings store (view style, sort order, default PDF options). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var grid: Boolean
        get() = sp.getBoolean("grid", false)
        set(v) = sp.edit().putBoolean("grid", v).apply()

    var sort: SortOrder
        get() = enumOr(sp.getString("sort", null), SortOrder.NEWEST)
        set(v) = sp.edit().putString("sort", v.name).apply()

    var pageSize: PageSize
        get() = enumOr(sp.getString("pageSize", null), PageSize.AUTO)
        set(v) = sp.edit().putString("pageSize", v.name).apply()

    var quality: Quality
        get() = enumOr(sp.getString("quality", null), Quality.MEDIUM)
        set(v) = sp.edit().putString("quality", v.name).apply()

    fun pdfOptions() = PdfOptions(pageSize = pageSize, quality = quality)

    fun sorted(docs: List<ScanDoc>): List<ScanDoc> = when (sort) {
        SortOrder.NEWEST -> docs.sortedByDescending { it.created }
        SortOrder.OLDEST -> docs.sortedBy { it.created }
        SortOrder.NAME -> docs.sortedBy { it.name.lowercase() }
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback
}
