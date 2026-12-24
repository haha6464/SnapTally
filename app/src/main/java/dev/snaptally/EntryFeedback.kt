package dev.snaptally

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*

// Pending rows only exist in the list. They are never passed to the ledger or its totals.
sealed interface HomeLine {
    val id: String
    val date: String

    data class Waiting(val job: Job, val model: Boolean) : HomeLine {
        override val id
            get() = job.id

        override val date
            get() = job.at.take(10)
    }

    data class Saved(val bill: Bill) : HomeLine {
        override val id
            get() = bill.id

        override val date
            get() = bill.date
    }
}

fun pendingLines(local: List<Job>, queued: List<Job>, month: String): List<HomeLine.Waiting> {
    val jobs = queued.filter { it.home && it.at.startsWith(month) }
    return (jobs.map { HomeLine.Waiting(it, true) } +
            local.filter { it.at.startsWith(month) }.map { HomeLine.Waiting(it, false) })
        .distinctBy { it.id }
        .sortedByDescending { it.job.at }
}

@Composable
fun PendingEntry(line: HomeLine.Waiting, active: Boolean) {
    val j = line.job
    val s = store
    val failed = j.error.isNotBlank() && !active
    val c = p
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("pendingEntry"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(Modifier.size(42.dp).background(c.tile, round), contentAlignment = Alignment.Center) {
            Cat(36)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(
                when {
                    failed -> "待识别"
                    !line.model -> "正在记账"
                    active -> "模型思考中"
                    else -> "等待模型处理"
                },
                16,
                if (failed) c.red else c.accent,
                true,
            )
            Label(j.at.drop(11).take(5) + " | " + j.text, 12, c.sub, lines = 1)
            if (failed) {
                Label(j.error, 12, c.red, lines = 2)
                FlowRowX {
                    Chip("重试") { s.runTask { s.drain(j.id) } }
                    Chip("取消处理") {
                        s.edit { it.copy(jobs = it.jobs.filterNot { job -> job.id == j.id }) }
                    }
                }
            } else if (line.model) {
                val transition = rememberInfiniteTransition(label = "笔迹")
                val phase by
                    transition.animateFloat(
                        0f,
                        1f,
                        infiniteRepeatable(tween(1600, easing = LinearEasing)),
                        label = "思考中",
                    )
                Canvas(Modifier.fillMaxWidth().height(23.dp).testTag("thinkingStrokes")) {
                    val w = size.width
                    val h = size.height
                    val dx = w * .35f
                    val x = phase * (w + 2 * dx) - dx
                    val stroke =
                        Brush.horizontalGradient(listOf(c.soft, c.gold, c.soft), x - dx, x + dx)
                    val thick = 3.5.dp.toPx()
                    repeat(3) { i ->
                        val y = h * (i + .5f) / 3
                        val width =
                            when (i) {
                                0 -> .91f
                                1 -> .72f
                                else -> .44f
                            }
                        drawLine(
                            stroke,
                            Offset(thick / 2, y),
                            Offset(w * width, y),
                            thick,
                            StrokeCap.Round,
                        )
                    }
                }
            }
        }
    }
}

// A short lift and a warm ink wash draw attention even when local recognition finishes in one
// frame.
@Composable
fun EntryFrame(id: String, enter: Boolean, content: @Composable () -> Unit) {
    val color = p.gold
    val progress = remember(id, enter) { Animatable(if (enter) 0f else 1f) }
    LaunchedEffect(progress) {
        if (enter) progress.animateTo(1f, tween(1500, easing = LinearEasing))
    }
    Box(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                val lift = FastOutSlowInEasing.transform((progress.value * 4.8f).coerceAtMost(1f))
                translationY = (1 - lift) * 14.dp.toPx()
                alpha = .28f + .72f * lift
                scaleX = .96f + .04f * lift
                scaleY = .96f + .04f * lift
            }
            .drawBehind {
                val v = progress.value
                if (v < 1f) {
                    val fade = (1f - v) * (1f - v)
                    drawRoundRect(
                        color.copy(alpha = .40f * fade),
                        cornerRadius = CornerRadius(16.dp.toPx()),
                    )
                    val y = size.height * .75f
                    drawLine(
                        color.copy(alpha = fade),
                        Offset(1.dp.toPx(), y),
                        Offset(1.dp.toPx(), size.height - y),
                        3.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
            }
    ) {
        content()
    }
}

@Composable
fun EntryNotice(text: String, hasReply: Boolean, view: () -> Unit, undo: (() -> Unit)?) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            .fillMaxWidth()
            .clip(round)
            .background(p.tile)
            .then(
                if (hasReply) Modifier.clickable(onClickLabel = "查看聊天全文", onClick = view)
                else Modifier
            )
            .heightIn(min = 28.dp)
            .padding(horizontal = 8.dp)
            .testTag("entryNotice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Avatar(compact = true)
        Label(text.replace('\n', ' '), 12, p.ink, mod = Modifier.weight(1f), lines = 1)
        if (hasReply) Label("›", 14, p.accent)
        if (undo != null)
            Box(
                Modifier.clip(round)
                    .clickable(onClick = undo)
                    .heightIn(min = 28.dp)
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Label("撤销此笔", 12, p.accent, true)
            }
    }
}
