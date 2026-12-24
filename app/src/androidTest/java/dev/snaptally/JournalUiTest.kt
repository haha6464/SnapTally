package dev.snaptally

import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JournalUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var fixture: Store
    private var entry by mutableIntStateOf(1)
    private val gate = CompletableDeferred<Unit>()
    private val filename = "ui-" + uid() + ".db"

    @Before
    fun start() {
        val ctx = ui.activity.applicationContext
        fixture =
            Store(ctx, filename) { request ->
                if (request.text.startsWith("帮我记一下")) {
                    gate.await()
                    val bill =
                        Bill(
                            title = "测试花束",
                            cat = "日用购物/其他",
                            amount = 3600,
                            originalInput = request.text,
                        )
                    val apply: (Book) -> Book = { b ->
                        b.save(bill)
                            .copy(chat = b.chat + Msg(ids = listOf(bill.id)) + Msg("这束花记好啦。"))
                    }
                    apply
                } else resolve(request)
            }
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
                        Main()
                        ReviewReminder(entry)
                    }
                }
            }
        }
        ui.onNodeWithText(" | 测试午饭", substring = true).assertIsDisplayed()
    }

    @After
    fun finish() {
        val ctx = fixture.ctx
        fixture.close()
        ctx.deleteDatabase(filename)
        ctx.deleteSharedPreferences(filename)
    }

    @Test
    fun modelEntryStaysInLedger() {
        val text = "帮我记一下出门时花了三十六买花"
        ui.onNodeWithTag("entryInput").performTextInput(text)
        ui.onNodeWithTag("entryInput").performImeAction()
        ui.waitUntil(6000) { fixture.busy.value.isNotEmpty() }
        ui.onNodeWithText("模型思考中").assertIsDisplayed()
        ui.onNodeWithTag("thinkingStrokes").assertIsDisplayed()
        ui.onNodeWithText("¥ 50.00").assertIsDisplayed()
        Assert.assertEquals(2, fixture.book.bills.size)
        gate.complete(Unit)
        ui.waitUntil(3500) { fixture.book.jobs.isEmpty() }
        Assert.assertTrue(
            ui.onNodeWithTag("entryNotice").fetchSemanticsNode().boundsInRoot.height <=
                with(ui.density) { 34.dp.toPx() }
        )
        ui.onNodeWithText("这束花记好啦。").assertIsDisplayed()
        ui.onNodeWithText("模型思考中").assertDoesNotExist()
        ui.onNodeWithText("−36.00").assertIsDisplayed()
        ui.onNodeWithText("¥ 86.00").assertIsDisplayed()
        ui.onNodeWithText("SnapTally").assertIsDisplayed()
        ui.onNodeWithText("这束花记好啦。").performClick()
        ui.onNodeWithText("和米粒聊天").assertIsDisplayed()
        ui.onNodeWithText("这束花记好啦。").assertIsDisplayed()
    }

    @Test
    fun localSplitAppearsAndQueriesDoNotAddPhantomRows() {
        ui.onNodeWithTag("entryInput").performTextInput("午饭18，打车23")
        ui.onNodeWithContentDescription("发送").performClick()
        ui.waitUntil(3000) { fixture.book.bills.size == 4 }
        ui.onNodeWithText("已拆成 2 笔明细").assertIsDisplayed()
        ui.onNodeWithText("¥ 91.00").assertIsDisplayed()
        ui.onNodeWithTag("thinkingStrokes").assertDoesNotExist()
        ui.onNodeWithTag("entryInput").performTextInput("今天花了多少？")
        ui.onNodeWithContentDescription("发送").performClick()
        ui.waitUntil(3000) { fixture.book.chat.last().text.contains("91.00") }
        ui.onNodeWithText("SnapTally").assertIsDisplayed()
        ui.onNodeWithTag("pendingEntry").assertDoesNotExist()
        Assert.assertEquals(4, fixture.book.bills.size)
    }

    @Test
    fun failedEntryCanCancelWithoutChangingTotals() {
        ui.onNodeWithTag("entryInput").performTextInput("这里有一笔需要帮忙核对")
        ui.onNodeWithContentDescription("发送").performClick()
        ui.waitUntil(4000) { fixture.book.jobs.firstOrNull()?.error?.isNotBlank() == true }
        ui.onNodeWithText("待识别").assertIsDisplayed()
        ui.onNodeWithText("取消处理").performClick()
        ui.waitUntil(3000) { fixture.book.jobs.isEmpty() }
        ui.onNodeWithTag("pendingEntry").assertDoesNotExist()
        ui.onNodeWithText("¥ 50.00").assertIsDisplayed()
    }

    @Test
    fun deleteSelectedChatWithoutDeletingLedger() {
        val messages =
            listOf(
                Msg("留下这条"),
                Msg("花束备注", true),
                Msg(ids = listOf(fixture.book.bills.first().id)),
                Msg("花束回复"),
            )
        runBlocking { fixture.change { it.copy(chat = messages, memories = listOf("早起")) } }
        ui.onNodeWithText("聊天").performClick()
        ui.onNodeWithText("花束回复").performTouchInput { longClick() }
        ui.onNodeWithText("已选 1 条").assertIsDisplayed()
        ui.onNodeWithText(" | 测试午饭", substring = true).performClick()
        ui.onNodeWithText("已选 2 条").assertIsDisplayed()
        ui.onNodeWithContentDescription("删除所选消息").performClick()
        ui.onNodeWithText("取消").performClick()
        Assert.assertEquals(messages, fixture.book.chat)
        ui.onNodeWithContentDescription("删除所选消息").performClick()
        ui.onNodeWithText("确认删除").performClick()
        ui.waitUntil(3000) { fixture.book.chat.size == 2 }
        Assert.assertEquals(messages.take(2), fixture.book.chat)
        Assert.assertEquals(listOf("早起"), fixture.book.memories)
        Assert.assertEquals(2, fixture.book.bills.size)
        ui.onNodeWithText("多选").performClick()
        ui.onNodeWithText("全选").performClick()
        ui.onNodeWithText("已选 2 条").assertIsDisplayed()
        ui.onNodeWithContentDescription("退出多选").performClick()
        ui.onNodeWithContentDescription("搜索对话").performClick()
        ui.onNode(hasSetTextAction() and hasText("搜索记录")).performTextInput("花束")
        ui.onNodeWithText("多选").performClick()
        ui.onNodeWithText("全选结果").performClick()
        ui.onNodeWithContentDescription("删除所选消息").performClick()
        ui.onNodeWithText("确认删除").performClick()
        ui.waitUntil(3000) { fixture.book.chat.size == 1 }
        Assert.assertEquals("留下这条", fixture.book.chat.single().text)
    }

    @Test
    fun localEntryWhileWaitingForModel() {
        fixture.send("帮我记一下买花", home = true)
        ui.waitUntil(6000) { fixture.busy.value.isNotEmpty() }
        runBlocking { fixture.send("打车23", home = true).join() }
        ui.onNodeWithText("模型思考中").assertIsDisplayed()
        ui.onNodeWithText("−23.00").assertIsDisplayed()
        ui.onNodeWithText("¥ 73.00").assertIsDisplayed()
        gate.complete(Unit)
        ui.waitUntil(4000) { fixture.book.jobs.isEmpty() }
        ui.onNodeWithText("¥ 109.00").assertIsDisplayed()
        ui.onNodeWithText("−36.00").assertIsDisplayed()
        ui.onNodeWithText("SnapTally").assertIsDisplayed()
        Assert.assertEquals(4, fixture.book.bills.size)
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
        ui.onNodeWithText(" | 测试午饭", substring = true).performClick()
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
        ui.onNodeWithText(" | 测试薪水", substring = true).assertIsDisplayed()
        ui.onNodeWithText("回顾").performScrollTo().performClick()
        ui.onNodeWithText("当日").performClick()
        ui.onNode(hasText(day.toString()) and hasText("自定义")).assertExists()
        ui.onNodeWithText("本季").performClick()
        ui.onNodeWithText(ranges(day).getValue("本季").toString() + " — " + day).assertExists()
        ui.onNodeWithText("核对账单").assertDoesNotExist()
        ui.onNodeWithText("当日回顾 · CNY").performScrollTo().performClick()
        ui.onNodeWithText("核对账单").assertIsDisplayed()
        ui.waitUntil(4500) { fixture.book.reports.first().read }
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("账单").performClick()
        ui.runOnIdle { entry++ }
        ui.onNodeWithText("新的回顾已写好").assertDoesNotExist()
    }

    @Test
    fun shortReviewCardsAndOpening() {
        val note = "上周有四天都去了菜场。**周五那篮菜是最大的一笔。** " + "今天的记录很长。".repeat(50)
        val reports =
            listOf(
                Report("2025-01-01", "2025-12-31", "年报", "今年翻过了许多页。"),
                Report("2026-11-01", "2026-11-30", "月报", note),
                Report(
                    "2026-12-14",
                    "2026-12-20",
                    "周报",
                    note,
                    id = uid(),
                    read = false,
                    notified = false,
                ),
            )
        runBlocking { fixture.change { it.copy(theme = 2, reports = reports) } }
        ui.onNodeWithText("统计").performClick()
        ui.onNodeWithText("回顾").performScrollTo().performClick()
        val weekly = ui.onNodeWithText("周报 · CNY")
        val monthly = ui.onNodeWithText("月报 · CNY")
        weekly.assertIsDisplayed()
        monthly.assertIsDisplayed()
        Assert.assertTrue(
            weekly.fetchSemanticsNode().boundsInRoot.top <
                monthly.fetchSemanticsNode().boundsInRoot.top
        )
        ui.mainClock.advanceTimeBy(1200)
        Assert.assertFalse(fixture.book.reports.last().read)
        weekly.performClick()
        ui.onNodeWithText("阅读回顾").assertIsDisplayed()
        ui.waitUntil(3000) { fixture.book.reports.last().read }
        val check = ui.onNodeWithText("核对账单")
        val analyze = ui.onNodeWithText("重新分析")
        fun checkFooter() {
            val first = check.assertIsDisplayed().getUnclippedBoundsInRoot()
            val second = analyze.assertIsDisplayed().getUnclippedBoundsInRoot()
            Assert.assertEquals(first.bottom, second.bottom)
            Assert.assertTrue(
                second.bottom.value < ui.activity.resources.configuration.screenHeightDp * .85f
            )
            ui.onNode(hasScrollAction() and hasAnyAncestor(isDialog())).performTouchInput {
                swipeUp()
            }
            ui.waitForIdle()
            Assert.assertEquals(first, check.getUnclippedBoundsInRoot())
            Assert.assertEquals(second, analyze.getUnclippedBoundsInRoot())
        }
        checkFooter()
        ui.onNodeWithContentDescription("关闭").performClick()
        monthly.performClick()
        checkFooter()
        check.performTouchInput { click() }
        ui.onNodeWithText("相关账单").assertIsDisplayed()
    }

    @Test
    fun ranksUseFirstLevelCategories() {
        val veg = Bill(title = "买菜", originalInput = "去菜场买菜25", cat = "餐饮食品/买菜", amount = 2500)
        val big = Bill(title = "耳机", originalInput = "耳机200", cat = "日用购物/数码硬件", amount = 20000)
        runBlocking { fixture.change { it.copy(bills = it.bills + veg + big) } }
        ui.onNodeWithText("统计").performClick()
        ui.onNodeWithText("排行").performClick()
        ui.onNodeWithText("全部明细 · 1 笔").assertIsDisplayed()
        ui.onNodeWithText("−200.00").assertIsDisplayed()
        ui.onNodeWithText("−18.00").assertDoesNotExist()
        ui.onNodeWithText("调整门槛").performClick()
        ui.onNode(hasSetTextAction() and hasText("单笔个人支出（CNY）")).performTextReplacement("250")
        ui.onNodeWithText("应用").performClick()
        ui.waitUntil(3500) { fixture.book.largeLimit == 25000L }
        ui.onNodeWithText("本月还没有达到门槛的支出。").assertIsDisplayed()
        ui.onNodeWithText("高频消费").performClick()
        ui.onNode(hasText("餐饮食品") and hasText("2 次")).assertIsDisplayed()
        ui.onNodeWithTag("rankingRing").performTouchInput {
            click(androidx.compose.ui.geometry.Offset(width * .90f, center.y))
        }
        ui.onNodeWithText("餐饮食品 · 2 笔").assertIsDisplayed()
        ui.onNodeWithText("−200.00").assertDoesNotExist()
        ui.onNodeWithText("累计支出").performClick()
        ui.onNode(hasText("餐饮食品") and hasText("¥43.00")).performClick()
        ui.onNodeWithText("餐饮食品 · 2 笔").assertIsDisplayed()
        ui.onNodeWithText(" | 去菜场买菜25", substring = true).assertIsDisplayed()
        ui.onNodeWithText("查看全部").performClick()
        ui.onNodeWithText("全部明细 · 4 笔").assertIsDisplayed()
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
        ui.onNodeWithText(" | 测试午饭", substring = true).performClick()
        ui.onNodeWithText("餐饮食品 · 日常餐食").performScrollTo().performClick()
        ui.onNodeWithText("选择分类").assertIsDisplayed()
        ui.onNode(hasSetTextAction() and hasText("搜索一级或二级分类")).performTextInput("游戏")
        ui.onNode(hasText("游戏") and isSelectable()).performClick()
        ui.onNodeWithText("数字服务 · 游戏").assertExists()
    }

    @Test
    fun onboardingAndChartFilter() {
        ui.onNodeWithText(" | 测试午饭", substring = true).performClick()
        ui.onNodeWithText("测试午饭18，测试机时32").assertIsDisplayed()
        ui.onNodeWithContentDescription("关闭").performClick()
        ui.onNodeWithText("本月支出").performClick()
        ui.onNodeWithText("分类").performClick()
        ui.onNodeWithText("餐饮食品").performClick()
        ui.onNodeWithText("支出明细 · 1 笔").assertIsDisplayed()
        ui.onNodeWithText(" | 测试午饭", substring = true).assertIsDisplayed()
        ui.onNodeWithText(" | 测试机时", substring = true).assertDoesNotExist()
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
        ui.onNodeWithText(" | 测试午饭", substring = true).performClick()
        ui.onNodeWithText("账单详情").assertExists()
        ui.onNodeWithText("删除明细").assertDoesNotExist()
        ui.onNodeWithContentDescription("关闭").performClick()
        listOf("测试午饭", "测试机时").forEach { title ->
            ui.onNodeWithText(" | " + title, substring = true).performTouchInput { swipeLeft() }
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
        ui.onNodeWithText(" | 测试午饭", substring = true).performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").assertIsDisplayed()
        ui.onNodeWithText(" | 测试午饭", substring = true).performTouchInput { swipeRight() }
        ui.onNodeWithText("删除").assertDoesNotExist()
        ui.onNodeWithText(" | 测试机时", substring = true).performTouchInput { swipeLeft() }
        ui.onNodeWithText("删除").performTouchInput { click() }
        ui.waitUntil(3000) { fixture.book.bills.size == 1 }
        ui.onNodeWithText("¥ 18.00").assertIsDisplayed()
        ui.onNodeWithText("撤销").performClick()
        ui.waitUntil(3000) { fixture.book.bills.size == 2 }
        ui.onNodeWithText("¥ 50.00").assertIsDisplayed()
    }

    @Test
    fun pinnedMonthSurvivesLongLedger() {
        val month = YearMonth.now()
        val bills =
            (1..month.lengthOfMonth()).map { day ->
                Bill(title = "第" + day + "天记录", date = month.atDay(day).toString(), amount = 100)
            } +
                Bill(
                    title = "上个月的账单",
                    date = month.minusMonths(1).atDay(1).toString(),
                    amount = 6800,
                )
        runBlocking { fixture.change { it.copy(bills = bills) } }
        ui.waitForIdle()
        val title = ui.onNodeWithText("SnapTally")
        val previous = ui.onNodeWithContentDescription("上月")
        val start = title.getUnclippedBoundsInRoot()
        val startArrow = previous.getUnclippedBoundsInRoot()
        ui.onNodeWithTag("ledgerList").performScrollToIndex(month.lengthOfMonth() * 2)
        ui.onNodeWithText(" | 第1天记录", substring = true).assertIsDisplayed()
        ui.onNodeWithText("本月支出").assertDoesNotExist()
        Assert.assertEquals(start, title.assertIsDisplayed().getUnclippedBoundsInRoot())
        Assert.assertEquals(startArrow, previous.assertIsDisplayed().getUnclippedBoundsInRoot())
        previous.performTouchInput { click() }
        ui.onNodeWithText("¥ 68.00").assertIsDisplayed()
        ui.onNodeWithText(" | 上个月的账单", substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("下月").performClick()
        ui.onNodeWithText("本月支出").assertIsDisplayed()
    }

    @Test
    fun themeAndStartupPreferences() {
        ui.onNodeWithText("设置").performClick()
        ui.onNodeWithText("跟随系统").assertDoesNotExist()
        val keyboard = ui.onNodeWithText("启动时自动弹出键盘")
        keyboard.performScrollTo().performClick()
        ui.waitUntil(4000) { fixture.book.auto }
        ui.onNodeWithText("主题设置").performScrollTo().performClick()
        ui.onNodeWithText("纸上手账").assertIsDisplayed()
        ui.onNodeWithText("敬请期待").assertIsDisplayed()
        ui.onNodeWithText("跟随系统").assertIsSelected()
        for ((label, mode) in listOf("浅色" to 1, "深色" to 2, "跟随系统" to 0)) {
            ui.onNodeWithText(label).performClick()
            ui.waitUntil(4000) { fixture.book.theme == mode }
            ui.onNodeWithText(label).assertIsSelected()
        }
        ui.onNodeWithContentDescription("返回").performClick()
        keyboard.performScrollTo().assertIsOn()
        Assert.assertTrue(
            ui.activity
                .getSystemService(android.content.pm.ShortcutManager::class.java)
                .manifestShortcuts
                .isEmpty()
        )
    }

    @Test
    fun privacyAndCalendar() {
        ui.onNodeWithText("聊天").assertIsDisplayed()
        ui.onNodeWithContentDescription("隐藏金额").performTouchInput { click() }
        ui.onNodeWithText("¥ ••••").assertIsDisplayed()
        ui.onNodeWithText("−18.00").assertIsDisplayed()
        ui.onNodeWithText("支出 50.00").assertIsDisplayed()
        ui.onNodeWithText("日常餐食").assertIsDisplayed()
        ui.onNodeWithText(fixture.book.bills.first().time.take(5) + " | 测试午饭18，测试机时32")
            .assertIsDisplayed()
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
