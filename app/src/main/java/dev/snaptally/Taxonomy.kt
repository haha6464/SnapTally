package dev.snaptally

import java.time.LocalDate
import org.json.JSONObject

fun modelOptions(models: List<Model>): Map<String, Model> {
    val labels = models.map { it.name + " · " + it.model }
    val result = linkedMapOf<String, Model>()
    models.forEachIndexed { i, model ->
        val label = labels[i]
        var n = 1
        var display = if (labels.count { it == label } > 1) "$label（$n）" else label
        while (display in result) display = "$label（" + (++n) + "）"
        result[display] = model
    }
    return result
}

fun fallbackFor(path: String) = path.substringBefore("/") + "/其他"

fun completeCategories(names: List<String>): List<String> =
    (names + names.map(::fallbackFor)).distinct()

fun canDeleteCategory(path: String) =
    path.isNotBlank() && path != "收入" && path != "其他" && !path.endsWith("/其他")

fun Book.branch(path: String) = cats.filter { it == path || it.startsWith("$path/") }.toSet()

fun Book.destinations(path: String): List<String> {
    val removed = branch(path)
    return active().filter { it !in removed && it.startsWith("收入/") == path.startsWith("收入/") }
}

fun Book.deleteCategory(path: String, destination: String): Book {
    val removed = branch(path)
    require(canDeleteCategory(path) && removed.isNotEmpty()) { "不能删除这个分类" }
    require(destination in destinations(path)) { "请选择同一收支方向的其他分类" }
    fun redirect(value: String) = if (value in removed) destination else value
    val affected = bills.filter { it.cat in removed }
    val moved = bills.map { if (it.cat in removed) it.copy(cat = destination) else it }
    val keys = removed + path
    // Keep redirects for built-in local rules and previously prepared import files.
    return updateBills(moved, affected)
        .copy(
            cats = cats - removed,
            off = off - removed,
            icons = icons - keys,
            colors = colors - keys,
            rules = rules.mapValues { redirect(it.value) },
            aliases =
                aliases.mapValues { redirect(it.value) } + removed.associateWith { destination },
            suggestion = suggestion?.takeUnless { it.fallback in removed || it.target in removed },
        )
}

// Old Room entries and encrypted backups store the same JSON shape.
fun Book.upgradeLedger(): Book {
    val rename = mapOf("休闲旅行/游戏" to "数字服务/游戏", "收入/其他收入" to "收入/其他")
    fun migrate(path: String) = rename[path] ?: path
    val paths = completeCategories(cats.map(::migrate)).toMutableList()
    // Existing books keep their own category list, even after the defaults change.
    // A renamed or merged category must keep following its saved alias.
    val gift = "收入/礼金"
    if (gift !in paths && gift !in aliases && "收入/其他" in paths) {
        paths.add(paths.indexOf("收入/其他"), gift)
    }
    val updated =
        bills.map { row ->
            val input =
                if (row.originalInput.isEmpty() && row.source.isNotBlank())
                    runCatching { JSONObject(row.source).optString("L") }.getOrDefault("")
                else row.originalInput
            if (row.cat in rename || input != row.originalInput)
                row.copy(cat = migrate(row.cat), originalInput = input)
            else row
        }
    if (paths == cats && updated == bills) return this
    val inactive = off.map(::migrate).toSet()
    return updateBills(updated, bills.filter { it.cat in rename })
        .copy(
            cats = paths,
            aliases = aliases.mapValues { migrate(it.value) } + rename.filterKeys { it in cats },
            rules = rules.mapValues { migrate(it.value) },
            icons = icons.mapKeys { migrate(it.key) },
            colors = colors.mapKeys { migrate(it.key) },
            off =
                inactive.filterTo(mutableSetOf()) { path ->
                    !path.endsWith("/其他") ||
                        paths.none { fallbackFor(it) == path && it !in inactive }
                } - setOf("其他/其他", "收入/其他"),
        )
}

data class CategoryIdea(
    val bill: String = "",
    val fallback: String = "",
    val target: String = "",
    val reason: String = "",
)

const val categoryPrompt =
    """按用途选择候选中的完整分类路径。一级明确而没有合适子类时选该一级下的其他。游戏购买及充值属于数字服务/游戏，网吧等场地费属于线下娱乐。Token充值、模型和GPU租用属于数字服务/AI 与算力。"""
const val ideaPrompt =
    """仅当现有具体子类都不适用、选择了某一级的其他、且值得长期独立追踪时，才在该笔对象附加 gap 字段，格式 {"gap":{"fit":0.1,"value":0.95,"name":"新子类名","reason":"简述为何值得单列","recurring":true}}。fit是最合适具体子类的匹配度，value是改动价值，均为0到1。recurring仅在原话明确周期性时为true。仅建议在所选一级下增加一个通用子类，禁止品牌、人名、单次项目或同义重复。默认不建议。"""

fun Book.canSuggest(day: LocalDate) =
    suggestion == null && (lastSuggested == 0L || day.toEpochDay() - lastSuggested >= 30)

// The model can propose a single leaf. Only local evidence and explicit consent can add it.
fun Book.offerIdea(row: Bill, gap: JSONObject?, day: LocalDate): Book {
    if (
        gap == null ||
            !canSuggest(day) ||
            row.kind != "支出" ||
            row.amount <= 0 ||
            row.batch.isNotEmpty() ||
            row.sub != "其他" ||
            row.group == "其他" ||
            row.cat !in active() ||
            norm(row.title) in rules ||
            row !in bills
    )
        return this
    if (gap.optDouble("fit") !in 0.0..0.2 || gap.optDouble("value") !in 0.9..1.0) return this
    val name = gap.optString("name").trim()
    val why = gap.optString("reason").trim()
    val target = row.group + "/" + name
    if (
        !Regex("""[\p{IsHan}A-Za-z·]{2,10}""").matches(name) ||
            why.length !in 4..80 ||
            name.contains("其他") ||
            name.equals("null", true) ||
            target in declined ||
            cats.any { norm(it.substringAfter("/")) == norm(name) }
    )
        return this
    val repeated =
        bills
            .filter {
                it.kind == row.kind &&
                    it.cat == row.cat &&
                    it.amount > 0 &&
                    norm(it.title) == norm(row.title) &&
                    it.date in day.minusDays(90).toString()..day.toString()
            }
            .distinctBy { it.date }
            .size >= 3
    val recurring =
        row.amount >= 50000 &&
            gap.optBoolean("recurring") &&
            Regex("每月|每年|每周|按月|按年|包月|包年|定期").containsMatchIn(row.originalInput)
    if (!repeated && !recurring) return this
    return copy(
        suggestion = CategoryIdea(row.id, row.cat, target, why),
        lastSuggested = day.toEpochDay(),
    )
}

fun Book.decide(idea: CategoryIdea, accept: Boolean): Book {
    if (suggestion != idea) return this
    val cleared = copy(suggestion = null)
    if (!accept) return cleared.copy(declined = declined + idea.target)
    val row = bills.find { it.id == idea.bill && it.cat == idea.fallback } ?: return cleared
    if (
        idea.fallback !in active() ||
            fallbackFor(idea.target) != row.cat ||
            idea.target in cats ||
            idea.target.count { it == '/' } != 1
    )
        return cleared
    return cleared.copy(cats = cats + idea.target).save(row.copy(cat = idea.target), learn = true)
}
