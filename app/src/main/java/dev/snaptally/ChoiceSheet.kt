package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

fun originalChoices(links: List<Bill>): Map<String, Bill> {
    val choices = linkedMapOf<String, Bill>()
    for (bill in links) {
        val base =
            bill.date +
                " " +
                bill.time.take(5) +
                " · " +
                bill.title +
                " · " +
                symbol(bill.currency) +
                bill.amount.money()
        var name = base
        var index = 1
        while (name in choices) name = base + "（" + (++index) + "）"
        choices[name] = bill
    }
    return choices
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Select(
    label: String,
    value: String,
    options: List<String>,
    title: String = "选择" + label,
    categories: Boolean = false,
    searchable: Boolean = options.size > 8,
    emptyText: String = "暂无可选项",
    detail: (String) -> String = { "" },
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(round)
            .background(p.soft)
            .clickable { open = true }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label(label, 13, p.sub)
        Label(
            if (value.isBlank()) "请选择" else if (categories) value.replace("/", " · ") else value,
            14,
            p.ink,
            true,
            Modifier.weight(1f),
            lines = 2,
        )
        Icon(Icons.Default.KeyboardArrowDown, null, tint = p.accent)
    }
    if (!open) return
    var search by remember { mutableStateOf("") }
    val visible =
        options.filter {
            it.contains(search.trim(), true) || detail(it).contains(search.trim(), true)
        }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = sheet,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = p.paper,
        contentColor = p.ink,
        tonalElevation = 0.dp,
        scrimColor =
            androidx.compose.ui.graphics.Color(0xff281b12).copy(alpha = if (p.dark) .56f else .27f),
        dragHandle = {
            Box(Modifier.padding(top = 12.dp).size(38.dp, 4.dp).background(p.edge, pill))
        },
    ) {
        Column(
            Modifier.fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp, 19.dp).background(p.gold, pill))
                Spacer(Modifier.width(9.dp))
                Label(title, 19, p.ink, true, Modifier.weight(1f))
                IconButton({ open = false }) { Icon(Icons.Default.Close, "关闭选择", tint = p.sub) }
            }
            if (searchable && options.isNotEmpty()) {
                Field(
                    search,
                    if (categories) "搜索一级或二级分类" else if (label == "原账") "搜索日期、名称或金额" else "搜索模型",
                ) {
                    search = it
                }
            }
            if (visible.isEmpty()) Hint(if (options.isEmpty()) emptyText else "没有找到匹配项")
            else
                key(search) {
                    val position = (visible.indexOf(value) - 1).coerceAtLeast(0)
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f, fill = false),
                        state = rememberLazyListState(if (search.isBlank()) position else 0),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        items(visible, key = { it }) { option ->
                            val picked = option == value
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clip(round)
                                    .background(if (picked) p.soft else p.card)
                                    .border(
                                        1.dp,
                                        if (picked) p.gold else p.edge.copy(alpha = .56f),
                                        round,
                                    )
                                    .selectable(selected = picked, role = Role.RadioButton) {
                                        open = false
                                        onSelect(option)
                                    }
                                    .padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (categories) CategoryStamp(option)
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Label(
                                        if (categories) option.substringAfter("/") else option,
                                        15,
                                        if (picked) p.accent else p.ink,
                                        true,
                                    )
                                    val note =
                                        if (categories && option.contains("/"))
                                            option.substringBefore("/")
                                        else detail(option)
                                    if (note.isNotEmpty()) Label(note, 12, p.sub, lines = 2)
                                }
                                Box(
                                    Modifier.size(23.dp)
                                        .background(if (picked) p.accent else p.card, CircleShape)
                                        .border(
                                            1.5.dp,
                                            if (picked) p.accent else p.edge,
                                            CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (picked)
                                        Icon(
                                            Icons.Default.Check,
                                            null,
                                            Modifier.size(16.dp),
                                            tint = p.paper,
                                        )
                                }
                            }
                        }
                    }
                }
        }
    }
}
