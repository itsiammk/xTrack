package com.example.domain.export

import android.content.Context
import androidx.room.withTransaction
import com.example.data.local.AccountEntity
import com.example.data.local.BudgetEntity
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ExpenseItemEntity
import com.example.data.local.LedgerEntryEntity
import com.example.data.local.PersonEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TodoEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.util.DateUtils
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class JsonBackupManager(
    private val context: Context,
    private val db: XTrackDatabase,
    private val prefs: PreferencesRepository
) {
    suspend fun exportToFile(): File {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("accounts", JSONArray().apply {
            db.accountDao().getAll().forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("type", a.type)
                    put("openingBalancePaise", a.openingBalancePaise)
                    put("archived", a.archived)
                })
            }
        })

        root.put("categories", JSONArray().apply {
            db.categoryDao().getAll().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("icon", c.icon)
                    put("colorHex", c.colorHex)
                    put("kind", c.kind)
                    put("isDefault", c.isDefault)
                })
            }
        })

        root.put("people", JSONArray().apply {
            db.personDao().getAll().forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("aliases", p.aliases)
                })
            }
        })

        root.put("transactions", JSONArray().apply {
            db.transactionDao().getAll().forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("type", t.type)
                    put("amountPaise", t.amountPaise)
                    put("accountId", t.accountId)
                    t.toAccountId?.let { put("toAccountId", it) }
                    t.categoryId?.let { put("categoryId", it) }
                    t.personId?.let { put("personId", it) }
                    t.payee?.let { put("payee", it) }
                    t.note?.let { put("note", it) }
                    put("dateEpochDay", t.dateEpochDay)
                    put("createdAt", t.createdAt)
                })
            }
        })

        root.put("expenseItems", JSONArray().apply {
            db.expenseItemDao().getAll().forEach { ei ->
                put(JSONObject().apply {
                    put("id", ei.id)
                    put("transactionId", ei.transactionId)
                    put("name", ei.name)
                    put("amountPaise", ei.amountPaise)
                })
            }
        })

        root.put("ledgerEntries", JSONArray().apply {
            db.ledgerEntryDao().getAll().forEach { le ->
                put(JSONObject().apply {
                    put("id", le.id)
                    put("personId", le.personId)
                    put("kind", le.kind)
                    put("amountPaise", le.amountPaise)
                    put("accountId", le.accountId)
                    put("dateEpochDay", le.dateEpochDay)
                    le.note?.let { put("note", it) }
                    put("createdAt", le.createdAt)
                })
            }
        })

        root.put("recurringRules", JSONArray().apply {
            db.recurringRuleDao().getAll().forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("amountPaise", r.amountPaise)
                    put("accountId", r.accountId)
                    put("categoryId", r.categoryId)
                    put("frequency", r.frequency)
                    put("dayOfPeriod", r.dayOfPeriod)
                    put("nextDueEpochDay", r.nextDueEpochDay)
                    put("active", r.active)
                })
            }
        })

        root.put("buyItems", JSONArray().apply {
            db.buyItemDao().getAll().forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("name", b.name)
                    put("dueType", b.dueType)
                    b.dueEpochDay?.let { put("dueEpochDay", it) }
                    put("done", b.done)
                    put("createdAt", b.createdAt)
                })
            }
        })

        root.put("todos", JSONArray().apply {
            db.todoDao().getAll().forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    t.dueEpochDay?.let { put("dueEpochDay", it) }
                    put("done", t.done)
                    put("createdAt", t.createdAt)
                })
            }
        })

        root.put("reminders", JSONArray().apply {
            db.reminderDao().getAll().forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    put("epochDay", r.epochDay)
                    put("timeOfDay", r.timeOfDay)
                    put("repeat", r.repeat)
                    r.note?.let { put("note", it) }
                    put("done", r.done)
                    put("notifyDayBefore", r.notifyDayBefore)
                    put("createdAt", r.createdAt)
                })
            }
        })

        root.put("budgets", JSONArray().apply {
            db.budgetDao().getAll().forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("categoryId", b.categoryId)
                    put("monthlyLimitPaise", b.monthlyLimitPaise)
                })
            }
        })

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, "xTrack_backup_${DateUtils.formatIsoDate(DateUtils.todayEpochDay())}.json")
        file.writeText(root.toString(2), Charsets.UTF_8)
        prefs.setLastBackupMillis(System.currentTimeMillis())
        return file
    }

    suspend fun importFromJson(rawJson: String, replaceAll: Boolean): Int {
        val root = JSONObject(rawJson)
        var importedCount = 0

        db.withTransaction {
            if (replaceAll) {
                db.expenseItemDao().deleteAll()
                db.transactionDao().deleteAll()
                db.ledgerEntryDao().deleteAll()
                db.recurringRuleDao().deleteAll()
                db.buyItemDao().deleteAll()
                db.todoDao().deleteAll()
                db.reminderDao().deleteAll()
                db.budgetDao().deleteAll()
                db.personDao().deleteAll()
                db.categoryDao().deleteAll()
                db.accountDao().deleteAll()
            }

            val accountIdMap = mutableMapOf<Long, Long>()
            val existingAccounts = db.accountDao().getAll()
            root.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val oldId = o.optLong("id")
                    val name = o.getString("name")
                    val existing = if (!replaceAll) existingAccounts.firstOrNull { it.name.equals(name, true) } else null
                    val newId = existing?.id ?: db.accountDao().insert(
                        AccountEntity(
                            id = if (replaceAll) oldId else 0L,
                            name = name,
                            type = o.optString("type", "BANK"),
                            openingBalancePaise = o.optLong("openingBalancePaise", 0L),
                            archived = o.optBoolean("archived", false)
                        )
                    )
                    accountIdMap[oldId] = newId
                }
            }

            val categoryIdMap = mutableMapOf<Long, Long>()
            val existingCategories = db.categoryDao().getAll()
            root.optJSONArray("categories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val oldId = o.optLong("id")
                    val name = o.getString("name")
                    val kind = o.optString("kind", "EXPENSE")
                    val existing = if (!replaceAll) existingCategories.firstOrNull { it.name.equals(name, true) && it.kind == kind } else null
                    val newId = existing?.id ?: db.categoryDao().insert(
                        CategoryEntity(
                            id = if (replaceAll) oldId else 0L,
                            name = name,
                            icon = o.optString("icon", "other"),
                            colorHex = o.optString("colorHex", "#71717A"),
                            kind = kind,
                            isDefault = o.optBoolean("isDefault", false)
                        )
                    )
                    categoryIdMap[oldId] = newId
                }
            }

            val personIdMap = mutableMapOf<Long, Long>()
            val existingPeople = db.personDao().getAll()
            root.optJSONArray("people")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val oldId = o.optLong("id")
                    val name = o.getString("name")
                    val existing = if (!replaceAll) existingPeople.firstOrNull { it.name.equals(name, true) } else null
                    val newId = existing?.id ?: db.personDao().insert(
                        PersonEntity(
                            id = if (replaceAll) oldId else 0L,
                            name = name,
                            aliases = o.optString("aliases", "")
                        )
                    )
                    personIdMap[oldId] = newId
                }
            }

            val txIdMap = mutableMapOf<Long, Long>()
            val fallbackAcc = db.accountDao().getAll().firstOrNull()?.id ?: 1L
            root.optJSONArray("transactions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val oldId = o.optLong("id")
                    val newId = db.transactionDao().insert(
                        TransactionEntity(
                            id = if (replaceAll) oldId else 0L,
                            type = o.getString("type"),
                            amountPaise = o.getLong("amountPaise"),
                            accountId = accountIdMap[o.optLong("accountId")] ?: fallbackAcc,
                            toAccountId = if (o.has("toAccountId")) accountIdMap[o.optLong("toAccountId")] else null,
                            categoryId = if (o.has("categoryId")) categoryIdMap[o.optLong("categoryId")] else null,
                            personId = if (o.has("personId")) personIdMap[o.optLong("personId")] else null,
                            payee = o.optString("payee", "").ifBlank { null },
                            note = o.optString("note", "").ifBlank { null },
                            dateEpochDay = o.getLong("dateEpochDay"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    txIdMap[oldId] = newId
                    importedCount++
                }
            }

            root.optJSONArray("expenseItems")?.let { arr ->
                val list = mutableListOf<ExpenseItemEntity>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mappedTxId = txIdMap[o.optLong("transactionId")] ?: continue
                    list.add(
                        ExpenseItemEntity(
                            transactionId = mappedTxId,
                            name = o.getString("name"),
                            amountPaise = o.getLong("amountPaise")
                        )
                    )
                }
                if (list.isNotEmpty()) db.expenseItemDao().insertAll(list)
            }

            root.optJSONArray("ledgerEntries")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pid = personIdMap[o.optLong("personId")] ?: continue
                    db.ledgerEntryDao().insert(
                        LedgerEntryEntity(
                            personId = pid,
                            kind = o.getString("kind"),
                            amountPaise = o.getLong("amountPaise"),
                            accountId = accountIdMap[o.optLong("accountId")] ?: fallbackAcc,
                            dateEpochDay = o.getLong("dateEpochDay"),
                            note = o.optString("note", "").ifBlank { null },
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    importedCount++
                }
            }

            root.optJSONArray("buyItems")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.buyItemDao().insert(
                        BuyItemEntity(
                            name = o.getString("name"),
                            dueType = o.optString("dueType", "NONE"),
                            dueEpochDay = if (o.has("dueEpochDay")) o.optLong("dueEpochDay") else null,
                            done = o.optBoolean("done", false),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    importedCount++
                }
            }

            root.optJSONArray("todos")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.todoDao().insert(
                        TodoEntity(
                            title = o.getString("title"),
                            dueEpochDay = if (o.has("dueEpochDay")) o.optLong("dueEpochDay") else null,
                            done = o.optBoolean("done", false),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    importedCount++
                }
            }

            root.optJSONArray("reminders")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.reminderDao().insert(
                        ReminderEntity(
                            title = o.getString("title"),
                            epochDay = o.getLong("epochDay"),
                            timeOfDay = o.optString("timeOfDay", "09:00"),
                            repeat = o.optString("repeat", "NONE"),
                            note = o.optString("note", "").ifBlank { null },
                            done = o.optBoolean("done", false),
                            notifyDayBefore = o.optBoolean("notifyDayBefore", true),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    importedCount++
                }
            }

            root.optJSONArray("budgets")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cid = categoryIdMap[o.optLong("categoryId")] ?: continue
                    val existing = db.budgetDao().getForCategory(cid)
                    db.budgetDao().upsert(
                        BudgetEntity(
                            id = existing?.id ?: 0L,
                            categoryId = cid,
                            monthlyLimitPaise = o.getLong("monthlyLimitPaise")
                        )
                    )
                }
            }

            root.optJSONArray("recurringRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val cid = categoryIdMap[o.optLong("categoryId")] ?: continue
                    db.recurringRuleDao().insert(
                        RecurringRuleEntity(
                            title = o.getString("title"),
                            amountPaise = o.getLong("amountPaise"),
                            accountId = accountIdMap[o.optLong("accountId")] ?: fallbackAcc,
                            categoryId = cid,
                            frequency = o.optString("frequency", "MONTHLY"),
                            dayOfPeriod = o.optInt("dayOfPeriod", 1),
                            nextDueEpochDay = o.getLong("nextDueEpochDay"),
                            active = o.optBoolean("active", true)
                        )
                    )
                }
            }
        }
        return importedCount
    }
}
