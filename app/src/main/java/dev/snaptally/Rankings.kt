package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import kotlin.math.atan2

val Book.largeLimit: Long
    get() =
        largeLimits[currency]
            ?: when (currency) {
                "JPY" -> 200000L
                "EUR",
                "USD" -> 1500L
                "GBP" -> 1200L
                "SGD" -> 2000L
                else -> 10000L
            }

enum class Ranking(val title: String) {
    Large("大额支出"),
    Frequency("高频消费"),
    Amount("累计支出"),
}

data class RankGroup(val name: String, val rows: List<Bill>, val value: Long)

fun Totals.ranking(rows: List<Bill>, mode: Ranking, limit: Long): List<RankGroup> {
    return rows
        .filter { cost(it) > 0 && (mode != Ranking.Large || cost(it) >= limit) }
        .groupBy { it.group }
        .map { (group, lines) ->
            RankGroup(
                group,
                lines.sortedByDescending { it.date + it.time },
                if (mode == Ranking.Frequency) lines.size.toLong() else spent(lines),
            )
        }
        .sortedWith(compareByDescending<RankGroup> { it.value }.thenBy { it.name })
}

@Composable
fun Rankings(month: YearMonth, expense: List<Bill>, edit: (Bill) -> Unit) {
    val b = book
    val t = totals
    val s = store
    val limit = b.largeLimit
    var mode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Ranking.Large) }
    var selected by remember(mode, month, limit, b.currency) { mutableStateOf("") }
    var adjust by remember { mutableStateOf(false) }
    val groups = remember(t, expense, mode, limit) { t.ranking(expense, mode, limit) }
    val active = groups.find { it.name == selected }
    val rows =
        remember(groups, active, mode, t) {
            val lines = active?.rows ?: groups.flatMap { it.rows }
            if (mode == Ranking.Large) lines.sortedByDescending { t.cost(it) } else lines
        }
    val state = rememberLazyListState()
    val actions = LocalLines.current
    LaunchedEffect(state.isScrollInProgress, mode, selected) { actions.opened = null }
    LaunchedEffect(mode, month, limit) { state.scrollToItem(0) }
    androidx.activity.compose.BackHandler(active != null) { selected = "" }
    FlowRowX {
        Ranking.values().forEach { choice -> Chip(choice.title, mode == choice) { mode = choice } }
    }
    LazyColumn(state = state, contentPadding = PaddingValues(top = 10.dp, bottom = 20.dp)) {
        item {
            Panel {
                if (mode == Ranking.Large) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            "单笔个人支出 ≥ " + symbol(b.currency) + limit.money(),
                            14,
                            bold = true,
                            mod = Modifier.weight(1f),
                        )
                        TextButton({ adjust = true }) { Label("调整门槛", 14, p.accent, true) }
                    }
                } else
                    Label(
                        if (mode == Ranking.Frequency) "按一级分类 · 消费次数" else "按一级分类 · 个人支出",
                        16,
                        bold = true,
                    )
                if (groups.isEmpty())
                    Hint(if (mode == Ranking.Large) "本月还没有达到门槛的支出。" else "本月还没有个人支出。")
                else
                    RankChart(groups, active, mode == Ranking.Frequency) {
                        selected = if (it == selected) "" else it
                    }
            }
        }
        if (rows.isNotEmpty())
            item {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        (active?.name ?: "全部明细") + " · " + rows.size + " 笔",
                        16,
                        bold = true,
                        mod = Modifier.weight(1f),
                        lines = 1,
                    )
                    if (active != null)
                        TextButton({ selected = "" }) { Label("查看全部", 14, p.accent, true) }
                    else Label(symbol(b.currency) + t.spent(rows).money(), 15, p.accent, true)
                }
            }
        items(rows, key = { it.id }) { row ->
            LedgerLine(row, edit = edit)
            androidx.compose.material3.HorizontalDivider(
                Modifier.padding(start = 54.dp),
                color = p.edge.copy(alpha = .4f),
            )
        }
    }
    if (adjust) {
        var price by remember { mutableStateOf(limit.money(false)) }
        var error by remember { mutableStateOf(false) }
        Sheet("大额支出门槛", { adjust = false }, compact = true) {
            Field(price, "单笔个人支出（" + b.currency + "）", number = true) {
                price = it
                error = false
            }
            Hint("按扣除垫付和退款后的个人支出筛选，仅对当前币种生效。")
            if (error) Label("请输入大于零的金额", color = p.red)
            Action("应用") {
                val value = cents(price)
                if (value == null || value <= 0) error = true
                else {
                    s.edit { it.copy(largeLimits = it.largeLimits + (b.currency to value)) }
                    adjust = false
                }
            }
        }
    }
}

