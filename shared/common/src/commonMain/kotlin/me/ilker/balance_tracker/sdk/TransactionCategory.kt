package me.ilker.balance_tracker.sdk

import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable
import me.ilker.balance_tracker.resources.Res
import me.ilker.balance_tracker.resources.category_bill
import me.ilker.balance_tracker.resources.category_dining
import me.ilker.balance_tracker.resources.category_education
import me.ilker.balance_tracker.resources.category_entertainment
import me.ilker.balance_tracker.resources.category_fitness
import me.ilker.balance_tracker.resources.category_gift
import me.ilker.balance_tracker.resources.category_grocery
import me.ilker.balance_tracker.resources.category_health
import me.ilker.balance_tracker.resources.category_insurance
import me.ilker.balance_tracker.resources.category_other
import me.ilker.balance_tracker.resources.category_personal_care
import me.ilker.balance_tracker.resources.category_pet
import me.ilker.balance_tracker.resources.category_reimbursement
import me.ilker.balance_tracker.resources.category_rent_mortgage
import me.ilker.balance_tracker.resources.category_salary
import me.ilker.balance_tracker.resources.category_shopping
import me.ilker.balance_tracker.resources.category_subscription
import me.ilker.balance_tracker.resources.category_tax
import me.ilker.balance_tracker.resources.category_transportation
import me.ilker.balance_tracker.resources.category_travel
import me.ilker.balance_tracker.resources.category_utility
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Serializable
sealed interface TransactionCategory {
    val value: String

    @Serializable
    enum class Predefined(override val value: String) : TransactionCategory {
        Bill("bill"),
        Dining("dining"),
        Education("education"),
        Entertainment("entertainment"),
        Fitness("fitness"),
        Gift("gift"),
        Grocery("grocery"),
        Health("health"),
        Insurance("insurance"),
        Other("other"),
        PersonalCare("personal_care"),
        Pet("pets"),
        Reimbursement("reimbursement"),
        RentMortgage("rent_mortgage"),
        Salary("salary"),
        Shopping("shopping"),
        Subscription("subscription"),
        Tax("taxes"),
        Transportation("transportation"),
        Travel("travel"),
        Utility("utilities")
    }

    @Serializable
    data class Custom(override val value: String) : TransactionCategory

    companion object {
        /**
         * Categories this release no longer offers, mapped to their persisted value.
         *
         * Rows written by an older build still carry these strings, and a peer on an older build can
         * still send them, so they are folded into [Predefined.Other] instead of surfacing as raw
         * custom categories.
         */
        private val RemovedValues = setOf("children", "debt")

        /** Resolves a value stored in the database or received over the sync wire. */
        fun fromValue(value: String): TransactionCategory {
            if (value in RemovedValues) return Predefined.Other
            return Predefined.entries.find { it.value == value } ?: Custom(value)
        }

        /**
         * Builds a new custom category from user input, or returns null when [name] cannot be used.
         *
         * A name is rejected when it is blank, matches a predefined category (by persisted value,
         * enum name, or one of the localized [unavailableNames]), reuses a removed category value, or
         * duplicates a category already present in [existingCategories]. Comparison is trimmed and
         * case-insensitive so ["Garden", "garden"] cannot create two visually identical chips.
         */
        fun customFromName(
            name: String,
            existingCategories: Collection<TransactionCategory> = emptyList(),
            unavailableNames: Collection<String> = emptyList()
        ): Custom? {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return null

            val matchesRemoved = RemovedValues.any { value -> value.equals(trimmed, ignoreCase = true) }
            if (matchesRemoved) return null

            val matchesPredefined = Predefined.entries.any { category ->
                category.value.equals(trimmed, ignoreCase = true) ||
                    category.name.equals(trimmed, ignoreCase = true)
            }
            if (matchesPredefined) return null

            val matchesUnavailableName = unavailableNames.any { label ->
                label.trim().equals(trimmed, ignoreCase = true)
            }
            if (matchesUnavailableName) return null

            val matchesExistingCustom = existingCategories.any { category ->
                when (category) {
                    is Predefined -> false
                    is Custom -> category.value.trim().equals(trimmed, ignoreCase = true)
                }
            }
            if (matchesExistingCustom) return null

            return Custom(trimmed)
        }
    }
}

/** Distinct non-blank custom categories, sorted for stable chip ordering. */
fun Iterable<TransactionCategory>.distinctCustomCategories(): List<TransactionCategory.Custom> = this
    .mapNotNull { category -> category as? TransactionCategory.Custom }
    .mapNotNull { category ->
        category.value.trim()
            .takeIf { value -> value.isNotEmpty() }
            ?.let { value -> TransactionCategory.Custom(value) }
    }
    .distinctBy { category -> category.value.lowercase() }
    .sortedBy { category -> category.value.lowercase() }

