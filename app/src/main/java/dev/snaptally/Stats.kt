package dev.snaptally

import androidx.activity.compose.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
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
import kotlinx.coroutines.flow.collectLatest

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
    val colors = c.palette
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
            Label(symbol(book.currency) + " " + value.money(), bold = true)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(9.dp).background(p.soft, pill)) {
            if (value > 0)
                Box(
                    Modifier.fillMaxWidth((value.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(p.palette[index % colors.size], pill)
                )
        }
    }
}

@Composable
private fun CompositionSwitch(income: Boolean, set: (Boolean) -> Unit) {
    val offset by
        androidx.compose.animation.core.animateDpAsState(if (income) 58.dp else 0.dp, label = "收支")
    Box(Modifier.clip(pill).background(p.soft).padding(3.dp)) {
        Box(Modifier.offset(x = offset).size(58.dp, 40.dp).background(p.accent, pill))
        Row {
            listOf("支出", "收入").forEachIndexed { i, title ->
                val selected = income == (i == 1)
                Box(
                    Modifier.size(58.dp, 40.dp)
                        .then(
                            Modifier.selectable(
                                selected = selected,
                                role = androidx.compose.ui.semantics.Role.Tab,
                            ) {
                                set(i == 1)
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Label(title, 14, if (selected) p.paper else p.ink, true)
                }
            }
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
    var rank by rememberSaveable { mutableIntStateOf(0) }
    var period by rememberSaveable { mutableIntStateOf(1) }
    var annual by rememberSaveable { mutableStateOf(false) }
    var pick by
        remember(month) {
            mutableStateOf(if (month == YearMonth.now()) LocalDate.now() else month.atDay(1))
        }
    val colors = p.palette
    var showIncome by rememberSaveable { mutableStateOf(false) }
    var source by remember(month, b.currency, showIncome) { mutableStateOf("") }
    val groups = remember(t, month, b.currency) { Totals(b.currentBills).comparisonGroups(month) }
    var showComparison by rememberSaveable { mutableStateOf(false) }
    var compare by remember(groups) { mutableStateOf(groups.take(2)) }
    val all = b.currentBills.filter { it.amount > 0 }
    val rows = all.filter { it.date.startsWith(month.toString()) }
    val spent = t.spent(rows)
    val income = t.earned(rows)
    val expense = rows.filter { t.cost(it) > 0 }
    val monthLabel = if (month == YearMonth.now()) "本月" else month.monthValue.toString() + " 月"
    val previous = t.spent(all.filter { it.date.startsWith(month.minusMonths(1).toString()) })
    val lastIncome = t.earned(all.filter { it.date.startsWith(month.minusMonths(1).toString()) })
    val prior = if (showIncome) lastIncome else previous
    val cats =
        expense
            .groupBy { it.group }
            .mapValues { t.spent(it.value) }
            .toList()
            .sortedByDescending { it.second }
    val deposits = rows.filter { t.income(it) > 0 }.groupBy { it.sub }
    val composition =
        if (showIncome)
            deposits.mapValues { t.earned(it.value) }.toList().sortedByDescending { it.second }
        else cats
    val total = if (showIncome) income else spent
    val list = rememberLazyListState()
    LaunchedEffect(expense, group, filter) {
        if (expense.none { it.group == group }) group = ""
        if (expense.none { it.group == group && it.sub == filter }) filter = ""
    }
    val actions = LocalLines.current
    LaunchedEffect(tab, month, list.isScrollInProgress) { actions.opened = null }
    LaunchedEffect(tab, group, filter, month) { list.scrollToItem(0) }
    BackHandler(tab != 0) {
        when {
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
                            "上月" +
                                (if (showIncome) "收入 " else "支出 ") +
                                symbol(b.currency) +
                                prior.money() +
                                "    环比 " +
                                if (prior > 0) "%.1f%%".format((total - prior) * 100.0 / prior)
                                else "暂无对比"
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label(
                                if (showIncome) "收入构成" else "支出构成",
                                17,
                                bold = true,
                                mod = Modifier.weight(1f),
                            )
                            CompositionSwitch(showIncome) { showIncome = it }
                        }
                        if (composition.isEmpty())
                            Hint(if (showIncome) "有收入后，这里会显示各项来源占比。" else "有支出后，这里会显示分类占比。")
                        else {
                            if (composition.size > 1)
                                Row(Modifier.fillMaxWidth().height(16.dp).clip(pill)) {
                                    composition.forEachIndexed { i, v ->
                                        Box(
                                            Modifier.weight(v.second.toFloat())
                                                .fillMaxHeight()
                                                .background(colors[i % colors.size])
                                        )
                                    }
                                }
                            composition.forEachIndexed { i, (name, v) ->
                                StatBar(name + "  %.1f%%".format(v * 100.0 / total), v, total, i) {
                                    if (showIncome) source = if (source == name) "" else name
                                    else {
                                        tab = 1
                                        filter = ""
                                        group = name
                                    }
                                }
                                if (showIncome && source == name)
                                    deposits[name]?.forEach { BillRow(it, edit = edit) }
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
                        if (group.isNotBlank())
                            FlowRowX {
                                Chip("全部") {
                                    group = ""
                                    filter = ""
                                }
                                Chip(group, filter.isBlank()) { filter = "" }
                                if (filter.isNotBlank()) Chip("$filter ×", true) { filter = "" }
                            }
                        Label(
                            "个人支出 " + symbol(b.currency) + t.spent(selected).money(),
                            19,
                            bold = true,
                        )
                        if (expense.isEmpty()) Hint("这个月还没有个人支出")
                        if (selected.isNotEmpty() && filter.isBlank()) {
                            Hint(if (group.isEmpty()) "点一级分类查看子类和对应明细" else "点子类进一步筛选明细")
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
                    }
                }
                if (groups.isNotEmpty())
                    item {
                        TextButton({ showComparison = !showComparison }) {
                            Text(if (showComparison) "收起分类对比 ↑" else "对比近六个月分类支出 ↓")
                        }
                    }
                if (groups.isNotEmpty() && showComparison)
                    item {
                        Panel {
                            Label("近六个月 · 分类对比", 17, bold = true)
                            Hint("最多选择四个分类对比趋势，明细仍按上方图表筛选。")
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
                if (selected.isNotEmpty())
                    item { Label("支出明细 · " + selected.size + " 笔", 16, bold = true) }
                items(selected, key = { it.id }) { LedgerLine(it, edit = edit) }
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
                                Hint("横向为 1–31 日，颜色越明显支出越多。点月份查看。")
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
                                                                        .08f +
                                                                            (if (p.dark) .30f
                                                                            else .77f) * value / max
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
                                    (if (b.currency == "CNY") "日历按元显示 · "
                                    else "日历按 " + b.currency + " 显示 · ") +
                                        pick +
                                        " 支出 " +
                                        symbol(b.currency) +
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
                            "去年同月 " +
                                symbol(b.currency) +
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
                            Hint(
                                setRows.size.toString() +
                                    " 次 · " +
                                    symbol(b.currency) +
                                    t.spent(setRows).money()
                            )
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
        listOf("1 日", days.toString() + " 日 · " + symbol(book.currency) + sum.money()),
    )
}

@Composable
fun Reviews(month: YearMonth, edit: (Bill) -> Unit) {
    val b = book
    val s = store
    var start by remember(month) { mutableStateOf(month.atDay(1).toString()) }
    var end by remember(month) { mutableStateOf(month.atEndOfMonth().toString()) }
    var preset by remember(month) { mutableStateOf("") }
    var custom by remember(month) { mutableStateOf(false) }
    val state = rememberLazyListState()
    val reviews = b.reports.filter { it.currency == b.currency }
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Report?>(null) }
    fun generate(a: String, z: String, title: String) {
        if (waiting) return
        waiting = true
        s.runTask {
            try {
                val from =
                    runCatching { LocalDate.parse(a) }.getOrNull() ?: error("请按 yyyy-MM-dd 填写起始日")
                val to =
                    runCatching { LocalDate.parse(z) }.getOrNull() ?: error("请按 yyyy-MM-dd 填写结束日")
                require(!to.isBefore(from)) { "结束日不能早于起始日" }
                s.report(from, to, title)
                scope.launch { state.animateScrollToItem(1) }
            } finally {
                waiting = false
            }
        }
    }
    LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Panel {
                Label("AI 消费回顾", 18, bold = true)
                Hint("按 " + b.currency + " 统计，配置模型后自动生成周报、月报和年报。")
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ranges(LocalDate.now()).keys.forEach { name ->
                        val active = preset == name
                        Box(
                            Modifier.weight(1f)
                                .clip(pill)
                                .background(if (active) p.accent else p.soft)
                                .clickable {
                                    val now = LocalDate.now()
                                    start = ranges(now).getValue(name).toString()
                                    end = now.toString()
                                    preset = name
                                    custom = false
                                }
                                .heightIn(min = 44.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Label(name, 14, if (active) p.paper else p.ink, true)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { custom = !custom }.heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        if (start == end) start else start + " — " + end,
                        14,
                        mod = Modifier.weight(1f),
                    )
                    Label(if (custom) "收起" else "自定义", 14, p.accent, true)
                }
                if (custom) {
                    Field(start, "起始日") {
                        start = it
                        preset = ""
                    }
                    Field(end, "结束日") {
                        end = it
                        preset = ""
                    }
                }
                Action(if (waiting) "正在分析…" else "生成回顾") {
                    generate(start, end, if (preset == "") "自定义回顾" else preset + "回顾")
                }
            }
        }
        itemsIndexed(reviews) { index, r ->
            if (!r.read) {
                LaunchedEffect(r.id, index, state) {
                    snapshotFlow {
                            val info = state.layoutInfo
                            info.visibleItemsInfo.any {
                                it.index == index + 1 &&
                                    minOf(it.offset + it.size, info.viewportEndOffset) -
                                        maxOf(it.offset, info.viewportStartOffset) >=
                                        minOf(
                                            it.size,
                                            (info.viewportEndOffset - info.viewportStartOffset) / 3,
                                        )
                            }
                        }
                        .collectLatest { visible ->
                            if (visible) {
                                delay(800)
                                s.change { it.markReports(setOf(r.id), true) }
                            }
                        }
                }
            }
            ReviewCard(r) {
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
                items(b.currentBills.filter { it.date in r.from..r.to }) {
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
