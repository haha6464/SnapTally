package dev.snaptally

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    @Test
    fun isolatedJournal() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "fixture-" + uid() + ".db"
        var s = Store(context, name)
        try {
            s.ready.await()
            val month = YearMonth.now().minusMonths(1)
            val ranks =
                listOf("火锅", "烤肉", "聚餐").mapIndexed { i, n ->
                    Bill(
                        title = n,
                        amount = listOf(16800L, 12800L, 9600L)[i],
                        cat = "餐饮食品/日常餐食",
                        date = month.atDay(i + 15).toString(),
                    )
                }
            s.change { it.copy(bills = ranks) }
            s.send("上月最贵的三笔餐饮？").join()
            s.send("打车23").join()
            s.send("第二笔是哪天的？").join()
            assertTrue(s.book.chat.last().text.contains(month.atDay(16).toString()))
            assertEquals(4, s.book.bills.size)
            s.send("午饭18，打车二十几").join()
            assertEquals(1, s.book.bills.count { it.amount == 0L })
            val lunch = s.book.bills.single { it.title == "午饭" }
            s.change { it.save(lunch.copy(amount = 2000)) }
            s.send("晚饭我先付了120，朋友转回60").join()
            s.send("记住 我正在攒钱旅行").join()
            s.secret("fixture", "mock-key")
            val bytes = pack(s.book, "mock-password")
            s.close()
            s = Store(context, name)
            s.ready.await()
            assertEquals("mock-key", s.secret("fixture"))
            assertEquals(8, s.book.bills.size)
            val totals = Totals(s.book.bills)
            assertEquals(49500L, totals.spent(s.book.bills))
            assertEquals(0L, totals.earned(s.book.bills))
            assertEquals("我正在攒钱旅行", s.book.memories.single())
            val copy = unpack(bytes, "mock-password")
            assertEquals(s.book.bills.toSet(), copy.bills.toSet())
            assertTrue(runCatching { unpack(bytes, "incorrect") }.isFailure)
            assertEquals("", s.error.value)
            s.send("咖啡12，今天花了多少？").join()
            assertEquals(9, s.book.bills.size)
            assertTrue(s.book.chat.last().text.contains("115.00"))
            s.send("忘掉旅行").join()
            assertTrue(s.book.memories.isEmpty())
            assertTrue(s.book.forgotten.none { it.contains("旅行") })
        } finally {
            s.close()
            context.deleteDatabase(name)
            context.deleteSharedPreferences(name)
        }
        Unit
    }
}
