package dev.snaptally

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

val currencies =
    linkedMapOf(
        "CNY" to "人民币",
        "HKD" to "港币",
        "USD" to "美元",
        "EUR" to "欧元",
        "JPY" to "日元",
        "GBP" to "英镑",
        "SGD" to "新加坡元",
    )

fun symbol(code: String) =
    when (code) {
        "CNY" -> "¥"
        "HKD" -> "HK$"
        "USD" -> "US$"
        "GBP" -> "£"
        "EUR" -> "€"
        "SGD" -> "S$"
        else -> code
    }

val Book.currentBills
    get() = bills.filter { it.currency == currency }

private val aliases = buildMap {
    currencies.forEach { (code, name) ->
        put(code, code)
        put(name, code)
    }
    put("HK$", "HKD")
    put("港元", "HKD")
    put("港纸", "HKD")
    put("US$", "USD")
    put("美金", "USD")
    put("$", "USD")
    put("RMB", "CNY")
    put("￥", "CNY")
    put("¥", "CNY")
    put("€", "EUR")
    put("£", "GBP")
    put("日币", "JPY")
    put("新币", "SGD")
    put("S$", "SGD")
}
private val token =
    aliases.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
private const val number = """\d+(?:\.\d+)?"""
private val marked = Regex("""($token)\s*($number)|($number)\s*($token)""", RegexOption.IGNORE_CASE)
private val unsupported =
    Regex(
        """(?:\d\s*(?:台币|新台币|澳元|澳币|加元|加币|泰铢|韩元|韩币|卢布|澳门元|马币|越南盾|瑞郎|[a-zA-Z]{3}\b))|(?:台币|新台币|澳元|澳币|加元|加币|泰铢|韩元|韩币|卢布|澳门元|马币|越南盾|瑞郎|TWD|AUD|CAD|KRW|THB)\s*\d""",
        RegexOption.IGNORE_CASE,
    )

private fun MatchResult.code() = aliases.getValue((groupValues[1] + groupValues[4]).uppercase())

private fun MatchResult.price() = groupValues[2] + groupValues[3]

fun local(book: Book, input: String, at: LocalDateTime): List<Bill>? {
    val raw = input.trim().replace(Regex("""(?<=\d),(?=\d{3}(?:\D|$))"""), "")
    val matches = marked.findAll(raw).toList()
    val plain = marked.replace(raw) { it.price() }
    if (unsupported.containsMatchIn(plain)) return null
    if (matches.isEmpty()) return parseLocal(book, input, at, false)
    val codes = matches.map { it.code() }.distinct()
    val scope = if (codes.size == 1) book.copy(currency = codes.single()) else book
    val rows = parseLocal(scope, plain, at, true) ?: return null
    val units =
        Regex("""($token)\s*$number|$number\s*($token)|$number""", RegexOption.IGNORE_CASE)
            .findAll(raw)
            .map { aliases[(it.groupValues[1] + it.groupValues[2]).uppercase()] ?: book.currency }
            .toList()
    return rows.mapIndexed { index, b ->
        val code =
            when {
                units.size == rows.size -> units[index]
                units.distinct().size == 1 -> units.first()
                else -> return null
            }
        b.copy(currency = code, originalInput = input)
    }
}

// The model extracts original amounts only. Explicit units in the raw text take priority.
fun currencyFor(raw: String, amount: Long, requested: String, base: String): String {
    val text = raw.replace(Regex("""(?<=\d),(?=\d{3}(?:\D|$))"""), "")
    require(!unsupported.containsMatchIn(marked.replace(text) { it.price() })) {
        "暂不支持该币种，请手动换算后记录"
    }
    val matches = marked.findAll(text).toList()
    val exact = matches.filter { cents(it.price()) == amount }.map { it.code() }.distinct()
    val code = requested.ifBlank { base }.uppercase()
    if (exact.size > 1) require(code in exact && requested.isNotBlank()) { "多笔同额，请分别注明币种" }
    require(code in currencies) { "暂不支持该币种，请手动换算后记录" }
    if (exact.size == 1 && Regex(number).findAll(text).count { cents(it.value) == amount } == 1)
        return exact.single()
    require(
        (exact.isEmpty() || code in exact || code == base) &&
            (code == base ||
                matches.any { it.code() == code } ||
                aliases.any { (k, v) -> v == code && text.contains(k, true) })
    ) {
        "请核对币种"
    }
    return code
}

