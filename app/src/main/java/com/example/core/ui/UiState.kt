package com.example.core.ui

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Empty(val title: String, val message: String) : UiState<Nothing>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface MutationState {
    data object Idle : MutationState
    data object InProgress : MutationState
    data class Success(val message: String) : MutationState
    data class Error(val message: String) : MutationState
}
