package dev.snaptally

import android.content.Intent
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts as Contracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.time.*
import kotlinx.coroutines.*

@Composable
fun Settings(start: String = "") {
    val s = store
    val b = book
    var mode by rememberSaveable(start) { mutableStateOf(start) }
    BackHandler(mode != "") { mode = "" }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (mode != "") IconButton({ mode = "" }) { Icon(Icons.Default.ArrowBack, "返回") }
            Heading(mode.ifEmpty { "设置" })
        }
        when (mode) {
            "旧账导入" -> Migration()
            "备份与恢复" -> Backup()
            "模型管理" -> Models()
            "角色与记忆" -> Persona()
            "分类与偏好" -> Categories()
            "主题设置" -> ThemeSettings()
            "记账币种" ->
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Panel {
                        val options = currencies.mapValues { (k, v) -> "$v · $k" }
                        Select("记账币种", options.getValue(b.currency), options.values.toList()) {
                            label ->
                            val code = options.entries.first { it.value == label }.key
                            s.edit { it.copy(currency = code) }
                        }
                        Hint("未标币种的金额按当前币种记录。切换后，首页合计、统计和新回顾只计算当前币种，旧账金额不变。")
                    }
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Label("自动换算成记账币种", 16, bold = true, mod = Modifier.weight(1f))
                            Switch(
                                b.autoConvert,
                                { v -> s.edit { it.copy(autoConvert = v) } },
                                colors =
                                    SwitchDefaults.colors(
                                        checkedThumbColor = p.paper,
                                        checkedTrackColor = p.accent,
                                        uncheckedTrackColor = p.soft,
                                        uncheckedThumbColor = p.sub,
                                        uncheckedBorderColor = p.edge,
                                    ),
                            )
                        }
                        Hint(
                            if (b.autoConvert)
                                "例如输入「午饭40港币」，会按最新公布的参考汇率折算为 " + b.currency + "。原金额和报价日期可在详情中查看。"
                            else "例如输入「午饭40港币」，会保留 40 HKD，单独统计。支持币种名称或三字代码。"
                        )
                        Hint("开启后从欧洲央行下载每日参考汇率表，不发送账单。报价非实时成交价，获取失败时保留原币。")
                    }
                }
            else ->
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar()
                            Spacer(Modifier.width(10.dp))
                            Label(b.role, 19, bold = true)
                        }
                        Hint(b.persona)
                        Chip("角色与记忆") { mode = "角色与记忆" }
                    }
                    Panel {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { mode = "主题设置" }
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label("主题设置", 16, bold = true, mod = Modifier.weight(1f))
                            Cat(30)
                            Spacer(Modifier.width(6.dp))
                            Hint("纸上手账")
                            Icon(Icons.Default.KeyboardArrowRight, null)
                        }
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(value = b.auto, role = Role.Switch) { v ->
                                    s.edit { it.copy(auto = v) }
                                }
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Label("启动时自动弹出键盘", 16, bold = true, mod = Modifier.weight(1f))
                            Switch(
                                b.auto,
                                onCheckedChange = null,
                                colors =
                                    SwitchDefaults.colors(
                                        checkedThumbColor = p.paper,
                                        checkedTrackColor = p.accent,
                                        uncheckedTrackColor = p.soft,
                                        uncheckedThumbColor = p.sub,
                                        uncheckedBorderColor = p.edge,
                                    ),
                            )
                        }
                    }
                    Panel {
                        listOf(
                                "模型管理" to
                                    if (b.models.any { s.configured(it) }) "已配置" else "等待 API Key",
                                "记账币种" to b.currency,
                                "分类与偏好" to (b.active().size.toString() + " 个子类"),
                                "旧账导入" to "咔皮 / 已分类账单",
                                "备份与恢复" to b.backed.ifBlank { "本地加密" },
                            )
                            .forEach { (k, v) ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { mode = k }
                                        .heightIn(min = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label(k, 16, bold = true, mod = Modifier.weight(1f))
                                    Hint(v)
                                    Icon(Icons.Default.KeyboardArrowRight, null)
                                }
                            }
                    }
                    Hint("SnapTally  ${BuildConfig.VERSION_NAME}   ·   数据保存在本机")
                    Spacer(Modifier.height(10.dp))
                }
        }
    }
}

