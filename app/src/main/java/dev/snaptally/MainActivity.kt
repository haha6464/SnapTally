package dev.snaptally

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import java.time.*
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    private var entry by mutableIntStateOf(0)

    override fun onStart() {
        super.onStart()
        entry++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val s = (application as App).store
        setContent {
            val data by s.data.collectAsState()
            val err by s.error.collectAsState()
            val b = data
            if (b == null) {
                Box(
                    Modifier.fillMaxSize().background(Color(0xFFFFF8EC)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(err.ifEmpty { "SnapTally" })
                }
            } else {
                val dark = b.theme == 2 || b.theme == 0 && isSystemInDarkTheme()
                SideEffect {
                    val controller =
                        androidx.core.view.WindowCompat.getInsetsController(
                            window,
                            window.decorView,
                        )
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                    window.navigationBarColor = if (dark) 0xff171310.toInt() else 0xfffff9ed.toInt()
                }
                JournalTheme(dark) {
                    CompositionLocalProvider(
                        LocalBook provides b,
                        LocalStore provides s,
                        LocalTotals provides remember(b.bills) { Totals(b.bills) },
                    ) {
                        Main()
                        ReviewReminder(entry)
                    }
                }
            }
        }
        s.runTask {
            s.ready.await()
            if (s.data.value != null) s.maintain()
        }
    }
}

@Composable
fun JournalTheme(dark: Boolean, content: @Composable () -> Unit) {
    val skin = remember(dark) { Skin(dark) }
    val scheme = if (dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(
        colorScheme =
            scheme.copy(
                primary = skin.accent,
                surfaceTint = skin.accent,
                tertiary = skin.green,
                onTertiary = skin.paper,
                tertiaryContainer = skin.soft,
                onTertiaryContainer = skin.ink,
                errorContainer = skin.soft,
                onErrorContainer = skin.red,
                onPrimary = skin.paper,
                background = skin.paper,
                onBackground = skin.ink,
                surface = skin.paper,
                onSurface = skin.ink,
                surfaceVariant = skin.soft,
                onSurfaceVariant = skin.sub,
                outline = skin.edge,
                secondary = skin.accent,
                onSecondary = skin.paper,
                primaryContainer = skin.tile,
                onPrimaryContainer = skin.ink,
                inverseSurface = skin.ink,
                inverseOnSurface = skin.paper,
                inversePrimary = if (dark) Color(0xff80401e) else Color(0xffffcd90),
                outlineVariant = skin.edge,
                error = skin.red,
                onError = skin.paper,
                secondaryContainer = skin.soft,
                onSecondaryContainer = skin.ink,
            )
    ) {
        CompositionLocalProvider(LocalSkin provides skin, content = content)
    }
}

class Skin(val dark: Boolean) {
    fun tone(light: Long, night: Long) = Color(if (dark) night else light)

    val ink = tone(0xff392616, 0xfffff2de)
    val sub = tone(0xff795d47, 0xffe8d5be)
    val paper = tone(0xfffff9ed, 0xff171310)
    val card = tone(0xfffffdf7, 0xff332a23)
    val soft = tone(0xffffedcd, 0xff564334)
    val edge = tone(0xffdfc7ac, 0xffa58a71)
    val tile = tone(0xffffe9ba, 0xff503521)
    val accent = tone(0xff894218, 0xffffd397)
    val gold = tone(0xffffbd6b, 0xffe89e55)
    val green = tone(0xff33664c, 0xffa7d9b5)
    val palette by lazy {
        if (dark)
            listOf(
                    0xffffb573,
                    0xff8cdbb6,
                    0xffa7c9ff,
                    0xffffaeb5,
                    0xffd0b1fa,
                    0xffffd672,
                    0xff92ddeb,
                    0xfffba181,
                )
                .map { Color(it) }
        else colors
    }
    val red = tone(0xffa12d24, 0xffffb7a4)
}

val LocalSkin = staticCompositionLocalOf { Skin(false) }
val LocalBook = compositionLocalOf<Book> { error("book") }
val LocalStore = staticCompositionLocalOf<Store> { error("store") }
val LocalTotals = compositionLocalOf<Totals> { error("totals") }
val p
    @Composable get() = LocalSkin.current
val book
    @Composable get() = LocalBook.current
val store
    @Composable get() = LocalStore.current
val totals
    @Composable get() = LocalTotals.current
val round = RoundedCornerShape(18.dp)
val pill = RoundedCornerShape(50)
val colors =
    listOf(
            0xffbc6b32,
            0xff568775,
            0xff6685af,
            0xffa6646c,
            0xff9375aa,
            0xffaa8229,
            0xff527a93,
            0xffb75f45,
        )
        .map { Color(it) }

@Composable
fun Label(
    s: String,
    size: Int = 14,
    color: Color = p.ink,
    bold: Boolean = false,
    mod: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
) {
    Text(
        s,
        mod,
        color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        lineHeight = (size * 1.42f).sp,
        style = TextStyle(fontFeatureSettings = "tnum,lnum"),
    )
}

@Composable
fun Heading(text: String) {
    Label(text, 21, bold = true, mod = Modifier.padding(vertical = 8.dp))
}

@Composable
fun Hint(text: String) {
    Label(text, 13, p.sub)
}

@Composable
fun Panel(mod: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        mod.fillMaxWidth()
            .clip(round)
            .background(p.card)
            .border(1.dp, p.edge, round)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun FlowRowX(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun Chip(name: String, selected: Boolean = false, click: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minHeight = 44.dp)
            .clip(pill)
            .background(if (selected) p.accent else p.soft)
            .clickable(onClick = click)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Label(name, 14, if (selected) p.paper else p.accent, selected)
    }
}

@Composable
fun Action(title: String, click: () -> Unit) {
    Button(
        click,
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.paper),
    ) {
        Text(title, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Field(
    value: String,
    name: String,
    hidden: Boolean = false,
    number: Boolean = false,
    set: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        set,
        label = { Text(name) },
        singleLine = hidden || number,
        modifier = Modifier.fillMaxWidth(),
        shape = round,
        colors =
            OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = p.card,
                focusedContainerColor = p.card,
                unfocusedLabelColor = p.sub,
                unfocusedBorderColor = p.edge,
                focusedBorderColor = p.accent,
            ),
        visualTransformation =
            if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType =
                    if (number) KeyboardType.Decimal
                    else if (hidden) KeyboardType.Password else KeyboardType.Text
            ),
    )
}

