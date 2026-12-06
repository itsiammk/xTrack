package com.example.domain.export

import android.content.Context
import com.example.data.local.TransactionType
import com.example.data.local.XTrackDatabase
import com.example.domain.util.DateUtils
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a genuine multi-sheet OOXML .xlsx workbook without heavy external dependencies.
 * Styles: 0=Normal, 1=Bold header, 2=INR Indian grouped number, 3=Excel date (dd-mmm-yyyy).
 */
class ExcelExporter(
    private val context: Context,
    private val db: XTrackDatabase
) {
    sealed interface Cell {
        data class Text(val v: String, val bold: Boolean = false) : Cell
        data class MoneyRupees(val paise: Long) : Cell
        data class ExcelDate(val epochDay: Long) : Cell
    }

    private data class SheetData(val name: String, val rows: List<List<Cell>>)

    suspend fun export(startEpochDay: Long?, endEpochDay: Long?): File {
        val accounts = db.accountDao().getAll().associateBy { it.id }
        val categories = db.categoryDao().getAll().associateBy { it.id }
        val people = db.personDao().getAll().associateBy { it.id }
        val allTx = if (startEpochDay != null && endEpochDay != null) {
            db.transactionDao().getInRange(startEpochDay, endEpochDay)
        } else {
            db.transactionDao().getAll()
        }
        val allExpenseItems = db.expenseItemDao().getAll().groupBy { it.transactionId }
        val ledger = if (startEpochDay != null && endEpochDay != null) {
            db.ledgerEntryDao().getInRange(startEpochDay, endEpochDay)
        } else {
            db.ledgerEntryDao().getAll()
        }
        val allLedgerForBalances = db.ledgerEntryDao().getAll()
        val buyItems = db.buyItemDao().getAll()
        val todos = db.todoDao().getAll()
        val reminders = db.reminderDao().getAll()

        // 1. Expenses (one row per line item if present)
        val expenseRows = mutableListOf(
            header("Date", "Category", "Item / Payee", "Amount (INR)", "Account", "Note")
        )
        allTx.filter { it.type == TransactionType.EXPENSE }.forEach { tx ->
            val items = allExpenseItems[tx.id].orEmpty()
            val cat = categories[tx.categoryId]?.name ?: "Uncategorized"
            val acc = accounts[tx.accountId]?.name ?: ""
            if (items.isEmpty()) {
                expenseRows.add(
                    listOf(
                        Cell.ExcelDate(tx.dateEpochDay),
                        Cell.Text(cat),
                        Cell.Text(tx.payee ?: tx.note ?: cat),
                        Cell.MoneyRupees(tx.amountPaise),
                        Cell.Text(acc),
                        Cell.Text(tx.note.orEmpty())
                    )
                )
            } else {
                items.forEach { li ->
                    expenseRows.add(
                        listOf(
                            Cell.ExcelDate(tx.dateEpochDay),
                            Cell.Text(cat),
                            Cell.Text(li.name),
                            Cell.MoneyRupees(li.amountPaise),
                            Cell.Text(acc),
                            Cell.Text(tx.note.orEmpty())
                        )
                    )
                }
            }
        }

        // 2. Income
        val incomeRows = mutableListOf(header("Date", "Category", "Amount (INR)", "Account", "Note"))
        allTx.filter { it.type == TransactionType.INCOME }.forEach { tx ->
            incomeRows.add(
                listOf(
                    Cell.ExcelDate(tx.dateEpochDay),
                    Cell.Text(categories[tx.categoryId]?.name ?: "Income"),
                    Cell.MoneyRupees(tx.amountPaise),
                    Cell.Text(accounts[tx.accountId]?.name ?: ""),
                    Cell.Text(tx.note.orEmpty())
                )
            )
        }

        // 3. Transfers
        val transferRows = mutableListOf(header("Date", "From Account", "To Account", "Amount (INR)", "Note"))
        allTx.filter { it.type == TransactionType.TRANSFER }.forEach { tx ->
            transferRows.add(
                listOf(
                    Cell.ExcelDate(tx.dateEpochDay),
                    Cell.Text(accounts[tx.accountId]?.name ?: ""),
                    Cell.Text(accounts[tx.toAccountId]?.name ?: ""),
                    Cell.MoneyRupees(tx.amountPaise),
                    Cell.Text(tx.note.orEmpty())
                )
            )
        }

        // 4. Ledger
        val ledgerRows = mutableListOf(header("Date", "Person", "Kind", "Amount (INR)", "Account", "Note"))
        ledger.forEach { le ->
            ledgerRows.add(
                listOf(
                    Cell.ExcelDate(le.dateEpochDay),
                    Cell.Text(people[le.personId]?.name ?: "Unknown"),
                    Cell.Text(le.kind),
                    Cell.MoneyRupees(le.amountPaise),
                    Cell.Text(accounts[le.accountId]?.name ?: ""),
                    Cell.Text(le.note.orEmpty())
                )
            )
        }

        // 5. People Balances
        val balances = mutableMapOf<Long, Long>()
        allLedgerForBalances.forEach { le ->
            val delta = when (le.kind) {
                "LEND", "REPAY_PAID" -> le.amountPaise
                "BORROW", "REPAY_RECEIVED" -> -le.amountPaise
                else -> 0L
            }
            balances[le.personId] = (balances[le.personId] ?: 0L) + delta
        }
        val peopleRows = mutableListOf(header("Person", "Net Balance (INR)", "Status"))
        people.values.sortedBy { it.name }.forEach { p ->
            val bal = balances[p.id] ?: 0L
            val status = when {
                bal > 0L -> "Owes you"
                bal < 0L -> "You owe"
                else -> "Settled"
            }
            peopleRows.add(listOf(Cell.Text(p.name), Cell.MoneyRupees(bal), Cell.Text(status)))
        }

        // 6. Buy List
        val buyRows = mutableListOf(header("Item", "Due", "Date", "Status"))
        buyItems.forEach { b ->
            buyRows.add(
                listOf(
                    Cell.Text(b.name),
                    Cell.Text(b.dueType),
                    b.dueEpochDay?.let { Cell.ExcelDate(it) } ?: Cell.Text(""),
                    Cell.Text(if (b.done) "Done" else "Pending")
                )
            )
        }

        // 7. To-do
        val todoRows = mutableListOf(header("Title", "Due Date", "Status"))
        todos.forEach { t ->
            todoRows.add(
                listOf(
                    Cell.Text(t.title),
                    t.dueEpochDay?.let { Cell.ExcelDate(it) } ?: Cell.Text(""),
                    Cell.Text(if (t.done) "Done" else "Pending")
                )
            )
        }

        // 8. Reminders
        val remRows = mutableListOf(header("Title", "Date", "Time", "Repeat", "Status", "Note"))
        reminders.forEach { r ->
            remRows.add(
                listOf(
                    Cell.Text(r.title),
                    Cell.ExcelDate(r.epochDay),
                    Cell.Text(r.timeOfDay),
                    Cell.Text(r.repeat),
                    Cell.Text(if (r.done) "Done" else "Active"),
                    Cell.Text(r.note.orEmpty())
                )
            )
        }

        // 9. Monthly Summary (totals per category per month)
        val summaryRows = mutableListOf(header("Month", "Category", "Type", "Total (INR)"))
        val grouped = allTx.filter { it.type != TransactionType.TRANSFER }
            .groupBy { Triple(DateUtils.formatMonthKey(it.dateEpochDay), categories[it.categoryId]?.name ?: "Other", it.type) }
            .entries.sortedWith(compareBy({ it.key.first }, { it.key.third }, { it.key.second }))
        grouped.forEach { (key, list) ->
            summaryRows.add(
                listOf(
                    Cell.Text(key.first),
                    Cell.Text(key.second),
                    Cell.Text(key.third),
                    Cell.MoneyRupees(list.sumOf { it.amountPaise })
                )
            )
        }

        val sheets = listOf(
            SheetData("Expenses", expenseRows),
            SheetData("Income", incomeRows),
            SheetData("Transfers", transferRows),
            SheetData("Ledger", ledgerRows),
            SheetData("People Balances", peopleRows),
            SheetData("Buy List", buyRows),
            SheetData("To-do", todoRows),
            SheetData("Reminders", remRows),
            SheetData("Monthly Summary", summaryRows)
        )

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val fileName = "xTrack_${DateUtils.formatIsoDate(DateUtils.todayEpochDay())}.xlsx"
        val outFile = File(exportDir, fileName)
        writeWorkbook(outFile, sheets)
        return outFile
    }

    private fun header(vararg labels: String): List<Cell> = labels.map { Cell.Text(it, bold = true) }

    private fun writeWorkbook(outFile: File, sheets: List<SheetData>) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zip ->
            zipEntry(zip, "[Content_Types].xml", contentTypesXml(sheets.size))
            zipEntry(zip, "_rels/.rels", rootRelsXml())
            zipEntry(zip, "xl/workbook.xml", workbookXml(sheets))
            zipEntry(zip, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            zipEntry(zip, "xl/styles.xml", stylesXml())
            sheets.forEachIndexed { idx, sheet ->
                zipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheetXml(sheet))
            }
        }
    }

    private fun zipEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun workbookXml(sheets: List<SheetData>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { idx, s ->
            append("""<sheet name="${escapeXml(s.name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    private fun stylesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="2">""" +
            """<numFmt numFmtId="164" formatCode="[&gt;=10000000]##\,##\,##\,##0.00;[&gt;=100000]##\,##\,##0.00;##,##0.00"/>""" +
            """<numFmt numFmtId="165" formatCode="dd-mmm-yyyy"/>""" +
            """</numFmts>""" +
            """<fonts count="2">""" +
            """<font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="4">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """</cellXfs>""" +
            """</styleSheet>"""

    private fun sheetXml(sheet: SheetData): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        sheet.rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colLetter(cIdx)}$rowNum"
                when (cell) {
                    is Cell.Text -> {
                        val s = if (cell.bold) "1" else "0"
                        append("""<c r="$ref" t="inlineStr" s="$s"><is><t>${escapeXml(cell.v)}</t></is></c>""")
                    }
                    is Cell.MoneyRupees -> {
                        val num = cell.paise / 100.0
                        append("""<c r="$ref" s="2"><v>$num</v></c>""")
                    }
                    is Cell.ExcelDate -> {
                        val serial = DateUtils.toExcelSerialDate(cell.epochDay)
                        append("""<c r="$ref" s="3"><v>$serial</v></c>""")
                    }
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun colLetter(idx: Int): String {
        var n = idx
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = n / 26 - 1
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
