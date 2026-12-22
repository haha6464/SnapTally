package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

internal val extraStampPaths =
    mapOf(
        "水果" to
            "M12 7C-1 0 2 25 12 20C22 25 25 0 12 7ZM12 7Q11 3 8 2M13 5Q14 1 18 2Q18 5 13 5M7 11L7 13",
        "甜品" to
            "M3 11Q11 9 15 5L21 11V20H3ZM3 11H21M3 15Q6 13 9 15T15 15T21 15M12 6A2 2 0 1 0 8 6A2 2 0 1 0 12 6",
        "面包" to "M5 12C-3 5 6 1 12 4C18 1 27 5 19 12V20H5ZM9 11L11 8M13 11L15 8",
        "汉堡" to
            "M3 10C3 1 21 1 21 10ZM3 16H21Q21 21 17 21H7Q3 21 3 16ZM2 13H9L12 15L15 13H22M10 7H10.3M14 6H14.3",
        "做饭食材" to
            "M16 6Q24 10 5 21Q3 20 4 17Q9 2 16 6ZM16 6L17 2M17 7L22 5M8 10L11 12M6 15L8 16M14 14L16 16",
        "服饰鞋包" to "M8 3Q12 10 16 3L22 7L19 12L17 11V21H7V11L5 12L2 7Z",
        "宠物" to
            "M8 13Q12 8 16 13C22 20 17 22 12 20C7 22 2 20 8 13ZM5 10A1.5 2 0 1 0 2 10A1.5 2 0 1 0 5 10M10 6A1.5 2 0 1 0 7 6A1.5 2 0 1 0 10 6M17 6A1.5 2 0 1 0 14 6A1.5 2 0 1 0 17 6M22 10A1.5 2 0 1 0 19 10A1.5 2 0 1 0 22 10",
        "个护" to "M8 10H16V21H8ZM9 10V5L15 2V10M8 14H16",
        "快递运费" to "M3 7L12 2L21 7V17L12 22L3 17ZM3 7L12 12L21 7M12 12V22M8 5L16 9V13",
        "打车租车" to "M3 12L6 5H18L21 12V18H3ZM3 12H21M6 15H8M16 15H18M5 18V21M19 18V21M10 3H14",
        "飞机" to "M10 9V5Q12 0 14 5V9L22 14V16L14 14V18L17 21L12 20L7 21L10 18V14L2 16V14Z",
        "用车养车" to
            "M3 21H15M5 21V4H14V21M5 10H14M14 13C21 11 14 20 20 19Q22 19 21 15V8L18 5M19 6V10H21",
        "住宿" to "M3 4V21M21 21V13Q21 10 18 10H12V15M3 15H21M9 10A2 2 0 1 0 5 10A2 2 0 1 0 9 10",
        "景点门票" to "M3 6H21V10Q17 12 21 14V18H3V14Q7 12 3 10ZM15 6V8M15 11V13M15 16V18",
        "骑行" to
            "M10 16A4 4 0 1 0 2 16A4 4 0 1 0 10 16M22 16A4 4 0 1 0 14 16A4 4 0 1 0 22 16M6 16L9 9H16L12 16H6M18 16L15 5H18M12 16L8 6H6",
        "影音" to "M3 7H21V19H3ZM8 3L12 7L16 3M10 11L15 13L10 16Z",
        "音乐" to
            "M9 17V6L20 3V15M9 10L20 7M9 17A3 2.5 0 1 0 3 17A3 2.5 0 1 0 9 17M20 15A3 2.5 0 1 0 14 15A3 2.5 0 1 0 20 15",
        "运动健身" to "M2 10V14M5 7H8V17H5ZM16 7H19V17H16ZM22 10V14M8 12H16M2 12H5M19 12H22",
        "摄影" to "M3 7H7L9 4H15L17 7H21V20H3ZM16 13A4 4 0 1 0 8 13A4 4 0 1 0 16 13M18 10H18.2",
        "礼金" to "M6 3H18V21H6ZM6 7Q12 14 18 7M14 12A2 2 0 1 0 10 12A2 2 0 1 0 14 12",
        "工资" to "M2 6H22V18H2ZM15 12A3 3 0 1 0 9 12A3 3 0 1 0 15 12M5 12H5.5M18 12H18.5",
        "投资收益" to "M3 4V20H22M6 15L11 10L14 13L21 5M15 5H21V11",
    )

internal val stampSections =
    linkedMapOf(
        "餐饮" to listOf("餐饮食品", "咖啡", "奶茶", "水果", "甜品", "面包", "汉堡", "做饭食材"),
        "生活" to listOf("居住通信", "日用购物", "医疗健康", "人情往来", "服饰鞋包", "宠物", "个护", "快递运费"),
        "出行" to listOf("交通出行", "休闲旅行", "打车租车", "飞机", "用车养车", "住宿", "景点门票", "骑行"),
        "兴趣" to listOf("数字服务", "学习办公", "游戏", "AI 与算力", "影音", "音乐", "运动健身", "摄影"),
        "收支" to listOf("收入", "礼金", "工资", "投资收益", "划转", "退款", "保险与费用", "其他"),
    )

@Composable
fun StampPicker(
    path: String,
    choice: String,
    index: Int,
    choose: (String) -> Unit,
    tint: (Int) -> Unit,
) {
    val selected = book.stampFor(path, choice)
    var section by remember {
        mutableStateOf(stampSections.entries.first { selected in it.value }.key)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Stamp(selected, index)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Label("分类图标", 16, bold = true)
            Hint(if (choice.isEmpty()) "自动匹配 · $selected" else selected)
        }
        if (choice.isNotEmpty())
            androidx.compose.material3.TextButton({ choose("") }) {
                androidx.compose.material3.Text("自动匹配")
            }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        stampSections.keys.forEach { group ->
            val active = group == section
            Box(
                Modifier.weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(pill)
                    .background(if (active) p.soft else Color.Transparent)
                    .selectable(active, role = Role.Tab) { section = group },
                contentAlignment = Alignment.Center,
            ) {
                Label(group, 14, if (active) p.accent else p.sub, active)
            }
        }
    }
    stampSections.getValue(section).chunked(4).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            line.forEach { name ->
                val active = name == selected
                Box(
                    Modifier.weight(1f)
                        .height(58.dp)
                        .clip(round)
                        .background(if (active) p.soft else p.card)
                        .border(
                            if (active) 2.dp else 1.dp,
                            if (active) p.accent else p.edge.copy(alpha = .55f),
                            round,
                        )
                        .semantics { contentDescription = "图标 · $name" }
                        .selectable(active, role = Role.RadioButton) { choose(name) },
                    contentAlignment = Alignment.Center,
                ) {
                    Stamp(name, index)
                }
            }
        }
    }
    Label("图标颜色", 14, p.sub, true)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        colors.forEachIndexed { i, color ->
            Box(
                Modifier.weight(1f)
                    .height(46.dp)
                    .semantics { contentDescription = "图标颜色 " + (i + 1) }
                    .selectable(index == i, role = Role.RadioButton) { tint(i) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(31.dp).background(color, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (index == i)
                        Icon(Icons.Default.Check, null, Modifier.size(20.dp), tint = Color.White)
                }
            }
        }
    }
}
