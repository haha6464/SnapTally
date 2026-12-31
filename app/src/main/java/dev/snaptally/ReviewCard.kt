package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import java.time.*

fun ranges(today: LocalDate): Map<String, LocalDate> =
    linkedMapOf(
        "当日" to today,
        "本周" to today.with(DayOfWeek.MONDAY),
        "本月" to today.withDayOfMonth(1),
        "本季" to today.withDayOfMonth(1).withMonth((today.monthValue - 1) / 3 * 3 + 1),
        "本年" to today.withDayOfYear(1),
    )

// Earlier versions only retained the coverage dates. Automatic catch-up uses one batch time.
fun List<Report>.recentFirst() =
    sortedWith(
        compareByDescending<Report> { it.generatedAt }
            .thenByDescending { it.to }
            .thenByDescending { it.from }
    )

fun Book.unseenReports() =
    reports.filter { !it.read && !it.notified && !it.stale && it.id.isNotBlank() }

fun Book.markReports(ids: Set<String>, opened: Boolean): Book {
    if (ids.isEmpty()) return this
    return copy(
        reports =
            reports.map {
                if (it.id in ids) it.copy(notified = true, read = it.read || opened) else it
            }
    )
}

@Composable
fun ReviewReminder(entry: Int) {
    val s = store
    val b = book
    var pending by remember { mutableStateOf(emptySet<String>()) }
    var opened by remember { mutableStateOf("") }
    LaunchedEffect(entry) {
        val ids = s.book.unseenReports().map { it.id }.toSet()
        if (ids.isNotEmpty()) {
            pending = ids
            s.change { it.markReports(ids, false) }
        }
    }
    val incoming = b.reports.filter { it.id in pending && !it.stale && !it.read }.recentFirst()
    if (incoming.isNotEmpty() && opened.isEmpty()) {
        Sheet("新的回顾已写好", { pending = emptySet() }, compact = true) {
            incoming.forEach { r ->
                ReviewPreview(r) {
                    opened = r.id
                    s.edit { it.markReports(setOf(r.id), true) }
                }
            }
            TextButton({ pending = emptySet() }) { Text("稍后在统计中查看") }
        }
    }
    b.reports
        .firstOrNull { opened.isNotEmpty() && it.id == opened }
        ?.let { r ->
            Sheet(
                "阅读回顾",
                {
                    opened = ""
                    pending = emptySet()
                },
                compact = true,
            ) {
                ReviewCard(r)
            }
        }
}

@Composable
private fun ReviewSketch() {
    val skin = p
    Canvas(Modifier.size(62.dp, 48.dp).rotate(-7f)) {
        scale(size.width / 62f, size.height / 48f, pivot = Offset.Zero) {
            val line = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val page =
                Path().apply {
                    moveTo(7f, 10f)
                    quadraticBezierTo(23f, 7f, 36f, 13f)
                    lineTo(46f, 40f)
                    quadraticBezierTo(28f, 35f, 13f, 39f)
                    close()
                }
            drawPath(page, skin.soft)
            drawPath(page, skin.accent, style = line)
            for (i in 0..2) {
                val y = 18f + i * 6f
                drawLine(
                    skin.sub,
                    Offset(15f + i * 1.4f, y),
                    Offset(30f + i * 2f, y + 1),
                    1.4f,
                    StrokeCap.Round,
                )
            }
            val pen =
                Path().apply {
                    moveTo(27f, 31f)
                    lineTo(29f, 23f)
                    lineTo(48f, 4f)
                    lineTo(54f, 10f)
                    lineTo(35f, 29f)
                    close()
                }
            drawPath(pen, skin.gold)
            drawPath(pen, skin.ink, style = line)
            drawLine(skin.ink, Offset(29f, 23f), Offset(35f, 29f), 1.5f)
            drawLine(skin.green, Offset(52f, 21f), Offset(56f, 29f), 2f, StrokeCap.Round)
            drawLine(skin.green, Offset(50f, 27f), Offset(58f, 23f), 2f, StrokeCap.Round)
        }
    }
}

private val markers =
    Regex("""\*\*|(?:[+−-]?\s?(?:¥|￥|HK\$|US\$|€|£|\$)?\d[\d,]*(?:\.\d+)?(?:%|％|元|笔|倍|万|天)?)""")

fun styledReview(raw: String, skin: Skin, emphasizeLead: Boolean = true): AnnotatedString =
    buildAnnotatedString {
        val body = raw.trim().replace(Regex("""(?m)^#{1,6}\s*"""), "")
        var bold = false
        var at = 0
        for (m in markers.findAll(body)) {
            append(body.substring(at, m.range.first))
            if (m.value == "**") {
                if (bold) pop()
                else pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = skin.green))
                bold = !bold
            } else
                withStyle(SpanStyle(color = skin.accent, fontWeight = FontWeight.Bold)) {
                    append(m.value)
                }
            at = m.range.last + 1
        }
        append(body.substring(at))
        val lead = body.replace("**", "").indexOfFirst { it in "。！\n" }
        if (emphasizeLead && lead in 0..120)
            addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp), 0, lead + 1)
    }

@Composable
fun ReviewPreview(r: Report, open: () -> Unit) {
    val skin = p
    Panel(Modifier.clip(round).clickable(onClickLabel = "阅读回顾", onClick = open)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!r.read && !r.stale)
                        Box(Modifier.padding(end = 6.dp).size(7.dp).background(skin.gold, pill))
                    Label(r.title + " · " + r.currency, 17, skin.accent, true, lines = 1)
                    if (r.stale) Label("  待更新", 12, skin.red, lines = 1)
                }
                Label(
                    if (r.from == r.to) r.from else r.from + " — " + r.to,
                    12,
                    skin.sub,
                    lines = 1,
                )
            }
            ReviewSketch()
        }
        Text(
            remember(r.text) {
                r.text
                    .replace("**", "")
                    .replace(Regex("""(?m)^#{1,6}\s*"""), "")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
            },
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = skin.ink,
            minLines = 2,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ReviewCard(r: Report) {
    val skin = p
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label(r.title + " · " + r.currency, 18, skin.accent, true)
                Hint(if (r.from == r.to) r.from else r.from + " — " + r.to)
            }
            ReviewSketch()
        }
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawLine(
                skin.edge,
                Offset(0f, center.y),
                Offset(size.width, center.y),
                1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
        }
        if (r.stale) Label("账单已变更，建议重新分析", color = skin.red)
        Text(
            remember(r.text, skin) { styledReview(r.text, skin) },
            fontSize = 15.sp,
            lineHeight = 26.sp,
            color = skin.ink,
        )
    }
}
