package dev.snaptally

import com.google.gson.Gson
import java.io.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.*
import java.util.zip.ZipInputStream
import javax.crypto.*
import javax.crypto.spec.*
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

val gson = Gson()

fun ByteArray.hashId() =
    MessageDigest.getInstance("SHA-256").digest(this).take(12).joinToString("") {
        "%02x".format(it)
    }

fun InputStream.bounded(max: Int = 25_000_000): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        require(out.size() + n <= max) { "文件过大" }
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun parseSheet(
    data: ByteArray,
    strings: MutableList<String>,
    shared: Boolean = false,
): List<Map<String, String>> {
    val rows = mutableListOf<Map<String, String>>()
    require(!String(data, Charsets.UTF_8).contains("<!DOCTYPE", true))
    val factory = SAXParserFactory.newInstance()
    factory.isNamespaceAware = true
    factory
        .newSAXParser()
        .parse(
            ByteArrayInputStream(data),
            object : DefaultHandler() {
                var row = mutableMapOf<String, String>()
                val value = StringBuilder()
                var col = ""
                var index = false
                var read = false

                override fun resolveEntity(publicId: String?, systemId: String?) =
                    throw IOException("外部引用")

                override fun startElement(uri: String, name: String, q: String, a: Attributes) {
                    when (name) {
                        "row" -> row = mutableMapOf()
                        "si" -> value.clear()
                        "c" -> {
                            col = a.getValue("r").takeWhile { it.isLetter() }
                            index = a.getValue("t") == "s"
                            value.clear()
                        }
                        "v",
                        "t" -> read = true
                    }
                }

                override fun characters(s: CharArray, start: Int, n: Int) {
                    if (read) value.append(s, start, n)
                }

                override fun endElement(uri: String, name: String, q: String) {
                    when (name) {
                        "v",
                        "t" -> read = false
                        "si" -> if (shared) strings += value.toString()
                        "c" ->
                            row[col] =
                                if (index) strings[value.toString().toInt()] else value.toString()
                        "row" -> if (row.values.any { it.isNotBlank() }) rows += row
                    }
                }
            },
        )
    return rows
}

private val legacyGroups =
    mapOf(
        "餐饮" to "餐饮食品",
        "购物" to "日用购物",
        "交通" to "交通出行",
        "住房" to "居住通信",
        "休闲娱乐" to "休闲旅行",
        "保险理财" to "保险与费用",
        "资金往来" to "人情往来",
    )

// Re-apply a prepared file to a prior import only by matching original rows.
fun Book.categoryChanges(reviewed: List<Bill>): List<Bill> {
    val paths =
        reviewed
            .groupBy { it.source }
            .mapValues { entry -> entry.value.map { it.cat }.distinct().singleOrNull() }
    return bills
        .filter { it.batch == reviewed.first().batch && it.kind in types.take(2) }
        .mapNotNull { old ->
            val path = paths[old.source] ?: return@mapNotNull null
            if (path == old.cat || path.startsWith("收入/") != (old.kind == "收入")) null
            else
                old.copy(
                    cat = path,
                    flag = old.flag.split(" · ").filterNot { it == "分类待核" }.joinToString(" · "),
                )
        }
}

fun Book.applyChanges(preview: List<Bill>): Book {
    val changes = preview.associateBy { it.id }
    val updated =
        bills.map { old ->
            val replacement = changes[old.id] ?: return@map old
            require(
                old.source == replacement.source &&
                    old.batch == replacement.batch &&
                    old.kind == replacement.kind &&
                    replacement.cat in active()
            ) {
                "账本已变化，请重新读取"
            }
            old.copy(
                cat = replacement.cat,
                flag = old.flag.split(" · ").filterNot { it == "分类待核" }.joinToString(" · "),
            )
        }
    require(bills.count { it.id in changes } == changes.size) { "账本已变化，请重新读取" }
    return updateBills(updated, preview)
}

// A prepared ledger pairs the unmodified export with one reviewed path per source row.
fun importSheet(bytes: ByteArray, book: Book): List<Bill> {
    if (!bytes.take(4).toByteArray().contentEquals("STL1".toByteArray()))
        return readExport(bytes, book, null)
    val stream = DataInputStream(bytes.inputStream())
    stream.skipBytes(4)
    val size = stream.readInt()
    require(size in 1..2_000_000 && size < stream.available()) { "分类清单长度异常" }
    val manifest = ByteArray(size).also { stream.readFully(it) }
    val obj = org.json.JSONObject(String(manifest, Charsets.UTF_8))
    val original = stream.readBytes()
    require(obj.getString("batch") == original.hashId()) { "分类清单和源文件不匹配" }
    val paths = obj.getJSONArray("paths")
    val reviewed = List(paths.length()) { paths.getString(it) }
    return readExport(original, book, reviewed)
}