@Composable
fun TransactionCategory.getValueForComposableUI() = when (this) {
    TransactionCategory.Predefined.Bill -> stringResource(Res.string.category_bill)
    TransactionCategory.Predefined.Dining -> stringResource(Res.string.category_dining)
    TransactionCategory.Predefined.Education -> stringResource(Res.string.category_education)
    TransactionCategory.Predefined.Entertainment -> stringResource(Res.string.category_entertainment)
    TransactionCategory.Predefined.Fitness -> stringResource(Res.string.category_fitness)
    TransactionCategory.Predefined.Gift -> stringResource(Res.string.category_gift)
    TransactionCategory.Predefined.Grocery -> stringResource(Res.string.category_grocery)
    TransactionCategory.Predefined.Health -> stringResource(Res.string.category_health)
    TransactionCategory.Predefined.Insurance -> stringResource(Res.string.category_insurance)
    TransactionCategory.Predefined.Other -> stringResource(Res.string.category_other)
    TransactionCategory.Predefined.PersonalCare -> stringResource(Res.string.category_personal_care)
    TransactionCategory.Predefined.Pet -> stringResource(Res.string.category_pet)
    TransactionCategory.Predefined.Reimbursement -> stringResource(Res.string.category_reimbursement)
    TransactionCategory.Predefined.RentMortgage -> stringResource(Res.string.category_rent_mortgage)
    TransactionCategory.Predefined.Salary -> stringResource(Res.string.category_salary)
    TransactionCategory.Predefined.Shopping -> stringResource(Res.string.category_shopping)
    TransactionCategory.Predefined.Subscription -> stringResource(Res.string.category_subscription)
    TransactionCategory.Predefined.Tax -> stringResource(Res.string.category_tax)
    TransactionCategory.Predefined.Transportation -> stringResource(Res.string.category_transportation)
    TransactionCategory.Predefined.Travel -> stringResource(Res.string.category_travel)
    TransactionCategory.Predefined.Utility -> stringResource(Res.string.category_utility)
    is TransactionCategory.Custom -> this.value
}

suspend fun TransactionCategory.getValueForUI() = when (this) {
    TransactionCategory.Predefined.Bill -> getString(Res.string.category_bill)
    TransactionCategory.Predefined.Dining -> getString(Res.string.category_dining)
    TransactionCategory.Predefined.Education -> getString(Res.string.category_education)
    TransactionCategory.Predefined.Entertainment -> getString(Res.string.category_entertainment)
    TransactionCategory.Predefined.Fitness -> getString(Res.string.category_fitness)
    TransactionCategory.Predefined.Gift -> getString(Res.string.category_gift)
    TransactionCategory.Predefined.Grocery -> getString(Res.string.category_grocery)
    TransactionCategory.Predefined.Health -> getString(Res.string.category_health)
    TransactionCategory.Predefined.Insurance -> getString(Res.string.category_insurance)
    TransactionCategory.Predefined.Other -> getString(Res.string.category_other)
    TransactionCategory.Predefined.PersonalCare -> getString(Res.string.category_personal_care)
    TransactionCategory.Predefined.Pet -> getString(Res.string.category_pet)
    TransactionCategory.Predefined.Reimbursement -> getString(Res.string.category_reimbursement)
    TransactionCategory.Predefined.RentMortgage -> getString(Res.string.category_rent_mortgage)
    TransactionCategory.Predefined.Salary -> getString(Res.string.category_salary)
    TransactionCategory.Predefined.Shopping -> getString(Res.string.category_shopping)
    TransactionCategory.Predefined.Subscription -> getString(Res.string.category_subscription)
    TransactionCategory.Predefined.Tax -> getString(Res.string.category_tax)
    TransactionCategory.Predefined.Transportation -> getString(Res.string.category_transportation)
    TransactionCategory.Predefined.Travel -> getString(Res.string.category_travel)
    TransactionCategory.Predefined.Utility -> getString(Res.string.category_utility)
    is TransactionCategory.Custom -> this.value
}

fun TransactionCategory.Predefined.isAvailableFor(type: TransactionType): Boolean = when (type) {
    TransactionType.Income -> {
        this == TransactionCategory.Predefined.Gift ||
            this == TransactionCategory.Predefined.Other ||
            this == TransactionCategory.Predefined.Reimbursement ||
            this == TransactionCategory.Predefined.Salary
    }

    TransactionType.Expense -> {
        this != TransactionCategory.Predefined.Reimbursement &&
            this != TransactionCategory.Predefined.Salary
    }
}

fun TransactionType.availableCategories(): List<TransactionCategory.Predefined> =
    TransactionCategory.Predefined.entries.filter { category -> category.isAvailableFor(this) }

fun TransactionCategory.withFallbackFor(type: TransactionType): TransactionCategory =
    if (this is TransactionCategory.Predefined && !isAvailableFor(type)) {
        TransactionCategory.Predefined.Other
    } else {
        this
    }
