package me.ilker.balance_tracker.sdk

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TransactionCategoryTest {

    @Test
    fun incomeCategoriesContainOnlyGiftOtherReimbursementAndSalary() {
        assertEquals(
            setOf(
                TransactionCategory.Predefined.Gift,
                TransactionCategory.Predefined.Other,
                TransactionCategory.Predefined.Reimbursement,
                TransactionCategory.Predefined.Salary
            ),
            TransactionType.Income.availableCategories().toSet()
        )
    }

    @Test
    fun expenseCategoriesExcludeIncomeOnlyCategories() {
        val categories = TransactionType.Expense.availableCategories()

        assertTrue(TransactionCategory.Predefined.Other in categories)
        assertFalse(TransactionCategory.Predefined.Reimbursement in categories)
        assertFalse(TransactionCategory.Predefined.Salary in categories)
        assertEquals(
            TransactionCategory.Predefined.entries.toSet() -
                setOf(
                    TransactionCategory.Predefined.Reimbursement,
                    TransactionCategory.Predefined.Salary
                ),
            categories.toSet()
        )
    }

    @Test
    fun unavailableCategoryFallsBackToOther() {
        assertEquals(
            TransactionCategory.Predefined.Other,
            TransactionCategory.Predefined.Salary.withFallbackFor(TransactionType.Expense)
        )

        assertEquals(
            TransactionCategory.Predefined.Salary,
            TransactionCategory.Predefined.Salary.withFallbackFor(TransactionType.Income)
        )
    }

    @Test
    fun customCategoryIsNeverReplaced() {
        val customCategory = TransactionCategory.Custom("Pets")

        assertEquals(
            customCategory,
            customCategory.withFallbackFor(TransactionType.Expense)
        )

        assertEquals(
            customCategory,
            customCategory.withFallbackFor(TransactionType.Income)
        )
    }

    @Test
    fun removedCategoriesAreNoLongerPredefined() {
        val values = TransactionCategory.Predefined.entries.map { category -> category.value }

        assertFalse("children" in values)
        assertFalse("debt" in values)
    }

    @Test
    fun removedCategoryValuesFallBackToOther() {
        assertEquals(TransactionCategory.Predefined.Other, TransactionCategory.fromValue("children"))
        assertEquals(TransactionCategory.Predefined.Other, TransactionCategory.fromValue("debt"))
    }

    @Test
    fun storedValuesResolveToTheirPredefinedOrCustomCategory() {
        assertEquals(TransactionCategory.Predefined.Pet, TransactionCategory.fromValue("pets"))
        assertEquals(TransactionCategory.Predefined.Tax, TransactionCategory.fromValue("taxes"))
        assertEquals(TransactionCategory.Predefined.Utility, TransactionCategory.fromValue("utilities"))
        assertEquals(TransactionCategory.Custom("garden"), TransactionCategory.fromValue("garden"))
    }

    @Test
    fun customCategoryFromNameTrimsAndAcceptsNewName() {
        assertEquals(
            TransactionCategory.Custom("Garden"),
            TransactionCategory.customFromName(name = "  Garden  ")
        )
    }

    @Test
    fun customCategoryFromNameRejectsBlankNames() {
        assertEquals(null, TransactionCategory.customFromName(name = ""))
        assertEquals(null, TransactionCategory.customFromName(name = "   "))
    }

    @Test
    fun customCategoryFromNameRejectsPredefinedCategories() {
        assertEquals(null, TransactionCategory.customFromName(name = "Grocery"))
        assertEquals(null, TransactionCategory.customFromName(name = "grocery"))
        assertEquals(null, TransactionCategory.customFromName(name = "rent_mortgage"))
        assertEquals(null, TransactionCategory.customFromName(name = "other"))
        assertEquals(
            null,
            TransactionCategory.customFromName(
                name = "Spesa",
                unavailableNames = listOf("Spesa")
            )
        )
    }

    @Test
    fun customCategoryFromNameRejectsRemovedCategoryValues() {
        assertEquals(null, TransactionCategory.customFromName(name = "children"))
        assertEquals(null, TransactionCategory.customFromName(name = "Debt"))
    }

    @Test
    fun customCategoryFromNameRejectsExistingCustomCategories() {
        val existing = listOf(TransactionCategory.Custom("Garden"))

        assertEquals(null, TransactionCategory.customFromName(name = "Garden", existingCategories = existing))
        assertEquals(null, TransactionCategory.customFromName(name = " garden ", existingCategories = existing))
        assertEquals(
            TransactionCategory.Custom("Gardening"),
            TransactionCategory.customFromName(name = "Gardening", existingCategories = existing)
        )
    }

    @Test
    fun distinctCustomCategoriesKeepsOnlyUniqueNonBlankCustomValuesSorted() {
        val categories = listOf(
            TransactionCategory.Predefined.Grocery,
            TransactionCategory.Custom("garden"),
            TransactionCategory.Custom(" Books "),
            TransactionCategory.Custom("Garden"),
            TransactionCategory.Custom("   ")
        )

        assertEquals(
            listOf(TransactionCategory.Custom("Books"), TransactionCategory.Custom("garden")),
            categories.distinctCustomCategories()
        )
    }
}
