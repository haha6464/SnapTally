package dev.snaptally

import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlinx.coroutines.*

@Composable
fun BillEditor(
    original: Bill,
    close: () -> Unit,
    save: (Bill, Boolean) -> Unit,
    jump: ((Bill) -> Unit)? = null,
) {
    val b = book
    val t = totals
    key(original.id) {
        val exists = b.bills.any { it.id == original.id }
        var row by remember { mutableStateOf(original) }
        var price by remember {
            mutableStateOf(if (row.amount > 0) row.amount.money(false) else "")
        }
        var due by remember { mutableStateOf(if (row.due > 0) row.due.money(false) else "") }
        var learn by remember { mutableStateOf(true) }
        var error by remember { mutableStateOf("") }
        Sheet(
            if (exists) "账单详情" else if (original.batch != "") "核对导入明细" else "手动记账",
            close,
            compact = true,
            footer = {
                if (error != "") Label(error, color = p.red)
                Action("保存") {
                    val money = cents(price)
                    val owes = if (row.kind == "支出" && due.isNotBlank()) cents(due) else 0L
                    if (
                        money == null ||
                            money <= 0 ||
                            owes == null ||
                            owes > money ||
                            row.title.isBlank() ||
                            runCatching { LocalDate.parse(row.date) }.isFailure
                    )
                        error = "请填写名称，核对金额与日期"
                    else
                        save(
                            row.copy(
                                amount = money,
                                originalInput =
                                    if (!exists && row.batch.isEmpty()) row.title
                                    else original.originalInput,
                                due = owes,
                                flag = "",
                                cat = if (row.kind in types.take(2)) row.cat else row.kind,
                            ),
                            learn && row.cat != original.cat && row.kind == "支出",
                        )
                }
            },
        ) {
            FlowRowX {
                types.forEach { k ->
                    Chip(k, row.kind == k) {
                        row = classify(b, row.copy(kind = k, link = "", cat = ""))
                    }
                }
            }
            val unit = if (row.currency == "CNY") "元" else row.currency
            Field(price, "流水金额（$unit）", number = true) { price = it }
            row.conversion?.let { fx ->
                Label(
                    fx.source +
                        " " +
                        fx.original.money() +
                        "  ×  " +
                        fx.rate +
                        "  ≈  " +
                        row.currency +
                        " " +
                        fx.result.money(),
                    14,
                    p.accent,
                    true,
                )
                Hint(
                    "欧洲央行参考汇率 · " + fx.date + if (cents(price) != fx.result) " · 已手动调整入账金额" else ""
                )
            }
            if (row.originalInput.isNotBlank()) {
                Hint("输入原文")
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Label(row.originalInput, 15)
                }
            }
            Field(row.title, "名称") { row = row.copy(title = it) }
            Field(row.date, "日期 yyyy-MM-dd") { row = row.copy(date = it) }
            if (row.kind in types.take(2)) {
                val opts = b.active().filter { it.startsWith("收入/") == (row.kind == "收入") }
                Select("分类", row.cat, opts, categories = true) { row = row.copy(cat = it) }
                if (row.cat != original.cat && row.kind == "支出")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(learn, { learn = it })
                        Label(if (learn) "下次也用这个分类" else "仅改本次")
                    }
            }
            Field(row.tags, "标签（空格分隔）") { row = row.copy(tags = it) }
            if (row.kind == "支出") {
                Field(due, "其中待收或应报销（$unit）", number = true) { due = it }
                Hint(
                    "个人承担 " +
                        symbol(row.currency) +
                        ((cents(price) ?: 0L) - (cents(due) ?: 0L)).money()
                )
                if (exists && jump != null) {
                    if (t.due(original) > 0)
                        Chip("记录收回") {
                            jump(
                                Bill(
                                    title = "收回" + original.title,
                                    amount = t.due(original),
                                    kind = "收回",
                                    cat = "收回",
                                    link = original.id,
                                    currency = original.currency,
                                )
                            )
                        }
                    if (t.cost(original) > 0)
                        Chip("记录退款") {
                            jump(
                                Bill(
                                    title = original.title + "退款",
                                    amount = t.cost(original),
                                    kind = "退款",
                                    cat = "退款",
                                    link = original.id,
                                    currency = original.currency,
                                )
                            )
                        }
                    b.bills.filter { it.link == original.id }.forEach { BillRow(it, edit = jump) }
                }
            }
            if (row.kind in types.drop(3)) {
                val links =
                    b.bills
                        .filter {
                            it.id != row.id &&
                                it.currency == row.currency &&
                                it.kind == "支出" &&
                                (it.id == row.link ||
                                    if (row.kind == "收回") t.due(it) > 0 else t.cost(it) > 0)
                        }
                        .sortedByDescending { it.date }
                val choices = originalChoices(links)
                Select(
                    "原账",
                    choices.entries.find { it.value.id == row.link }?.key.orEmpty(),
                    choices.keys.toList(),
                    title = "选择原账",
                    searchable = true,
                    emptyText = "没有可关联的原支出",
                    detail = { choices[it]?.detailLine.orEmpty() },
                ) {
                    row = row.copy(link = choices.getValue(it).id)
                }
            }
            if (row.source != "") {
                val raw = org.json.JSONObject(row.source)
                Hint("咔皮原分类 " + raw.optString("E") + " / " + raw.optString("F"))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Chat(
    selected: Set<String>?,
    select: (Set<String>?) -> Unit,
    search: String,
    set: (String) -> Unit,
    quote: (String) -> Unit,
    edit: (Bill) -> Unit,
) {
    val b = book
    val s = store
    val activeJob by s.busy.collectAsState()
    val progress by s.toolProgress.collectAsState()
    var menu by remember { mutableStateOf<Msg?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val picking = selected != null
    val chosen = selected.orEmpty()
    fun toggle(m: Msg) {
        select(if (m.id in chosen) chosen - m.id else chosen + m.id)
    }
    BackHandler(picking) { select(null) }
    val idx = remember(b.bills) { b.bills.associateBy { it.id } }
    val list = rememberLazyListState()
    val msgs =
        b.chat.asReversed().filter { m ->
            search.isBlank() ||
                m.text.contains(search.trim()) ||
                m.ids.any {
                    idx[it]?.let { row ->
                        (row.title + row.originalInput + row.cat).contains(search.trim(), true)
                    } == true
                }
        }
    LaunchedEffect(b.chat.size, b.jobs.size) { if (!picking) list.scrollToItem(0) }
    Column {
        if (picking) {
            val matching = msgs.map { it.id }.toSet()
            val all = matching.isNotEmpty() && chosen.containsAll(matching)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ select(null) }) { Icon(Icons.Default.Close, "退出多选") }
                Label("已选 " + chosen.size + " 条", 17, bold = true, mod = Modifier.weight(1f))
                TextButton(
                    { select(if (all) chosen - matching else chosen + matching) },
                    enabled = matching.isNotEmpty(),
                ) {
                    Text(if (all) "取消全选" else if (search.isBlank()) "全选" else "全选结果")
                }
                IconButton({ confirm = true }, enabled = chosen.isNotEmpty()) {
                    Icon(
                        Icons.Default.Delete,
                        "删除所选消息",
                        tint = if (chosen.isEmpty()) p.edge else p.red,
                    )
                }
            }
        } else
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("和" + b.role + "聊天", 20, bold = true, mod = Modifier.weight(1f), lines = 1)
                if (msgs.isNotEmpty()) TextButton({ select(emptySet()) }) { Text("多选") }
                IconButton({ set(if (search.isNotEmpty()) "" else " ") }) {
                    Icon(Icons.Default.Search, "搜索对话")
                }
                TextButton({
                    set("")
                    s.edit {
                        val topic = uid()
                        it.copy(topic = topic, chat = it.chat + Msg("新话题", topic = topic))
                    }
                }) {
                    Text("新话题")
                }
            }
        if (search != "" && !picking) Field(search.trimStart(), "搜索记录") { set(it.ifBlank { " " }) }
        if (msgs.isEmpty() && b.jobs.isEmpty())
            Panel {
                Avatar()
                Label(
                    if (search.isBlank()) "我是" + b.role + "，今天想记点什么？" else "没有匹配的对话",
                    17,
                    bold = true,
                )
                Hint("可以试试「这个月花了多少？」或「上月最贵的三笔餐饮？」")
            }
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(13.dp, Alignment.Bottom),
        ) {
            if (!picking)
                items(b.jobs, key = { it.id }) { j ->
                    Panel {
                        Label(j.text, lines = 4)
                        Hint(
                            if (j.id == activeJob) progress.ifEmpty { "米粒在想…" }
                            else j.error.ifEmpty { "等待处理…" }
                        )
                        FlowRowX {
                            Chip("重试") { s.runTask { s.drain(j.id) } }
                            Chip("取消处理") {
                                s.edit {
                                    it.copy(jobs = it.jobs.filterNot { job -> job.id == j.id })
                                }
                            }
                        }
                    }
                }
            items(msgs, key = { it.id }) { m ->
                val picked = m.id in chosen
                Row(
                    Modifier.fillMaxWidth()
                        .clip(round)
                        .then(
                            if (picking)
                                Modifier.toggleable(value = picked, role = Role.Checkbox) {
                                    toggle(m)
                                }
                            else Modifier
                        )
                        .background(if (picked) p.soft else Color.Transparent),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (picking)
                        Checkbox(
                            picked,
                            onCheckedChange = null,
                            modifier = Modifier.padding(horizontal = 8.dp),
                            colors =
                                CheckboxDefaults.colors(
                                    checkedColor = p.accent,
                                    checkmarkColor = p.paper,
                                    uncheckedColor = p.sub,
                                ),
                        )
                    if (m.text == "新话题" && !m.self)
                        Box(
                            Modifier.weight(1f)
                                .then(
                                    if (picking) Modifier
                                    else
                                        Modifier.combinedClickable(
                                            onClick = { menu = m },
                                            onLongClick = { toggle(m) },
                                        )
                                )
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Hint("·  新话题  ·")
                        }
                    else
                        Row(
                            horizontalArrangement =
                                if (m.self) Arrangement.End else Arrangement.Start,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (!m.self) Avatar()
                            Column(
                                Modifier.widthIn(max = 285.dp)
                                    .clip(round)
                                    .background(if (m.self) p.tile else p.card)
                                    .then(
                                        if (picking) Modifier
                                        else
                                            Modifier.combinedClickable(
                                                onClick = { menu = m },
                                                onLongClick = { toggle(m) },
                                            )
                                    )
                                    .padding(12.dp)
                            ) {
                                if (m.text.isNotBlank()) {
                                    if (m.self) Label(m.text, 15)
                                    else
                                        Text(
                                            styledReview(m.text, p, emphasizeLead = false),
                                            color = p.ink,
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp,
                                        )
                                }
                                m.ids.forEach { id ->
                                    val row = idx[id]
                                    if (row == null) Hint("明细已删除")
                                    else
                                        BillRow(
                                            row,
                                            onLongClick = { toggle(m) },
                                            edit = if (picking) null else edit,
                                        )
                                }
                            }
                        }
                }
            }
        }
    }
    if (confirm && picking) {
        Sheet("删除选中的 " + chosen.size + " 条消息？", { confirm = false }, compact = true) {
            Hint("仅删除聊天记录，关联账单和已保存的记忆都会保留。此操作无法撤销。")
            Button(
                onClick = {
                    val ids = chosen.toSet()
                    s.edit { it.removeMessages(ids) }
                    confirm = false
                    select(null)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.red, contentColor = p.paper),
            ) {
                Text("确认删除")
            }
            TextButton({ confirm = false }, Modifier.fillMaxWidth()) { Text("取消") }
        }
    }
    menu?.let { m ->
        Sheet("这条消息", { menu = null }) {
            Action("引用并继续") {
                quote((m.text + " " + m.ids.mapNotNull { idx[it]?.title }).take(600))
                menu = null
            }
            TextButton({
                toggle(m)
                menu = null
            }) {
                Text("多选")
            }
            TextButton({
                s.edit { it.removeMessages(setOf(m.id)) }
                menu = null
            }) {
                Text("删除消息，保留账单")
            }
        }
    }
}