@Composable
private fun RankChart(
    groups: List<RankGroup>,
    selected: RankGroup?,
    frequency: Boolean,
    choose: (String) -> Unit,
) {
    val palette = p.palette
    val total = groups.sumOf { it.value }
    val current = selected?.value ?: total
    val ratio = current.toDouble() / total
    val currency = book.currency
    fun value(n: Long) = if (frequency) "$n 次" else symbol(currency) + n.money()
    val arcs = groups.map { 360f * (it.value.toDouble() / total).toFloat() }
    var expanded by remember(groups) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.weight(.43f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxSize()
                    .testTag("rankingRing")
                    .semantics { contentDescription = "一级分类占比，点击扇区筛选明细" }
                    .pointerInput(groups, selected) {
                        detectTapGestures { pos ->
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val d = pos - center
                            if (d.getDistance() < size.width * .31f) {
                                choose("")
                                return@detectTapGestures
                            }
                            if (d.getDistance() > size.width * .5f) return@detectTapGestures
                            val angle =
                                (atan2(d.y, d.x) * 180f / kotlin.math.PI.toFloat() + 450f) % 360f
                            var end = 0f
                            for ((i, sweep) in arcs.withIndex()) {
                                end += sweep
                                if (angle < end) {
                                    choose(groups[i].name)
                                    break
                                }
                            }
                        }
                    }
            ) {
                val w = size.minDimension
                var angle = -90f
                arcs.forEachIndexed { i, sweep ->
                    val active = groups[i] == selected
                    val gap = if (arcs.size == 1) 0f else minOf(2f, sweep * .14f)
                    drawArc(
                        palette[i % palette.size],
                        angle + gap / 2,
                        sweep - gap,
                        false,
                        topLeft = Offset(w * .10f, w * .10f),
                        size = Size(w * .80f, w * .80f),
                        alpha = if (selected == null || active) 1f else .36f,
                        style = Stroke(w * if (active) .195f else .145f),
                    )
                    angle += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Label(if (selected == null) "全部" else "占比", 12, p.sub)
                Label(
                    if (selected == null) groups.sumOf { it.rows.size }.toString() + " 笔"
                    else "%.1f%%".format(100 * ratio),
                    16,
                    bold = true,
                )
            }
        }
        Column(Modifier.weight(.57f)) {
            groups.take(4).forEachIndexed { i, g ->
                RankLegend(g, i, selected == g, value(g.value), choose)
            }
        }
    }
    if (groups.size > 4) {
        if (expanded)
            groups.drop(4).forEachIndexed { i, g ->
                RankLegend(g, i + 4, selected == g, value(g.value), choose)
            }
        TextButton({ expanded = !expanded }, Modifier.fillMaxWidth()) {
            Label(if (expanded) "收起分类" else "展开其余 " + (groups.size - 4) + " 类", 14, p.accent, true)
        }
    }
}

@Composable
private fun RankLegend(
    g: RankGroup,
    i: Int,
    active: Boolean,
    amount: String,
    choose: (String) -> Unit,
) {
    val palette = p.palette
    Row(
        Modifier.fillMaxWidth()
            .clip(round)
            .background(if (active) p.soft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { choose(g.name) }
            .heightIn(min = 44.dp)
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(palette[i % palette.size], CircleShape))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Label(g.name, 14, bold = true, lines = 1)
            Label(amount, 12, p.sub, lines = 1)
        }
    }
}