@Composable
private fun ThemeSettings() {
    val b = book
    val s = store
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Panel {
            Label("手账主题", 17, bold = true)
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    Modifier.weight(1f)
                        .clip(round)
                        .background(p.tile)
                        .border(1.5.dp, p.accent, round)
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Cat(84)
                    Label("纸上手账", 16, p.ink, true)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.background(p.accent, pill)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Check,
                            null,
                            tint = p.paper,
                            modifier = Modifier.size(15.dp),
                        )
                        Label(" 默认主题", 12, p.paper, true)
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(round).border(1.dp, p.edge, round),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(p.gold, p.green, p.accent).forEach {
                            Box(Modifier.size(8.dp).background(it, CircleShape))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Label("敬请期待", 14, p.sub)
                }
            }
        }
        Panel {
            Label("深色模式", 17, bold = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("跟随系统", "浅色", "深色").forEachIndexed { i, name ->
                    val chosen = i == b.theme
                    Box(
                        Modifier.weight(if (i == 0) 1.3f else 1f)
                            .clip(pill)
                            .background(if (chosen) p.accent else p.soft)
                            .selectable(selected = chosen, role = Role.RadioButton) {
                                s.edit { it.copy(theme = i) }
                            }
                            .heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Label(name, 14, if (chosen) p.paper else p.accent, chosen)
                    }
                }
            }
        }
    }
}

