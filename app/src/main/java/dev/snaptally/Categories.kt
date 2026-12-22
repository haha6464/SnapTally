package dev.snaptally

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp

fun Book.moveCat(old: String, new: String, icon: String, color: Int): Book {
    val first = old.isNotEmpty() && !old.contains("/")
    fun target(s: String) =
        when {
            old == "" -> s
            s == old -> new
            first && s.startsWith("$old/") -> new + s.removePrefix(old)
            else -> s
        }
    val names =
        completeCategories(cats.map { target(it) } + if (old == "") listOf(new) else emptyList())
    val muted = off.map { target(it) }.toSet()
    val enabledGroups = names.filterNot { it in muted }.map(::fallbackFor).toSet()
    val moved = bills.map { it.copy(cat = target(it.cat)) }
    return updateBills(moved, bills.filter { it.cat != target(it.cat) })
        .copy(
            cats = names,
            rules = rules.mapValues { target(it.value) },
            off = muted - enabledGroups,
            aliases =
                (aliases.mapValues { target(it.value) } +
                    cats.filter { it != target(it) }.associateWith { target(it) }) - names.toSet(),
            icons =
                icons
                    .mapKeys { target(it.key) }
                    .let { if (icon.isBlank()) it - new else it + (new to icon) },
            suggestion =
                suggestion?.takeIf { target(it.fallback) == it.fallback && it.target !in names },
            colors = colors.mapKeys { target(it.key) } + (new to color),
        )
}

@Composable
fun Categories() {
    val b = book
    val s = store
    var old by remember { mutableStateOf<String?>(null) }
    var startGroup by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    var preferences by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(list.isScrollInProgress, preferences) { opened = null }
    fun edit(path: String, parent: String = "") {
        if (opened != null) {
            opened = null
            return
        }
        startGroup = parent
        old = path
    }
    val counts = remember(b.bills) { b.bills.groupingBy { it.cat }.eachCount() }
    Column {
        FlowRowX {
            Chip("分类", !preferences) { preferences = false }
            Chip("自动记忆", preferences) { preferences = true }
            Chip("新增") { edit("") }
        }
        if (!preferences) Hint("点分类改图标，左滑删除。点 ＋ 可在本类下新增。")
        LazyColumn(state = list) {
            if (preferences) {
                if (b.rules.isEmpty()) item { Hint("手动纠正后将在这里显示分类偏好。") }
                items(b.rules.toList()) { (k, v) ->
                    Panel {
                        Label(k)
                        Select("默认", v, b.active(), title = "默认分类", categories = true) { c ->
                            s.edit { it.copy(rules = it.rules + (k to c)) }
                        }
                        TextButton({ s.edit { it.copy(rules = it.rules - k) } }) { Text("删除偏好") }
                    }
                }
            } else
                b.cats
                    .groupBy { it.substringBefore("/") }
                    .forEach { (group, names) ->
                        item(key = group) {
                            CategoryLine(group, opened, { opened = it }, { deleting = group }) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { edit(group) }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CategoryStamp(group)
                                    Spacer(Modifier.width(10.dp))
                                    Label(group, 18, bold = true, mod = Modifier.weight(1f))
                                    IconButton({ edit("", group) }) {
                                        Icon(
                                            Icons.Default.Add,
                                            "在" + group + "下新增",
                                            tint = p.accent,
                                        )
                                    }
                                }
                            }
                        }
                        items(names, key = { it }) { cat ->
                            CategoryLine(cat, opened, { opened = it }, { deleting = cat }) {
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { edit(cat) }
                                        .padding(start = 18.dp, top = 7.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CategoryStamp(cat)
                                    Spacer(Modifier.width(10.dp))
                                    Label(cat.substringAfter("/"), 15, mod = Modifier.weight(1f))
                                    Hint(
                                        if (cat in b.off) "已停用"
                                        else (counts[cat] ?: 0).toString() + " 笔  ›"
                                    )
                                }
                            }
                        }
                    }
        }
    }
    old?.let { src ->
        key(src) {
            CategoryEditor(
                src,
                startGroup,
                { old = null },
                {
                    old = null
                    deleting = src
                },
            )
        }
    }
    deleting?.let { path -> key(path) { DeleteCategory(path) { deleting = null } } }
}

@Composable
private fun CategoryLine(
    path: String,
    opened: String?,
    onOpen: (String?) -> Unit,
    delete: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (canDeleteCategory(path)) SwipeToReveal(path, opened, onOpen, delete, content) else content()
}

