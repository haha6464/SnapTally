package dev.snaptally

import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JournalUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var fixture: Store
    private var entry by mutableIntStateOf(1)
    private val filename = "ui-" + uid() + ".db"

    @Before
    fun start() {
        val ctx = ui.activity.applicationContext
        fixture = Store(ctx, filename)
        runBlocking {
            fixture.ready.await()
            fixture.change {
                it.copy(
                    bills =
                        listOf(
                            Bill(
                                title = "测试午饭",
                                originalInput = "测试午饭18，测试机时32",
                                amount = 1800,
                                cat = "餐饮食品/日常餐食",
                            ),
                            Bill(title = "测试机时", amount = 3200, cat = "数字服务/AI 与算力"),
                        )
                )
            }
        }
        ui.runOnUiThread {
            ui.activity.setContent {
                val b by fixture.data.collectAsState()
                JournalTheme(b!!.theme == 2 || b!!.theme == 0 && isSystemInDarkTheme()) {
                    CompositionLocalProvider(
                        LocalStore provides fixture,
                        LocalBook provides b!!,
                        LocalTotals provides remember(b!!.bills) { Totals(b!!.bills) },
                    ) {
                        Main(0)
                        ReviewReminder(entry)
                    }
                }
            }
        }
        ui.onNodeWithText("测试午饭").assertIsDisplayed()
    }

    @After
    fun finish() {
        val ctx = fixture.ctx
        fixture.close()
        ctx.deleteDatabase(filename)
        ctx.deleteSharedPreferences(filename)
    }

    @Test
    fun incomeAndReviewShortcuts() {
        val day = LocalDate.now()
        val report =
            Report(
                day.toString(),
                day.toString(),
                "当日回顾",
                "今天支出 50.00 元，收入 200 元。\n**餐饮支出下降 15%。** 数字服务是本日最大的开支。",
                id = uid(),
                read = false,
                notified = false,
            )
        runBlocking {
            fixture.change {
                it.copy(
                    theme = 2,
                    bills =
                        it.bills + Bill(title = "测试薪水", kind = "收入", cat = "收入/工资", amount = 20000),
                    reports = listOf(report),
                )
            }
        }
        ui.waitForIdle()
        ui.onNodeWithText("测试午饭").performClick()
        ui.onNodeWithText("账单详情").assertIsDisplayed()
        ui.onNodeWithText("保存").assertIsDisplayed()
        ui.onNodeWithText("个人承担", substring = true).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("保存").assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("本月支出").performClick()
        ui.onNodeWithText("支出构成").assertIsDisplayed()
        ui.onNode(hasText("收入") and isSelectable()).performClick()
        ui.onNodeWithText("收入构成").assertIsDisplayed()
        ui.onNodeWithText("工资", substring = true).performClick()
        ui.onNodeWithText("测试薪水").assertIsDisplayed()
        ui.onNodeWithText("回顾").performScrollTo().performClick()
        ui.onNodeWithText("当日").performClick()
        ui.onNode(hasText(day.toString()) and hasText("自定义")).assertExists()
        ui.onNodeWithText("本季").performClick()
        ui.onNodeWithText(ranges(day).getValue("本季").toString() + " — " + day).assertExists()
        ui.onNodeWithText("核对账单").performScrollTo()
        ui.waitUntil(4500) { fixture.book.reports.first().read }
        ui.onNodeWithText("账单").performClick()
        ui.runOnIdle { entry++ }
        ui.onNodeWithText("新的回顾已写好").assertDoesNotExist()
    }

    @Test
    fun reviewReminderIsOneTime() {
        val report =
            Report(
                "2025-11-01",
                "2025-11-30",
                "月报",
                "本月支出 50 元。",
                id = uid(),
                read = false,
                notified = false,
            )
        runBlocking { fixture.change { it.copy(reports = listOf(report)) } }
        ui.waitForIdle()
        ui.onNodeWithText("新的回顾已写好").assertDoesNotExist()
        ui.runOnIdle { entry++ }
        ui.onNodeWithText("新的回顾已写好").assertIsDisplayed()
        ui.onNodeWithText("稍后在统计中查看").performClick()
        ui.waitUntil(3000) { fixture.book.reports.first().notified }
        ui.runOnIdle { entry++ }
        ui.onNodeWithText("新的回顾已写好").assertDoesNotExist()
        Assert.assertFalse(fixture.book.reports.first().read)
    }

    @Test
    fun switchLedgerUnit() {
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("记账币种").performScrollTo().performClick()
        ui.onNodeWithText("人民币 · CNY").performClick()
        ui.onNode(hasText("港币 · HKD") and isSelectable()).performClick()
        ui.waitUntil(3000) { fixture.book.currency == "HKD" }
        ui.onNodeWithText("账单").performClick()
        ui.onNodeWithText("HK$ 0.00").assertExists()
        runBlocking { fixture.send("午饭40港币").join() }
        ui.onNodeWithText("HK$ 40.00").assertExists()
        Assert.assertEquals(2, fixture.book.bills.count { it.currency == "CNY" })
    }

    @Test
    fun unavailableRateKeepsForeignUnit() {
        val row = Bill(amount = 4000, currency = "HKD")
        val rows = runBlocking {
            fixture.priceRows(listOf(row), Job(autoConvert = true)) { throw java.io.IOException() }
        }
        Assert.assertEquals(listOf(row), rows)
        Assert.assertTrue(fixture.error.value.contains("保留原币"))
        Assert.assertEquals(0, fixture.quoting.value)
    }

    @Test
    fun chooseIconAndDeleteCategory() {
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("分类与偏好").performScrollTo().performClick()
        ui.onNodeWithContentDescription("在餐饮食品下新增").performClick()
        ui.onNode(hasSetTextAction() and hasText("二级名称")).performTextInput("猫粮")
        ui.onNodeWithText("生活").performScrollTo().performClick()
        ui.onNodeWithContentDescription("图标 · 宠物").performScrollTo().performClick()
        ui.onNodeWithContentDescription("图标颜色 3").performScrollTo().performClick()
        ui.onNodeWithText("保存分类").performScrollTo().performClick()
        ui.waitUntil(4000) { "餐饮食品/猫粮" in fixture.book.cats }
        Assert.assertEquals("宠物", fixture.book.stampFor("餐饮食品/猫粮"))
        Assert.assertEquals(2, fixture.book.stampColor("餐饮食品/猫粮"))
        ui.onNodeWithText("日常餐食").performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").performClick()
        ui.onNodeWithText("取消").performClick()
        Assert.assertTrue("餐饮食品/日常餐食" in fixture.book.cats)
        ui.onNodeWithText("日常餐食").performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").performClick()
        ui.onNodeWithText("转入").performClick()
        ui.onNode(hasSetTextAction() and hasText("搜索一级或二级分类")).performTextInput("猫粮")
        ui.onNode(hasText("猫粮") and isSelectable()).performClick()
        ui.onNodeWithText("确认删除").performClick()
        ui.waitUntil(4000) { "餐饮食品/日常餐食" !in fixture.book.cats }
        Assert.assertEquals(2, fixture.book.bills.size)
        Assert.assertEquals("餐饮食品/猫粮", fixture.book.bills.single { it.title == "测试午饭" }.cat)
    }

    @Test
    fun buttonsMatchPaperTheme() {
        runBlocking { fixture.change { it.copy(bills = emptyList()) } }
        for (mode in listOf(1, 2)) {
            runBlocking { fixture.change { it.copy(theme = mode) } }
            ui.waitForIdle()
            val accent = Skin(mode == 2).accent.toArgb()
            val plus = ui.onNodeWithContentDescription("手动记账")
            val guide = ui.onNodeWithText("配置模型 API").performScrollTo()
            listOf(plus, guide).forEach { node ->
                val image = node.captureToImage().toPixelMap()
                var matching = 0
                for (x in 0 until image.width step 4) for (y in 0 until image.height step 4) if (
                    image[x, y].toArgb() == accent
                )
                    matching++
                Assert.assertTrue(
                    "Missing journal accent on button in theme $mode",
                    matching > image.width * image.height / 64,
                )
            }
        }
    }

    @Test
    fun swipeLastModelAndReturnToGuide() {
        val m = fixture.book.models.single()
        fixture.secret(m.id, "only-a-test")
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("模型管理").performScrollTo().performClick()
        fun swipe() {
            ui.onNodeWithText("已保存密钥", substring = true).performTouchInput { swipeLeft() }
            ui.onNodeWithText("删除").assertIsDisplayed().performClick()
        }
        swipe()
        ui.onNodeWithText("取消").performClick()
        Assert.assertTrue(fixture.configured(m))
        swipe()
        ui.onNodeWithText("确认删除").performClick()
        ui.waitUntil(4000) { fixture.book.models.isEmpty() }
        Assert.assertFalse(fixture.configured(m))
        Assert.assertEquals(2, fixture.book.bills.size)
        ui.onNodeWithText("还没有模型").assertIsDisplayed()
        ui.onNodeWithText("主模型").assertDoesNotExist()
        ui.onNodeWithText("账单").performClick()
        ui.onNodeWithText("配置模型 API").performScrollTo().performClick()
        ui.onNodeWithText("添加模型").performClick()
        ui.onNodeWithText("保存模型").performScrollTo().performClick()
        ui.waitUntil(4000) { fixture.book.models.size == 1 }
        Assert.assertNotEquals(m.id, fixture.book.model("记账")?.id)
        Assert.assertFalse(fixture.configured(fixture.book.models.single()))
    }

    @Test
    fun chooseModelsAndCategory() {
        val second = Model(name = "测试模型", model = "mock")
        runBlocking { fixture.change { it.copy(models = it.models + second) } }
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("模型管理").performScrollTo().performClick()
        ui.onAllNodesWithText("备用模型").onFirst().performScrollTo().performClick()
        ui.onNodeWithText("记账 · 备用模型").assertIsDisplayed()
        ui.onNode(hasText("测试模型 · mock") and isSelectable()).performClick()
        ui.waitUntil(4000) { fixture.book.model("记账", true)?.id == second.id }
        ui.onAllNodesWithText("主模型").onFirst().performScrollTo().performClick()
        ui.onNodeWithText("记账 · 主模型").assertIsDisplayed()
        ui.onNode(hasText("测试模型 · mock") and isSelectable()).performClick()
        ui.waitUntil(4000) { fixture.book.model("记账")?.id == second.id }
        Assert.assertNull(fixture.book.model("记账", true))
        ui.onNodeWithText("账单").performClick()
        ui.onNodeWithText("测试午饭").performClick()
        ui.onNodeWithText("餐饮食品 · 日常餐食").performScrollTo().performClick()
        ui.onNodeWithText("选择分类").assertIsDisplayed()
        ui.onNode(hasSetTextAction() and hasText("搜索一级或二级分类")).performTextInput("游戏")
        ui.onNode(hasText("游戏") and isSelectable()).performClick()
        ui.onNodeWithText("数字服务 · 游戏").assertExists()
    }

    @Test
    fun onboardingAndChartFilter() {
        ui.onNodeWithText("测试午饭").performClick()
        ui.onNodeWithText("测试午饭18，测试机时32").assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("本月支出").performClick()
        ui.onNodeWithText("分类").performClick()
        ui.onNodeWithText("餐饮食品").performClick()
        ui.onNodeWithText("支出明细 · 1 笔").assertIsDisplayed()
        ui.onNodeWithText("测试午饭").assertIsDisplayed()
        ui.onNodeWithText("测试机时").assertDoesNotExist()
        ui.onNode(hasText("日常餐食") and hasText("¥ 18.00")).performClick()
        ui.onNodeWithText("全部").performClick()
        ui.onNodeWithText("支出明细 · 2 笔").assertIsDisplayed()
        ui.onNodeWithText("账单").performClick()
        runBlocking { fixture.change { it.copy(bills = emptyList()) } }
        ui.waitForIdle()
        ui.onNodeWithText("配置模型 API").performScrollTo().performClick()
        ui.onNodeWithText("模型管理").assertIsDisplayed()
        ui.onAllNodesWithText("DeepSeek · deepseek-flash").assertCountEquals(5)
        ui.onAllNodesWithText("DeepSeek · deepseek-flash").onFirst().assertIsDisplayed()
    }

    @Test
    fun suggestionMovesOnlyOneBill() {
        val row = Bill(title = "宠物寄养", originalInput = "每月宠物寄养600", amount = 60000, cat = "日用购物/其他")
        val gap =
            org.json.JSONObject(
                """{"name":"宠物照护","fit":0.08,"value":0.96,"reason":"现有购物分类没有宠物照护","recurring":true}"""
            )
        runBlocking { fixture.change { it.save(row).offerIdea(row, gap, LocalDate.now()) } }
        ui.waitForIdle()
        ui.onNodeWithText("查看建议").performClick()
        ui.onNodeWithText("新增并移入").performClick()
        ui.waitUntil(4000) { fixture.book.bills.any { it.id == row.id && it.cat == "日用购物/宠物照护" } }
        Assert.assertEquals(3, fixture.book.bills.size)
    }

    @Test
    fun deleteAndCompare() {
        ui.onNodeWithText("测试午饭").performClick()
        ui.onNodeWithText("账单详情").assertExists()
        ui.onNodeWithText("删除明细").assertDoesNotExist()
        ui.onNodeWithContentDescription("关闭").performClick()
        listOf("测试午饭", "测试机时").forEach { title ->
            ui.onNodeWithText(title).performTouchInput { swipeLeft() }
            ui.onNodeWithText("删除").assertIsDisplayed().performTouchInput { click() }
            ui.waitUntil(3000) { fixture.book.bills.none { it.title == title } }
        }
        ui.onNodeWithText("本月支出").performClick()
        ui.onNodeWithText("分类").performClick()
        ui.onNodeWithText("这个月还没有个人支出").assertIsDisplayed()
        ui.onNodeWithText("餐饮食品").assertDoesNotExist()
        ui.onNodeWithText("数字服务").assertDoesNotExist()
    }

    @Test
    fun swipeCloseAndUndo() {
        ui.onNodeWithText("测试午饭").performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").assertIsDisplayed()
        ui.onNodeWithText("测试午饭").performTouchInput { swipeRight() }
        ui.onNodeWithText("删除").assertDoesNotExist()
        ui.onNodeWithText("测试机时").performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").performTouchInput { click() }
        ui.waitUntil(3000) { fixture.book.bills.size == 1 }
        ui.onNodeWithText("¥ 18.00").assertIsDisplayed()
        ui.onNodeWithText("撤销").performClick()
        ui.waitUntil(3000) { fixture.book.bills.size == 2 }
        ui.onNodeWithText("¥ 50.00").assertIsDisplayed()
    }

    @Test
    fun privacyAndCalendar() {
        ui.onNodeWithText("聊天").assertIsDisplayed()
        ui.onNodeWithContentDescription("隐藏金额").performTouchInput { click() }
        ui.onNodeWithText("¥ ••••").assertIsDisplayed()
        ui.onNodeWithContentDescription("显示金额").performTouchInput { click() }
        ui.onNodeWithText("¥ 50.00").assertIsDisplayed()
        ui.onNodeWithContentDescription("上月").performClick()
        ui.onNodeWithText("月支出", substring = true).performTouchInput { click() }
        ui.onNodeWithText(YearMonth.now().minusMonths(1).monthValue.toString() + " 月个人支出")
            .assertIsDisplayed()
        ui.onNodeWithText("¥ 0.00").assertIsDisplayed()
        ui.onNodeWithText("日历").performClick()
        val today = LocalDate.now()
        fun checkDay(day: LocalDate) {
            ui.onNodeWithText("日历按元显示 · " + day, substring = true).assertExists()
        }
        checkDay(today.minusMonths(1).withDayOfMonth(1))
        ui.onNodeWithTag("calendarGrid").performTouchInput { swipeLeft() }
        checkDay(today)
        ui.onNodeWithTag("calendarGrid").performTouchInput { swipeRight() }
        checkDay(today.minusMonths(1).withDayOfMonth(1))
        ui.onNodeWithText("回今天").performClick()
        checkDay(today)
        ui.onNodeWithText("年度热力图").performClick()
        ui.onNodeWithTag("calendarGrid").performTouchInput { swipeRight() }
        ui.onNodeWithText((today.year - 1).toString() + " 年").assertIsDisplayed()
        ui.onNodeWithText("回今天").performClick()
        checkDay(today)
    }
}
