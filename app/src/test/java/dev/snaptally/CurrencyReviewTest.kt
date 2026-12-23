package dev.snaptally

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class CurrencyReviewTest {
    private val at = LocalDateTime.of(2026, 1, 1, 10, 0)
    private val today = at.toLocalDate()
    private val xml =
        """<Cube time='2026-01-01'><Cube currency='CNY' rate='7.2000'/><Cube currency='HKD' rate='8'/><Cube currency='USD' rate='1.2'/><Cube currency='JPY' rate='150'/><Cube currency='GBP' rate='0.8'/><Cube currency='SGD' rate='1.5'/></Cube>"""

    @Test
    fun foreignInputs() {
        val b = Book()
        for (raw in listOf("40港币", "午饭40港元", "午饭 HKD 40", "午饭HK$40", "午饭40 hkd", "港币40")) {
            val bill = local(b, raw, at)?.single()
            assertEquals(raw, "HKD", bill?.currency)
            assertEquals(4000L, bill!!.amount)
            assertEquals(raw, bill.originalInput)
        }
        val mixed = local(b, "午饭40港币，打车20，晚饭USD 12.25", at)!!
        assertEquals(listOf("HKD", "CNY", "USD"), mixed.map { it.currency })
        assertEquals(listOf(4000L, 2000L, 1225L), mixed.map { it.amount })
        assertNull(local(b, "如果午饭40港币", at))
        assertNull(local(b, "午饭40港币是多少人民币？", at))
        assertNull(local(b, "午饭40澳元", at))
        assertEquals("JPY", local(Book(currency = "JPY"), "午饭1000", at)!!.single().currency)
        assertEquals("HKD", currencyFor("昨天在外面花了40港币", 4000L, "CNY", "CNY"))
        assertTrue(runCatching { currencyFor("晚饭40", 4000L, "USD", "CNY") }.isFailure)
    }

    @Test
    fun quoteRoundingAndTrace() {
        val rates = parseRates(xml, today)
        val row = Bill(amount = 4005, due = 2005, currency = "HKD")
        val c = rates.convert(row, "CNY")
        assertEquals(3605L, c.amount)
        assertEquals(1805L, c.due)
        assertEquals(Conversion("HKD", 4005, "0.9", "2026-01-01", 3605), c.conversion)
        assertEquals(row, rates.convert(row, "HKD"))
        assertTrue(runCatching { parseRates(xml, today.plusDays(8)) }.isFailure)
        assertTrue(runCatching { parseRates(xml.replace("HKD", "XXX"), today) }.isFailure)
        assertTrue(runCatching { parseRates(xml.replace("'8'", "'0'"), today) }.isFailure)
        val b = Book(currency = "HKD", autoConvert = true, bills = listOf(c, row.copy(id = uid())))
        assertEquals(b, unpack(pack(b, "secure-test"), "secure-test"))
    }

    @Test
    fun oldBookAndSeparateTotals() {
        val legacy =
            gson.fromJson(
                """{"bills":[{"amount":1800}],"reports":[{"title":"周报"}]}""",
                Book::class.java,
            )
        assertEquals("CNY", legacy.currency)
        assertFalse(legacy.autoConvert)
        assertTrue(legacy.unseenReports().isEmpty())
        val base = legacy.bills.first()
        assertEquals("CNY", base.currency)
        val foreign = Bill(currency = "HKD", amount = 4000)
        val book = legacy.save(foreign)
        assertEquals(listOf(base), book.currentBills)
        assertEquals(listOf(foreign), book.copy(currency = "HKD").currentBills)
        assertTrue(
            runCatching { book.save(Bill(kind = "退款", amount = 100, link = foreign.id)) }.isFailure
        )
        val day = LocalDate.now()
        assertTrue(summary(book, day, day).contains("个人消费 18.00"))
        assertTrue(summary(book.copy(currency = "HKD"), day, day).contains("个人消费 40.00"))
    }

    @Test
    fun quickRangesAndOneTimeNudge() {
        val dates = ranges(today)
        assertEquals(LocalDate.of(2025, 12, 29), dates["本周"])
        assertEquals(today, dates["本年"])
        assertEquals(LocalDate.of(2026, 10, 1), ranges(LocalDate.of(2026, 12, 30))["本季"])
        val new = Report(id = uid(), read = false, notified = false)
        val b = Book(reports = listOf(new, new.copy(id = uid(), stale = true), Report()))
        assertEquals(listOf(new), b.unseenReports())
        val shown = b.markReports(setOf(new.id), false)
        assertFalse(shown.reports.first().read)
        assertTrue(gson.fromJson(gson.toJson(shown), Book::class.java).unseenReports().isEmpty())
        assertTrue(b.markReports(setOf(new.id), true).reports.first().read)
    }
}
