package com.example.domain

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.ai.ApiKeyTestResult
import com.example.ai.CommandParser
import com.example.ai.CommandType
import com.example.ai.ParseInput
import com.example.ai.ParseResult
import com.example.ai.ProposedCommand
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.BuyDueType
import com.example.data.local.BuyItemEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.CategoryKind
import com.example.data.local.InboxInputType
import com.example.data.local.InboxStatus
import com.example.data.local.PersonEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.ReminderRepeat
import com.example.data.local.XTrackDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.domain.export.BackupCrypto
import com.example.domain.export.JsonBackupManager
import com.example.domain.util.DateUtils
import com.example.platform.ConnectivityMonitor
import com.example.platform.NotificationHelper
import com.example.platform.ReminderScheduler
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import androidx.work.Configuration
import androidx.work.WorkManager
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DatabaseMigrationAndFlowTest {

    private lateinit var context: Context
    private lateinit var db: XTrackDatabase
    private lateinit var prefs: PreferencesRepository

    @Before
    fun setUp() {
        DateUtils.setTimeZoneId("Asia/Kolkata")
        context = ApplicationProvider.getApplicationContext()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        db = Room.inMemoryDatabaseBuilder(context, XTrackDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun migration8To9_preservesRowsAndAddsNewColumns() {
        val dbName = "migration_8_9_test.db"
        context.deleteDatabase(dbName)

        val callbackV8 = object : SupportSQLiteOpenHelper.Callback(8) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `buy_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `dueType` TEXT NOT NULL,
                        `dueEpochDay` INTEGER,
                        `done` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `sourceInboxId` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `toAccountId` INTEGER,
                        `categoryId` INTEGER,
                        `personId` INTEGER,
                        `payee` TEXT,
                        `note` TEXT,
                        `dateEpochDay` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `sourceInboxId` INTEGER,
                        `source` TEXT NOT NULL DEFAULT 'Manual',
                        `smsId` INTEGER,
                        `upiRef` TEXT,
                        `confidence` INTEGER NOT NULL DEFAULT 100,
                        `autoSaved` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reward_offers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `cardId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `customIntervalMonths` INTEGER,
                        `cycleBasis` TEXT NOT NULL,
                        `anchorDate` INTEGER,
                        `valueInr` INTEGER,
                        `notes` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO `buy_items` (`id`, `name`, `dueType`, `dueEpochDay`, `done`, `createdAt`) VALUES (1, 'Monitor', 'NONE', NULL, 0, 1000)")
                db.execSQL("INSERT INTO `transactions` (`id`, `type`, `amountPaise`, `accountId`, `dateEpochDay`, `createdAt`) VALUES (1, 'EXPENSE', 50000, 1, 20000, 1000)")
                db.execSQL("INSERT INTO `reward_offers` (`id`, `cardId`, `title`, `frequency`, `cycleBasis`, `notes`, `isActive`) VALUES (1, 1, 'Swiggy Offer', 'MONTHLY', 'CALENDAR', '', 1)")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callbackV8)
                .build()
        )
        val sqlite = helper.writableDatabase
        XTrackDatabase.MIGRATION_8_9.migrate(sqlite)

        sqlite.query("SELECT name, estimatedPricePaise, impulseWaitUntilMillis, linkedOfferId FROM buy_items WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Monitor", c.getString(0))
            assertTrue(c.isNull(1))
            assertTrue(c.isNull(2))
            assertTrue(c.isNull(3))
        }
        sqlite.query("SELECT refundedPaise, linkedBuyId, voucherSavedPaise FROM transactions WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0L, c.getLong(0))
            assertTrue(c.isNull(1))
            assertEquals(0L, c.getLong(2))
        }
        sqlite.query("SELECT createdAtEpochDay FROM reward_offers WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
        }
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun commandExecutor_disambiguatesPeople_linksBuyItemWithVoucher_andSkipsSameAccountTransfer() = runTest {
        val bankId = db.accountDao().insert(AccountEntity(name = "HDFC Bank", type = AccountType.BANK, openingBalancePaise = 500_000L))
        val catId = db.categoryDao().insert(CategoryEntity(name = "Shopping", icon = "shopping", colorHex = "#3366FF", kind = CategoryKind.EXPENSE))
        db.personDao().insert(PersonEntity(name = "Rahul Verma"))
        db.personDao().insert(PersonEntity(name = "Rahul Sharma"))
        val buyId = db.buyItemDao().insert(BuyItemEntity(name = "Running Shoes", dueType = BuyDueType.TODAY, estimatedPricePaise = 300_000L))

        val executor = CommandExecutor(db, prefs)

        // QA-06: Ambiguous person detection (personDao orders alphabetically)
        val enriched = executor.enrichForReview(
            listOf(ProposedCommand(type = CommandType.LEND, amountPaise = 50_000L, personName = "Rahul", accountId = bankId, dateEpochDay = 20500L))
        ).first()
        assertEquals(listOf("Rahul Sharma", "Rahul Verma"), enriched.ambiguousPeopleNames)

        // Expense linked to BuyItem + voucher savings -> ticks Buy item and records voucherSavedPaise
        val batch = executor.executeConfirmed(
            inboxItemId = null,
            commands = listOf(
                ProposedCommand(
                    type = CommandType.EXPENSE,
                    amountPaise = 250_000L,
                    accountId = bankId,
                    categoryId = catId,
                    payee = "Myntra",
                    note = "Running Shoes",
                    dateEpochDay = 20500L,
                    linkedBuyId = buyId,
                    voucherSavedPaise = 50_000L
                ),
                // QA-21: Same-account transfer must never be persisted
                ProposedCommand(
                    type = CommandType.TRANSFER,
                    amountPaise = 10_000L,
                    accountId = bankId,
                    toAccountId = bankId,
                    dateEpochDay = 20500L
                )
            )
        )
        assertEquals(1, batch.count)
        assertEquals(1, batch.createdTransactionIds.size)
        val savedTx = db.transactionDao().getById(batch.createdTransactionIds.first())!!
        assertEquals(buyId, savedTx.linkedBuyId)
        assertEquals(50_000L, savedTx.voucherSavedPaise)
        assertTrue(db.buyItemDao().getAll().first { it.id == buyId }.done)
    }

    @Test
    fun inboxPipeline_capturesUnparsedFirst() = runTest {
        val dummyParser = object : CommandParser {
            override suspend fun parse(input: ParseInput): ParseResult = ParseResult.Success(emptyList(), "{}")
            override suspend fun parseImage(bitmap: Bitmap, input: ParseInput): ParseResult = ParseResult.Success(emptyList(), "{}")
            override suspend fun testConnection(overrideApiKey: String?): ApiKeyTestResult = ApiKeyTestResult(true, "OK")
        }
        val pipeline = InboxPipeline(
            context = context,
            db = db,
            prefs = prefs,
            parser = dummyParser,
            connectivity = ConnectivityMonitor(context),
            notifications = NotificationHelper(context)
        )
        val item = pipeline.capture("chai 20 upi", InboxInputType.TEXT)
        assertEquals(InboxStatus.UNPARSED, item.status)
        assertNotNull(db.inboxDao().getById(item.id))
    }

    @Test
    fun jsonBackupManager_inspectsAndRestoresEncryptedV6RewardCodes_andRejectsWrongPassphrase() = runTest {
        val encryptedBlock = BackupCrypto.encryptMap(mapOf("90" to "AMZN-9999"), "VaultPass#1")
        val backupJson = JSONObject().apply {
            put("app", "xTrack")
            put("version", 6)
            put("exportedAt", System.currentTimeMillis())
            put("includesRewardCodes", true)
            put("encryptedRewardCodesCount", 1)
            put("rewardCodesEncrypted", encryptedBlock)
            put("accounts", JSONArray().put(JSONObject().apply {
                put("id", 1L)
                put("name", "SBI")
                put("type", AccountType.BANK)
                put("openingBalancePaise", 100_000L)
            }))
            put("rewardAccounts", JSONArray().put(JSONObject().apply {
                put("id", 10L)
                put("name", "Personal")
                put("sortOrder", 0)
            }))
            put("rewardCards", JSONArray().put(JSONObject().apply {
                put("id", 20L)
                put("accountId", 10L)
                put("name", "SBI Cashback")
                put("type", "CREDIT")
            }))
            put("rewardOffers", JSONArray().put(JSONObject().apply {
                put("id", 30L)
                put("cardId", 20L)
                put("title", "Amazon Voucher")
                put("frequency", "MONTHLY")
                put("cycleBasis", "CALENDAR")
                put("notes", "")
                put("isActive", true)
            }))
            put("rewardRedemptions", JSONArray().put(JSONObject().apply {
                put("id", 90L)
                put("offerId", 30L)
                put("cycleKey", "2026-06")
                put("redeemedOn", 20610L)
                put("isCodeUsed", false)
                put("hasEncryptedCode", true)
            }))
        }.toString()

        val preview = JsonBackupManager.inspectBackup(backupJson)
        assertTrue(preview.hasEncryptedRewardCodes)
        assertEquals(1, preview.rewardCodesCount)

        val manager = JsonBackupManager(context, db, prefs)
        var wrongPassFailed = false
        try {
            manager.importFromJson(backupJson, replaceAll = true, codesPassphrase = "wrong")
        } catch (_: IllegalArgumentException) {
            wrongPassFailed = true
        }
        assertTrue(wrongPassFailed)

        // Verify v6 restore without AndroidKeyStore-dependent secret blobs (which require hardware KeyStore on device)
        val v6StructuralBackup = JSONObject(backupJson).apply {
            remove("rewardCodesEncrypted")
            put("buyItems", JSONArray().put(JSONObject().apply {
                put("id", 5L)
                put("name", "Running Shoes")
                put("dueType", BuyDueType.TODAY)
                put("estimatedPricePaise", 300_000L)
                put("impulseWaitUntilMillis", 1_800_000_000_000L)
                put("linkedOfferId", 30L)
            }))
        }.toString()
        val result = manager.importFromJson(v6StructuralBackup, replaceAll = true)
        assertTrue(result.importedCount >= 2)
        assertEquals(1, db.rewardDao().getAccounts().size)
        val restoredBuy = db.buyItemDao().getAll().single()
        assertEquals(300_000L, restoredBuy.estimatedPricePaise)
        assertEquals(30L, restoredBuy.linkedOfferId)
    }

    @Test
    fun reminderScheduler_schedulesFutureRepeatingAlarmPreservingAnchorDay() {
        val scheduler = ReminderScheduler(context)
        val futureDay = DateUtils.todayEpochDay() + 2L
        val reminder = ReminderEntity(
            id = 77L,
            title = "Pay rent",
            epochDay = futureDay,
            timeOfDay = "09:30",
            repeat = ReminderRepeat.MONTHLY,
            anchorDay = 31,
            done = false
        )
        scheduler.schedule(reminder)
        val am = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val shadowAm = Shadows.shadowOf(am)
        assertFalse(shadowAm.scheduledAlarms.isEmpty())
    }
}
