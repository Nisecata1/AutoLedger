package com.autoledger.app

import com.autoledger.app.backup.DolphinXlsxImporter
import com.autoledger.app.data.db.DefaultSeedData
import com.autoledger.app.data.model.BillStatus
import com.autoledger.app.data.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DolphinXlsxImporterTest {
    private fun buildMinimalXlsx(): ByteArray {
        val sharedStringsXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <si><t>金额(元)</t></si>
              <si><t>交易日期</t></si>
              <si><t>收/支</t></si>
              <si><t>收/支类型</t></si>
              <si><t>备注</t></si>
              <si><t>包含图片</t></si>
              <si><t>创建时间</t></si>
              <si><t>支出</t></si>
              <si><t>生存：膳食</t></si>
              <si><t>晚饭，外卖</t></si>
              <si><t>2026-08-19</t></si>
              <si><t>2026-08-19 17:58:36</t></si>
              <si><t>收入</t></si>
              <si><t>交易：二手物品</t></si>
            </sst>
        """.trimIndent()

        val sheet1Xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c>
                  <c r="B1" t="s"><v>1</v></c>
                  <c r="C1" t="s"><v>2</v></c>
                  <c r="D1" t="s"><v>3</v></c>
                  <c r="E1" t="s"><v>4</v></c>
                  <c r="F1" t="s"><v>5</v></c>
                  <c r="G1" t="s"><v>6</v></c>
                </row>
                <row r="2">
                  <c r="A2"><v>16.05</v></c>
                  <c r="B2" t="s"><v>10</v></c>
                  <c r="C2" t="s"><v>7</v></c>
                  <c r="D2" t="s"><v>8</v></c>
                  <c r="E2" t="s"><v>9</v></c>
                  <c r="G2" t="s"><v>11</v></c>
                </row>
                <row r="3">
                  <c r="A3"><v>200</v></c>
                  <c r="B3" t="inlineStr"><is><t>2026-08-18</t></is></c>
                  <c r="C3" t="s"><v>12</v></c>
                  <c r="D3" t="s"><v>13</v></c>
                  <c r="E3" t="inlineStr"><is><t>闲鱼出售自行车，买家自提</t></is></c>
                  <c r="G3" t="inlineStr"><is><t>2026-08-19 21:37:28</t></is></c>
                </row>
                <row r="4">
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(sharedStringsXml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(sheet1Xml.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun parsesSparseRowsChineseCategoriesAndIsIdempotent() {
        val bytes = buildMinimalXlsx()
        val zone = ZoneId.of("Asia/Shanghai")

        val first = DolphinXlsxImporter.parse(
            inputStream = ByteArrayInputStream(bytes),
            existingAccounts = DefaultSeedData.accounts,
            existingCategories = DefaultSeedData.categories,
            zoneId = zone
        )
        val second = DolphinXlsxImporter.parse(
            inputStream = ByteArrayInputStream(bytes),
            existingAccounts = DefaultSeedData.accounts,
            existingCategories = DefaultSeedData.categories,
            zoneId = zone
        )

        assertEquals(1, first.accountsToUpsert.size)
        assertEquals(DolphinXlsxImporter.HISTORY_ACCOUNT_ID, first.accountsToUpsert.first().id)
        assertEquals(2, first.categoriesToUpsert.size)
        assertEquals(2, first.transactionsToUpsert.size)
        assertEquals(0, first.skippedRows)

        val exp = first.transactionsToUpsert[0]
        assertEquals(TransactionType.EXPENSE, exp.type)
        assertEquals(1605L, exp.amountMinor)
        assertEquals("CNY", exp.currency)
        assertEquals(BillStatus.CONFIRMED, exp.status)
        assertEquals("晚饭", exp.merchant)
        assertEquals("晚饭，外卖", exp.note)

        val inc = first.transactionsToUpsert[1]
        assertEquals(TransactionType.INCOME, inc.type)
        assertEquals(20000L, inc.amountMinor)
        assertEquals("闲鱼出售自行车", inc.merchant)
        // Different txDate vs createdAt date => uses txDate at 12:00 local time.
        assertTrue(inc.occurredAtMillis < exp.occurredAtMillis)

        // Deterministic IDs prevent duplicates when re-importing newer exports.
        assertEquals(
            first.transactionsToUpsert.map { it.id },
            second.transactionsToUpsert.map { it.id }
        )
    }
}