@Composable
fun Persona() {
    val b = book
    val s = store
    var role by remember { mutableStateOf(b.role) }
    var nickname by remember { mutableStateOf(b.nickname) }
    var avatar by remember { mutableStateOf(b.avatar) }
    var prompt by remember { mutableStateOf(b.persona) }
    var receipt by remember { mutableStateOf(b.receipt) }
    var value by remember { mutableStateOf("") }
    var old by remember { mutableStateOf("") }
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Panel {
            Field(role, "角色名字") { role = it }
            Field(nickname, "怎么称呼你") { nickname = it }
            Field(avatar, "头像 · 填「猫」或一个表情") { avatar = it }
            FlowRowX {
                Chip("温柔搭子") {
                    prompt = Book().persona
                    receipt = Book().receipt
                }
                Chip("简洁理性") {
                    prompt = rationalVoice
                    receipt = "已记 {项目} {金额}"
                }
                Chip("活泼朋友") {
                    prompt = playfulVoice
                    receipt = "{项目}，收进小本本啦！"
                }
            }
            Field(prompt, "角色设定与说话习惯") { prompt = it.take(800) }
            Field(receipt, "本地记账回复 · 可用 {项目} 和 {金额}") { receipt = it.take(42) }
            Hint(
                "预览  " + receipt.replace("{项目}", "午饭").replace("{金额}", symbol(b.currency) + "18.00")
            )
            Action("保存人设") {
                s.edit {
                    it.copy(
                        role = role.trim().ifBlank { "米粒" },
                        nickname = nickname,
                        avatar = avatar.ifBlank { "猫" },
                        persona = prompt,
                        receipt = receipt.ifBlank { Book().receipt },
                    )
                }
                s.error.value = "已保存人设"
            }
        }
        Label("长期记忆", 17, bold = true)
        Hint("聊天时会自动更新相关记忆。点击一条可编辑，或直接说「记住…」「忘掉…」。")
        Field(value, "记忆内容") { value = it }
        FlowRowX {
            Chip("保存记忆") {
                val v = value.trim()
                val src = old
                if (v != "")
                    s.edit {
                        it.copy(
                            memories = (it.memories - src + v).distinct(),
                            forgotten = it.forgotten - v.memoryId(),
                        )
                    }
                value = ""
                old = ""
            }
            if (old != "")
                Chip("取消修改") {
                    value = ""
                    old = ""
                }
        }
        b.memories.forEach { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    m,
                    mod =
                        Modifier.weight(1f)
                            .clickable {
                                old = m
                                value = m
                            }
                            .padding(8.dp),
                )
                TextButton({
                    s.edit {
                        it.copy(
                            memories = it.memories - m,
                            forgotten = (it.forgotten + m.memoryId()).distinct(),
                        )
                    }
                }) {
                    Text("忘掉")
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun Models() {
    val s = store
    val b = book
    var active by remember { mutableStateOf<Model?>(null) }
    var status by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<Model?>(null) }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.isScrollInProgress) { if (scroll.isScrollInProgress) opened = null }
    val options = modelOptions(b.models)
    Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (options.isEmpty()) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cat(62)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Label("还没有模型", 17, bold = true)
                        Hint("添加模型并填写 API Key，即可使用 AI 记账、聊天和回顾。")
                    }
                }
                Hint("本地记账、统计和已有账单仍然可用。")
            }
        } else Hint("左滑模型卡片可删除配置")
        options.forEach { (display, m) ->
            key(m.id) {
                SwipeToReveal(m.id, opened, { opened = it }, { removing = m }) {
                    Panel {
                        Label(display, 16, bold = true)
                        Hint(m.url)
                        Hint(
                            (if (s.configured(m)) "已保存密钥" else "未配置密钥") +
                                " · " +
                                m.calls +
                                " 次调用 · " +
                                m.tokens +
                                " Token"
                        )
                        FlowRowX {
                            Chip("编辑") {
                                opened = null
                                active = m
                            }
                            Chip("测试连接") {
                                opened = null
                                status = "正在测试…"
                                s.runTask {
                                    status =
                                        runCatching {
                                                s.ask(
                                                    "记账",
                                                    "仅输出 JSON 对象 {\"amount\":数字}",
                                                    "午饭18",
                                                    true,
                                                    m,
                                                )
                                            }
                                            .fold(
                                                {
                                                    if (
                                                        org.json.JSONObject(it).optInt("amount") ==
                                                            18
                                                    )
                                                        "连接成功，金额识别正确"
                                                    else "连接成功，请检查模型输出"
                                                },
                                                { it.message.orEmpty() },
                                            )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (status.isNotBlank()) Hint(status)
        Action("添加模型") {
            opened = null
            active = Model()
        }
        if (b.models.isNotEmpty()) {
            Hint("备用服务在主模型故障时接收同一任务的数据，可能包含账单和相关记忆。仅选择你信任的服务。")
            tasks.forEach { task ->
                Panel {
                    Label(task, 17, bold = true)
                    listOf(false, true).forEach role@{ other ->
                        val primary = b.model(task)
                        if (other && primary == null) return@role
                        val label = if (other) "备用模型" else "主模型"
                        val choices = options.filterValues { !other || it.id != primary?.id }
                        val selected =
                            choices.entries.find { it.value.id == b.model(task, other)?.id }?.key
                                ?: if (other) "关闭" else ""
                        Select(
                            label,
                            selected,
                            if (other) listOf("关闭") + choices.keys else choices.keys.toList(),
                            title = "$task · $label",
                            detail = { k ->
                                val model = choices[k]
                                if (model == null) {
                                    if (choices.isEmpty()) "添加另一个模型后可设置备用" else "仅使用主模型"
                                } else
                                    (android.net.Uri.parse(model.url).host ?: model.url) +
                                        if (s.configured(model)) "" else " · 未配置密钥"
                            },
                        ) { k ->
                            s.edit { it.routeModel(task, other, choices[k]?.id.orEmpty()) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
    }
    removing?.let { m ->
        Sheet("删除模型配置？", { removing = null }) {
            Label(options.entries.find { it.value.id == m.id }?.key.orEmpty(), 16, bold = true)
            Hint("将同时删除这份配置在本机保存的 API Key。账单、聊天和回顾会保留。")
            if (b.models.size == 1) Hint("删除后仍可离线记账，首页会重新显示 API 配置引导。")
            else if (tasks.any { b.model(it)?.id == m.id })
                Hint("已指定备用模型的任务会改用该备用模型，其余受影响的任务需重新选择主模型。")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ removing = null }, Modifier.weight(1f)) { Text("取消") }
                Button(
                    {
                        s.runTask {
                            s.removeModel(m.id)
                            status = ""
                            removing = null
                        }
                    },
                    Modifier.weight(1f),
                    colors =
                        ButtonDefaults.buttonColors(containerColor = p.red, contentColor = p.paper),
                ) {
                    Text("确认删除")
                }
            }
        }
    }
    active?.let { m ->
        var name by remember { mutableStateOf(m.name) }
        var url by remember { mutableStateOf(m.url) }
        var model by remember { mutableStateOf(m.model) }
        var key by remember { mutableStateOf("") }
        Sheet("兼容 Chat Completions", { active = null }) {
            Field(name, "配置名称") { name = it }
            Field(url, "HTTPS 服务地址") { url = it }
            Field(model, "模型 ID") { model = it }
            Field(key, "API Key · 同地址留空保留", hidden = true) { key = it }
            Hint("切换地址时需要重新填写密钥。测试密钥不会随 APK 分发。")
            Action("保存模型") {
                val next = m.copy(name = name.trim(), url = url.trim(), model = model.trim())
                s.runTask {
                    val uri = android.net.Uri.parse(next.url)
                    require(
                        uri.scheme == "https" &&
                            !uri.host.isNullOrBlank() &&
                            uri.userInfo == null &&
                            uri.query == null &&
                            uri.fragment == null &&
                            next.model.isNotBlank() &&
                            next.name.isNotBlank()
                    ) {
                        "请填写有效的 HTTPS 地址、名称和模型"
                    }
                    require(m.url == next.url || key.isNotBlank()) { "请重新填写密钥" }
                    val replacement = if (key.isNotBlank()) next.copy(id = uid()) else next
                    if (key.isNotBlank()) s.secret(replacement.id, key.trim())
                    s.change {
                        it.copy(
                            models =
                                if (it.models.any { v -> v.id == m.id })
                                    it.models.map { v -> if (v.id == m.id) replacement else v }
                                else it.models + replacement,
                            routes =
                                it.routes.mapValues { e ->
                                    if (e.value == m.id) replacement.id else e.value
                                },
                        )
                    }
                    if (replacement.id != m.id) s.forgetModelKey(m.id)
                    status = ""
                    active = null
                    s.drain()
                }
            }
        }
    }
}

@Composable
fun Migration() {
    val b = book
    val s = store
    var rows by remember { mutableStateOf(emptyList<Bill>()) }
    var prepared by remember { mutableStateOf(false) }
    var updating by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf(true) }
    var active by remember { mutableStateOf<Bill?>(null) }
    var status by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf("") }
    var ai by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf(false) }
    val launch =
        rememberLauncherForActivityResult(Contracts.OpenDocument()) { uri ->
            if (uri != null)
                s.runTask {
                    waiting = true
                    rows = emptyList()
                    status = ""
                    try {
                        val bytes =
                            s.ctx.contentResolver.openInputStream(uri)?.use { it.bounded() }
                                ?: error("无法打开文件")
                        prepared = bytes.take(4).toByteArray().contentEquals("STL1".toByteArray())
                        val current = s.book
                        val preview =
                            importSheet(
                                bytes,
                                if (prepared) current.copy(bills = emptyList()) else current,
                            )
                        updating =
                            prepared && current.bills.any { it.batch == preview.first().batch }
                        rows =
                            if (updating) current.categoryChanges(preview)
                            else if (prepared && current.bills.isNotEmpty())
                                importSheet(bytes, current)
                            else preview
                        status =
                            when {
                                updating && rows.isEmpty() -> "已导入该批次，分类一致，无需更新。"
                                updating -> "已导入过这份文件。确认后只替换下列记录的分类，包括曾手动修改的分类。不会新增账单或恢复已删除的记录。"
                                prepared -> "已读取人工分类 · 无需重分类 · 尚未写入"
                                else -> "本地预览 · 尚未写入账本"
                            }
                    } finally {
                        waiting = false
                    }
                }
        }
    val filtered = rows.filter { it.flag != "" }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        item {
            Panel {
                Hint("选择咔皮 XLSX 或已分类的 .stledger 文件。按人民币导入，保留原始备注和原分类。")
                if (!waiting) Action("选择导出文件") { launch.launch(arrayOf("*/*")) }
                if (status != "") Hint(status)
                if (waiting) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (rows.isNotEmpty()) {
                    Label(rows.size.toString() + " 笔 · 待核 " + filtered.size, 17, bold = true)
                    Hint(
                        "支出 ¥" +
                            rows.sumOf { if (it.kind == "支出") it.amount else 0L }.money() +
                            "    收入 ¥" +
                            rows.sumOf { if (it.kind == "收入") it.amount else 0L }.money()
                    )
                    if (!waiting) {
                        FlowRowX {
                            Chip("异常", review) { review = true }
                            Chip("全部", !review) { review = false }
                            if (!prepared) Chip("AI 重分类") { ai = true }
                        }
                        if (!updating)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(batch, { batch = it })
                                Hint("改分类时同步相同备注")
                            }
                        Action((if (updating) "仅更新分类 " else "确认导入 ") + rows.size + " 笔") {
                            val snapshot = rows
                            val replace = updating
                            waiting = true
                            s.runTask {
                                try {
                                    s.change { cur ->
                                        require(
                                            snapshot.all {
                                                it.kind !in types.take(2) || it.cat in cur.active()
                                            }
                                        ) {
                                            "分类已更改，请重新选择文件"
                                        }
                                        if (replace) return@change cur.applyChanges(snapshot)
                                        require(
                                            cur.bills.none { it.batch == snapshot.first().batch }
                                        ) {
                                            "已导入"
                                        }
                                        cur.updateBills(snapshot + cur.bills, snapshot)
                                    }
                                    rows = emptyList()
                                    status =
                                        (if (replace) "已更新分类 " else "已导入 ") + snapshot.size + " 笔"
                                } finally {
                                    waiting = false
                                }
                            }
                        }
                    }
                }
            }
        }
        if (rows.isNotEmpty()) {
            items(if (review) filtered else rows, key = { it.id }) {
                if (updating) Hint("改为 " + it.cat)
                BillRow(it) { row -> if (!updating && !waiting) active = row }
            }
        } else {
            items(b.bills.filter { it.batch != "" }.groupBy { it.batch }.toList()) { (id, entries)
                ->
                Panel {
                    Hint("批次 " + id.take(8) + " · " + entries.size + " 笔")
                    TextButton({
                        if (undo == id) {
                            s.edit { it.drop(entries.map { r -> r.id }.toSet()) }
                            undo = ""
                        } else undo = id
                    }) {
                        Text(if (undo == id) "确认撤销整批" else "撤销导入")
                    }
                }
            }
        }
    }
    active?.let { old ->
        BillEditor(
            old,
            { active = null },
            { v, _ ->
                rows =
                    rows.map {
                        if (it == old) v
                        else if (batch && it.kind == v.kind && norm(it.title) == norm(old.title))
                            it.copy(cat = v.cat)
                        else it
                    }
                active = null
            },
        )
    }
    if (ai)
        Sheet("使用分类模型", { ai = false }) {
            Hint("将按批次把消费描述、时间、金额等明细发送到 " + b.model("分类")?.url + " 和指定的备用服务。按模型计费。")
            Action("重新分类全部") {
                ai = false
                waiting = true
                s.runTask {
                    try {
                        val updated = s.categorize(rows)
                        val known = mutableMapOf<Pair<String, String>, String>()
                        rows =
                            updated.map { r ->
                                r.copy(cat = known.getOrPut(r.kind to norm(r.title)) { r.cat })
                            }
                        status = "AI 分类已完成 · 待确认"
                    } finally {
                        waiting = false
                    }
                }
            }
        }
}

@Composable
fun Backup() {
    val b = book
    val s = store
    val resolver = s.ctx.contentResolver
    var pw by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var candidate by remember { mutableStateOf<Book?>(null) }
    val directory =
        rememberLauncherForActivityResult(Contracts.OpenDocumentTree()) { uri ->
            if (uri != null)
                s.runTask {
                    resolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                    s.backup(uri.toString(), pw)
                    s.secret("backup", pw)
                    s.change { it.copy(backupDir = uri.toString()) }
                    result = "已完成首次备份"
                    pw = ""
                }
        }
    val save =
        rememberLauncherForActivityResult(Contracts.CreateDocument("application/octet-stream")) {
            uri ->
            if (uri != null)
                s.runTask {
                    val data = pack(s.book, pw)
                    resolver.openOutputStream(uri)?.use { it.write(data) } ?: error("无法写入文件")
                    pw = ""
                    result = "已导出加密备份"
                }
        }
    val load =
        rememberLauncherForActivityResult(Contracts.OpenDocument()) { uri ->
            if (uri != null)
                s.runTask {
                    val data =
                        resolver.openInputStream(uri)?.use { it.bounded() } ?: error("无法读取文件")
                    candidate =
                        runCatching { unpack(data, pw) }.getOrElse { error("密码错误或备份损坏，当前账本未改动") }
                    pw = ""
                }
        }
    Column(
        Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Panel {
            Label(if (b.backupDir.isBlank()) "自动备份未开启" else "每天自动备份", 17, bold = true)
            Hint("上次自动备份 · " + b.backed.ifBlank { "暂无" })
            if (b.backupDir != "") {
                Hint(android.net.Uri.decode(b.backupDir))
                Chip("停止自动备份") { s.edit { it.copy(backupDir = "") } }
            }
            Hint("使用独立密码加密账单、偏好、聊天记录和报告。API Key 不进入备份。请妥善保存密码，遗失无法找回。")
            Field(pw, "备份密码 · 至少 8 位", hidden = true) { pw = it }
            if (result != "") Label(result, color = p.green)
            if (pw.length >= 8) {
                Action("选择本地目录并开启自动备份") { directory.launch(null) }
                Action("手动导出") { save.launch("SnapTally-" + LocalDate.now() + ".stb") }
                Action("读取备份") { load.launch(arrayOf("*/*")) }
            }
        }
    }
    candidate?.let { n ->
        Sheet("恢复前核对", { candidate = null }) {
            Hint(
                "备份共 " +
                    n.bills.size +
                    " 笔，支出 " +
                    symbol(n.currency) +
                    Totals(n.bills).spent(n.currentBills).money() +
                    "。将替换当前 " +
                    b.bills.size +
                    " 笔账单及设置，需重新配置密钥和自动备份。"
            )
            Action("确认覆盖并恢复") {
                s.runTask {
                    s.restore(n)
                    candidate = null
                    result = "已恢复"
                }
            }
        }
    }
}
