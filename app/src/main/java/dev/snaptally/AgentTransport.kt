package dev.snaptally

import org.json.JSONArray
import org.json.JSONObject

private fun fields(vararg values: Pair<String, String>) =
    JSONObject().apply { for ((key, type) in values) put(key, JSONObject().put("type", type)) }

private fun arrayOfType(items: JSONObject) = JSONObject().put("type", "array").put("items", items)

private fun tool(name: String, description: String, properties: JSONObject) =
    JSONObject()
        .put("type", "function")
        .put(
            "function",
            JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", JSONObject().put("type", "object").put("properties", properties)),
        )

private fun options() =
    fields("keyword" to "string", "currency" to "string", "kind" to "string")
        .put("categories", arrayOfType(JSONObject().put("type", "string")))
        .put(
            "ranges",
            arrayOfType(
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        fields("from" to "string", "to" to "string", "label" to "string"),
                    )
                    .put("required", JSONArray(listOf("from", "to")))
            ),
        )

internal fun nativeAgentPayload(model: String, input: String): JSONObject {
    val state = JSONObject(input)
    val steps = state.remove("tool_steps") as JSONArray
    val allowRecord = state.remove("allow_record") == true
    val exhausted = state.remove("tools_exhausted") == true
    val system =
        "你是能查本地账本的记账助手。用原生函数调用查账，可以连续调用。" +
            "查完直接中文回答。若需要附明细链接或记住长期偏好，最终可返回 JSON " +
            """{"text":"中文答复","refs":["实查到的账单ID"],"remember":"明确的长期偏好","replace":"待替换的旧偏好"}。""" +
            (if (allowRecord) "只有新输入明确要新增账单，且尚未调用过查询工具，才调用 record_intent；引用、查询、计划和假设均不能入账。"
            else "") +
            (if (exhausted) "工具次数已用完，根据已有本地结果回答，注明仍无法核实之处。" else "") +
            "\n" +
            ledgerGuidance
    val specs =
        JSONArray()
            .put(tool("list_categories", "在本地查找分类完整路径；用关键词缩小范围。", fields("keyword" to "string")))
            .put(
                tool(
                    "ledger_summary",
                    "先查账，通过完整账本做指定时间段汇总、对比、分组。分类用 categories，标题和备注匹配才用 keyword。",
                    options()
                        .put(
                            "group_by",
                            JSONObject()
                                .put("type", "string")
                                .put(
                                    "enum",
                                    JSONArray(
                                        listOf(
                                            "day",
                                            "month",
                                            "quarter",
                                            "half",
                                            "year",
                                            "category",
                                            "group",
                                        )
                                    ),
                                ),
                        ),
                )
            )
            .put(
                tool(
                    "ledger_entries",
                    "查询明细并返回账单 ID。可用范围、类别、关键词，也可指定 ids。",
                    options().apply {
                        put("ids", arrayOfType(JSONObject().put("type", "string")))
                        put(
                            "order",
                            JSONObject()
                                .put("type", "string")
                                .put(
                                    "enum",
                                    JSONArray(
                                        listOf("newest", "oldest", "spend", "income", "receivable")
                                    ),
                                ),
                        )
                        put("limit", JSONObject().put("type", "integer"))
                        put("offset", JSONObject().put("type", "integer"))
                    },
                )
            )
    if (allowRecord) specs.put(tool("record_intent", "明确的新交易，交给记账模块解析。不会直接写入账单。", JSONObject()))
    val messages =
        JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", state.toString()))
    val groups = (0 until steps.length()).map(steps::getJSONObject).groupBy { it.getInt("round") }
    for ((round, group) in groups) {
        val calls = JSONArray()
        val results = JSONArray()
        group.forEachIndexed { i, step ->
            val id = step.optString("call_id").ifBlank { "call_" + round + "_" + i }
            calls.put(
                JSONObject()
                    .put("id", id)
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", step.getString("tool"))
                            .put("arguments", step.optJSONObject("args")?.toString() ?: "{}"),
                    )
            )
            results.put(
                JSONObject()
                    .put("role", "tool")
                    .put("tool_call_id", id)
                    .put("content", step.getJSONObject("result").toString())
            )
        }
        messages.put(
            JSONObject()
                .put("role", "assistant")
                .put("content", JSONObject.NULL)
                .put("tool_calls", calls)
        )
        for (i in 0 until results.length()) messages.put(results.getJSONObject(i))
    }
    return JSONObject()
        .put("model", model)
        .put("messages", messages)
        .put("tools", specs)
        .put("tool_choice", if (exhausted) "none" else "auto")
        .put("thinking", JSONObject().put("type", "disabled"))
        .put("stream", false)
        .put("temperature", 0.2)
        .put("max_tokens", 1800)
}

internal fun nativeAgentAction(message: JSONObject): JSONObject {
    val calls = message.optJSONArray("tool_calls")
    if (calls != null && calls.length() > 0) {
        val batch = JSONArray()
        for (i in 0 until calls.length()) {
            val call = calls.getJSONObject(i)
            val fn = call.getJSONObject("function")
            val name = fn.getString("name")
            if (calls.length() == 1 && name == "record_intent")
                return JSONObject().put("action", "record")
            val json = fn.optString("arguments")
            val args =
                if (json.length <= 3600) runCatching { JSONObject(json) }.getOrNull() else null
            batch.put(
                JSONObject()
                    .put("tool", name)
                    .put("call_id", call.getString("id"))
                    .put("args", args ?: JSONObject.NULL)
            )
        }
        return JSONObject().put("action", "tools").put("calls", batch)
    }
    val text = message.optString("content").trim()
    check(text.isNotBlank() && text != "null") { "模型未返回回复或工具调用，请重试" }
    val reply =
        runCatching {
                JSONObject(
                    text
                        .removePrefix("\u0060\u0060\u0060json")
                        .removeSuffix("\u0060\u0060\u0060")
                        .trim()
                )
            }
            .getOrNull()
    return (reply?.takeIf { it.has("text") } ?: JSONObject().put("text", text)).put(
        "action",
        "reply",
    )
}