@Composable
fun Sheet(
    title: String,
    close: () -> Unit,
    compact: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    val s = store
    val err by s.error.collectAsState()
    // Size from the activity. Some dialog windows report space behind the navigation bar.
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * (if (compact) .70f else .82f)
    Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            Modifier.padding(14.dp)
                .widthIn(max = 490.dp)
                .safeDrawingPadding()
                .heightIn(max = maxHeight),
            shape = RoundedCornerShape(24.dp),
            color = p.paper,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(title, 19, bold = true, mod = Modifier.weight(1f))
                    IconButton(close) { Icon(Icons.Default.Close, "关闭") }
                }
                if (err.isNotBlank()) Label(err, 13, p.red)
                Column(
                    Modifier.weight(1f, false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = body,
                )
                footer?.invoke()
            }
        }
    }
}

@Composable
fun Cat(size: Int = 106) {
    val c = p
    Canvas(Modifier.size(size.dp)) {
        drawContext.canvas.save()
        drawContext.canvas.scale(this.size.width / 120f, this.size.height / 120f)
        fun path(s: String, fill: Color? = null, color: Color = c.ink, w: Float = 2.7f) {
            val path = PathParser().parsePathString(s).toPath()
            if (fill != null) drawPath(path, fill)
            if (w > 0)
                drawPath(
                    path,
                    color,
                    style =
                        androidx.compose.ui.graphics.drawscope.Stroke(
                            w,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                )
        }
        path(
            "M14 82Q2 66 13 39L15 14Q17 5 44 24Q61 20 76 24Q103 2 104 12L106 41Q117 59 104 82Z",
            c.card,
        )
        path(
            "M20 16 37 27 19 34ZM99 15 83 27 101 34ZM45 25l4 13 4-14 6 18 6-18 5 13 4-12q-12-4-29 0",
            c.gold,
            w = 0f,
        )
        path("M31 48q4-6 8 0m34 0q5-6 8 0M48 55q4 7 9 0 5 7 9 0M55 51h4l-2 3Z")
        path("M22 55h8m52 0h8", color = Color(0xffee9581), w = 5f)
        path("M17 62 50 69Q58 69 61 74 63 70 69 69L104 61 103 96 62 106 17 97Z", c.gold)
        path("M61 75v30m15-24 14-4")
        path("M19 73Q4 68 8 84t17 0q3-7-6-11ZM99 73Q115 64 112 82T97 87Q90 80 99 73Z", c.card)
        drawContext.canvas.restore()
    }
}

@Composable
fun Avatar(compact: Boolean = false) {
    if (book.avatar == "猫") Cat(if (compact) 22 else 38)
    else
        Box(
            Modifier.size(if (compact) 22.dp else 40.dp).background(p.tile, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Label(book.avatar.take(2), if (compact) 11 else 16)
        }
}

@Composable
fun Hero(
    value: Long,
    income: Long,
    hide: Boolean,
    title: String = "本月支出",
    toggle: (() -> Unit)? = null,
    overview: (() -> Unit)? = null,
) {
    val c = p
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .padding(bottom = 4.dp)
            .drawBehind {
                drawRoundRect(
                    c.ink,
                    topLeft = Offset(0f, 3.dp.toPx()),
                    cornerRadius = CornerRadius(18.dp.toPx()),
                )
            }
            .clip(round)
            .then(
                if (overview != null)
                    Modifier.clickable(onClickLabel = "查看当月统计总览", onClick = overview)
                else Modifier
            )
            .background(c.tile)
            .drawBehind {
                val d = 11.dp.toPx()
                for (i in 0..(size.width / d).toInt()) for (j in
                    0..(size.height / d).toInt()) drawCircle(
                    c.edge.copy(alpha = .6f),
                    .72.dp.toPx(),
                    Offset(i * d, j * d),
                )
            }
            .border(1.4.dp, c.ink, round)
            .padding(16.dp)
    ) {
        val wide = maxWidth > 280.dp
        val unit = symbol(book.currency)
        val cash = if (hide) "••••" else value.money()
        val space = maxWidth.value / LocalDensity.current.fontScale
        val amountSize =
            when {
                cash.length > 13 -> 18
                cash.length > 10 || space < 260 -> 23
                cash.length > 8 || !wide -> 27
                else -> 33
            }
        val drawing =
            (space -
                    maxOf(
                        ((cash.length + unit.length - 1) * .57f + 1f) * amountSize +
                            if (toggle != null) 48 else 0,
                        170f,
                    ))
                .toInt()
                .coerceAtMost(100)
        Column {
            Label(title, 14)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    unit + " " + cash,
                    amountSize,
                    bold = true,
                    mod = Modifier.weight(1f, fill = false),
                )
                if (toggle != null) VisibilityButton(hide, toggle)
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                listOf("收入" to income, "结余" to income - value).forEach { (k, v) ->
                    Column {
                        Hint(k)
                        Label(if (hide) "••••" else v.money(), 15, bold = true)
                    }
                }
            }
        }
        if (drawing >= 55 && income.money().length < 11)
            Box(Modifier.align(Alignment.CenterEnd).rotate(-5f)) { Cat(drawing) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BillRow(b: Bill, onLongClick: (() -> Unit)? = null, edit: ((Bill) -> Unit)?) {
    Row(
        Modifier.fillMaxWidth()
            .clip(round)
            .then(
                if (edit == null) Modifier
                else if (onLongClick == null) Modifier.clickable { edit(b) }
                else Modifier.combinedClickable(onLongClick = onLongClick, onClick = { edit(b) })
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        CategoryStamp(b.cat)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(
                    b.categoryLabel,
                    16,
                    bold = true,
                    lines = 1,
                    mod = Modifier.weight(1f, fill = false),
                )
                if (b.flag.isNotEmpty()) Label("  " + b.flag, 12, p.red, lines = 1)
            }
            Label(b.detailLine, 12, p.sub, lines = 2)
        }
        val positive = b.kind in listOf("收入", "收回", "退款")
        Column(horizontalAlignment = Alignment.End) {
            Label(
                when {
                    b.amount == 0L -> "待补充"
                    else ->
                        (if (positive) "+" else if (b.kind == "划转") "⇄ " else "−") +
                            b.amount.money()
                },
                17,
                if (positive) p.green else p.ink,
                true,
            )
            if (b.currency != book.currency || b.conversion != null) {
                Label(
                    if (b.conversion != null)
                        b.conversion.source +
                            " " +
                            b.conversion.original.money() +
                            " → " +
                            b.currency
                    else b.currency,
                    12,
                    p.accent,
                    true,
                )
            }
            if (totals.due(b) > 0) Label("待收 " + totals.due(b).money(), 12, p.accent)
        }
    }
}

@Composable
fun MonthBar(month: YearMonth, set: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ set(month.minusMonths(1)) }) { Icon(Icons.Default.KeyboardArrowLeft, "上月") }
        Label(
            if (month.year == LocalDate.now().year) month.monthValue.toString() + " 月"
            else month.toString(),
            15,
            bold = true,
            mod = Modifier.clickable { set(YearMonth.now()) },
        )
        IconButton({ set(month.plusMonths(1)) }) { Icon(Icons.Default.KeyboardArrowRight, "下月") }
    }
}

