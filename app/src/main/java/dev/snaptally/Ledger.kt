package dev.snaptally

import java.time.*
import java.util.Locale
import java.util.UUID

fun uid() = UUID.randomUUID().toString()

fun cents(input: String): Long? =
    runCatching {
            require(input.trim().matches(Regex("""\d{1,10}(\.\d{1,2})?""")))
            input.trim().toBigDecimal().movePointRight(2).longValueExact()
        }
        .getOrNull()

fun Long.money(group: Boolean = true): String =
    String.format(Locale.US, if (group) "%,.2f" else "%.2f", java.math.BigDecimal.valueOf(this, 2))

val types = listOf("支出", "收入", "划转", "收回", "退款")
val tasks = listOf("记账", "分类", "问答", "回顾")
val baseCats =
    """餐饮食品 日常餐食 做饭食材 水果 零食甜品 咖啡 奶茶 其他饮品
交通出行 公共交通 打车租车 城际出行 用车养车
居住通信 房租 物业水电 维修家政 手机与宽带
日用购物 日用品 服饰鞋包 个护 数码硬件 快递运费
数字服务 AI与算力 软件订阅 云服务 网络工具 游戏
休闲旅行 影音 线下娱乐 住宿 景点门票
学习办公 书籍资料 课程考试 文具耗材 打印
医疗健康 就医 药品 体检疫苗 运动健身
人情往来 红包礼金 礼物 捐赠
保险与费用 保险费 金融手续费
其他 其他
收入 工资 奖金 投资收益 礼金"""
        .lines()
        .flatMap { line ->
            val p = line.split(" ")
            (p.drop(1) + "其他").distinct().map { p.first() + "/" + it.replace("AI与算力", "AI 与算力") }
        }

data class Bill(
    val id: String = uid(),
    val title: String = "",
    val amount: Long = 0,
    val date: String = LocalDate.now().toString(),
    val time: String = LocalTime.now().withNano(0).toString(),
    val kind: String = "支出",
    val cat: String = "其他/其他",
    val tags: String = "",
    val due: Long = 0,
    val link: String = "",
    val flag: String = "",
    val batch: String = "",
    val source: String = "",
    val originalInput: String = "",
    val currency: String = "CNY",
    val conversion: Conversion? = null,
) {
    val group
        get() = cat.substringBefore("/")

    val categoryLabel
        get() = if (sub == "其他" && group != sub) "$group · 其他" else sub.ifBlank { kind }

    val detailLine
        get() =
            time.take(5) +
                " | " +
                originalInput.ifBlank { title }.replace(Regex("""[\r\n]+"""), " ")

    val sub
        get() = cat.substringAfter("/")
}

data class Msg(
    val text: String = "",
    val self: Boolean = false,
    val ids: List<String> = emptyList(),
    val topic: String = "",
    val id: String = uid(),
    val ledgerScope: String? = null,
)

data class Job(
    val text: String = "",
    val at: String = LocalDateTime.now().toString(),
    val id: String = uid(),
    val topic: String = "",
    val error: String = "",
    val home: Boolean = false,
    val currency: String = "CNY",
    val autoConvert: Boolean = false,
)

data class Model(
    val id: String = uid(),
    val name: String = "DeepSeek",
    val url: String = "https://api.deepseek.com",
    val model: String = "deepseek-flash",
    val calls: Int = 0,
    val tokens: Long = 0,
)

data class Report(
    val from: String = "",
    val to: String = "",
    val title: String = "",
    val text: String = "",
    val stale: Boolean = false,
    val currency: String = "CNY",
    val id: String = "",
    val read: Boolean = true,
    val notified: Boolean = true,
    val generatedAt: Long = 0L,
)

