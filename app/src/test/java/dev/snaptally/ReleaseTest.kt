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
    fun deletingCategoriesPreservesBillsAndRules() {
        val source = "餐饮食品/咖啡"
        val dest = "餐饮食品/其他"
        val coffee = row.copy(id = uid(), cat = source, title = "拿铁", originalInput = "拿铁60")
        val old =
            book.copy(
                bills = listOf(coffee, row),
                rules = mapOf("拿铁" to source),
                colors = mapOf(source to 2),
                icons = mapOf(source to "奶茶"),
                aliases = mapOf("旧类/咖啡" to source),
                reports = listOf(Report(from = coffee.date, to = coffee.date)),
            )
        val moved = old.deleteCategory(source, dest)
        assertFalse(source in moved.cats || source in moved.icons || source in moved.colors)
        assertEquals(listOf(coffee.copy(cat = dest), row), moved.bills)
        assertEquals(dest, moved.rules["拿铁"])
        assertEquals(dest, moved.aliases["旧类/咖啡"])
        assertTrue(moved.reports.single().stale)
        assertEquals(dest, classify(moved, Bill(title = "咖啡")).cat)
        val other = "日用购物/其他"
        val removed = moved.deleteCategory("餐饮食品", other)
        assertTrue(removed.branch("餐饮食品").isEmpty())
        assertEquals(other, removed.rules["拿铁"])
        assertEquals(other, removed.aliases[source])
        assertEquals(other, removed.bills.first().cat)
        assertEquals(removed, unpack(pack(removed, "mockpass!!"), "mockpass!!"))
        val added = removed.moveCat("", source, "咖啡", 0)
        assertEquals(source, classify(added, Bill(title = "咖啡")).cat)
        assertTrue(dest in added.cats)
        for (path in listOf("其他", "收入", "餐饮食品/其他", "收入/其他", "其他/其他")) {
            assertTrue(runCatching { old.deleteCategory(path, other) }.isFailure)
        }
        assertTrue(runCatching { old.deleteCategory(source, "收入/礼金") }.isFailure)
        assertTrue(runCatching { old.deleteCategory("餐饮食品", dest) }.isFailure)
        assertTrue(runCatching { old.deleteCategory("收入/礼金", dest) }.isFailure)
        val withoutGift = old.deleteCategory("收入/礼金", "收入/其他")
        assertFalse("收入/礼金" in withoutGift.upgradeLedger().cats)
    }

    @Test
    fun iconLibraryAndLegacyLabels() {
        val choices = stampSections.values.flatten()
        assertEquals(40, choices.size)
        assertEquals(choices.toSet(), stampPaths.keys)
        assertTrue(book.cats.all { book.stampFor(it) in choices })
        val old = book.copy(icons = mapOf("日用购物/其他" to "杂", "日用购物" to "⭐"))
        assertEquals("日用购物", old.stampFor("日用购物/其他"))
        val changed = old.moveCat("日用购物", "日用购物", "宠物", 3)
        assertEquals("宠物", changed.stampFor("日用购物/其他"))
        val custom = changed.moveCat("", "日用购物/猫粮", "水果", 5)
        val restored = unpack(pack(custom, "mockpass!!"), "mockpass!!")
        assertEquals("水果", restored.stampFor("日用购物/猫粮"))
        assertEquals(5, restored.stampColor("日用购物/猫粮"))
    }

    @Test
    fun giftIncomeSurvivesUpgradesAndUserChoices() {
        val gift = "收入/礼金"
        val legacy = book.copy(cats = listOf("收入/工资", "收入/其他收入", "其他/其他"))
        val upgraded = legacy.upgradeLedger()
        assertTrue(gift in upgraded.active())
        assertEquals(upgraded, upgraded.upgradeLedger())
        val renamed = book.moveCat(gift, "收入/收礼", "", 0)
        assertFalse(gift in renamed.upgradeLedger().cats)
        val disabled = book.copy(off = setOf(gift))
        assertFalse(gift in disabled.upgradeLedger().active())
        val oldBackup = book.copy(cats = book.cats - gift)
        val restored = unpack(pack(oldBackup, "mockpass!!"), "mockpass!!")
        assertTrue(gift in restored.active())
    }

    @Test
    fun preparedExport() {
        val prepared = System.getenv("SNAPTALLY_TEST_PREPARED").orEmpty()
        org.junit.Assume.assumeTrue(prepared.isNotEmpty())
        val origin = File(System.getenv("SNAPTALLY_TEST_XLSX")!!).readBytes()
        val raw = importSheet(origin, book)
        val bytes = File(prepared).readBytes()
        val reviewed = importSheet(bytes, book)
        val migrated = book.copy(cats = book.cats - "收入/礼金")
        val manual = migrated.moveCat("", "收入/礼金", "", 0)
        assertEquals(reviewed.map { it.cat }, importSheet(bytes, manual).map { it.cat })
        val afterUpgrade = importSheet(bytes, migrated.upgradeLedger())
        assertEquals(reviewed.map { it.cat }, afterUpgrade.map { it.cat })
        assertEquals(raw.size, reviewed.size)
        val redirected = importSheet(bytes, book.deleteCategory("收入/礼金", "收入/其他"))
        assertEquals(
            reviewed.map { if (it.cat == "收入/礼金") "收入/其他" else it.cat },
            redirected.map { it.cat },
        )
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
