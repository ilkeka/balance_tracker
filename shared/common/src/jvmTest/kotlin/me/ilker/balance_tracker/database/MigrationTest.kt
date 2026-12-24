package me.ilker.balance_tracker.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import me.ilker.balance_tracker.Database
import me.ilker.balance_tracker.sdk.RecurringFrequency
import me.ilker.balance_tracker.sdk.TransactionCategory
import me.ilker.balance_tracker.sdk.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MigrationTest {

    @Test
    fun migratingFromVersionNinePreservesTransactionsAndRecurringRules() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            // Schema version 9 is the database right before 9.sqm added lastMaterializedOn and the
            // recurring link columns to Transactions. Build it through SQLDelight's own migration
            // chain from the minimal v1 schema, then fill it with the kind of rows a user would
            // already have when installing the newer build.
            driver.execute(
                null,
                """
                CREATE TABLE Transactions (
                    id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                    amount REAL NOT NULL,
                    dateTime TEXT NOT NULL,
                    type TEXT NOT NULL
                )
                """.trimIndent(),
                0
            ).await()
            Database.Schema.synchronous().migrate(driver, oldVersion = 1, newVersion = 9)

            driver.execute(
                null,
                """
                INSERT INTO Device(id, deviceId, lamport, alias)
                VALUES (1, 'device-a', 5, '')
                """.trimIndent(),
                0
            ).await()
            driver.execute(
                null,
                """
                INSERT INTO Transactions(
                    amount, dateTime, type, category, description,
                    syncId, version, originId, isDeleted
                )
                VALUES (
                    12.5, '01/12/2026', 'Expense', 'other', 'Preexisting',
                    'tx-before-v9', 4, 'device-a', 0
                )
                """.trimIndent(),
                0
            ).await()
            driver.execute(
                null,
                """
                INSERT INTO RecurringTransaction(
                    amount, type, category, description, frequency,
                    startDate, endDate, isPaused, syncId, version, originId, isDeleted
                )
                VALUES (
                    50.0, 'Expense', 'other', 'Rent', 'Monthly',
                    '31/01/2026', NULL, 0, 'rule-before-v9', 3, 'device-a', 0
                )
                """.trimIndent(),
                0
            ).await()

            // Restoring such a database runs the latest migration (9.sqm -> schema version 10).
            Database.Schema.synchronous().migrate(
                driver,
                oldVersion = 9,
                newVersion = Database.Schema.version
            )

            val db = DB(driver)
            val transaction = db.getTransactions().executeAsList().single()
            assertEquals(12.5, transaction.amount)
            assertEquals("01/12/2026", transaction.dateTime)
            assertEquals(TransactionType.Expense, transaction.type)
            assertEquals(TransactionCategory.Predefined.Other, transaction.category)
            assertEquals("Preexisting", transaction.description)
            assertNull(transaction.recurringRuleSyncId)
            assertNull(transaction.recurringOccurrenceDate)

            val rule = db.getRecurringTransactions().executeAsList().single()
            assertEquals(50.0, rule.amount)
            assertEquals(TransactionType.Expense, rule.type)
            assertEquals(TransactionCategory.Predefined.Other, rule.category)
            assertEquals("Rent", rule.description)
            assertEquals(RecurringFrequency.Monthly, rule.frequency)
            assertEquals(LocalDate(2026, 1, 31), rule.startDate)
            assertNull(rule.endDate)
            assertEquals("rule-before-v9", rule.syncId)
            assertNull(rule.lastMaterializedOn)

            // The migrated rule is usable immediately and links the rows it generates.
            assertEquals(2, db.materializeRecurringTransactions(today = LocalDate(2026, 2, 28)))
            val generated = db.getTransactions().executeAsList()
                .filter { it.dateTime != "01/12/2026" }
            assertEquals(setOf("31/01/2026", "28/02/2026"), generated.map { it.dateTime }.toSet())
            assertTrue(generated.all { it.recurringRuleSyncId == "rule-before-v9" })
            assertEquals(
                setOf(LocalDate(2026, 1, 31), LocalDate(2026, 2, 28)),
                generated.map { it.recurringOccurrenceDate }.toSet()
            )
            assertEquals(
                LocalDate(2026, 2, 28),
                db.getRecurringTransactions().executeAsList().single().lastMaterializedOn
            )
        } finally {
            driver.close()
        }
    }
}
