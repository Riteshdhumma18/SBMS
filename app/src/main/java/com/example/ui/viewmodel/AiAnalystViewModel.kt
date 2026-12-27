package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiInsightState
import com.example.ai.BusinessAiService
import com.example.data.model.BusinessProfile
import com.example.domain.accounting.DeterministicBusinessSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AiAnalystViewModel(
    private val aiService: BusinessAiService
) : ViewModel() {
    private val _insightState = MutableStateFlow<AiInsightState>(AiInsightState.Idle)
    val insightState: StateFlow<AiInsightState> = _insightState.asStateFlow()

    private val _lastQuestion = MutableStateFlow("")
    val lastQuestion: StateFlow<String> = _lastQuestion.asStateFlow()

    private var activeJob: Job? = null

    fun askAnalyst(
        business: BusinessProfile,
        summary: DeterministicBusinessSummary,
        question: String
    ) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return

        activeJob?.cancel()
        _lastQuestion.value = trimmed
        activeJob = viewModelScope.launch {
            aiService.streamBusinessInsight(business, summary, trimmed).collect { state ->
                _insightState.value = state
            }
        }
    }

    fun reset() {
        activeJob?.cancel()
        _insightState.value = AiInsightState.Idle
        _lastQuestion.value = ""
    }
}
