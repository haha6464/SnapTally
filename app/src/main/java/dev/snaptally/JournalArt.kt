package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import java.time.LocalDate

internal val stampPaths =
    mapOf(
        "餐饮食品" to
            "M2 10H22Q21 19 12 19Q3 19 2 10ZM8 21H16M8 7Q5 5 8 3M13 7Q10 5 13 3M18 7Q15 5 18 3",
        "咖啡" to
            "M3 8H17V13Q17 19 10 19Q3 19 3 13ZM17 9Q24 8 21 13Q20 15 17 15M3 21H19M8 5L7 2M12 5L11 2",
        "奶茶" to
            "M5 7H19L17 21H7ZM4 7H20M6 7Q7 1 15 4M12 10L16 2H20M10 17H10.3M14 18H14.3M13 14H13.3",
        "交通出行" to
            "M4 6Q4 3 8 3H16Q20 3 20 6V18H4ZM4 12H20M7 15H8M16 15H17M6 18V21M18 18V21M12 4V12",
        "居住通信" to "M2 11L12 3L22 11M5 9V21H19V9M10 21V14H14V21",
        "日用购物" to "M5 8H19L21 21H3ZM9 10V6C9 1 15 1 15 6V10",
        "数字服务" to
            "M4 4H20Q22 4 22 6V16H2V6Q2 4 4 4ZM12 16V20M8 20H16M8 8L6 10L8 12M16 8L18 10L16 12",
        "游戏" to
            "M8 6H16Q20 6 21 12L22 17Q21 22 15 16H9Q3 22 2 17L3 12Q4 6 8 6ZM6 11H10M8 9V13M15 12H15.3M18 10H18.3",
        "AI 与算力" to
            "M7 7H17Q21 7 21 11V16Q21 20 17 20H7Q3 20 3 16V11Q3 7 7 7ZM12 7V3M11 3H13M8 12V14M16 12V14M10 16Q12 18 14 16",
        "休闲旅行" to "M5 7H19Q22 7 22 10V19H2V10Q2 7 5 7ZM9 7V3H15V7M7 7V19M17 7V19M6 19V21M18 19V21",
        "学习办公" to "M12 6Q7 3 2 5V19Q7 17 12 20Q17 17 22 19V5Q17 3 12 6V20",
        "医疗健康" to "M9 3H15V9H21V15H15V21H9V15H3V9H9Z",
        "人情往来" to "M2 8H22V12H2ZM4 12V21H20V12M12 8V21M12 8C2 8 6 -3 12 8C18 -3 22 8 12 8",
        "保险与费用" to "M12 2Q16 5 21 5Q21 18 12 22Q3 18 3 5Q8 5 12 2ZM8 12L11 15L16 9",
        "收入" to "M3 7H21V20H3ZM3 7L17 3V7M21 11H15V16H21M17 13.5H17.3",
        "划转" to "M3 8H21L16 3M21 16H3L8 21",
        "退款" to "M9 4L3 10L9 16M3 10H15Q21 10 21 16V19",
        "其他" to "M5 4H19V21L15 19L12 21L9 19L5 21ZM9 9H15M9 13H13",
    ) + extraStampPaths

private val stamps by lazy {
    stampPaths.mapValues { PathParser().parsePathString(it.value).toPath() }
}

fun Book.stampColor(path: String): Int {
    val group = path.substringBefore("/")
    return colors[path] ?: colors[group] ?: defaultGroups.indexOf(group).coerceAtLeast(0)
}

private val defaultGroups = baseCats.map { it.substringBefore("/") }.distinct()

// Old books may contain user-entered text. Only draw known vector assets.
fun Book.stampFor(path: String, choice: String? = null): String {
    val group = path.substringBefore("/")
    val leaf = path.substringAfter("/")
    val explicit = choice ?: icons[path]
    return listOfNotNull(
            explicit,
            leaf.takeUnless { it == "其他" },
            if (group != path) icons[group] else null,
            group,
        )
        .firstOrNull { it in stampPaths } ?: "其他"
}

@Composable
fun CategoryStamp(path: String) {
    Stamp(book.stampFor(path), book.stampColor(path))
}

@Composable
fun Stamp(name: String, index: Int) {
    val tone = p.palette[Math.floorMod(index, colors.size)]
    val ink = lerp(tone, p.ink, if (p.dark) .62f else .4f)
    val glyph = stamps.getValue(name)
    Box(
        Modifier.size(42.dp).background(tone.copy(alpha = .16f), RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(25.dp)) {
            scale(size.width / 24f, pivot = Offset.Zero) {
                drawPath(glyph, tone.copy(alpha = .23f))
                drawPath(
                    glyph,
                    ink,
                    style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
fun DayHeader(day: String, rows: List<Bill>, hidden: Boolean) {
    val date = LocalDate.parse(day)
    val today = LocalDate.now()
    val week = "周" + "一二三四五六日"[date.dayOfWeek.value - 1]
    val title =
        when (date) {
            today -> "今天"
            today.minusDays(1) -> "昨天"
            else -> week
        }
    val stamp =
        (if (date.year != today.year) date.year.toString() + "年" else "") +
            date.monthValue +
            "月" +
            date.dayOfMonth +
            "日"
    Row(
        Modifier.padding(top = 13.dp)
            .fillMaxWidth()
            .background(
                lerp(p.card, p.soft, if (p.dark) .93f else .58f),
                RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp, 16.dp).background(p.gold, pill))
        Spacer(Modifier.width(7.dp))
        Label(title, 15, p.accent, true)
        Spacer(Modifier.width(7.dp))
        Label(stamp, 12, p.sub, mod = Modifier.weight(1f))
        val entries = rows.filter { it.currency == book.currency }
        if (!hidden && entries.isNotEmpty()) {
            val income = totals.earned(entries)
            Column(horizontalAlignment = Alignment.End) {
                Label("支出 " + totals.spent(entries).money(), 13, p.sub, true)
                if (income > 0) Label("收入 " + income.money(), 12, p.green)
            }
        }
    }
}

@Composable
fun SuggestionCard(idea: CategoryIdea) {
    val row = book.bills.find { it.id == idea.bill } ?: return
    val s = store
    var preview by remember(idea) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("「" + row.title + "」有一条分类建议", 14, p.accent, mod = Modifier.weight(1f), lines = 1)
        TextButton({ preview = true }) { Text("查看建议") }
    }
    if (preview)
        Sheet("新增一个子类？", { preview = false }) {
            Label("「" + row.title + "」已记入 " + idea.fallback)
            Label(idea.target, 19, p.accent, true)
            Hint(idea.reason)
            Hint("仅移动这笔，并记住同名项目的分类。以前的账单保持不变。")
            Action("新增并移入") { s.edit { it.decide(idea, true) } }
            TextButton({ s.edit { it.decide(idea, false) } }) {
                Text("保留在 " + idea.fallback + "，不再推荐此分类")
            }
        }
}