@Composable
private fun DeleteCategory(path: String, close: () -> Unit) {
    val b = book
    val s = store
    val removed = b.branch(path)
    val options = b.destinations(path)
    val default = if (path.contains("/")) fallbackFor(path) else "其他/其他"
    var destination by remember { mutableStateOf(if (default in options) default else "其他/其他") }
    val bills = b.bills.count { it.cat in removed }
    val rules = b.rules.count { it.value in removed }
    Sheet("删除分类？", close) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryStamp(path)
            Spacer(Modifier.width(10.dp))
            Label(path.replace("/", " · "), 17, bold = true)
        }
        if (!path.contains("/")) Hint("将一并删除该分类下的 " + removed.size + " 个子类。")
        Hint("保留 " + bills + " 笔账单和 " + rules + " 条分类偏好，统一转入下方分类。以后导入旧账也会按此对应关系处理。")
        Select("转入", destination, options, title = "选择接收分类", categories = true) { destination = it }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(close, Modifier.weight(1f)) { Text("取消") }
            Button(
                {
                    s.runTask {
                        s.change { it.deleteCategory(path, destination) }
                        close()
                    }
                },
                Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = p.red, contentColor = p.paper),
            ) {
                Text("确认删除")
            }
        }
    }
}

@Composable
private fun CategoryEditor(src: String, startGroup: String, close: () -> Unit, remove: () -> Unit) {
    val b = book
    val s = store
    val parent = src.isNotEmpty() && !src.contains("/")
    val fixed = src.endsWith("/其他")
    val groups = b.cats.map { it.substringBefore("/") }.distinct()
    var group by remember { mutableStateOf(src.substringBefore("/").ifEmpty { startGroup }) }
    var name by remember { mutableStateOf(if (parent) "" else src.substringAfter("/")) }
    var custom by remember { mutableStateOf(false) }
    var icon by remember { mutableStateOf(b.icons[src]?.takeIf { it in stampPaths }.orEmpty()) }
    var color by remember { mutableStateOf(b.colors[src]) }
    val affected = b.branch(src)
    val next = if (parent) group else "$group/$name"
    val tone = color ?: b.stampColor(if (src.isBlank()) group else src)
    val merge = src != next && b.cats.any { it == next || it.startsWith("$next/") }
    Sheet(if (parent) "一级分类" else if (src.isBlank()) "新增分类" else "二级分类", close) {
        when {
            fixed -> Hint("$src · 保留为本类兜底")
            parent ->
                if (src == "收入" || src == "其他") Label(src, 16, bold = true)
                else Field(group, "一级名称") { group = it.trim().replace("/", "") }
            else -> {
                if (src.startsWith("收入/")) Label("收入", 16, bold = true)
                else {
                    if (custom) Field(group, "一级名称") { group = it.trim().replace("/", "") }
                    else
                        Select(
                            "一级分类",
                            group,
                            groups.filter { src.isEmpty() || it != "收入" },
                            title = "选择一级分类",
                            categories = true,
                            searchable = false,
                        ) {
                            group = it
                        }
                    TextButton({
                        custom = !custom
                        group = if (custom) "" else startGroup
                    }) {
                        Text(if (custom) "选择已有一级分类" else "新建一级分类")
                    }
                }
                Field(name, "二级名称") { name = it.trim().replace("/", "") }
            }
        }
        StampPicker(next, icon, tone, { icon = it }, { color = it })
        if (src.isNotEmpty()) {
            Hint(
                "涉及 " +
                    b.bills.count { it.cat in affected } +
                    " 笔账单和 " +
                    b.rules.count { it.value in affected } +
                    " 条偏好"
            )
            FlowRowX {
                if (affected.any { it in b.off })
                    Chip("恢复使用") {
                        s.edit {
                            it.copy(off = it.off - affected - affected.map(::fallbackFor).toSet())
                        }
                        close()
                    }
                Chip("置顶") {
                    s.edit { it.copy(cats = affected.toList() + (it.cats - affected)) }
                    close()
                }
                Chip("置底") {
                    s.edit { it.copy(cats = (it.cats - affected) + affected) }
                    close()
                }
                if (canDeleteCategory(src)) TextButton(remove) { Label("删除分类", 14, p.red, true) }
            }
        }
        if (merge && src.isNotEmpty()) Hint("该名称已存在，保存后将合并分类。")
        Action(if (merge && src.isNotEmpty()) "确认合并并同步历史账单" else "保存分类") {
            when {
                group.isBlank() || (!parent && name.isBlank()) -> s.error.value = "请填写完整分类"
                src.isNotBlank() && (src.substringBefore("/") == "收入") != (group == "收入") ->
                    s.error.value = "请保留原收支方向"
                src.isEmpty() && merge -> s.error.value = "分类已存在，可直接编辑"
                else -> {
                    s.edit { it.moveCat(src, next, icon, tone) }
                    close()
                }
            }
        }
    }
}
