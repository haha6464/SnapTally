package dev.snaptally

import androidx.activity.compose.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
private fun CalendarSwipe(
    current: YearMonth,
    annual: Boolean,
    select: (YearMonth) -> Unit,
    calendar: @Composable ColumnScope.(YearMonth) -> Unit,
) {
    val threshold = with(LocalDensity.current) { 44.dp.toPx() }
    var distance by remember { mutableFloatStateOf(0f) }
    AnimatedContent(
        current,
        modifier =
            Modifier.fillMaxWidth()
                .testTag("calendarGrid")
                .clipToBounds()
                .draggable(
                    state = rememberDraggableState { distance += it },
                    orientation = Orientation.Horizontal,
                    onDragStarted = { distance = 0f },
                    onDragStopped = { speed ->
                        val applied = distance + speed * .055f
                        if (kotlin.math.abs(applied) > threshold) {
                            val dir = if (applied < 0) 1L else -1L
                            select(if (annual) current.plusYears(dir) else current.plusMonths(dir))
                        }
                        distance = 0f
                    },
                ),
        transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            slideInHorizontally(tween(220)) { it * direction } togetherWith
                slideOutHorizontally(tween(220)) { -it * direction }
        },
        label = "翻日历",
    ) { visibleMonth ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            calendar(visibleMonth)
        }
    }
}

