package com.autoledger.app.backup

import com.autoledger.app.data.db.AccountEntity
import com.autoledger.app.data.db.CategoryEntity
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.db.TransactionEntity
import com.autoledger.app.data.model.AccountType
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.Institution
import com.autoledger.app.data.model.SourceChannel
import com.autoledger.app.data.model.TransactionType
import com.autoledger.app.domain.parser.MoneyParser
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class DolphinImportResult(
    val accountsToUpsert: List<AccountEntity>,
    val categoriesToUpsert: List<CategoryEntity>,
    val transactionsToUpsert: List<TransactionEntity>,
    val skippedRows: Int
)

object DolphinXlsxImporter {
    const val HISTORY_ACCOUNT_ID = "acct_dolphin_history"

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)

    fun parse(
        inputStream: InputStream,
        existingAccounts: List<AccountEntity>,
        existingCategories: List<CategoryEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): DolphinImportResult {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.replace('\\', '/')
                    if (name == "xl/sharedStrings.xml" || name.startsWith("xl/worksheets/sheet")) {
                        entries[name] = zip.readBytes()
                    }
                }
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings) ?: emptyList()
        val sheetKey = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .minByOrNull { it }
            ?: error("Excel 文件中未找到工作表 XML（xl/worksheets/sheet1.xml）")

        val rows = parseWorksheetRows(entries.getValue(sheetKey), sharedStrings)
        if (rows.isEmpty()) error("Excel 工作表内容为空")

        val headerRow = rows.first()
        val amountIdx = findColumn(headerRow, "金额")
        val dateIdx = findColumn(headerRow, "交易日期")
        val directionIdx = findColumn(headerRow, "收/支")
        val categoryIdx = findColumn(headerRow, "收/支类型").takeIf { it >= 0 }
            ?: findColumn(headerRow, "分类")
        val noteIdx = findColumn(headerRow, "备注")
        val createdAtIdx = findColumn(headerRow, "创建时间")

        require(amountIdx >= 0 && dateIdx >= 0 && directionIdx >= 0) {
            "未识别到海豚账务标准表头（需包含：金额、交易日期、收/支）"
        }

        val accountsToUpsert = mutableListOf<AccountEntity>()
        if (existingAccounts.none { it.id == HISTORY_ACCOUNT_ID }) {
            accountsToUpsert.add(
                AccountEntity(
                    id = HISTORY_ACCOUNT_ID,
                    name = "海豚账务历史导入",
                    accountType = AccountType.WALLET,
                    institution = Institution.OTHER,
                    defaultCurrency = "CNY",
                    isActive = true,
                    sortOrder = 90
                )
            )
        }

        val categoryByKey = existingCategories
            .associateBy { "${it.direction.name}|${it.name.trim()}" }
            .toMutableMap()
        val newCategories = mutableListOf<CategoryEntity>()
        val transactions = mutableListOf<TransactionEntity>()
        var skipped = 0
        val nowMillis = System.currentTimeMillis()

        for (row in rows.drop(1)) {
            val rawAmount = row.getOrNull(amountIdx).orEmpty().trim()
            val rawDirection = row.getOrNull(directionIdx).orEmpty().trim()
            val rawDate = row.getOrNull(dateIdx).orEmpty().trim()
            if (rawAmount.isEmpty() && rawDirection.isEmpty() && rawDate.isEmpty()) {
                continue
            }

            val amountMinor = MoneyParser.parseMinorUnits(rawAmount)
            val txType = mapDirection(rawDirection)
            val txDate = parseLocalDate(rawDate)
            if (amountMinor == null || txType == null || txDate == null) {
                skipped++
                continue
            }

            val rawCategory = row.getOrNull(categoryIdx).orEmpty().trim()
            val categoryId = if (rawCategory.isNotEmpty()) {
                val catKey = "${txType.name}|$rawCategory"
                val existing = categoryByKey[catKey]
                if (existing != null) {
                    existing.id
                } else {
                    val created = CategoryEntity(
                        id = "cat_dolphin_${sha256Hex(catKey).take(12)}",
                        name = rawCategory,
                        direction = txType,
                        isQuickAction = false,
                        sortOrder = 60
                    )
                    categoryByKey[catKey] = created
                    newCategories.add(created)
                    created.id
                }
            } else {
                when (txType) {
                    TransactionType.EXPENSE -> DefaultSeedData.CAT_EXP_UNCATEGORIZED
                    TransactionType.INCOME -> DefaultSeedData.CAT_INC_OTHER
                    TransactionType.REFUND -> DefaultSeedData.CAT_INC_REFUND
                    TransactionType.TRANSFER -> DefaultSeedData.CAT_TRF_INTERNAL
                }
            }

            val note = row.getOrNull(noteIdx).orEmpty().trim()
            val createdAtStr = if (createdAtIdx >= 0) row.getOrNull(createdAtIdx).orEmpty().trim() else ""
            val createdAtDateTime = parseLocalDateTime(createdAtStr)
            val occurredDateTime = if (createdAtDateTime != null && createdAtDateTime.toLocalDate() == txDate) {
                createdAtDateTime
            } else {
                txDate.atTime(12, 0, 0)
            }
            val occurredAtMillis = occurredDateTime.atZone(zoneId).toInstant().toEpochMilli()
            val createdAtMillis = createdAtDateTime?.atZone(zoneId)?.toInstant()?.toEpochMilli() ?: occurredAtMillis

            val merchant = buildMerchantSummary(note, rawCategory)
            val idSeed = "$occurredAtMillis|${txType.name}|$amountMinor|$rawCategory|$note"
            val txId = "dolphin_${sha256Hex(idSeed).take(24)}"

            transactions.add(
                TransactionEntity(
                    id = txId,
                    type = txType,
                    amountMinor = amountMinor,
                    currency = "CNY",
                    accountId = HISTORY_ACCOUNT_ID,
                    categoryId = categoryId,
                    merchant = merchant,
                    note = note,
                    sourceChannel = SourceChannel.MANUAL,
                    status = BillStatus.CONFIRMED,
                    dedupFingerprint = txId,
                    occurredAtMillis = occurredAtMillis,
                    createdAtMillis = createdAtMillis,
                    updatedAtMillis = nowMillis
                )
            )
        }

        return DolphinImportResult(
            accountsToUpsert = accountsToUpsert,
            categoriesToUpsert = newCategories,
            transactionsToUpsert = transactions,
            skippedRows = skipped
        )
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val doc = parseXml(xmlBytes)
        val siNodes = doc.getElementsByTagName("si")
        val result = ArrayList<String>(siNodes.length)
        for (i in 0 until siNodes.length) {
            val si = siNodes.item(i) as? Element ?: continue
            val tNodes = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until tNodes.length) {
                val t = tNodes.item(j)
                sb.append(t.textContent.orEmpty())
            }
            result.add(sb.toString())
        }
        return result
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val doc = parseXml(xmlBytes)
        val rowNodes = doc.getElementsByTagName("row")
        val rows = ArrayList<List<String>>(rowNodes.length)
        for (i in 0 until rowNodes.length) {
            val rowElem = rowNodes.item(i) as? Element ?: continue
            val cells = rowElem.getElementsByTagName("c")
            val sparse = mutableMapOf<Int, String>()
            var maxCol = -1
            var fallbackCol = 0
            for (j in 0 until cells.length) {
                val cellElem = cells.item(j) as? Element ?: continue
                val ref = cellElem.getAttribute("r")
                val colIdx = if (ref.isNotEmpty()) columnRefToIndex(ref) else fallbackCol
                fallbackCol = colIdx + 1
                if (colIdx > maxCol) maxCol = colIdx
                sparse[colIdx] = readCellValue(cellElem, sharedStrings)
            }
            if (maxCol >= 0) {
                rows.add(List(maxCol + 1) { idx -> sparse[idx].orEmpty() })
            }
        }
        return rows
    }

    private fun readCellValue(cell: Element, sharedStrings: List<String>): String {
        val type = cell.getAttribute("t")
        if (type == "inlineStr") {
            val tNodes = cell.getElementsByTagName("t")
            val sb = StringBuilder()
            for (i in 0 until tNodes.length) {
                sb.append(tNodes.item(i).textContent.orEmpty())
            }
            return sb.toString()
        }
        val vNode = firstChildByTag(cell, "v") ?: return ""
        val raw = vNode.textContent.orEmpty()
        return if (type == "s") {
            val idx = raw.trim().toIntOrNull() ?: return ""
            sharedStrings.getOrNull(idx).orEmpty()
        } else {
            raw
        }
    }

    private fun firstChildByTag(parent: Element, tagName: String): Node? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i)
            if (child.nodeType == Node.ELEMENT_NODE &&
                (child.nodeName == tagName || child.localName == tagName)
            ) {
                return child
            }
        }
        return null
    }

    private fun columnRefToIndex(ref: String): Int {
        var index = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                index = index * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                index = index * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (index - 1).coerceAtLeast(0)
    }

    private fun parseXml(bytes: ByteArray) =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun findColumn(header: List<String>, keyword: String): Int =
        header.indexOfFirst { it.trim().contains(keyword) }

    private fun mapDirection(raw: String): TransactionType? = when {
        raw.contains("支出") -> TransactionType.EXPENSE
        raw.contains("收入") -> TransactionType.INCOME
        raw.contains("退款") -> TransactionType.REFUND
        raw.contains("转账") || raw.contains("还款") -> TransactionType.TRANSFER
        else -> null
    }

    private fun parseLocalDate(raw: String): LocalDate? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val datePart = text.take(10)
        runCatching { return LocalDate.parse(datePart, DATE_FORMATTER) }
        val serial = text.toDoubleOrNull() ?: return null
        return runCatching { EXCEL_EPOCH.plusDays(serial.toLong()) }.getOrNull()
    }

    private fun parseLocalDateTime(raw: String): LocalDateTime? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        runCatching { return LocalDateTime.parse(text.take(19), DATE_TIME_FORMATTER) }
        val serial = text.toDoubleOrNull() ?: return null
        return runCatching {
            val days = serial.toLong()
            val seconds = ((serial - days) * 86_400.0).toLong().coerceIn(0L, 86_399L)
            EXCEL_EPOCH.plusDays(days).atStartOfDay().plusSeconds(seconds)
        }.getOrNull()
    }

    private fun buildMerchantSummary(note: String, fallbackCategory: String): String {
        val clean = note.trim()
        if (clean.isEmpty()) return fallbackCategory
        val firstClause = clean.split('，', ',', '。', ';', '；').firstOrNull().orEmpty().trim()
        val chosen = if (firstClause.isNotEmpty()) firstClause else clean
        return if (chosen.length <= 20) chosen else chosen.take(20)
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val hex = (b.toInt() and 0xFF).toString(16)
                if (hex.length == 1) append('0')
                append(hex)
            }
        }
    }
}
