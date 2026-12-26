package com.example.domain

import org.json.JSONException
import org.json.JSONObject
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

internal fun parseReceiptResponse(raw: String, now: Long = System.currentTimeMillis()): ParsedReceipt {
    val firstBrace = raw.indexOf('{')
    val lastBrace = raw.lastIndexOf('}')
    if (firstBrace < 0 || lastBrace <= firstBrace) throw JSONException("Objek struk tidak ditemukan")
    val json = JSONObject(raw.substring(firstBrace, lastBrace + 1))
    val error = json.optString("error", "").takeIf { it.isNotBlank() && it != "null" }
    if (error != null) return ParsedReceipt("", emptyList(), emptyList(), 0, now, error)

    val title = json.optString("title", "Struk Belanja").trim()
    val date = runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
            .parse(json.optString("date", ""))?.time
    }.getOrNull()?.takeIf { isPlausibleAiDate(it, now) } ?: now

    val rows = json.optJSONArray("items")
    val items = buildList {
        for (index in 0 until (rows?.length() ?: 0)) {
            val row = rows?.optJSONObject(index) ?: continue
            val subtotal = row.nonNegativeAmount("line_subtotal")
            val discount = row.money("line_discount")?.let(::abs)
            val amount = when {
                subtotal != null && discount != null && discount <= subtotal -> subtotal - discount
                else -> row.nonNegativeAmount("amount") ?: subtotal
            } ?: continue
            val type = when (row.optString("type").trim().lowercase()) {
                "income", "pemasukan" -> "income"
                else -> "expense"
            }
            add(
                ReceiptItem(
                    name = row.optString("name", "Item").trim(),
                    amount = amount,
                    category = row.optString("category", "Lainnya").trim(),
                    emoji = row.optString("emoji", "📦").trim(),
                    type = type
                )
            )
        }
    }

    val groups = items.groupBy { it.category to it.type }.map { (key, rowsInGroup) ->
        val names = rowsInGroup.take(3).joinToString(", ") { it.name }
        GroupedReceiptTransaction(
            category = key.first,
            type = key.second,
            description = if (rowsInGroup.size > 3) "$names, dll" else names,
            amount = rowsInGroup.sumOf { it.amount },
            emoji = rowsInGroup.firstOrNull { it.emoji.isNotBlank() }?.emoji ?: "📦"
        )
    }
    val expenses = groups.filter { it.type == "expense" }
    val income = groups.filter { it.type == "income" }.sumOf { it.amount }

    if (expenses.isEmpty() && groups.isNotEmpty()) {
        return ParsedReceipt(title, items, groups, receiptGroupTotal(groups), date)
    }

    val printedSubtotal = json.nonNegativeAmount("subtotal")
    val printedTotal = json.nonNegativeAmount("total_paid")
    val netItems = expenses.sumOf { it.amount }
    val base = if (expenses.isEmpty()) printedSubtotal else netItems
    val adjustment = (json.nonNegativeAmount("tax") ?: 0L) +
        (json.nonNegativeAmount("service_charge") ?: 0L) +
        (json.money("rounding") ?: 0L) -
        (json.money("discount")?.let(::abs) ?: 0L)
    // A mixed receipt keeps its income rows. The printed amount is the net bill.
    val calculated = base?.let { subtotal ->
        val adjustedExpenses = subtotal + adjustment
        if (adjustedExpenses in 0..AI_MAX_AMOUNT) adjustedExpenses - income else null
    }
    val payable = printedTotal ?: calculated ?: throw IllegalArgumentException("Nominal struk tidak dapat dibaca.")
    val targetExpenses = payable + income
    require(targetExpenses <= AI_MAX_AMOUNT) { "Nominal struk melampaui batas." }

    val reconciled = if (expenses.isEmpty()) {
        listOf(GroupedReceiptTransaction("Lainnya", title, payable))
    } else {
        distributeReceiptExpenses(groups, netItems, targetExpenses)
    }
    val cash = json.nonNegativeAmount("cash")
    val change = json.nonNegativeAmount("change")
    val tenderMismatch = cash != null && change != null && cash >= change && cash - change != payable
    return ParsedReceipt(
        title, items, reconciled, receiptGroupTotal(reconciled), date,
        requiresTotalReview = (printedTotal != null && calculated != null && printedTotal != calculated) ||
            tenderMismatch || (expenses.isEmpty() && printedTotal != null && printedSubtotal == null)
    )
}

/** Preserve the category split and allocate whole rupiah exactly, including any rounding remainder. */
private fun distributeReceiptExpenses(
    groups: List<GroupedReceiptTransaction>,
    base: Long,
    target: Long
): List<GroupedReceiptTransaction> {
    if (base == target) return groups
    if (base == 0L) {
        val firstExpense = groups.indexOfFirst { it.type == "expense" }
        return groups.mapIndexed { index, group ->
            if (index == firstExpense) group.copy(amount = target) else group
        }
    }

    val divisor = base.toBigInteger()
    val total = target.toBigInteger()
    var weight = 0L
    var allocated = 0L
    return groups.map { group ->
        if (group.type != "expense") {
            group
        } else {
            weight += group.amount
            val cumulative = (total * weight.toBigInteger() / divisor).toLong()
            group.copy(amount = cumulative - allocated).also { allocated = cumulative }
        }
    }
}

/** Use the same total for the parsed preview, user edits, and the saved receipt summary. */
internal fun receiptGroupTotal(groups: List<GroupedReceiptTransaction>): Long {
    val income = groups.filter { it.type == "income" }.sumOf { it.amount }
    val expenses = groups.filter { it.type == "expense" }
    return if (expenses.isEmpty()) income else expenses.sumOf { it.amount } - income
}

private val groupedRupiah = Regex("""[+-]?\d{1,3}(\.\d{3})+(,\d+)?""")
private val commaDecimal = Regex("""[+-]?\d+,\d{1,2}""")
private val rupiahPrefix = Regex("""^Rp\.?\s*""", RegexOption.IGNORE_CASE)

private fun JSONObject.money(key: String): Long? {
    val raw = opt(key)
    val value = when (raw) {
        is Number -> raw.toString()
        is String -> raw.trim().replace(rupiahPrefix, "").let {
            when {
                groupedRupiah.matches(it) -> it.replace(".", "").replace(',', '.')
                commaDecimal.matches(it) -> it.replace(',', '.')
                else -> it
            }
        }
        else -> return null
    }
    val decimal = value.takeIf { it.length <= 48 }?.toBigDecimalOrNull() ?: return null
    if (decimal.scale() !in -20..20) return null
    val integer = decimal.setScale(0, RoundingMode.HALF_UP)
    return runCatching { integer.longValueExact() }.getOrNull()
        ?.takeIf { it in -AI_MAX_AMOUNT..AI_MAX_AMOUNT }
}

private fun JSONObject.nonNegativeAmount(key: String): Long? = money(key)?.takeIf { it >= 0L }