private fun readExport(data: ByteArray, book: Book, reviewed: List<String>?): List<Bill> {
    val hash = data.hashId()
    require(book.bills.none { it.batch == hash }) { "该文件已经导入" }
    val xml = mutableMapOf<String, ByteArray>()
    var remaining = 32_000_000
    ZipInputStream(data.inputStream()).use { z ->
        while (true) {
            val e = z.nextEntry ?: break
            val bytes = z.bounded(remaining)
            remaining -= bytes.size
            if (e.name == "xl/sharedStrings.xml" || e.name.startsWith("xl/worksheets/sheet"))
                xml[e.name] = bytes
        }
    }
    val strings = mutableListOf<String>()
    xml.remove("xl/sharedStrings.xml")?.let { parseSheet(it, strings, true) }
    val sheets = xml.values.map { parseSheet(it, strings) }
    val rows =
        sheets.firstOrNull {
            it.firstOrNull()?.get("L") == "备注" && it.first()["D"] == "金额" && it.first()["C"] == "类型"
        } ?: error("请选择咔皮收支账单 XLSX")
    require(sheets.none { it !== rows && it.size > 1 }) { "存在其他非空工作表，请分表导入收支账单" }
    require(reviewed == null || reviewed.size == rows.size - 1) { "分类数量与账单不符" }
    val enabled = book.active().toSet()
    val seen =
        book.bills
            .filter { it.currency == "CNY" }
            .map { listOf(it.date, it.time, it.amount.toString(), it.kind) }
            .toMutableSet()
    return rows
        .drop(1)
        .mapIndexed { i, r ->
            val date =
                runCatching { LocalDate.parse(r["A"]).toString() }.getOrNull()
                    ?: error("第" + (i + 2) + "行日期异常")
            val kind = r["C"].orEmpty()
            val amount = cents(r["D"].orEmpty().removePrefix("-")) ?: error("第" + (i + 2) + "行金额异常")
            val time = r["B"].orEmpty()
            require(amount > 0 && kind in types.take(2)) { "请检查第" + (i + 2) + "行的方向或金额" }
            val title = r["L"].orEmpty().ifBlank { r["F"].orEmpty().ifBlank { "未命名" } }
            val originalGroup = legacyGroups[r["E"]] ?: r["E"].orEmpty()
            val raw =
                Bill(
                    title = title,
                    cat = fallbackFor(originalGroup),
                    originalInput = r["L"].orEmpty(),
                    amount = amount,
                    date = date,
                    time = time,
                    kind = kind,
                    tags = r["G"].orEmpty(),
                    batch = hash,
                    source = gson.toJson(r),
                )
            val b =
                if (reviewed == null) classify(book, raw)
                else {
                    val path = reviewed[i]
                    val category = if (path in book.cats) path else book.aliases[path] ?: path
                    val line = "第" + (i + 2) + "行"
                    require(category in book.cats) { "$line 缺少分类「$category」，请在分类与偏好中新增" }
                    require(category in enabled) { "$line 分类「$category」已停用，请在分类与偏好中恢复使用" }
                    require(category.startsWith("收入/") == (kind == "收入")) {
                        "$line 分类「$category」与收支方向不符"
                    }
                    raw.copy(cat = category)
                }
            val flags =
                listOfNotNull(
                    if (!seen.add(listOf(date, time, amount.toString(), kind))) "疑似重复" else null,
                    if (reviewed == null && b.cat == "其他/其他") "分类待核" else null,
                    if (
                        r["I"] == "否" ||
                            Regex("代付|报销|垫|转账|退[款回]|退还|押金|平摊|AA|提现|^投资", RegexOption.IGNORE_CASE)
                                .containsMatchIn(title)
                    )
                        "口径待核"
                    else null,
                    if (date > LocalDate.now().toString() || amount >= 1_000_000L) "日期或金额待核"
                    else null,
                )
            b.copy(flag = flags.joinToString(" · "))
        }
        .also { require(it.isNotEmpty()) { "没有可导入的明细" } }
}

private fun backupKey(password: String, salt: ByteArray): SecretKey {
    require(password.length >= 8) { "备份密码至少 8 位" }
    val spec = PBEKeySpec(password.toCharArray(), salt, 210000, 256)
    return SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,
        "AES",
    )
}

fun pack(book: Book, password: String): ByteArray {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, backupKey(password, salt))
    val content = gson.toJson(book.copy(backupDir = "", backed = "")).toByteArray()
    require(content.size < 24_000_000) { "备份超过容量限制" }
    return "ST01".toByteArray() + salt + cipher.iv + cipher.doFinal(content)
}

fun unpack(bytes: ByteArray, password: String): Book {
    require(bytes.size > 48 && String(bytes, 0, 4) == "ST01") { "不支持的备份格式" }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(
        Cipher.DECRYPT_MODE,
        backupKey(password, bytes.copyOfRange(4, 20)),
        GCMParameterSpec(128, bytes, 20, 12),
    )
    val restored =
        gson.fromJson(
            String(cipher.doFinal(bytes, 32, bytes.size - 32), Charsets.UTF_8),
            Book::class.java,
        )
    require(
        restored.bills.distinctBy { it.id }.size == restored.bills.size &&
            restored.cats.isNotEmpty()
    )
    return restored.copy(backupDir = "", backed = "").upgradeLedger()
}
