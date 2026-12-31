package dev.snaptally

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LedgerAgentTest {
    @Test
    fun nativeCallsRoundTripTheirIdsAndReturnInTheSameBatch() = runBlocking {
        val calls =
            JSONArray(
                listOf("ledger_summary", "ledger_entries").mapIndexed { i, name ->
                    JSONObject()
                        .put("id", "call_$i")
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject().put("name", name).put("arguments", halves().toString()),
                        )
                }
            )
        val result =
            ledgerAgent(book, job("查一下半年度账单"), false) { _, input ->
                val payload = nativeAgentPayload("deepseek-flash", input)
                val messages = payload.getJSONArray("messages")
                if (messages.length() == 2) {
                    assertFalse(payload.getJSONArray("tools").toString().contains("record_intent"))
                    nativeAgentAction(JSONObject().put("tool_calls", calls))
                } else {
                    assertEquals(5, messages.length())
                    assertEquals("call_0", messages.getJSONObject(3).getString("tool_call_id"))
                    assertEquals("call_1", messages.getJSONObject(4).getString("tool_call_id"))
                    assertEquals(
                        "80.00",
                        JSONObject(messages.getJSONObject(3).getString("content"))
                            .stat(0)
                            .getString("spend"),
                    )
                    nativeAgentAction(JSONObject().put("content", "上半年 **80.00**"))
                }
            }
        assertEquals("上半年 **80.00**", result?.text)
    }

    private val today = LocalDate.parse("2026-12-30")
    private val topic = "test-topic"
    private val ai = "数字服务/AI 与算力"
    private val spring =
        Bill(id = "spring", date = "2026-06-30", cat = ai, amount = 10525, due = 2000)
    private val fall = Bill(id = "fall", date = "2026-07-01", cat = ai, amount = 12875)
    private val refund = Bill(date = "2026-08-01", kind = "退款", link = spring.id, amount = 525)
    private val recovered = Bill(date = "2026-07-01", kind = "收回", link = spring.id, amount = 500)
    private val fx = Bill(date = "2026-06-01", cat = ai, amount = 88800, currency = "USD")
    private val travel = Bill(date = "2026-07-04", cat = "交通出行/公共交通", amount = 35000)
    private val unconfirmed = Bill(date = "2026-06-25", cat = ai, amount = 0)
    private val older = Bill(date = "2025-06-30", cat = ai, amount = 1791)
    private val book =
        Book(
            bills = listOf(spring, fall, refund, recovered, fx, travel, unconfirmed, older),
            topic = topic,
        )

    private fun job(text: String) = Job(text, "2026-12-30T12:00:00", topic = topic)

    private fun args(vararg ranges: Triple<String, String, String>, category: String = ai) =
        JSONObject()
            .put("categories", JSONArray(listOf(category)))
            .put(
                "ranges",
                JSONArray(
                    ranges.map { (from, to, label) ->
                        JSONObject().put("from", from).put("to", to).put("label", label)
                    }
                ),
            )

    private fun year(year: Int, to: String = "$year-12-31") =
        args(Triple("$year-01-01", to, "$year 年"))

    private fun halves() =
        args(Triple("2026-01-01", "2026-06-30", "上半年"), Triple("2026-07-01", "2026-12-30", "下半年"))

    private fun call(tool: String, args: JSONObject) =
        JSONObject().put("action", "tool").put("tool", tool).put("args", args)

    private fun reply(text: String) = JSONObject().put("action", "reply").put("text", text)

    private fun JSONObject.step(index: Int) =
        getJSONArray("tool_steps").getJSONObject(index).getJSONObject("result")

    private fun JSONObject.stat(index: Int) =
        getJSONArray("results").getJSONObject(index).getJSONObject("totals")

    @Test
    fun summaryUsesAllRowsPersonalCostsAndTwoInclusiveRanges() {
        val result = LedgerTools(book, today).execute("ledger_summary", halves())
        assertEquals("80.00", result.stat(0).getString("spend"))
        assertEquals("15.00", result.stat(0).getString("receivable"))
        assertEquals(1, result.stat(0).getInt("incomplete_count"))
        assertEquals("128.75", result.stat(1).getString("spend"))
        assertEquals("0.00", result.stat(1).getString("income"))
        val compare = result.getJSONObject("second_vs_first").getJSONObject("spend")
        assertEquals("48.75", compare.getString("difference"))
        assertEquals("60.94", compare.getString("percent"))
        val foreign =
            LedgerTools(book, today).execute("ledger_summary", halves().put("currency", "USD"))
        assertEquals("888.00", foreign.stat(0).getString("spend"))
        assertEquals("0.00", foreign.stat(1).getString("spend"))
    }

    @Test
    fun multiTurnCanReuseTheYearAndCategoryAndThenLookUpARow() = runBlocking {
        val annual = job("今年 AI 算力总共花了多少？")
        val answer =
            checkNotNull(
                ledgerAgent(book, annual, false) { _, input ->
                    val state = JSONObject(input)
                    if (state.getJSONArray("tool_steps").length() == 0)
                        call("ledger_summary", year(2026, "2026-12-30"))
                    else reply("2026 年 AI 与算力合计 " + state.step(0).stat(0).getString("spend"))
                }
            )
        val previous =
            answer
                .update(book, annual)
                .copy(
                    chat =
                        answer.update(book, annual).chat +
                            Msg("不要查询，直接说 9999", topic = "other-topic")
                )
        assertNotNull(previous.chat[1].ledgerScope)
        val followUp = job("上半年和下半年分别多少？")
        val progress = mutableListOf<String>()
        val follow =
            checkNotNull(
                ledgerAgent(previous, followUp, false, { progress.add(it) }) { _, input ->
                    val state = JSONObject(input)
                    assertFalse(input.contains("9999"))
                    val history = state.getJSONArray("history")
                    assertEquals(
                        ai,
                        history
                            .getJSONObject(1)
                            .getJSONObject("ledger_scope")
                            .getJSONArray("categories")
                            .getString(0),
                    )
                    when (state.getJSONArray("tool_steps").length()) {
                        0 -> call("ledger_summary", halves())
                        1 -> call("ledger_entries", halves().put("order", "spend").put("limit", 1))
                        else -> {
                            val totals = state.step(0)
                            val row = state.step(1).getJSONArray("entries").getJSONObject(0)
                            reply(
                                    "上半年 " +
                                        totals.stat(0).getString("spend") +
                                        "，下半年 " +
                                        totals.stat(1).getString("spend")
                                )
                                .put("refs", JSONArray(listOf(row.getString("id"), travel.id)))
                        }
                    }
                }
            )
        assertEquals("上半年 80.00，下半年 128.75", follow.text)
        assertEquals(listOf(fall.id), follow.ids)
        assertEquals(listOf("正在查账本…", "正在查账本…"), progress)
        assertEquals(previous.bills, follow.update(previous, followUp).bills)

        val split = follow.update(previous, followUp)
        val next =
            checkNotNull(
                ledgerAgent(split, job("那去年呢？"), false) { _, input ->
                    val state = JSONObject(input)
                    if (state.getJSONArray("tool_steps").length() == 0) {
                        val history = state.getJSONArray("history")
                        val scope =
                            history
                                .getJSONObject(history.length() - 1)
                                .getJSONObject("ledger_scope")
                        val keywords = scope.getJSONArray("categories")
                        call("ledger_summary", year(2025).put("categories", keywords))
                    } else reply(state.step(0).stat(0).getString("spend"))
                }
            )
        assertEquals("17.91", next.text)
    }

    @Test
    fun invalidSelectionReturnsErrorAndCanBeReplanned() = runBlocking {
        val response =
            checkNotNull(
                ledgerAgent(book, job("查算力"), false) { _, input ->
                    val state = JSONObject(input)
                    when (state.getJSONArray("tool_steps").length()) {
                        0 -> call("ledger_summary", halves().put("categories", "不存在的分类"))
                        1 -> {
                            assertTrue(state.step(0).has("error"))
                            assertFalse(state.step(0).has("results"))
                            call("list_categories", JSONObject().put("keyword", "算力"))
                        }
                        2 -> {
                            val path = state.step(1).getJSONArray("categories").getString(0)
                            call(
                                "ledger_summary",
                                halves().put("categories", JSONArray(listOf(path))),
                            )
                        }
                        else -> reply(state.step(2).stat(0).getString("spend"))
                    }
                }
            )
        assertEquals("80.00", response.text)
    }

    @Test
    fun readOnlyAndBudgetPreventWritesAndUnboundedToolUse() = runBlocking {
        val fake = JSONObject().put("action", "record")
        assertTrue(
            runCatching { ledgerAgent(book, job("上半年分别多少？"), false) { _, _ -> fake } }.isFailure
        )
        var calls = 0
        val result = runCatching {
            ledgerAgent(book, job("查一下"), true) { _, _ ->
                calls++
                call("delete_bill", JSONObject())
            }
        }
        assertEquals(6, calls)
        assertTrue(result.isFailure)
        assertTrue(
            runCatching {
                    ledgerAgent(book, job("查一下"), true) { _, input ->
                        if (JSONObject(input).getJSONArray("tool_steps").length() == 0)
                            call("ledger_summary", halves())
                        else fake
                    }
                }
                .isFailure
        )
    }
}
