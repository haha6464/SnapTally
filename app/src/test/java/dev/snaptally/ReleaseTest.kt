package dev.snaptally

import java.io.File
import java.time.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private val today = LocalDate.now()
    private val book = Book()
    private val row = Bill(title = "宠物寄养", amount = 6000, cat = "日用购物/其他")
    private val gap =
        JSONObject("""{"name":"宠物照护","fit":0.08,"value":0.96,"reason":"现有购物分类没有宠物照护"}""")

    @Test
    fun removingModelsPreservesOnlyChosenRoutes() {
        val first = book.models.first()
        val second = Model(name = "本地测试")
        val third = Model(name = "测试三")
        val state =
            book
                .copy(models = listOf(first, second, third), bills = listOf(row))
                .routeModel("记账", true, third.id)
                .routeModel("分类", false, second.id)
                .routeModel("分类", true, first.id)
        val updated = state.withoutModel(first.id)
        assertEquals(third, updated.model("记账"))
        assertNull(updated.model("记账", true))
        assertEquals(second, updated.model("分类"))
        assertNull(updated.model("分类", true))
        assertNull(updated.model("问答"))
        assertFalse(first.id in updated.routes.values)
        assertNull(state.routeModel("记账", false, third.id).model("记账", true))
        val empty = updated.withoutModel(second.id).withoutModel(third.id)
        val restored = unpack(pack(empty, "temporary-test"), "temporary-test")
        assertTrue(restored.models.isEmpty() && restored.routes.isEmpty())
        assertEquals(state.bills, restored.bills)
        assertNull(restored.model("记账"))
        assertEquals(second, restored.copy(models = listOf(second)).model("分类"))
    }

    @Test
    fun originalChoicesPreserveDuplicates() {
        val links = List(75) { row.copy(id = uid()) }
        val options = originalChoices(links)
        assertEquals(links, options.values.toList())
        assertFalse(options.keys.first().contains(links.first().id.take(5)))
    }

    @Test
    fun modelLabelsAndOriginalText() {
        val one = book.models.single()
        assertEquals("DeepSeek · deepseek-flash", modelOptions(listOf(one)).keys.single())
        assertEquals(2, modelOptions(listOf(one, Model())).size)
        val raw = "早饭8，游戏充值25，打车23"
        val split = local(book, raw, LocalDateTime.now())!!
        assertTrue(split.all { it.originalInput == raw })
        assertEquals("数字服务/游戏", split[1].cat)
        val edited = book.copy(bills = split).save(split[1].copy(title = "改名"))
        assertEquals(raw, edited.bills.first().originalInput)
        assertEquals(edited, unpack(pack(edited, "mockpass!!"), "mockpass!!"))
    }

    @Test
    fun migrationAndFallback() {
        val custom = book.moveCat("", "爱好/绘画", "", 1)
        assertTrue("爱好/其他" in custom.active())
        assertTrue(custom.cats.all { fallbackFor(it) in custom.cats })
        assertEquals("爱好/其他", classify(custom, row.copy(cat = "爱好/新爱好")).cat)
        val old = "休闲旅行/游戏"
        val oldRow = row.copy(cat = old, source = """{"L":"游戏充值60"}""")
        val initial =
            Book(
                cats = listOf(old, "收入/其他收入", "其他/其他"),
                bills = listOf(oldRow),
                rules = mapOf("游戏充值" to old),
            )
        val upgraded = initial.upgradeLedger()
        assertEquals("数字服务/游戏", upgraded.rules["游戏充值"])
        assertEquals("游戏充值60", upgraded.bills.single().originalInput)
        assertTrue("收入/其他" in upgraded.active())
        assertEquals(upgraded, upgraded.upgradeLedger())
    }

    @Test
    fun ideasNeedEvidenceAndConsent() {
        val first = book.save(row)
        assertNull(first.offerIdea(row, gap, today).suggestion)
        val prior = (1L..2L).map { row.copy(id = uid(), date = today.minusDays(it).toString()) }
        val before = first.copy(bills = prior + row)
        assertNull(
            before.offerIdea(row, JSONObject(gap.toString()).put("fit", 0.7), today).suggestion
        )
        assertNull(
            before.offerIdea(row, JSONObject(gap.toString()).put("name", "其他/错误"), today).suggestion
        )
        val pending = before.offerIdea(row, gap, today)
        val idea = pending.suggestion!!
        assertEquals(before.cats, pending.cats)
        assertEquals(before.bills, pending.bills)
        val yes = pending.decide(idea, true)
        assertEquals(1, yes.bills.count { it.cat == idea.target })
        assertEquals(3, yes.bills.size)
        assertEquals(idea.target, yes.rules[row.title])
        assertFalse(yes.canSuggest(today.plusDays(29)))
        assertTrue(yes.canSuggest(today.plusDays(30)))
        val no = pending.decide(idea, false)
        assertEquals(before.bills, no.bills)
        assertEquals(before.cats, no.cats)
        assertNull(no.copy(lastSuggested = 0).offerIdea(row, gap, today).suggestion)
        assertNull(pending.drop(setOf(row.id)).suggestion)
        val regular = row.copy(amount = 60000, originalInput = "每月宠物寄养600")
        assertNotNull(
            book.save(regular).offerIdea(regular, gap.put("recurring", true), today).suggestion
        )
    }

    @Test
    fun preparedExport() {
        val prepared = System.getenv("SNAPTALLY_TEST_PREPARED").orEmpty()
        org.junit.Assume.assumeTrue(prepared.isNotEmpty())
        val origin = File(System.getenv("SNAPTALLY_TEST_XLSX")!!).readBytes()
        val raw = importSheet(origin, book)
        val bytes = File(prepared).readBytes()
        val reviewed = importSheet(bytes, book)
        assertEquals(raw.size, reviewed.size)
        val existing = book.copy(bills = raw.drop(1))
        val updated = existing.applyChanges(existing.categoryChanges(reviewed))
        assertEquals(existing.bills.size, updated.bills.size)
        assertEquals(reviewed.drop(1).map { it.cat }, updated.bills.map { it.cat })
        assertTrue(updated.categoryChanges(reviewed).isEmpty())
        assertTrue(
            reviewed.zip(raw).all { (r, old) ->
                r.amount == old.amount &&
                    r.date == old.date &&
                    r.time == old.time &&
                    r.kind == old.kind &&
                    r.source == old.source &&
                    r.originalInput == JSONObject(old.source).optString("L") &&
                    r.cat in book.active()
            }
        )
        assertTrue(runCatching { importSheet(origin, book.copy(bills = reviewed)) }.isFailure)
        assertTrue(runCatching { importSheet(bytes, book.copy(bills = raw)) }.isFailure)
        assertTrue(runCatching { importSheet(bytes.dropLast(1).toByteArray(), book) }.isFailure)
        println(
            "Prepared rows=" + reviewed.size + " flagged=" + reviewed.count { it.flag.isNotEmpty() }
        )
    }
}