@Composable
fun Plot(series: List<List<Long>>, captions: List<String>) {
    val c = p
    Canvas(Modifier.fillMaxWidth().height(136.dp).padding(vertical = 6.dp, horizontal = 3.dp)) {
        val max = series.flatten().maxOrNull()?.coerceAtLeast(1L) ?: 1L
        repeat(4) {
            val y = size.height * it / 3
            drawLine(c.edge, Offset(0f, y), Offset(size.width, y), 1f)
        }
        series.forEachIndexed { index, values ->
            var last: Offset? = null
            values.forEachIndexed { i, value ->
                val pt =
                    Offset(
                        size.width * i / (values.size - 1).coerceAtLeast(1),
                        size.height * (1 - value.toFloat() / max),
                    )
                last?.let { drawLine(colors[index], it, pt, 2.6.dp.toPx(), StrokeCap.Round) }
                if (values.size <= 12) drawCircle(colors[index], 3.5.dp.toPx(), pt)
                last = pt
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        captions.forEach { Hint(it) }
    }
}

@Composable
fun StatBar(label: String, value: Long, max: Long, index: Int, click: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = click).padding(vertical = 7.dp)) {
        Row {
            Label(label, mod = Modifier.weight(1f), lines = 1)
            Label("¥ " + value.money(), bold = true)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(9.dp).background(p.soft, pill)) {
            if (value > 0)
                Box(
                    Modifier.fillMaxWidth((value.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(colors[index % colors.size], pill)
                )
        }
    }
}

@Composable
fun Stats(month: YearMonth, set: (YearMonth) -> Unit, edit: (Bill) -> Unit) {
    val b = book
    val t = totals
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("") }
    var tag by rememberSaveable { mutableStateOf("") }
    var rank by rememberSaveable { mutableIntStateOf(0) }
    var period by rememberSaveable { mutableIntStateOf(1) }
    var annual by rememberSaveable { mutableStateOf(false) }
    var pick by
        remember(month) {
            mutableStateOf(if (month == YearMonth.now()) LocalDate.now() else month.atDay(1))
        }
    val groups = remember(t, month) { t.comparisonGroups(month) }
    var compare by remember(groups) { mutableStateOf(groups.take(2)) }
    val all = b.bills.filter { it.amount > 0 }
    val rows = all.filter { it.date.startsWith(month.toString()) }
    val spent = t.spent(rows)
    val income = t.earned(rows)
    val expense = rows.filter { t.cost(it) > 0 }
    val monthLabel = if (month == YearMonth.now()) "本月" else month.monthValue.toString() + " 月"
    val previous = t.spent(all.filter { it.date.startsWith(month.minusMonths(1).toString()) })
    val cats =
        expense
            .groupBy { it.group }
            .mapValues { t.spent(it.value) }
            .toList()
            .sortedByDescending { it.second }
    val list = rememberLazyListState()
    LaunchedEffect(expense, group, filter, tag) {
        if (expense.none { it.group == group }) group = ""
        if (expense.none { it.group == group && it.sub == filter }) filter = ""
        if (
            expense.none {
                (group == "" || it.group == group) &&
                    (filter == "" || it.sub == filter) &&
                    it.tags.contains(tag)
            }
        )
            tag = ""
    }
    val actions = LocalLines.current
    LaunchedEffect(tab, month, list.isScrollInProgress) { actions.opened = null }
    LaunchedEffect(tab, group, filter, month) { list.scrollToItem(0) }
    BackHandler(tab != 0) {
        when {
            tag != "" -> tag = ""
            filter != "" -> filter = ""
            group != "" -> group = ""
            else -> tab = 0
        }
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("消费统计", 21, bold = true, mod = Modifier.weight(1f))
            if (tab == 2 && annual) {
                IconButton({ set(month.minusYears(1)) }) {
                    Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowLeft, "上一年")
                }
                Label(month.year.toString() + " 年", 15, bold = true)
                IconButton({ set(month.plusYears(1)) }) {
                    Icon(androidx.compose.material.icons.Icons.Default.KeyboardArrowRight, "下一年")
                }
            } else MonthBar(month, set)
        }
        FlowRowX {
            listOf("总览", "分类", "日历", "趋势", "排行", "回顾").forEachIndexed { i, n ->
                Chip(n, i == tab) {
                    tab = i
                    group = ""
                    filter = ""
                    tag = ""
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (tab == 5) {
            Reviews(month, edit)
            return@Column
        }
        LazyColumn(
            state = list,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 18.dp),
        ) {
            if (tab == 0) {
                item { Hero(spent, income, false, monthLabel + "个人支出") }
                item {
                    Panel {
                        Hint(
                            "上月 ¥" +
                                previous.money() +
                                "    环比 " +
                                if (previous > 0)
                                    "%.1f%%".format((spent - previous) * 100.0 / previous)
                                else "暂无对比"
                        )
                        Label("支出构成", 17, bold = true)
                        if (cats.isEmpty()) Hint("有支出后，这里会显示分类占比。")
                        else {
                            Row(Modifier.fillMaxWidth().height(16.dp).clip(pill)) {
                                cats.forEachIndexed { i, v ->
                                    Box(
                                        Modifier.weight(v.second.toFloat())
                                            .fillMaxHeight()
                                            .background(colors[i % colors.size])
                                    )
                                }
                            }
                            cats.forEachIndexed { i, (name, v) ->
                                StatBar(name + "  %.1f%%".format(v * 100.0 / spent), v, spent, i) {
                                    tab = 1
                                    group = name
                                }
                            }
                        }
                    }
                }
                item {
                    Panel {
                        Label(monthLabel + "累计支出", 17, bold = true)
                        Cumulative(month, expense)
                        TextButton({ tab = 3 }) { Text("查看收支趋势 →") }
                    }
                }
                item { Action("查看 AI 回顾") { tab = 5 } }
            }
            if (tab == 1) {
                val selected =
                    expense.filter {
                        (group == "" || it.group == group) && (filter == "" || it.sub == filter)
                    }
                item {
                    Panel {
                        FlowRowX {
                            Chip("全部", group == "") {
                                group = ""
                                filter = ""
                                tag = ""
                            }
                            if (group != "")
                                Chip(group, filter == "") {
                                    filter = ""
                                    tag = ""
                                }
                            if (filter != "") Chip(filter, true) { tag = "" }
                        }
                        Label("个人支出 ¥" + t.spent(selected).money(), 19, bold = true)
                        if (expense.isEmpty()) Hint("这个月还没有个人支出")
                        if (filter.isBlank()) {
                            selected
                                .groupBy { if (group == "") it.group else it.sub }
                                .toList()
                                .sortedByDescending { t.spent(it.second) }
                                .forEachIndexed { i, (k, v) ->
                                    StatBar(k, t.spent(v), t.spent(selected), i) {
                                        if (group == "") group = k else filter = k
                                    }
                                }
                        }
                        val tags =
                            selected
                                .flatMap { it.tags.split(Regex("[ ,，]+")) }
                                .filter { it.isNotEmpty() }
                                .distinct()
                        if (tags.isNotEmpty())
                            FlowRowX {
                                tags.forEach { k ->
                                    Chip(
                                        k +
                                            " " +
                                            t.spent(selected.filter { it.tags.contains(k) })
                                                .money(),
                                        tag == k,
                                    ) {
                                        tag = if (tag == k) "" else k
                                    }
                                }
                            }
                    }
                }
                if (groups.isNotEmpty())
                    item {
                        Panel {
                            Label("近六个月 · 分类对比", 17, bold = true)
                            FlowRowX {
                                groups.forEach { g ->
                                    val idx = compare.indexOf(g)
                                    if (idx >= 0)
                                        Box(
                                            Modifier.size(9.dp).background(colors[idx], CircleShape)
                                        )
                                    Chip(g, idx >= 0) {
                                        compare =
                                            if (idx >= 0) compare - g else (compare + g).takeLast(4)
                                    }
                                }
                            }
                            val months =
                                (5 downTo 0).map { month.minusMonths(it.toLong()).toString() }
                            if (compare.isEmpty()) Hint("选择要比较的分类")
                            else
                                Plot(
                                    compare.map { k ->
                                        months.map { m ->
                                            t.spent(
                                                all.filter {
                                                    it.group == k && it.date.startsWith(m)
                                                }
                                            )
                                        }
                                    },
                                    months.map { it.takeLast(2) + "月" },
                                )
                        }
                    }
                items(selected.filter { it.tags.contains(tag) }, key = { it.id }) {
                    LedgerLine(it, edit = edit)
                }
            }
            if (tab == 2) {
                val map = all.groupBy { it.date }.mapValues { t.spent(it.value) }
                item {
                    Panel {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Chip("月历", !annual) { annual = false }
                            Chip("年度热力图", annual) { annual = true }
                            Spacer(Modifier.weight(1f))
                            TextButton({
                                val today = LocalDate.now()
                                annual = false
                                set(YearMonth.from(today))
                                pick = today
                            }) {
                                Text("回今天")
                            }
                        }
                        CalendarSwipe(month, annual, set) { displayMonth ->
                            val max =
                                map.filterKeys {
                                        it.startsWith(
                                            if (annual) displayMonth.year.toString()
                                            else displayMonth.toString()
                                        )
                                    }
                                    .values
                                    .maxOrNull()
                                    ?.coerceAtLeast(1) ?: 1L
                            if (annual) {
                                (1..12).forEach { m ->
                                    val ym = YearMonth.of(displayMonth.year, m)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier =
                                            Modifier.clickable {
                                                set(ym)
                                                annual = false
                                            },
                                    ) {
                                        Label("$m 月", 11, mod = Modifier.width(36.dp))
                                        for (i in 1..31) {
                                            val valid = i <= ym.lengthOfMonth()
                                            val value =
                                                if (valid) map[ym.atDay(i).toString()] ?: 0 else 0
                                            Box(
                                                Modifier.weight(1f)
                                                    .height(17.dp)
                                                    .padding(.6.dp)
                                                    .background(
                                                        if (valid)
                                                            p.accent.copy(
                                                                alpha = .07f + .93f * value / max
                                                            )
                                                        else Color.Transparent,
                                                        RoundedCornerShape(2.dp),
                                                    )
                                            )
                                        }
                                    }
                                }
                                Hint("横向为 1–31 日，颜色越深支出越多。点月份查看。")
                            } else {
                                val offset = displayMonth.atDay(1).dayOfWeek.value - 1
                                Row {
                                    "一二三四五六日"
                                        .forEach {
                                            Box(
                                                Modifier.weight(1f),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Hint(it.toString())
                                            }
                                        }
                                }
                                repeat((offset + displayMonth.lengthOfMonth() + 6) / 7) { i ->
                                    Row {
                                        repeat(7) { k ->
                                            val day = i * 7 + k + 1 - offset
                                            if (day !in 1..displayMonth.lengthOfMonth())
                                                Spacer(Modifier.weight(1f))
                                            else {
                                                val date = displayMonth.atDay(day)
                                                val value = map[date.toString()] ?: 0
                                                Column(
                                                    Modifier.weight(1f)
                                                        .padding(1.dp)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (pick == date) p.accent
                                                            else
                                                                p.gold.copy(
                                                                    alpha =
                                                                        .08f + .77f * value / max
                                                                )
                                                        )
                                                        .clickable { pick = date }
                                                        .padding(vertical = 6.dp),
                                                    horizontalAlignment =
                                                        Alignment.CenterHorizontally,
                                                ) {
                                                    val ink = if (pick == date) p.paper else p.ink
                                                    Label(day.toString(), 14, ink, true)
                                                    Label(
                                                        if (value == 0L) "·"
                                                        else if (value < 100L) "<1"
                                                        else (value / 100).toString(),
                                                        10,
                                                        ink,
                                                        lines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Hint(
                                    "日历按元显示 · " +
                                        pick +
                                        " 支出 ¥" +
                                        (map[pick.toString()] ?: 0L).money()
                                )
                            }
                        }
                    }
                }
                if (!annual)
                    items(rows.filter { it.date == pick.toString() }, key = { it.id }) {
                        LedgerLine(it, edit = edit)
                    }
            }
            if (tab == 3) {
                val last = if (month == YearMonth.now()) LocalDate.now() else month.atEndOfMonth()
                val periods =
                    (5 downTo 0).map { i ->
                        when (period) {
                            0 -> last.with(DayOfWeek.MONDAY).minusWeeks(i.toLong())
                            1 -> month.minusMonths(i.toLong()).atDay(1)
                            else -> month.minusYears(i.toLong()).atDay(1).withDayOfYear(1)
                        }
                    }
                val sets =
                    periods.map { day ->
                        val end =
                            when (period) {
                                0 -> day.plusWeeks(1)
                                1 -> day.plusMonths(1)
                                else -> day.plusYears(1)
                            }
                        all.filter { it.date >= day.toString() && it.date < end.toString() }
                    }
                item {
                    Panel {
                        FlowRowX {
                            listOf("周", "月", "年").forEachIndexed { i, n ->
                                Chip(n, i == period) { period = i }
                            }
                        }
                        Row {
                            Label("● 支出    ", color = colors[0])
                            Label("● 收入", color = colors[1])
                        }
                        Plot(
                            listOf(sets.map { t.spent(it) }, sets.map { t.earned(it) }),
                            periods.map {
                                when (period) {
                                    0 -> it.toString().takeLast(5)
                                    1 -> it.monthValue.toString() + "月"
                                    else -> it.year.toString()
                                }
                            },
                        )
                        sets.indices.reversed().forEach { i ->
                            Hint(
                                periods[i].toString() +
                                    "    支 " +
                                    t.spent(sets[i]).money() +
                                    "    收 " +
                                    t.earned(sets[i]).money()
                            )
                        }
                    }
                }
                item {
                    Panel {
                        Label("累计消费 · 去年同期", 17, bold = true)
                        Cumulative(month, expense)
                        Hint(
                            "去年同月 ¥" +
                                t.spent(
                                        all.filter {
                                            it.date.startsWith(month.minusYears(1).toString())
                                        }
                                    )
                                    .money()
                        )
                    }
                }
            }
            if (tab == 4) {
                item {
                    FlowRowX {
                        listOf("大额支出", "高频消费", "累计支出").forEachIndexed { i, name ->
                            Chip(name, rank == i) { rank = i }
                        }
                    }
                }
                if (rank == 0)
                    items(expense.sortedByDescending { t.cost(it) }, key = { it.id }) {
                        LedgerLine(it, edit = edit)
                    }
                else {
                    val ranks =
                        expense
                            .groupBy { it.title }
                            .toList()
                            .sortedByDescending {
                                if (rank == 1) it.second.size.toLong() else t.spent(it.second)
                            }
                    items(ranks) { (name, setRows) ->
                        Panel {
                            Label(name, 16, bold = true)
                            Hint(setRows.size.toString() + " 次 · ¥" + t.spent(setRows).money())
                            TextButton({ edit(setRows.first()) }) { Text("查看最近一笔") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Cumulative(month: YearMonth, rows: List<Bill>) {
    val t = totals
    var sum = 0L
    val days = if (month == YearMonth.now()) LocalDate.now().dayOfMonth else month.lengthOfMonth()
    Plot(
        listOf(
            (1..days).map { i ->
                sum += t.spent(rows.filter { it.date == month.atDay(i).toString() })
                sum
            }
        ),
        listOf("1 日", days.toString() + " 日 · ¥" + sum.money()),
    )
}

@Composable
fun Reviews(month: YearMonth, edit: (Bill) -> Unit) {
    val b = book
    val s = store
    var start by remember(month) { mutableStateOf(month.atDay(1).toString()) }
    var end by remember(month) { mutableStateOf(month.atEndOfMonth().toString()) }
    var waiting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Report?>(null) }
    fun generate(a: String, z: String, title: String) {
        if (waiting) return
        waiting = true
        s.runTask {
            try {
                s.report(LocalDate.parse(a), LocalDate.parse(z), title)
            } finally {
                waiting = false
            }
        }
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Panel {
                Label("AI 消费回顾", 18, bold = true)
                Hint("配置模型后自动生成周报、月报和年报。自定义日期后也可单独生成。")
                Field(start, "起始日") { start = it }
                Field(end, "结束日") { end = it }
                Action(if (waiting) "正在分析…" else "生成回顾") { generate(start, end, "自定义回顾") }
            }
        }
        items(b.reports) { r ->
            Panel {
                Label(r.title + " · " + r.from + " — " + r.to, 15, bold = true)
                if (r.stale) Label("账单已变更", color = p.red)
                Label(r.text, 15)
                FlowRowX {
                    Chip("核对账单") { selected = r }
                    Chip("重新分析") { generate(r.from, r.to, r.title) }
                }
            }
        }
    }
    selected?.let { r ->
        Sheet("相关账单", { selected = null }) {
            LazyColumn(Modifier.height(400.dp)) {
                items(b.bills.filter { it.date in r.from..r.to }) {
                    BillRow(
                        it,
                        edit = { row ->
                            selected = null
                            edit(row)
                        },
                    )
                }
            }
        }
    }
}