data class Book(
    val bills: List<Bill> = emptyList(),
    val chat: List<Msg> = emptyList(),
    val jobs: List<Job> = emptyList(),
    val topic: String = uid(),
    val reports: List<Report> = emptyList(),
    val cats: List<String> = baseCats,
    val off: Set<String> = emptySet(),
    val icons: Map<String, String> = emptyMap(),
    val colors: Map<String, Int> = emptyMap(),
    val rules: Map<String, String> = emptyMap(),
    val aliases: Map<String, String> = emptyMap(),
    val memories: List<String> = emptyList(),
    val forgotten: List<String> = emptyList(),
    val role: String = "米粒",
    val receipt: String = "{项目}，记好啦。",
    val persona: String = "温柔俏皮的记账搭子，惜字如金。日常记账简短回应，适时关心对方，不说教。",
    val avatar: String = "猫",
    val nickname: String = "",
    val theme: Int = 0,
    val auto: Boolean = false,
    val models: List<Model> = listOf(Model()),
    val routes: Map<String, String> = emptyMap(),
    val backupDir: String = "",
    val backed: String = "",
    val start: String = LocalDate.now().toString(),
    val suggestion: CategoryIdea? = null,
    val lastSuggested: Long = 0,
    val declined: Set<String> = emptySet(),
    val largeLimits: Map<String, Long> = emptyMap(),
    val currency: String = "CNY",
    val autoConvert: Boolean = false,
) {
    fun removeMessages(ids: Set<String>) = copy(chat = chat.filterNot { it.id in ids })

    fun active() = cats.filterNot { it in off }

    fun updateBills(list: List<Bill>, affected: List<Bill> = bills + list): Book {
        val refs = affected.map { it.link }.filter { it.isNotEmpty() }.toSet()
        val changed = affected + bills.filter { it.id in refs }
        return copy(
            bills = list,
            suggestion =
                suggestion?.takeIf { idea ->
                    list.any { it.id == idea.bill && it.cat == idea.fallback && it.amount > 0 }
                },
            reports =
                reports.map { r ->
                    if (changed.any { it.currency == r.currency && it.date in r.from..r.to })
                        r.copy(stale = true)
                    else r
                },
        )
    }

    fun save(b: Bill, learn: Boolean = false): Book {
        val old = bills.find { it.id == b.id }
        val rest = bills.filterNot { it.id == b.id }
        require(b.amount > 0 && b.due in 0..b.amount && (b.kind == "支出" || b.due == 0L)) {
            "请核对金额和垫款"
        }
        require(b.currency in currencies && (old == null || old.currency == b.currency)) {
            "请核对记账币种"
        }
        val parent = rest.find { it.id == b.link && it.currency == b.currency }
        val totals = Totals(rest)
        if (b.kind == "收回" || b.kind == "退款") {
            require(
                parent?.kind == "支出" &&
                    b.amount <= if (b.kind == "收回") totals.due(parent) else totals.cost(parent)
            ) {
                "请选择有足够余额的原支出"
            }
        }
        if (rest.any { it.link == b.id })
            require(b.kind == "支出" && totals.due(b) >= 0 && totals.cost(b) >= 0) {
                "已有关联流水，请先核对收回或退款"
            }
        return updateBills(listOf(b) + rest, listOfNotNull(old, b))
            .copy(rules = if (learn) rules + (norm(b.title) to b.cat) else rules)
    }

    fun drop(ids: Set<String>): Book {
        require(bills.none { it.link in ids && it.id !in ids }) { "请先处理关联的退款或还款" }
        return updateBills(bills.filterNot { it.id in ids }, bills.filter { it.id in ids })
    }
}

class Totals(val all: List<Bill>) {
    /** Only categories with real personal spending in the visible six-month range. */
    fun comparisonGroups(month: YearMonth): List<String> {
        val from = month.minusMonths(5).atDay(1).toString()
        val until = month.atEndOfMonth().toString()
        return all.filter { it.date in from..until && cost(it) > 0 }
            .groupBy { it.group }
            .entries
            .sortedByDescending { spent(it.value) }
            .map { it.key }
    }

    private val links = all.filter { it.link.isNotEmpty() && it.amount > 0 }.groupBy { it.link }

    fun due(b: Bill) = b.due - (links[b.id]?.sumOf { if (it.kind == "收回") it.amount else 0L } ?: 0L)

