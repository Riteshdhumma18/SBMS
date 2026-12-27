package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiInsightState
import com.example.core.ui.UiState
import com.example.ui.components.StatusPill
import com.example.ui.components.VyaparCard
import com.example.ui.components.VyaparEmptyState
import com.example.ui.components.VyaparErrorState
import com.example.ui.components.VyaparLoadingState
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.viewmodel.AiAnalystViewModel
import com.example.ui.viewmodel.WorkspaceDashboardData

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAnalystScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    aiViewModel: AiAnalystViewModel,
    onCreateBusinessClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val insightState by aiViewModel.insightState.collectAsStateWithLifecycle()
    val lastQuestion by aiViewModel.lastQuestion.collectAsStateWithLifecycle()
    var questionInput by remember { mutableStateOf("") }

    val quickPrompts = remember {
        listOf(
            "Summarize my working capital and cash flow health",
            "Review my GST output vs input tax credit balance",
            "Identify top profit margin and low-stock priorities"
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        when (dashboardState) {
            is UiState.Loading -> VyaparLoadingState(message = "Preparing AI Analyst context...")
            is UiState.Error -> Box(Modifier.padding(16.dp)) {
                VyaparErrorState(message = dashboardState.message)
            }
            is UiState.Empty -> Box(Modifier.padding(16.dp)) {
                VyaparEmptyState(
                    icon = Icons.Outlined.Storefront,
                    title = dashboardState.title,
                    message = dashboardState.message
                )
            }
            is UiState.Success -> {
                val workspace = dashboardState.data
                val business = workspace.activeBusiness

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 840.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                text = "FIREBASE AI LOGIC • APP CHECK ATTESTED",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "AI Business Analyst",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = "Grounded strictly in your deterministic financial totals. Gemini provides strategic insights and never fabricates accounting numbers.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (business == null) {
                        item {
                            VyaparEmptyState(
                                icon = Icons.Outlined.AutoAwesome,
                                title = "Select or create a business first",
                                message = "Create a business workspace or enable Demo Mode in Settings so the AI Analyst has verified business KPIs to analyze.",
                                actionLabel = "Create Business",
                                onAction = onCreateBusinessClick,
                                actionTestTag = "ai_create_business_button"
                            )
                        }
                    } else {
                        item {
                            VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Active Context: ${business.name}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Quick Executive Questions",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    quickPrompts.forEachIndexed { idx, prompt ->
                                        AssistChip(
                                            onClick = {
                                                questionInput = prompt
                                                aiViewModel.askAnalyst(business, workspace.summary, prompt)
                                            },
                                            label = { Text(prompt) },
                                            modifier = Modifier.testTag("ai_quick_prompt_$idx")
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = questionInput,
                                    onValueChange = { questionInput = it },
                                    label = { Text("Ask about cash flow, GST, or margins") },
                                    minLines = 2,
                                    maxLines = 4,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_question_input")
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        aiViewModel.askAnalyst(business, workspace.summary, questionInput)
                                    },
                                    enabled = questionInput.isNotBlank() && insightState !is AiInsightState.Loading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_analyze_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = "Analyze business",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Analyze with Gemini")
                                }
                            }
                        }

                        item {
                            when (val aiState = insightState) {
                                is AiInsightState.Idle -> {
                                    VyaparEmptyState(
                                        icon = Icons.Outlined.AutoAwesome,
                                        title = "Ready for Executive Analysis",
                                        message = "Tap a quick executive question or ask your own to receive an insight stream grounded in your verified KPIs."
                                    )
                                }

                                is AiInsightState.Loading -> {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                            Text(
                                                text = "Analyzing \"$lastQuestion\"...",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                }

                                is AiInsightState.Streaming -> {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        StatusPill(
                                            text = "STREAMING INSIGHT",
                                            containerColor = LocalVyaparColors.current.profitContainer,
                                            contentColor = LocalVyaparColors.current.profit
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = aiState.partialText,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }

                                is AiInsightState.Success -> {
                                    VyaparCard(modifier = Modifier.fillMaxWidth()) {
                                        StatusPill(
                                            text = "EXECUTIVE BRIEF",
                                            containerColor = LocalVyaparColors.current.profitContainer,
                                            contentColor = LocalVyaparColors.current.profit
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = aiState.fullText,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.testTag("ai_insight_result")
                                        )
                                    }
                                }

                                is AiInsightState.Error -> {
                                    VyaparErrorState(
                                        title = "AI Analyst Error",
                                        message = aiState.message,
                                        onRetry = if (lastQuestion.isNotBlank()) {
                                            { aiViewModel.askAnalyst(business, workspace.summary, lastQuestion) }
                                        } else null
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}