@Composable
fun Main() {
    val b = book
    val s = store
    val t = totals
    var page by rememberSaveable { mutableIntStateOf(0) }
    var settingsStart by rememberSaveable { mutableStateOf("") }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var edit by remember { mutableStateOf<Bill?>(null) }
    var quote by remember { mutableStateOf("") }
    var hide by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val err by s.error.collectAsState()
    val busy by s.busy.collectAsState()
    val quoting by s.quoting.collectAsState()
    val snack = remember { SnackbarHostState() }
    val list = key(month) { rememberLazyListState() }
    val lines =
        remember(b.bills, month) {
            b.bills
                .filter { it.date.startsWith(month.toString()) }
                .sortedByDescending { it.date + it.time }
        }
    val submitting by s.submitting.collectAsState()
    val pending =
        remember(submitting, b.jobs, month) { pendingLines(submitting, b.jobs, month.toString()) }
    var result by remember { mutableStateOf<EntryResult?>(null) }
    val fresh = remember { mutableStateMapOf<String, Boolean>() }
    var selection by remember { mutableStateOf<Set<String>?>(null) }
    var hasReply by remember { mutableStateOf(false) }
    var receipt by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf<Bill?>(null) }
    val scope = rememberCoroutineScope()
    val actions =
        remember(s, snack) {
            LineActions { removed ->
                receipt = ""
                s.runTask {
                    s.change { current ->
                        require(current.bills.any { it == removed }) { "这笔账单已变更，请重新操作" }
                        current.drop(setOf(removed.id))
                    }
                    scope.launch {
                        snack.currentSnackbarData?.dismiss()
                        if (
                            snack.showSnackbar(
                                "已删除一笔明细",
                                "撤销",
                                duration = SnackbarDuration.Short,
                            ) == SnackbarResult.ActionPerformed
                        ) {
                            s.edit { current ->
                                require(current.bills.none { it.id == removed.id }) { "明细已存在" }
                                if (removed.amount == 0L)
                                    current.updateBills(
                                        listOf(removed) + current.bills,
                                        listOf(removed),
                                    )
                                else current.save(removed)
                            }
                        }
                    }
                }
            }
        }
    LaunchedEffect(page, month, search, list.isScrollInProgress) { actions.opened = null }
    fun open(i: Int) {
        settingsStart = ""
        selection = null
        receipt = ""
        result = null
        page = i
        search = ""
        quote = ""
        keyboard?.hide()
    }
    LaunchedEffect(Unit) {
        if (b.auto) {
            open(0)
            delay(200)
            focus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(err) {
        if (err.isNotEmpty()) {
            snack.showSnackbar(err, duration = SnackbarDuration.Short)
            s.error.value = ""
        }
    }
    LaunchedEffect(s) {
        s.completed.collect { entry ->
            if (page != 0) return@collect
            val rows = entry.rows
            val first = rows.firstOrNull()
            if (first != null) {
                month = YearMonth.parse(first.date.take(7))
                search = ""
                rows.forEach { fresh[it.id] = true }
                launch {
                    delay(2100)
                    rows.forEach { fresh.remove(it.id) }
                }
            }
            result = entry
            recent = rows.singleOrNull()
            hasReply = entry.reply.isNotBlank()
            receipt =
                when {
                    hasReply -> entry.reply
                    first == null -> ""
                    rows.size > 1 -> "已拆成 " + rows.size + " 笔明细"
                    first.amount == 0L -> "金额等你补上"
                    else ->
                        s.book.receipt
                            .replace("{项目}", first.title.take(12))
                            .replace("{金额}", symbol(first.currency) + first.amount.money())
                }
        }
    }
    LaunchedEffect(result) {
        val entry = result ?: return@LaunchedEffect
        val row = entry.rows.firstOrNull()
        if (row != null) {
            // Older, explicitly dated transactions may be below several day sections.
            val preceding = lines.takeWhile { it.id != row.id }
            val offset =
                if (preceding.isEmpty()) 0
                else 1 + preceding.size + preceding.distinctBy { it.date }.size
            list.scrollToItem(offset)
        }
        delay(if (entry.reply.isNotBlank()) 5200L else 3900L)
        receipt = ""
        recent = null
    }
    BackHandler(page != 0) { open(0) }
    val tabs = listOf("账单", "聊天", "统计", "设置")
    CompositionLocalProvider(LocalLines provides actions) {
        Scaffold(
            Modifier.imePadding(),
            snackbarHost = { SnackbarHost(snack) { Snackbar(it, shape = round) } },
            bottomBar = {
                Column(Modifier.background(p.paper).navigationBarsPadding()) {
                    if (page <= 1 && selection == null) {
                        if (quoting > 0 && page == 1)
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 5.dp)) {
                                Hint("正在获取参考汇率…")
                            }
                        if (quote.isNotBlank())
                            Row(
                                Modifier.padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Label(
                                    "引用 · " + quote,
                                    13,
                                    p.sub,
                                    mod = Modifier.weight(1f),
                                    lines = 1,
                                )
                                IconButton({ quote = "" }) { Icon(Icons.Default.Close, "取消引用") }
                            }
                        if (page == 0 && receipt.isNotBlank()) {
                            val row = recent
                            EntryNotice(
                                receipt,
                                hasReply,
                                { open(1) },
                                if (row != null && b.bills.any { it.id == row.id })
                                    ({
                                        s.edit { it.drop(setOf(row.id)) }
                                        receipt = ""
                                    })
                                else null,
                            )
                        }
                        b.suggestion?.let { idea -> SuggestionCard(idea) }
                        fun submit() {
                            if (input.isBlank()) return
                            if (page == 0) {
                                receipt = ""
                                result = null
                                search = ""
                                month = YearMonth.now()
                                scope.launch { list.scrollToItem(0) }
                            }
                            s.send(input, quote, home = page == 0)
                            quote = ""
                            input = ""
                            keyboard?.hide()
                        }
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                .fillMaxWidth()
                                .clip(pill)
                                .background(p.card)
                                .border(1.5.dp, p.ink, pill)
                                .padding(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton({ open(if (page == 0) 1 else 0) }) { Avatar() }
                            BasicTextField(
                                input,
                                { input = it.take(2500) },
                                Modifier.weight(1f)
                                    .testTag("entryInput")
                                    .focusRequester(focus)
                                    .padding(horizontal = 5.dp),
                                textStyle = TextStyle(color = p.ink, fontSize = 16.sp),
                                maxLines = 3,
                                cursorBrush = SolidColor(p.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { submit() }),
                                decorationBox = { inner ->
                                    if (input.isEmpty())
                                        Label("记一笔，或和" + b.role + "聊聊", 15, p.sub, lines = 1)
                                    inner()
                                },
                            )
                            FilledIconButton(
                                {
                                    if (input.isBlank()) edit = Bill(currency = b.currency)
                                    else submit()
                                },
                                Modifier.size(46.dp),
                                colors =
                                    IconButtonDefaults.filledIconButtonColors(
                                        containerColor = p.accent,
                                        contentColor = p.paper,
                                    ),
                            ) {
                                Icon(
                                    if (input.isBlank()) Icons.Default.Add
                                    else Icons.Default.KeyboardArrowUp,
                                    if (input.isBlank()) "手动记账" else "发送",
                                )
                            }
                        }
                    }
                    if (WindowInsets.ime.getBottom(LocalDensity.current) == 0)
                        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            tabs.forEachIndexed { i, name ->
                                val color = if (i == page) p.accent else p.sub
                                Column(
                                    Modifier.weight(1f)
                                        .clip(round)
                                        .clickable { open(i) }
                                        .padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        Modifier.width(54.dp)
                                            .height(29.dp)
                                            .background(
                                                if (page == i) p.tile else Color.Transparent,
                                                pill,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        JournalIcon(i, color, page == i)
                                    }
                                    Label(name, 12, color, i == page)
                                }
                            }
                        }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 17.dp)) {
                if (page == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "SnapTally",
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            color = p.accent,
                            fontSize = 23.sp,
                            modifier = Modifier.weight(1f),
                        )
                        MonthBar(month) { target ->
                            search = ""
                            keyboard?.hide()
                            month = target
                        }
                    }
                }
                when (page) {
                    0 ->
                        LazyColumn(Modifier.fillMaxSize().testTag("ledgerList"), state = list) {
                            item {
                                Hero(
                                    t.spent(lines.filter { it.currency == b.currency }),
                                    t.earned(lines.filter { it.currency == b.currency }),
                                    hide,
                                    if (month == YearMonth.now()) "本月支出"
                                    else month.monthValue.toString() + " 月支出",
                                    toggle = { hide = !hide },
                                    overview = { open(2) },
                                )
                                if (lines.any { it.currency != b.currency })
                                    Hint("合计仅含 " + b.currency + "，其他币种可在设置中切换查看")
                                val due = b.currentBills.filter { t.due(it) > 0 }
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label("明细", 18, bold = true, mod = Modifier.weight(1f))
                                    if (due.isNotEmpty())
                                        TextButton({ search = "待收款" }) {
                                            Text(
                                                "待收 " +
                                                    symbol(b.currency) +
                                                    due.sumOf { t.due(it) }.money()
                                            )
                                        }
                                    IconButton({ search = if (search == "") " " else "" }) {
                                        Icon(Icons.Default.Search, "查找账单")
                                    }
                                }
                                if (search != "")
                                    Field(search.trimStart(), "搜索所有月份") {
                                        search = it.ifEmpty { " " }
                                    }
                                if (
                                    search == "" &&
                                        pending.isEmpty() &&
                                        b.models.isEmpty() &&
                                        b.bills.isNotEmpty()
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .clip(round)
                                            .background(p.soft)
                                            .clickable {
                                                open(3)
                                                settingsStart = "模型管理"
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Cat(44)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Label("配置模型 API", 15, p.accent, true)
                                            Hint("开启 AI 记账、聊天和回顾")
                                        }
                                        Icon(
                                            Icons.Default.KeyboardArrowRight,
                                            null,
                                            tint = p.accent,
                                        )
                                    }
                                }
                                if (
                                    lines.isEmpty() &&
                                        pending.isEmpty() &&
                                        search == "" &&
                                        !(b.models.isEmpty() && b.bills.isNotEmpty())
                                ) {
                                    Spacer(Modifier.height(18.dp))
                                    Panel {
                                        if (
                                            b.bills.isEmpty() && b.models.none { s.configured(it) }
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Cat(58)
                                                Spacer(Modifier.width(10.dp))
                                                Column {
                                                    Label("让" + b.role + "帮你记账", 18, bold = true)
                                                    Hint("配置 API Key，开启复杂记账、聊天和消费回顾。")
                                                }
                                            }
                                            Action("配置模型 API") {
                                                open(3)
                                                settingsStart = "模型管理"
                                            }
                                            Hint("也可以直接试试「午饭18，地铁4」，无需配置。")
                                        } else {
                                            Label(
                                                if (b.bills.isEmpty()) "从第一笔开始" else "这个月还没有账单",
                                                18,
                                                bold = true,
                                            )
                                            Hint("输入「午饭18，地铁4」就能记下两笔。")
                                        }
                                    }
                                }
                            }
                            val visible =
                                when (search) {
                                    "" -> lines
                                    "待收款" -> b.currentBills.filter { t.due(it) > 0 }
                                    else ->
                                        b.bills
                                            .filter {
                                                (it.title +
                                                        it.cat +
                                                        it.tags +
                                                        it.date +
                                                        it.flag +
                                                        it.originalInput)
                                                    .contains(search.trim(), true)
                                            }
                                            .sortedByDescending { it.date + it.time }
                                }
                            val entries =
                                (if (search == "") pending else emptyList()) +
                                    visible.map { HomeLine.Saved(it) }
                            entries
                                .groupBy { it.date }
                                .forEach { (day, group) ->
                                    item(key = day) {
                                        DayHeader(
                                            day,
                                            group.mapNotNull { (it as? HomeLine.Saved)?.bill },
                                        )
                                    }
                                    itemsIndexed(group, key = { _, row -> row.id }) { index, row ->
                                        val last = index == group.lastIndex
                                        Column(
                                            Modifier.fillMaxWidth()
                                                .clip(
                                                    RoundedCornerShape(
                                                        bottomStart = if (last) 20.dp else 0.dp,
                                                        bottomEnd = if (last) 20.dp else 0.dp,
                                                    )
                                                )
                                                .background(p.card)
                                        ) {
                                            EntryFrame(
                                                row.id,
                                                row is HomeLine.Waiting || fresh[row.id] == true,
                                            ) {
                                                Box(Modifier.padding(horizontal = 13.dp)) {
                                                    when (row) {
                                                        is HomeLine.Saved ->
                                                            LedgerLine(row.bill) { edit = it }
                                                        is HomeLine.Waiting ->
                                                            PendingEntry(row, busy == row.id)
                                                    }
                                                }
                                            }
                                            if (!last)
                                                HorizontalDivider(
                                                    Modifier.padding(start = 54.dp),
                                                    color = p.edge.copy(alpha = .40f),
                                                )
                                        }
                                    }
                                }
                        }
                    1 ->
                        Chat(
                            selection,
                            {
                                selection = it
                                if (it != null) {
                                    keyboard?.hide()
                                    quote = ""
                                }
                            },
                            search,
                            { search = it },
                            {
                                quote = it
                                focus.requestFocus()
                                keyboard?.show()
                            },
                            { edit = it },
                        )
                    2 -> Stats(month, { month = it }, { edit = it })
                    3 -> Settings(settingsStart)
                }
            }
        }
    }
    edit?.let { row ->
        BillEditor(
            row,
            { edit = null },
            { saved, learn ->
                s.runTask {
                    s.change { it.save(saved, learn) }
                    edit = null
                    receipt = ""
                }
            },
            { edit = it },
        )
    }
}