    fun cost(b: Bill) =
        if (b.kind == "支出" && b.amount > 0)
            b.amount - b.due - (links[b.id]?.sumOf { if (it.kind == "退款") it.amount else 0L } ?: 0L)
        else 0L

    fun income(b: Bill) = if (b.kind == "收入") b.amount else 0L

    fun spent(list: List<Bill>) = list.sumOf { cost(it) }

    fun earned(list: List<Bill>) = list.sumOf { income(it) }
}

fun norm(s: String) = s.lowercase().replace(Regex("""[\s，,。！!￥¥]"""), "").trimEnd('元', '块')

private val patterns =
    listOf(
            "网吧|电玩厅|桌游" to "线下娱乐",
            "steam|游戏|王者|原神|手游|皮肤充值" to "游戏",
            "token|deepseek|算力|gpu|openai|gpt|claude|gemini|硅基流动|模型充值|autodl|智谱|api充值|codex|cursor|grok|aiapi" to
                "AI 与算力",
            "奶茶|奈雪的茶|沪上阿姨|喜茶|霸王茶姬|蜜雪|茶百道|古茗" to "奶茶",
            "咖啡|瑞幸|拿铁|美式|星巴克|库迪" to "咖啡",
            "矿泉水|饮料|可乐|汽水|酸奶|牛奶|果汁|买水|瓶水" to "其他饮品",
            "水果|香蕉|西瓜|葡萄|橙子|草莓|梨子" to "水果",
            "零食|蛋糕|甜品|薯片|冰淇|雪糕|冰棍|饼干|巧克力|面包" to "零食甜品",
            "买菜|食材|菜市场|蔬菜|鸡蛋|生鲜" to "做饭食材",
            "地铁|公交|公交卡|单车|公交车|骑行|轻轨|公车" to "公共交通",
            "打车|滴滴|出租|租车|网约车|顺风车" to "打车租车",
            "火车|飞机|机票|高铁|动车|大巴|车票" to "城际出行",
            "停车|加油|充电费|洗车|过路|高速" to "用车养车",
            "房租|租金" to "房租",
            "物业|水费|电费|燃气|水电|网费" to "物业水电",
            "宽带|话费|流量|手机费" to "手机与宽带",
            "服务器|云盘|网盘|域名|云主机" to "云服务",
            "vpn|机场订阅|代理" to "网络工具",
            "软件|订阅|office|notion|会员" to "软件订阅",
            "钢化膜|手机膜|麦克风|手环|电脑|手机|耳机|键盘|显卡|鼠标|硬盘|数据线|数码|充电器" to "数码硬件",
            "衣服|鞋|外套|裤|袜" to "服饰鞋包",
            "超市|日用|纸巾|洗衣|牙膏|洗发" to "日用品",
            "理发|剪头|剪发|护肤|洗面奶" to "个护",
            "快递|运费|邮费" to "快递运费",
            "酒店|住宿|民宿" to "住宿",
            "电影|视频|音乐|b站" to "影音",
            "门票|景区" to "景点门票",
            "唱歌|桌游|ktv" to "线下娱乐",
            "买书|教材|图书" to "书籍资料",
            "打印|复印" to "打印",
            "培训|报名|考试|课程|学费" to "课程考试",
            "买药|药店|感冒药" to "药品",
            "医院|挂号|看病|门诊" to "就医",
            "健身|游泳|羽毛球" to "运动健身",
            "红包|份子|随礼" to "红包礼金",
            "礼物|礼品" to "礼物",
            "手续费" to "金融手续费",
            "保险" to "保险费",
            "工资|薪水" to "工资",
            "奖金" to "奖金",
            "利息|收益" to "投资收益",
            "饭|餐|外卖|食堂|面条|粉|面馆|拉面|牛肉面|烤肉|麻辣|汉堡|麦当劳|肯德基|kfc|炸鸡|火锅|夜宵|烧烤|小吃|麻辣烫|吃|饺|包子|早[点早]|粥|米线|螺蛳|卤|馄饨|披萨|炒面|寿司|鸡排|沙县|拌面|凉皮|煎饼" to
                "日常餐食",
        )
        .map { Regex(it.first) to baseCats.first { c -> c.endsWith("/" + it.second) } }

