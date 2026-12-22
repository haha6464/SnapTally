package dev.snaptally

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
fun VisibilityButton(hidden: Boolean, toggle: () -> Unit) {
    val ink = p.accent
    IconButton(
        onClick = toggle,
        modifier =
            Modifier.size(44.dp).semantics { contentDescription = if (hidden) "显示金额" else "隐藏金额" },
    ) {
        Canvas(Modifier.size(22.dp)) {
            scale(size.width / 24f, pivot = Offset.Zero) {
                val stroke = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val shape =
                    Path().apply {
                        moveTo(2f, 12f)
                        cubicTo(7f, 3f, 17f, 3f, 22f, 12f)
                        cubicTo(17f, 21f, 7f, 21f, 2f, 12f)
                        close()
                    }
                drawPath(shape, ink, style = stroke)
                drawCircle(ink, 3.1f, Offset(12f, 12f), style = stroke)
                if (hidden) drawLine(ink, Offset(3f, 3f), Offset(21f, 21f), 2f, StrokeCap.Round)
            }
        }
    }
}

private val glyphs =
    listOf(
            // Bound notebook
            "M6 4H19Q21 4 21 6V19Q21 21 19 21H6Q4 21 4 19V6Q4 4 6 4ZM8 2V6M16 2V6M8 11H17M8 15H13",
            // Cat face
            "M3 11L3 4Q3 2 5 3L9 6Q12 5 15 6L19 3Q21 2 21 4L21 11C24 19 17 21 12 21C7 21 0 19 3 11Z M7 12V13M17 12V13M10 16Q11 17.5 12 16Q13 17.5 14 16",
            // Rounded columns on a hand-drawn baseline
            "M2 21H22M4 17V12Q4 10 6 10Q8 10 8 12V17ZM10 17V5Q10 3 12 3Q14 3 14 5V17ZM16 17V9Q16 7 18 7Q20 7 20 9V17Z",
            "M3 7H6M12 7H21M3 17H12M18 17H21M6 7A3 3 0 1 0 12 7A3 3 0 1 0 6 7ZM12 17A3 3 0 1 0 18 17A3 3 0 1 0 12 17Z",
        )
        .map { PathParser().parsePathString(it).toPath() }

@Composable
fun JournalIcon(index: Int, color: Color, selected: Boolean) {
    val fill = p.gold
    Canvas(Modifier.size(24.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            if (selected) drawPath(glyphs[index], fill.copy(alpha = .46f))
            drawPath(
                glyphs[index],
                color,
                style =
                    Stroke(
                        if (selected) 1.95f else 1.65f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
            )
        }
    }
}

class LineActions(val delete: (Bill) -> Unit) {
    var opened by mutableStateOf<String?>(null)
}

val LocalLines = staticCompositionLocalOf<LineActions> { error("Ledger actions required") }

// Only saved entries use this wrapper. Imported previews and chat references are read-only links.
@Composable
fun LedgerLine(b: Bill, hide: Boolean = false, edit: (Bill) -> Unit) =
    key(b.id) {
        val actions = LocalLines.current
        val revealed = actions.opened == b.id
        val width = with(LocalDensity.current) { 84.dp.toPx() }
        var drag by remember { mutableStateOf<Float?>(null) }
        val shift by
            animateFloatAsState(
                drag ?: if (revealed) -width else 0f,
                animationSpec = if (drag != null) snap() else tween(165),
                label = "删除操作",
            )
        BackHandler(revealed) { actions.opened = null }
        DisposableEffect(actions, b.id) {
            onDispose { if (actions.opened == b.id) actions.opened = null }
        }
        Box(
            Modifier.fillMaxWidth()
                .clipToBounds()
                .semantics {
                    customActions =
                        listOf(
                            CustomAccessibilityAction(if (revealed) "收起删除" else "显示删除") {
                                actions.opened = if (revealed) null else b.id
                                true
                            }
                        )
                }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state =
                        rememberDraggableState { delta ->
                            drag = ((drag ?: shift) + delta).coerceIn(-width, 0f)
                        },
                    onDragStarted = {
                        drag = shift
                        actions.opened = null
                    },
                    onDragStopped = { velocity ->
                        val end = drag ?: 0f
                        actions.opened =
                            if (velocity < width * -5 || velocity < width * 5 && end < -width * .4f)
                                b.id
                            else null
                        drag = null
                    },
                )
        ) {
            Box(Modifier.offset { IntOffset(shift.roundToInt(), 0) }) {
                BillRow(b, hide) { if (actions.opened != null) actions.opened = null else edit(it) }
            }
            if (shift < -.5f) {
                Box(
                    Modifier.align(Alignment.CenterEnd)
                        .offset { IntOffset((width + shift).roundToInt(), 0) }
                        .width(80.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xffb33732))
                        .clickable(enabled = revealed) {
                            actions.opened = null
                            actions.delete(b)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Label("删除", 15, Color.White, true)
                }
            }
        }
    }
