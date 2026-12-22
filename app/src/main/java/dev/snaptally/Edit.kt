package dev.snaptally

import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlinx.coroutines.*

@Composable
fun Select(label: String, value: String, options: List<String>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth()
                .clip(round)
                .background(p.soft)
                .clickable { open = true }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Hint(label)
            Spacer(Modifier.width(9.dp))
            Label(value.ifBlank { "请选择" }, mod = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 370.dp)) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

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
        Sheet(if (exists) "账单详情" else if (original.batch != "") "核对导入明细" else "手动记账", close) {
            FlowRowX {
                types.forEach { k ->
                    Chip(k, row.kind == k) {
                        row = classify(b, row.copy(kind = k, link = "", cat = ""))
                    }
                }
            }
            Field(price, "流水金额（元）", number = true) { price = it }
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
                Select("分类", row.cat, opts) { row = row.copy(cat = it) }
                if (row.cat != original.cat && row.kind == "支出")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(learn, { learn = it })
                        Label(if (learn) "下次也用这个分类" else "仅改本次")
                    }
            }
            Field(row.tags, "标签（空格分隔）") { row = row.copy(tags = it) }
            if (row.kind == "支出") {
                Field(due, "其中待收或应报销（元）", number = true) { due = it }
                Hint("个人承担 ¥" + ((cents(price) ?: 0L) - (cents(due) ?: 0L)).money())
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
                                it.kind == "支出" &&
                                (it.id == row.link ||
                                    if (row.kind == "收回") t.due(it) > 0 else t.cost(it) > 0)
                        }
                        .sortedByDescending { it.date }
                var filter by remember { mutableStateOf("") }
                Field(filter, "筛选原账日期或名称") { filter = it }
                val choices =
                    links
                        .filter { (it.date + it.title).contains(filter) || it.id == row.link }
                        .take(60)
                        .associateBy {
                            it.date +
                                " " +
                                it.title +
                                " " +
                                it.amount.money() +
                                " · " +
                                it.id.take(5)
                        }
                Select(
                    "原账",
                    choices.entries.find { it.value.id == row.link }?.key.orEmpty(),
                    choices.keys.toList(),
                ) {
                    row = row.copy(link = choices.getValue(it).id)
                }
            }
            if (row.source != "") {
                val raw = org.json.JSONObject(row.source)
                Hint("咔皮原分类 " + raw.optString("E") + " / " + raw.optString("F"))
            }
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
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Chat(search: String, set: (String) -> Unit, quote: (String) -> Unit, edit: (Bill) -> Unit) {
    val b = book
    val s = store
    var menu by remember { mutableStateOf<Msg?>(null) }
    val idx = remember(b.bills) { b.bills.associateBy { it.id } }
    val list = rememberLazyListState()
    val msgs =
        b.chat.asReversed().filter { m ->
            search.isBlank() ||
                m.text.contains(search.trim()) ||
                m.ids.any { idx[it]?.title?.contains(search.trim()) == true }
        }
    LaunchedEffect(b.chat.size, b.jobs.size) { list.scrollToItem(0) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("和" + b.role + "聊天", 20, bold = true, mod = Modifier.weight(1f))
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
        if (search != "") Field(search.trimStart(), "搜索记录") { set(it.ifBlank { " " }) }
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
            items(b.jobs, key = { it.id }) { j ->
                Panel {
                    Label(j.text, lines = 4)
                    Hint(j.error.ifEmpty { "正在识别…" })
                    FlowRowX {
                        Chip("重试") { s.runTask { s.drain() } }
                        Chip("取消处理") {
                            s.edit { it.copy(jobs = it.jobs.filterNot { job -> job.id == j.id }) }
                        }
                    }
                }
            }
            items(msgs, key = { it.id }) { m ->
                if (m.text == "新话题")
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Hint("·  新话题  ·")
                    }
                else
                    Row(
                        horizontalArrangement = if (m.self) Arrangement.End else Arrangement.Start,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (!m.self) Avatar()
                        Column(
                            Modifier.widthIn(max = 285.dp)
                                .clip(round)
                                .background(if (m.self) p.tile else p.card)
                                .combinedClickable(
                                    onClick = { menu = m },
                                    onLongClick = { menu = m },
                                )
                                .padding(12.dp)
                        ) {
                            if (m.text.isNotBlank()) Label(m.text, 15)
                            m.ids.forEach { id ->
                                val row = idx[id]
                                if (row == null) Hint("明细已删除") else BillRow(row, edit = edit)
                            }
                        }
                    }
            }
        }
    }
    menu?.let { m ->
        Sheet("这条消息", { menu = null }) {
            Action("引用并继续") {
                quote((m.text + " " + m.ids.mapNotNull { idx[it]?.title }).take(600))
                menu = null
            }
            TextButton({
                s.edit { it.copy(chat = it.chat - m) }
                menu = null
            }) {
                Text("删除消息，保留账单")
            }
        }
    }
}