fun classify(book: Book, b: Bill): Bill {
    if (b.kind !in listOf("收入", "支出")) return b.copy(cat = b.kind)
    val key = norm(b.title)
    val inferred = patterns.firstOrNull { it.first.containsMatchIn(key) }?.second.orEmpty()
    val cat =
        listOfNotNull(
                book.rules[key],
                book.aliases[inferred] ?: inferred,
                b.cat.takeUnless { it == "其他/其他" },
                fallbackFor(
                    if (b.cat.isBlank() || b.cat == "其他/其他") book.aliases[inferred] ?: inferred
                    else b.cat
                ),
                if (b.kind == "收入") "收入/其他" else "其他/其他",
            )
            .firstOrNull {
                it in book.cats && it !in book.off && it.startsWith("收入/") == (b.kind == "收入")
            } ?: "其他/其他"
    val label =
        when {
            cat.endsWith("AI 与算力") ->
                if (Regex("租|gpu|算力|autodl").containsMatchIn(key)) "算力租用" else "Token 充值"
            key.contains("午饭") -> "午餐"
            key.contains("早饭") -> "早餐"
            key.contains("晚饭") -> "晚餐"
            else -> ""
        }
    return b.copy(cat = cat, tags = if (b.tags.isBlank()) label else b.tags)
}

private val value = """(\d+(?:\.\d{1,2})?)"""
private val question =
    Regex(
        "多少|吗|是不是|[?？]|预算|打算|准备|想买|如果|假如|计划|比如|例如|能否|明天|值不值|贵不贵|大概|左右|要不要|应该|不买|没花|不是|别记|不记|查查|查询|还剩|限制|别超过|以后|打算|假设|记住|忘记|忘掉|别忘|上次|上周|上个|前年|最近"
    )

// Check independent evidence before trusting an AI-supplied amount or reimbursement.
fun validateProposal(raw: String, rows: List<Bill>) {
    require(rows.isNotEmpty() && rows.distinctBy { it.id }.size == rows.size) { "请核对明细" }
    require(!Regex("比如|例如|如果|假设|别记|不记|预算|计划|打算|想买").containsMatchIn(raw)) { "无法确认消费是否发生" }
    val numbers =
        Regex("""\d+(?:\.\d+)?""")
            .findAll(raw.replace(Regex("""(?<=\d),(?=\d{3}(?:\D|$))"""), ""))
            .mapNotNull { cents(it.value) }
            .toList()
    if (
        numbers.isNotEmpty() &&
            !Regex("折|优惠|减免|找零|一半|平摊|均摊|[一二三四五六七八九十百千万]+[块元]|[×*]").containsMatchIn(raw)
    ) {
        val remaining = numbers.toMutableList()
        require(rows.filter { it.amount > 0 }.all { remaining.remove(it.amount) }) {
            "金额和原话不一致，请核对"
        }
    }
    rows.forEach { r ->
        require(r.kind in types && r.title.isNotBlank() && r.due in 0..r.amount) { "金额或类型异常" }
        if (r.kind in listOf("收回", "退款")) require(r.link.isNotBlank() && r.amount > 0) { "请核对原账" }
    }
    if (Regex("垫付|代付|报销|转回|还我|朋友还|还款").containsMatchIn(raw)) {
        require(rows.none { it.kind == "收入" }) { "请确认是还款还是新收入" }
    }
}

