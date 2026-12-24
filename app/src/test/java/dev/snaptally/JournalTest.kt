package dev.snaptally

import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    @Test
    fun pendingHandoffOnlyShowsTheMatchingHomeJobOnce() {
        val a = Job("咖啡", "2026-03-01T08:00", home = true)
        val b = Job("咖啡", "2026-03-01T08:01", home = true)
        val other = Job("聊天", "2026-03-01T08:01")
        val older = Job("早餐", "2026-02-27T08:00", home = true)
        val queued = a.copy(error = "离线")
        assertEquals(
            listOf(HomeLine.Waiting(b, false), HomeLine.Waiting(queued, true)),
            pendingLines(listOf(a, b), listOf(queued, other, older), "2026-03"),
        )
    }

    @Test
    fun deleteByMessageIdKeepsIdenticalTextAndLinkedBills() {
        val bill = Bill(amount = 1200)
        val keep = Msg("咖啡")
        val remove = Msg("咖啡")
        val card = Msg(ids = listOf(bill.id))
        val before =
            Book(chat = listOf(keep, remove, card), bills = listOf(bill), memories = listOf("喜欢拿铁"))
        assertEquals(
            before.copy(chat = listOf(keep)),
            before.removeMessages(setOf(remove.id, card.id)),
        )
    }

    @Test
    fun comparisonsFollowActualExpenses() {
        val month = java.time.YearMonth.of(2026, 2)
        val food = Bill(title = "午餐", date = "2026-02-02", cat = "餐饮食品/日常餐食", amount = 2000)
        val api = Bill(title = "token", date = "2025-09-01", cat = "数字服务/AI 与算力", amount = 1000)
        val noise =
            listOf(
                Bill(kind = "收入", cat = "收入/工资", amount = 10000, date = food.date),
                food.copy(id = uid(), date = "2025-08-31"),
                api.copy(id = uid(), date = "2026-03-01"),
                food.copy(id = uid(), due = 2000),
                api.copy(id = uid(), amount = 0),
            )
        val initial = Book(bills = noise + food + api)
        fun Book.groups() = Totals(bills).comparisonGroups(month)
        assertEquals(listOf("餐饮食品", "数字服务"), initial.groups())
        val one = initial.drop(setOf(food.id))
        assertEquals(listOf("数字服务"), one.groups())
        assertTrue(one.drop(setOf(api.id)).groups().isEmpty())
        assertTrue(one.save(Bill(kind = "退款", link = api.id, amount = 1000)).groups().isEmpty())
    }

    val book = Book()

    fun parse(s: String) = local(book, s, LocalDateTime.now())!!

    @Test
    fun split() {
        val rows = parse("早饭8，午饭18，打车23")
        assertEquals(4900L, Totals(rows).spent(rows))
        assertEquals(3, rows.map { it.id }.distinct().size)
        val changed = book.copy(bills = rows).save(rows[1].copy(amount = 2000))
        assertEquals(5100L, Totals(changed.bills).spent(changed.bills))
        assertEquals(1900L, parse("午饭原价25，优惠6，实付19").single().amount)
        assertEquals(0L, parse("午饭18，打车二十几")[1].amount)
        assertNull(local(book, "午饭预算18元", LocalDateTime.now()))
        assertEquals("AI 与算力", parse("token充值50，租GPU80").map { it.sub }.distinct().single())
    }

    @Test
    fun repay() {
        val rows = parse("晚饭我先付了120，朋友转回60")
        assertEquals(6000L, Totals(rows).spent(rows))
        assertEquals(0L, Totals(rows).earned(rows))
        assertEquals(0L, Totals(rows).due(rows.first()))
        val b = parse("昨晚聚餐我先付120，两人平摊").single()
        assertEquals(6000L, b.due)
        val first = book.save(b)
        val back = first.save(Bill(amount = 6000, kind = "收回", link = b.id))
        assertEquals(0L, Totals(back.bills).due(b))
        assertTrue(runCatching { back.drop(setOf(b.id)) }.isFailure)
        val refund = first.save(Bill(amount = 1000, kind = "退款", link = b.id))
        assertEquals(5000L, Totals(refund.bills).cost(b))
    }

    @Test
    fun backup() {
        val original = book.copy(bills = parse("打车23"))
        val bytes = pack(original, "mockpass!!")
        assertEquals(original, unpack(bytes, "mockpass!!"))
        assertTrue(runCatching { unpack(bytes, "wrongpassword") }.isFailure)
    }

    @Test
    fun rejectUnsafeProposals() {
        val meal = Bill(title = "午餐", amount = 1800)
        validateProposal("午餐花费18", listOf(meal))
        assertTrue(runCatching { validateProposal("午餐预算18", listOf(meal)) }.isFailure)
        assertTrue(
            runCatching { validateProposal("朋友转回18", listOf(meal.copy(kind = "收入"))) }.isFailure
        )
        assertTrue(
            runCatching { validateProposal("午餐18", listOf(meal.copy(amount = 18000))) }.isFailure
        )
        assertTrue(
            runCatching { validateProposal("午餐18", listOf(meal, meal.copy(id = uid()))) }.isFailure
        )
        assertEquals(
            LocalDateTime.now().minusDays(1).toLocalDate().toString(),
            parse("昨晚聚餐我先付120，两人平摊").single().date,
        )
        assertNull(local(book, "如果午餐18", LocalDateTime.now()))
    }

    @Test
    fun correctedTaxonomy() {
        val b = book.save(parse("午饭18").single().copy(cat = "餐饮食品/奶茶"), true)
        assertEquals("奶茶", local(b, "午饭20", LocalDateTime.now())!!.single().sub)
        val c = b.moveCat("餐饮食品/奶茶", "饮品/茶饮", "茶", 1)
        assertEquals("饮品/茶饮", c.rules["午饭"])
        assertEquals("饮品/茶饮", c.bills.single().cat)
        val day = c.bills.single().date
        val d = c.copy(reports = listOf(Report(day, day))).drop(c.bills.map { it.id }.toSet())
        assertTrue(d.reports.single().stale)
    }

    // Exercise both shared strings and numeric cells without bundling a private export.
    @Test
    fun importSample() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            fun write(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray())
                zip.closeEntry()
            }
            val labels = listOf("类型", "金额", "备注", "2025-01-15", "支出", "收入", "午饭", "工资")
            write(
                "xl/sharedStrings.xml",
                "<sst>" + labels.joinToString("") { "<si><t>$it</t></si>" } + "</sst>",
            )
            write(
                "xl/worksheets/sheet2.xml",
                """
                <worksheet><sheetData>
                  <row><c r="C1" t="s"><v>0</v></c><c r="D1" t="s"><v>1</v></c><c r="L1" t="s"><v>2</v></c></row>
                  <row><c r="A2" t="s"><v>3</v></c><c r="C2" t="s"><v>4</v></c><c r="D2"><v>18.50</v></c><c r="L2" t="s"><v>6</v></c></row>
                  <row><c r="A3" t="s"><v>3</v></c><c r="C3" t="s"><v>5</v></c><c r="D3"><v>200</v></c><c r="L3" t="s"><v>7</v></c></row>
                </sheetData></worksheet>
            """
                    .trimIndent(),
            )
        }
        val bytes = output.toByteArray()
        val imported = importSheet(bytes, book)
        assertEquals(2, imported.size)
        assertEquals(1850L, Totals(imported).spent(imported))
        assertEquals(20000L, Totals(imported).earned(imported))
        assertEquals("餐饮食品", imported.first().group)
        assertTrue(runCatching { importSheet(bytes, book.copy(bills = imported)) }.isFailure)
    }

    @Test
    fun localExport() {
        val path = System.getenv("SNAPTALLY_TEST_XLSX").orEmpty()
        org.junit.Assume.assumeTrue("Optional personal export", path.isNotBlank())
        val file = File(path)
        val data = file.readBytes()
        val bills = importSheet(data, book)
        java.util.zip.ZipFile(file).use { zip ->
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            fun nodes(path: String, key: String) =
                factory
                    .newDocumentBuilder()
                    .parse(zip.getInputStream(zip.getEntry(path)))
                    .getElementsByTagName(key)
            val rows = nodes("xl/worksheets/sheet2.xml", "row")
            val strings = nodes("xl/sharedStrings.xml", "si")
            assertEquals(rows.length - 1, bills.size)
            val totals = mutableMapOf<String, Long>()
            for (i in 1 until rows.length) {
                val row = rows.item(i) as org.w3c.dom.Element
                val fields = row.getElementsByTagName("c")
                val kind = strings.item(fields.item(2).textContent.toInt()).textContent
                val amount =
                    fields.item(3).textContent.toBigDecimal().movePointRight(2).longValueExact()
                totals[kind] = totals.getOrDefault(kind, 0L) + amount
            }
            assertTrue(
                totals == bills.groupBy { it.kind }.mapValues { it.value.sumOf { b -> b.amount } }
            )
        }
        assertTrue(runCatching { importSheet(data, book.copy(bills = bills)) }.isFailure)
        println("Records=" + bills.size + " review=" + bills.count { it.flag.isNotBlank() })
        val raw = book.copy(bills = bills)
        assertEquals(raw, unpack(pack(raw, "testtest11"), "testtest11"))
    }
}
