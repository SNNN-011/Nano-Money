package com.example.ui.common

import com.example.data.FinancialRecord

internal data class BudgetLine(val name: String, val limit: Long, val spent: Long)

/** Prefer IDs across renames. Only legacy rows without an ID may fall back to name. */
internal fun reportBudgetLines(
    month: List<FinancialRecord>,
    limits: Map<String, Long>,
    names: Map<String, String>
): List<BudgetLine> {
    val legacy = names.entries.associate { it.value to it.key }
    val totals = mutableMapOf<String, Long>()
    for (row in month) {
        if (row.isDeleted || row.type != "expense") continue
        val id = row.categoryId.ifBlank { legacy[row.category].orEmpty() }
        if (id in limits) totals[id] = totals.getOrDefault(id, 0L) + row.amount
    }
    return limits.map { (id, limit) ->
        BudgetLine(names[id] ?: "Kategori tidak tersedia", limit, totals.getOrDefault(id, 0L))
    }
}
