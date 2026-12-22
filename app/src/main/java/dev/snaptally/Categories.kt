package dev.snaptally

import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

fun Book.moveCat(old: String, new: String, icon: String, color: Int): Book {
    val first = old.isNotEmpty() && !old.contains("/")
    fun target(s: String) =
        when {
            old == "" -> s
            s == old -> new
            first && s.startsWith("$old/") -> new + s.removePrefix(old)
            else -> s
        }
    val names = (cats.map { target(it) } + if (old == "") listOf(new) else emptyList()).distinct()
    val muted = off.map { target(it) }.toSet()
    val enabledGroups = names.filterNot { it in muted }.map(::fallbackFor).toSet()
    val moved = bills.map { it.copy(cat = target(it.cat)) }
    return updateBills(moved, bills.filter { it.cat != target(it.cat) })
        .copy(
            cats = completeCategories(names),
            rules = rules.mapValues { target(it.value) },
            off = muted - enabledGroups,
            aliases =
                aliases.mapValues { target(it.value) } +
                    cats.filter { it != target(it) }.associateWith { target(it) },
            icons = icons.mapKeys { target(it.key) } + (new to icon),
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
    var preferences by remember { mutableStateOf(false) }
    Column {
        FlowRowX {
            Chip("分类", !preferences) { preferences = false }
            Chip("自动记忆", preferences) { preferences = true }
            Chip("新增") { old = "" }
        }
        LazyColumn {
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
                        item {
                            Row(
                                Modifier.fillMaxWidth().clickable { old = group },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Heading(group)
                                Spacer(Modifier.weight(1f))
                                Hint("管理一级分类  ›")
                            }
                        }
                        items(names) { cat ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { old = cat }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CategoryStamp(cat)
                                Spacer(Modifier.width(10.dp))
                                Label(cat.substringAfter("/"), 15, mod = Modifier.weight(1f))
                                Hint(
                                    if (cat in b.off) "已停用"
                                    else b.bills.count { it.cat == cat }.toString() + " 笔  ›"
                                )
                            }
                        }
                    }
        }
    }
    old?.let { src ->
        val parent = src != "" && !src.contains("/")
        var group by remember { mutableStateOf(src.substringBefore("/")) }
        var name by remember { mutableStateOf(if (parent) "" else src.substringAfter("/")) }
        var symbol by remember { mutableStateOf(b.icons[src] ?: src.substringAfter("/").take(1)) }
        var color by remember { mutableIntStateOf(b.colors[src] ?: 0) }
        val affected = b.cats.filter { it == src || it.startsWith("$src/") }
        Sheet(if (parent) "一级分类" else "两级分类", { old = null }) {
            if (src.endsWith("/其他")) Hint("$src · 保留为本类兜底")
            else Field(group, "一级名称") { group = it.trim().replace("/", "") }
            if (!parent && !src.endsWith("/其他"))
                Field(name, "二级名称") { name = it.trim().replace("/", "") }
            Hint("填写新名称可创建或移动分类，填写已有名称将合并。收入固定使用「收入」一级。")
            Field(symbol, "图标文字或表情") { symbol = it.take(3) }
            FlowRowX {
                colors.forEachIndexed { i, c ->
                    Box(
                        Modifier.size(44.dp).background(c, CircleShape).clickable { color = i },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (i == color) Label("✓", 20, Color.White, true)
                    }
                }
            }
            val new = if (parent) group else "$group/$name"
            val merge = src != new && b.cats.any { it == new || it.startsWith("$new/") }
            if (src != "") {
                Hint(
                    "涉及 " +
                        b.bills.count { it.cat in affected } +
                        " 笔账单和 " +
                        b.rules.count { it.value in affected } +
                        " 条偏好"
                )
                FlowRowX {
                    val paused = affected.all { it in b.off }
                    if (src != "其他" && src != "收入" && !src.endsWith("/其他"))
                        Chip(if (paused) "启用" else "停用") {
                            s.edit {
                                it.copy(
                                    off =
                                        if (paused) it.off - affected.toSet() else it.off + affected
                                )
                            }
                            old = null
                        }
                    Chip("置顶") {
                        s.edit { it.copy(cats = affected + (it.cats - affected.toSet())) }
                        old = null
                    }
                    Chip("置底") {
                        s.edit { it.copy(cats = (it.cats - affected.toSet()) + affected) }
                        old = null
                    }
                }
            }
            Action(if (merge) "确认合并并同步历史账单" else "保存分类") {
                if (
                    group.isBlank() ||
                        (!parent && name.isBlank()) ||
                        (src != "" && src.substringBefore("/").equals("收入") != (group == "收入")) ||
                        (src != new && (src == "其他" || src.endsWith("/其他")))
                )
                    s.error.value = "请填写完整分类，保留兜底类别与收支方向"
                else {
                    s.edit { it.moveCat(src, new, symbol.ifBlank { group.take(1) }, color) }
                    old = null
                }
            }
        }
    }
}
