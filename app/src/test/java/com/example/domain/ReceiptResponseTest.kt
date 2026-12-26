package com.example.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ReceiptResponseTest {
    @Test
    fun overallDiscountUsesPayableInsteadOfSubtotalOrCashTender() {
        val receipt = parseReceiptResponse(
            """
            {
              "title":"Warung Teratai Uji","date":"2026-12-15",
              "items":[
                {"name":"Nasi Ayam","amount":22000,"category":"Makanan & Minuman"},
                {"name":"Es Jeruk","amount":15000,"category":"Makanan & Minuman"},
                {"name":"Tempe Mendoan","amount":9000,"category":"Makanan & Minuman"}
              ],
              "subtotal":46000,"discount":6000,"total_paid":40000,"cash":50000,"change":10000
            }
            """.trimIndent(),
            now = 1_797_399_000_000L
        )

        assertEquals("Warung Teratai Uji", receipt.title)
        assertEquals(listOf(22000L, 15000L, 9000L), receipt.items.map { it.amount })
        assertEquals("Nasi Ayam, Es Jeruk, Tempe Mendoan", receipt.grouped.single().description)
        assertEquals(40000L, receipt.grouped.single().amount)
        assertEquals(40000L, receipt.total)
        assertFalse(receipt.requiresTotalReview)
    }

    @Test
    fun combinesLineDiscountReceiptDiscountTaxServiceAndSignedRoundingWithoutPrintedTotal() {
        val receipt = parseReceiptResponse(
            """
            {"items":[
              {"name":"A","line_subtotal":22000,"line_discount":2000,"amount":20000,"category":"Makanan"},
              {"name":"B","amount":10000,"line_discount":500,"category":"Belanja"}
            ],"subtotal":32000,"discount":6000,"tax":2500,"service_charge":1000,"rounding":-101,
            "cash":50000,"change":22601}
            """.trimIndent()
        )

        assertEquals(listOf(20000L, 10000L), receipt.items.map { it.amount })
        assertEquals(listOf("Makanan", "Belanja"), receipt.grouped.map { it.category })
        assertEquals(listOf(18266L, 9133L), receipt.grouped.map { it.amount })
        assertEquals(27399L, receipt.total)
        assertFalse(receipt.requiresTotalReview)
    }

    @Test
    fun honorsPrintedTotalWhenModelDoesNotReturnDiscountAndFlagsMismatch() {
        val receipt = parseReceiptResponse(
            """{"items":[{"amount":46000}],"subtotal":46000,"total_paid":"Rp40.000","cash":50000,"change":10000}"""
        )

        assertEquals(40000L, receipt.total)
        assertEquals(40000L, receipt.grouped.sumOf { it.amount })
        assertTrue(receipt.requiresTotalReview)
    }

    @Test
    fun keepsLegacyReceiptAndAcceptsLocalizedAndJsonNumericAmounts() {
        val receipt = parseReceiptResponse(
            """{"items":[{"name":"Nasi Goreng","amount":"18.500","category":"Makanan"},{"name":"Es Teh","amount":6000.0,"category":"Makanan"}]}"""
        )

        assertEquals(24500L, receipt.total)
        assertEquals(24500L, receipt.grouped.single().amount)
        assertEquals("Nasi Goreng, Es Teh", receipt.grouped.single().description)
    }

    @Test
    fun usesSubtotalAndPositiveRoundingWhenItemDetailsCannotBeRead() {
        val receipt = parseReceiptResponse(
            """{"subtotal":20000,"discount":"-1.000","tax":500,"rounding":100}"""
        )

        assertEquals(19600L, receipt.total)
        assertEquals("Lainnya", receipt.grouped.single().category)
        assertEquals(19600L, receipt.grouped.single().amount)
    }

    @Test
    fun cashAndChangeAloneDoNotBecomeExpenses() {
        assertThrows(IllegalArgumentException::class.java) {
            parseReceiptResponse("""{"cash":50000,"change":10000}""")
        }
    }

    @Test
    fun keepsRefundAsIncomeAndReconcilesNetBillWithoutDroppingIncome() {
        val mixed = parseReceiptResponse(
            """{"items":[{"amount":45000},{"name":"Refund","amount":5000,"type":"income"}],"total_paid":40000}"""
        )
        val refund = parseReceiptResponse("""{"items":[{"amount":5000,"type":"income","category":"Refund"}]}""")
        val negativeNet = parseReceiptResponse(
            """{"items":[{"amount":3000},{"amount":5000,"type":"income"}]}"""
        )

        assertEquals(listOf(45000L, 5000L), mixed.grouped.map { it.amount })
        assertEquals(40000L, mixed.total)
        assertEquals("income", refund.grouped.single().type)
        assertEquals(5000L, refund.total)
        assertEquals(-2000L, negativeNet.total)
    }

    @Test
    fun allowsZeroDueAfterFullDiscountAndNeverTreatsTenderAsAnItem() {
        val receipt = parseReceiptResponse(
            """{"items":[{"amount":10000}],"discount":10000,"total_paid":0,"cash":0,"change":0}"""
        )

        assertEquals(0L, receipt.total)
        assertEquals(0L, receipt.grouped.single().amount)
        assertFalse(receipt.requiresTotalReview)
    }

    @Test
    fun reportsCashReconciliationMismatchWithoutChangingPayable() {
        val receipt = parseReceiptResponse(
            """{"items":[{"amount":40000}],"total_paid":40000,"cash":50000,"change":6000}"""
        )

        assertEquals(40000L, receipt.total)
        assertTrue(receipt.requiresTotalReview)
    }

    @Test
    fun largeIntegerProportionsDoNotOverflowAndIncludeTheRemainder() {
        val receipt = parseReceiptResponse(
            """{"items":[{"amount":300000000000,"category":"A"},{"amount":300000000000,"category":"B"}],"total_paid":599999999999}"""
        )

        assertEquals(listOf(299999999999L, 300000000000L), receipt.grouped.map { it.amount })
        assertEquals(599999999999L, receipt.total)
    }
}