data class Conversion(
    val source: String = "",
    val original: Long = 0,
    val rate: String = "",
    val date: String = "",
    val result: Long = 0,
)

class ExchangeTable(val date: LocalDate, private val rates: Map<String, BigDecimal>) {
    fun convert(b: Bill, target: String): Bill {
        if (b.currency == target || b.amount == 0L) return b
        val rate =
            rates.getValue(target).divide(rates.getValue(b.currency), 12, RoundingMode.HALF_UP)
        fun scale(n: Long) =
            BigDecimal.valueOf(n)
                .multiply(rates.getValue(target))
                .divide(rates.getValue(b.currency), 0, RoundingMode.HALF_UP)
                .longValueExact()
        val amount = scale(b.amount)
        val due = scale(b.due)
        require(amount in 1..999999999999L && (b.due == 0L || due > 0)) { "换算超出记账精度" }
        return b.copy(
            currency = target,
            amount = amount,
            due = due,
            conversion =
                Conversion(
                    b.currency,
                    b.amount,
                    rate.stripTrailingZeros().toPlainString(),
                    date.toString(),
                    amount,
                ),
        )
    }
}

fun parseRates(xml: String, today: LocalDate): ExchangeTable {
    val date =
        LocalDate.parse(Regex("""time=['"](\d{4}-\d{2}-\d{2})['"]""").find(xml)!!.groupValues[1])
    require(date in today.minusDays(7)..today.plusDays(1))
    val quotes =
        Regex("""currency=['"]([A-Z]{3})['"]\s+rate=['"]([\d.]+)['"]""").findAll(xml).associate {
            it.groupValues[1] to it.groupValues[2].toBigDecimal()
        } + ("EUR" to BigDecimal.ONE)
    require(currencies.keys.all { (quotes[it]?.signum() ?: 0) > 0 })
    return ExchangeTable(date, quotes)
}

private object ECB {
    private var cached: Pair<Long, ExchangeTable>? = null

    @Synchronized
    fun latest(): ExchangeTable {
        val now = System.currentTimeMillis()
        cached?.let { if (now - it.first in 0..3600000L) return it.second }
        val conn =
            URL("https://www.ecb.europa.eu/stats/eurofxref/eurofxref-daily.xml").openConnection()
                as HttpsURLConnection
        return try {
            conn.connectTimeout = 4500
            conn.readTimeout = 4500
            conn.instanceFollowRedirects = false
            require(conn.responseCode == 200)
            val table =
                parseRates(
                    conn.inputStream.use { it.bounded(64000).decodeToString() },
                    LocalDate.now(),
                )
            cached = now to table
            table
        } finally {
            conn.disconnect()
        }
    }
}

suspend fun Store.priceRows(
    rows: List<Bill>,
    job: Job,
    quote: () -> ExchangeTable = ECB::latest,
): List<Bill> {
    if (!job.autoConvert || rows.none { it.currency != job.currency && it.amount > 0 }) return rows
    // Keep every linked payment in the same unit, including when the network is unavailable.
    val external =
        rows.filter { it.link.isNotEmpty() && rows.none { p -> p.id == it.link } }.map { it.id }
    return withContext(Dispatchers.IO) {
        quoting.update { it + 1 }
        try {
            val rates = quote()
            rows.map {
                if (
                    it.id in external &&
                        book.bills.any { p -> p.id == it.link && p.currency == it.currency }
                )
                    it
                else rates.convert(it, job.currency)
            }
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = "汇率不可用或金额超出精度，已保留原币，按币种分别统计"
            rows
        } finally {
            quoting.update { it - 1 }
        }
    }
}
