package dev.snaptally

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.room.Room
import androidx.work.*
import java.security.KeyStore
import java.time.*
import java.util.concurrent.TimeUnit
import javax.crypto.*
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class App : Application() {
    lateinit var store: Store

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        WorkManager.getInstance(this)
            .enqueueUniquePeriodicWork(
                "journal",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<Maintenance>(8, TimeUnit.HOURS).build(),
            )
    }
}

class Maintenance(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = (applicationContext as App).store
        s.ready.await()
        if (s.data.value == null) return Result.failure()
        s.maintain()
        return Result.success()
    }
}

class Retry(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val s = (applicationContext as App).store
        s.ready.await()
        if (s.data.value == null) return Result.failure()
        s.drain()
        return if (s.book.jobs.isNotEmpty() && runAttemptCount < 3) Result.retry()
        else Result.success()
    }
}

data class EntryResult(val job: Job, val rows: List<Bill>, val reply: String)

class Store(
    val ctx: Context,
    private val databaseName: String = "journal.db",
    private val resolveJob: suspend Store.(Job) -> (Book) -> Book = { resolve(it) },
) {
    val submitting = MutableStateFlow<List<Job>>(emptyList())
    val completed = MutableSharedFlow<EntryResult>()
    val toolProgress = MutableStateFlow("")
    val data = MutableStateFlow<Book?>(null)
    val book
        get() = data.value!!

    val error = MutableStateFlow("")
    val busy = MutableStateFlow("")
    val quoting = MutableStateFlow(0)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val queue = Mutex()
    private val maintenance = Mutex()
    private val db = Room.databaseBuilder(ctx, JournalDb::class.java, databaseName).build()
    private val vault =
        ctx.getSharedPreferences(if (databaseName == "journal.db") "keys" else databaseName, 0)

    fun close() {
        scope.cancel()
        db.close()
    }

    private fun item(k: String, value: Any) =
        JournalDb.Item().apply {
            key = k
            json = gson.toJson(value)
        }

    val ready =
        scope.async {
            try {
                val entries = db.items().all()
                val settings =
                    entries
                        .find { it.key == "book" }
                        ?.let { gson.fromJson(it.json, Book::class.java) } ?: Book()
                val list =
                    entries
                        .filter { it.key.startsWith("b:") }
                        .map { gson.fromJson(it.json, Bill::class.java) }
                val loaded = settings.copy(bills = list.sortedByDescending { it.date + it.time })
                change(loaded) { it.upgradeLedger() }
            } catch (e: Exception) {
                error.value = "账本读取失败，请保留应用数据"
            }
        }

    suspend fun change(initial: Book? = null, f: (Book) -> Book) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val prev = initial ?: book
                val next = f(prev)
                if (next !== prev) {
                    val items = mutableListOf(item("book", next.copy(bills = emptyList())))
                    val old = prev.bills.associateBy { it.id }.toMutableMap()
                    next.bills.forEach {
                        if (old.remove(it.id) != it) items += item("b:" + it.id, it)
                    }
                    db.runInTransaction {
                        db.items().put(items)
                        old.keys.chunked(400).forEach {
                            db.items().remove(it.map { id -> "b:" + id })
                        }
                    }
                }
                data.value = next
            }
        }

    fun runTask(block: suspend () -> Unit) =
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                error.value =
                    if (e is IllegalArgumentException || e is IllegalStateException)
                        e.message.orEmpty().take(110)
                    else "操作未完成，请检查文件或网络"
            }
        }

    fun edit(f: (Book) -> Book) = runTask { change(f = f) }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("snap", null) as? SecretKey
            ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                init(
                    KeyGenParameterSpec.Builder(
                            "snap",
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                        )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build()
                )
                generateKey()
            }
    }

    @Synchronized
    fun secret(id: String, value: String? = null): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        if (value != null) {
            c.init(Cipher.ENCRYPT_MODE, key())
            check(
                vault
                    .edit()
                    .putString(
                        id,
                        Base64.encodeToString(c.iv + c.doFinal(value.toByteArray()), Base64.NO_WRAP),
                    )
                    .commit()
            )
            return value
        }
        val s = vault.getString(id, null) ?: return ""
        val b = Base64.decode(s, Base64.NO_WRAP)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12))
        return String(c.doFinal(b, 12, b.size - 12), Charsets.UTF_8)
    }

    fun configured(m: Model) = vault.contains(m.id)

    fun hasAnswerModel(b: Book = book) =
        listOfNotNull(b.model("问答"), b.model("问答", true)).any(::configured)

    fun forgetModelKey(id: String) {
        check(vault.edit().remove(id).commit()) { "密钥清理失败，请重试" }
    }

    suspend fun removeModel(id: String) {
        change { current ->
            if (current.models.none { it.id == id }) return@change current
            forgetModelKey(id)
            current.withoutModel(id)
        }
    }

    suspend fun restore(next: Book) {
        queue.withLock {
            val remap = next.models.associate { it.id to uid() }
            change {
                next.copy(
                    models = next.models.map { it.copy(id = remap.getValue(it.id)) },
                    routes = next.routes.mapValues { remap[it.value].orEmpty() },
                )
            }
            vault.edit().clear().commit()
        }
    }

    suspend fun backup(dir: String, pw: String) {
        val snapshot = book
        val raw = pack(snapshot, pw)
        val u = Uri.parse(dir)
        val root =
            DocumentsContract.buildDocumentUriUsingTree(u, DocumentsContract.getTreeDocumentId(u))
        val uri =
            DocumentsContract.createDocument(
                ctx.contentResolver,
                root,
                "application/octet-stream",
                "SnapTally-" + LocalDateTime.now().toString().take(19).replace(':', '-') + ".stb",
            ) ?: error("无法写入目录")
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(raw) } ?: error("写入失败")
        change { it.copy(backed = LocalDate.now().toString()) }
    }

    suspend fun maintain() =
        maintenance.withLock {
            val now = LocalDate.now()
            if (book.backupDir.isNotEmpty() && book.backed != now.toString()) {
                runCatching { backup(book.backupDir, secret("backup")) }
                    .onFailure { error.value = "自动备份失败，请检查目录权限" }
            }
            if (book.models.none { configured(it) }) return@withLock
            drain()
            val batchTime = System.currentTimeMillis()
            for ((start, kind) in
                listOf(
                    now.minusWeeks(1).with(DayOfWeek.MONDAY) to "周报",
                    now.minusMonths(1).withDayOfMonth(1) to "月报",
                    now.minusYears(1).withDayOfYear(1) to "年报",
                )) {
                val end =
                    when (kind) {
                        "周报" -> start.plusWeeks(1)
                        "月报" -> start.plusMonths(1)
                        else -> start.plusYears(1)
                    }.minusDays(1)
                if (
                    book.reports.none {
                        it.currency == book.currency &&
                            it.from == start.toString() &&
                            it.to == end.toString()
                    } && book.currentBills.any { it.date in start.toString()..end.toString() }
                )
                    runCatching { report(start, end, kind, batchTime) }
                        .onFailure { error.value = "自动回顾待重试" }
            }
        }

    // Publish feedback only after Room commits. A reply may follow any number of bill messages.
    private suspend fun finishEntry(job: Job, update: (Book) -> Book) {
        var event: EntryResult? = null
        change { previous ->
            val next = update(previous)
            if (job.home && next !== previous) {
                val rows = next.bills.take((next.bills.size - previous.bills.size).coerceAtLeast(0))
                val reply =
                    next.chat
                        .drop(previous.chat.size)
                        .lastOrNull { !it.self && it.text.isNotBlank() }
                        ?.text
                        .orEmpty()
                event = EntryResult(job, rows, reply)
            }
            next
        }
        event?.let {
            clearSubmission(job)
            completed.emit(it)
        }
    }

    fun send(input: String, quote: String = "", home: Boolean = false): kotlinx.coroutines.Job {
        val snapshot = book
        val job =
            Job(
                input,
                topic = snapshot.topic,
                currency = snapshot.currency,
                autoConvert = snapshot.autoConvert,
                home = home,
            )
        if (home && input.isNotBlank()) submitting.update { listOf(job) + it }
        return runTask {
            try {
                process(job, snapshot, quote)
            } finally {
                clearSubmission(job)
            }
        }
    }

    private fun clearSubmission(job: Job) {
        if (job.home) submitting.update { list -> list.filterNot { it.id == job.id } }
    }

    private suspend fun process(job: Job, snapshot: Book, quote: String) {
        val input = job.text
        val raw = input.trim()
        if (raw.isBlank()) return
        val now = LocalDateTime.parse(job.at)
        // A trailing query can refer to the transaction entered in the same message.
        val parts = raw.split(Regex("[，,；;。]"))
        val question = parts.last().trim()
        val mixed = quote.isEmpty() && parts.size > 1 && answerLocal(book, question) != null
        val parsed =
            if (quote.isEmpty())
                local(snapshot, if (mixed) parts.dropLast(1).joinToString("，") else raw, now)?.map {
                    it.copy(originalInput = input)
                }
            else null
        if (parsed != null) {
            val local = priceRows(parsed, job)
            finishEntry(job) { b ->
                val updated =
                    local
                        .fold(b) { acc, line ->
                            if (line.amount == 0L)
                                acc.updateBills(listOf(line) + acc.bills, listOf(line))
                            else acc.save(line)
                        }
                        .copy(
                            chat = b.chat + local.map { Msg(ids = listOf(it.id), topic = b.topic) }
                        )
                if (mixed)
                    updated.copy(
                        chat =
                            updated.chat +
                                Msg(question, true, topic = b.topic) +
                                listOfNotNull(answerLocal(updated, question))
                    )
                else updated
            }
            return
        }
        if (raw.startsWith("记住") || raw.startsWith("忘掉") || raw.startsWith("忘记")) {
            val m = raw.drop(2).trim(' ', '：', '，', ':')
            require(m.isNotEmpty()) { "请说明要记住或遗忘的内容" }
            val add = raw.startsWith("记住")
            finishEntry(job) { b ->
                val matches = b.memories.filter { it.contains(m) || m.contains(it) }
                b.copy(
                    memories =
                        if (add) (b.memories + m).distinct() else b.memories - matches.toSet(),
                    forgotten =
                        if (add) b.forgotten - m.memoryId()
                        else (b.forgotten + (matches + m).map { it.memoryId() }).distinct(),
                    chat = b.chat + Msg(if (add) "记住啦。" else "已移除匹配的记忆。", topic = b.topic),
                )
            }
            return
        }
        val q = if (job.home || !hasAnswerModel()) answerLocal(book, raw) else null
        if (q != null && quote.isBlank()) {
            finishEntry(job) { it.copy(chat = it.chat + Msg(raw, true, topic = it.topic) + q) }
            return
        }
        change {
            it.copy(
                jobs =
                    it.jobs +
                        job.copy(
                            text = if (quote.isBlank()) input else "引用「" + quote + "」\n追问：" + raw
                        )
            )
        }
        clearSubmission(job)
        WorkManager.getInstance(ctx)
            .enqueueUniqueWork(
                "network",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<Retry>()
                    .setInitialDelay(60, TimeUnit.SECONDS)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                    )
                    .build(),
            )
        drain(job.id)
    }

    suspend fun drain(only: String? = null) =
        queue.withLock {
            for (j in book.jobs) {
                if (only != null && j.id != only) continue
                if (book.jobs.none { it.id == j.id }) continue
                busy.value = j.id
                try {
                    val result = resolveJob(j)
                    finishEntry(j) { b ->
                        if (b.jobs.none { it.id == j.id }) b
                        else result(b).copy(jobs = b.jobs.filterNot { it.id == j.id })
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    val msg =
                        if (e is IllegalStateException || e is IllegalArgumentException)
                            e.message?.take(75)
                        else null
                    change { b ->
                        b.copy(
                            jobs =
                                b.jobs.map {
                                    if (it.id == j.id) j.copy(error = msg ?: "网络或识别异常，待重试") else it
                                }
                        )
                    }
                } finally {
                    toolProgress.value = ""
                    busy.value = ""
                }
            }
        }
}
