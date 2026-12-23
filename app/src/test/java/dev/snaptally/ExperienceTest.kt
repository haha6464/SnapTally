package dev.snaptally

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ExperienceTest {
    @Test
    fun newestBatchThenMostRecentPeriod() {
        val year = Report("2025-01-01", "2025-12-31", "年报")
        val month = Report("2026-11-01", "2026-11-30", "月报")
        val week = Report("2026-12-14", "2026-12-20", "周报")
        val old = listOf(year, month, week)
        assertEquals(listOf(week, month, year), old.recentFirst())
        val batch = old.map { it.copy(generatedAt = 100) }
        assertEquals(listOf("周报", "月报", "年报"), batch.recentFirst().map { it.title })
        val newest = year.copy(generatedAt = 150)
        assertEquals(newest, (batch + newest).recentFirst().first())
        assertEquals(
            "周报",
            listOf(year, week.copy(from = "2025-12-25", to = year.to)).recentFirst().first().title,
        )
    }

    @Test
    fun categoryRanksUseNetExpenses() {
        val a = Bill(title = "买菜", amount = 12000, due = 2000, cat = "餐饮食品/买菜")
        val b = Bill(title = "菜场蔬菜", amount = 2600, cat = "餐饮食品/食材")
        val c = Bill(title = "新耳机", amount = 14000, cat = "日用购物/数码硬件")
        val rows =
            listOf(
                a,
                b,
                c,
                Bill(kind = "收入", amount = 90000),
                Bill(kind = "退款", link = c.id, amount = 5000),
                Bill(amount = 0),
            )
        val t = Totals(rows)
        assertEquals(listOf(a), t.ranking(rows, Ranking.Large, 10000).single().rows)
        assertEquals("餐饮食品", t.ranking(rows, Ranking.Frequency, 10000).first().name)
        assertEquals(listOf(2L, 1L), t.ranking(rows, Ranking.Frequency, 10000).map { it.value })
        assertEquals(listOf(12600L, 9000L), t.ranking(rows, Ranking.Amount, 10000).map { it.value })
        assertTrue(t.ranking(rows, Ranking.Large, 10001).isEmpty())
        val settings = Book(largeLimits = mapOf("CNY" to 50000L))
        assertEquals(50000L, settings.largeLimit)
        assertEquals(1500L, settings.copy(currency = "USD").largeLimit)
    }

    @Test
    fun reviewIsGroundedInFewObservations() {
        val day = LocalDate.of(2026, 11, 8)
        val week = day.minusDays(6)
        val row = Bill(date = day.toString(), amount = 16000, cat = "日用购物/数码硬件", title = "蓝牙耳机")
        val veg = Bill(date = day.toString(), amount = 8800, cat = "餐饮食品/买菜")
        val b =
            Book(
                bills =
                    listOf(
                        row,
                        veg,
                        veg.copy(id = uid()),
                        Bill(amount = 21400, date = week.minusDays(1).toString()),
                        Bill(amount = 100000, currency = "USD", date = day.toString()),
                    )
            )
        val note = reviewFacts(b, week, day, "周报")
        assertTrue(note.contains("个人支出 336.00"))
        assertTrue(note.contains("本期合计增加 122.00"))
        assertTrue(note.contains("占本期个人支出 47.6%"))
        assertTrue(note.contains("比前一期全部支出减少 38.00"))
        val repeated =
            reviewFacts(
                b.copy(bills = b.bills + veg.copy(id = uid(), date = week.toString())),
                week,
                day,
                "周报",
            )
        assertTrue(repeated.contains("共 3 笔"))
        assertTrue(repeated.contains("蓝牙耳机"))
        assertTrue(repeated.contains("买菜"))
        assertTrue(repeated.contains("平均每笔 88.00"))
        assertTrue(repeated.contains("本期合计增加"))
        assertFalse(note.contains("1000.00"))
        assertTrue(reviewVoice(b, "周报", 7).contains("温柔搭子"))
        assertTrue(reviewVoice(b.copy(persona = rationalVoice), "周报", 7).contains("简洁理性"))
        assertTrue(reviewVoice(b.copy(persona = playfulVoice), "月报", 30).contains("活泼朋友"))
        assertTrue(reviewVoice(b.copy(persona = "爱写诗的猫"), "年报", 365).contains("爱写诗的猫"))
    }

    @Test
    fun reviewDepthFollowsPeriodAndEvidence() {
        val b = Book()
        val prompts = listOf(1L, 7L, 31L, 365L).map { reviewVoice(b, "自定义回顾", it) }
        assertEquals(4, prompts.distinct().size)
        val day = LocalDate.of(2026, 4, 1)
        val rows =
            listOf(
                Bill(amount = 1200, date = "2026-01-01"),
                Bill(amount = 4500, date = "2026-02-01"),
                Bill(amount = 3800, date = "2026-03-01"),
                Bill(amount = 20000, kind = "收入", date = "2026-03-01"),
            )
        val facts = reviewFacts(b.copy(bills = rows), day.minusMonths(3), day.minusDays(1), "本季回顾")
        assertTrue(facts.contains("2026-02 支出 45.00 最多"))
        assertTrue(facts.contains("2026-01 支出 12.00 最少"))
        assertTrue(facts.contains("差额 105.00"))
        assertFalse(facts.contains("本期合计增加"))
    }

    @Test
    fun detailUsesInputEvenAfterEditing() {
        val row =
            Bill(time = "09:03:21", title = "午餐", cat = "餐饮食品/日常餐食", originalInput = "午饭18，打车20")
        assertEquals("日常餐食", row.categoryLabel)
        assertEquals("09:03 | 午饭18，打车20", row.copy(title = "新名称").detailLine)
        assertEquals("09:03 | 午餐", row.copy(originalInput = "").detailLine)
        assertEquals("数字服务 · 其他", row.copy(cat = "数字服务/其他").categoryLabel)
    }
}
