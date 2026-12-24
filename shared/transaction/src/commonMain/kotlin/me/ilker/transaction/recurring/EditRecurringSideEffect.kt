package me.ilker.transaction.recurring

import me.ilker.core.SideEffect

sealed interface EditRecurringSideEffect : SideEffect {
    data class Feedback(
        val text: String
    ) : EditRecurringSideEffect

    data object Back : EditRecurringSideEffect
}