internal fun parseLocal(
    book: Book,
    input: String,
    at: LocalDateTime,
    explicit: Boolean,
): List<Bill>? {
    val s = input.trim().replace("￥", "").replace("¥", "").replace("。", "")
    if (question.containsMatchIn(s)) return null
    var date = at.toLocalDate()
    fun item(name: String, price: String, kind: String = "支出", due: Long = 0): Bill {
        val amount = cents(price) ?: 0L
        return classify(
            book,
            Bill(
                title = name.trim(),
                currency = book.currency,
                originalInput = input,
                amount = amount,
                kind = kind,
                due = due,
                date = date.toString(),
                time = at.toLocalTime().withNano(0).toString(),
                flag = if (amount == 0L) "待补充" else "",
            ),
        )
    }
    Regex("""(.+?)原价$value[，, ]*优惠$value[，, ]*实付${value}元?""").matchEntire(s)?.destructured?.let {
        (n, _, _, p) ->
        return listOf(item(n, p))
    }
    Regex("""(.+?)我?先付了?${value}元?[，, ]*(?:两人平摊|两人均摊|朋友(?:转回|还了?)${value}元?)""")
        .matchEntire(s)
        ?.destructured
        ?.let { (n, p, r) ->
            val pay = cents(p) ?: return null
            val due = if (r.isEmpty()) pay / 2 else cents(r) ?: return null
            if (due > pay) return null
            val prefix = listOf("昨晚", "昨天", "前天", "今天").firstOrNull { n.startsWith(it) }.orEmpty()
            date =
                date.minusDays(
                    when (prefix) {
                        "前天" -> 2L
                        "昨天",
                        "昨晚" -> 1L
                        else -> 0L
                    }
                )
            val first = item(n.removePrefix(prefix).removeSuffix("我"), p, due = due)
            return if (r.isEmpty()) listOf(first)
            else listOf(first, item("朋友还款", r, "收回").copy(link = first.id))
        }
    Regex("""(朋友还款|朋友还我|收到报销|报销到账|收回垫款|退款|退回)${value}元?""").matchEntire(s)?.destructured?.let {
        (n, p) ->
        val refund = n.startsWith("退")
        val t = Totals(book.bills)
        val a = cents(p) ?: return null
        val parent =
            book.currentBills.singleOrNull { if (refund) t.cost(it) == a else t.due(it) == a }
                ?: return null
        return listOf(item(n, p, if (refund) "退款" else "收回").copy(link = parent.id))
    }
    val result = mutableListOf<Bill>()
    val chunks = s.split(Regex("""[,，;；、\n]+|(?<=\d)\s+(?=[^\d])""")).filter { it.isNotBlank() }
    for (chunk in chunks) {
        var text = chunk.trim()
        for ((k, v) in mapOf("昨天" to 1, "昨晚" to 1, "前天" to 2, "今天" to 0)) {
            if (text.startsWith(k)) {
                date = at.toLocalDate().minusDays(v.toLong())
                text = text.removePrefix(k)
            }
        }
        if (explicit && cents(text) != null) text = "消费" + text
        val m =
            Regex(
                    """([^\d]{1,24}?)\s*(?:花了|花|支出|付款|实付)?\s*(\d+(?:\.\d{1,2})?|[一二三四五六七八九十百]+几|几块)元?块?"""
                )
                .matchEntire(text) ?: return null
        val (name, p) = m.destructured
        if (
            Regex(
                    "垫|报销|还款|退|代付|平摊|aa|先付|借|转给|转回|朋友|上周|上月|前晚|昨|去年|每|改成|不|预|了又|总计|合计|一共|[+/-]|加班|好累|难过|开心|好贵|心疼|终于"
                )
                .containsMatchIn(name.lowercase())
        )
            return null
        val kind =
            when {
                Regex("工资|奖金|收入|利息|收益|薪水").containsMatchIn(name) -> "收入"
                name in listOf("划转", "转入投资账户", "账户互转", "转入余额宝", "转入自己账户") -> "划转"
                else -> "支出"
            }
        val b = item(name, p, kind)
        if (
            b.cat == "其他/其他" &&
                book.rules[norm(name)] == null &&
                !(explicit &&
                    (name.trim() in setOf("花", "花了", "消费", "消费了", "花费", "付款", "支付", "支出", "支付了")))
        )
            return null
        if (b.amount == 0L && !p.contains("几")) return null
        result += b
    }
    return result.takeIf { it.isNotEmpty() }
}
