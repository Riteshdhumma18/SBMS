package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.AiInsightState
import com.example.ai.BusinessAiService
import com.example.core.ui.UiState
import com.example.core.voice.VoiceAssistantController
import com.example.core.voice.VoiceListenState
import com.example.domain.voice.VoiceCommandEngine
import com.example.domain.voice.VoiceQueryResponse
import com.example.domain.voice.VoiceQuickActionTarget
import com.example.domain.voice.VoiceSafetyStatus
import com.example.ui.components.VyaparCard
import com.example.ui.theme.LocalVyaparColors
import com.example.ui.theme.VyaparMonoStyle
import com.example.ui.viewmodel.WorkspaceDashboardData
import kotlinx.coroutines.launch

private val SUGGESTED_VOICE_PROMPTS = listOf(
    "Show today's sales",
    "Which products are low in stock?",
    "How much money do customers owe me?",
    "Generate this month's sales report",
    "What is our net GST payable?",
    "Check business health score"
)

/**
 * Voice Business Assistant powered by Android SpeechRecognizer (STT) + TextToSpeech (TTS),
 * RBAC-authorized deterministic analytics engines, and optional grounded AI Analyst routing.
 *
 * SAFETY GUARANTEE:
 * Voice commands NEVER execute financial transactions or modify records without explicit
 * manual user confirmation inside the target screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAssistantScreen(
    dashboardState: UiState<WorkspaceDashboardData>,
    aiService: BusinessAiService?,
    onNavigateAction: (VoiceQuickActionTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data = (dashboardState as? UiState.Success)?.data
    val snapshot = data?.snapshot ?: com.example.data.repository.WorkspaceSnapshot()
    val role = data?.activeRole ?: com.example.data.model.UserRole.SALESPERSON
    val business = data?.activeBusiness
    val summary = data?.summary ?: com.example.domain.accounting.DeterministicBusinessSummary()

    val controller = remember { VoiceAssistantController(context) }
    DisposableEffect(Unit) {
        onDispose { controller.release() }
    }

    val listenState by controller.listenState.collectAsStateWithLifecycle()
    val partialTranscript by controller.partialTranscript.collectAsStateWithLifecycle()
    val isSpeaking by controller.isSpeaking.collectAsStateWithLifecycle()
    val rmsDb by controller.rmsDb.collectAsStateWithLifecycle()

    var speechEnabled by remember { mutableStateOf(true) }
    var textQuery by remember { mutableStateOf("") }
    val responses = remember { mutableStateListOf<VoiceQueryResponse>() }

    val submitQuery: (String) -> Unit = { raw ->
        val clean = raw.trim()
        if (clean.isNotEmpty()) {
            val baseResp = VoiceCommandEngine.processCommand(
                rawQuery = clean,
                snapshot = snapshot,
                userRole = role,
                businessName = business?.name ?: "your business"
            )
            responses.add(0, baseResp)
            if (speechEnabled && !baseResp.shouldDelegateToAiAnalyst) {
                controller.speak(baseResp.spokenText)
            }
            if (baseResp.shouldDelegateToAiAnalyst && aiService != null && business != null && data.isDemoMode != true) {
                val insertIndex = 0
                scope.launch {
                    aiService.streamBusinessInsight(business, summary, clean).collect { state ->
                        when (state) {
                            is AiInsightState.Streaming -> {
                                if (insertIndex < responses.size) {
                                    responses[insertIndex] = responses[insertIndex].copy(
                                        title = "AI Analyst Response",
                                        summaryText = state.partialText
                                    )
                                }
                            }
                            is AiInsightState.Success -> {
                                if (insertIndex < responses.size) {
                                    responses[insertIndex] = responses[insertIndex].copy(
                                        title = "AI Analyst Response",
                                        summaryText = state.fullText,
                                        spokenText = state.fullText
                                    )
                                    if (speechEnabled) controller.speak(state.fullText)
                                }
                            }
                            is AiInsightState.Error -> {
                                if (insertIndex < responses.size) {
                                    responses[insertIndex] = responses[insertIndex].copy(
                                        title = "Grounded Fallback",
                                        summaryText = state.message
                                    )
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            controller.startListening(onFinalResult = submitQuery)
        } else {
            controller.clearError()
        }
    }

    val onMicTap = {
        when (listenState) {
            is VoiceListenState.Listening -> controller.stopListening()
            else -> {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    controller.startListening(onFinalResult = submitQuery)
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("voice_assistant_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "voice_safety_badge") {
                    Surface(
                        color = LocalVyaparColors.current.profitContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_safety_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = "Voice safety enabled",
                                tint = LocalVyaparColors.current.profit,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Voice Safety Active · Role: ${role.label}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = LocalVyaparColors.current.profit,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Read-only analytics enforced. Voice cannot post, pay, or delete records without confirmation.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    speechEnabled = !speechEnabled
                                    if (!speechEnabled) controller.stopSpeaking()
                                },
                                modifier = Modifier.testTag("voice_tts_toggle_btn")
                            ) {
                                Icon(
                                    imageVector = if (speechEnabled) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                                    contentDescription = if (speechEnabled) "Mute spoken responses" else "Enable spoken responses",
                                    tint = LocalVyaparColors.current.profit
                                )
                            }
                        }
                    }
                }

                item(key = "mic_orb_hero") {
                    VoiceMicOrbCard(
                        listenState = listenState,
                        partialTranscript = partialTranscript,
                        isSpeaking = isSpeaking,
                        rmsDb = rmsDb,
                        onMicTap = onMicTap,
                        onStopSpeaking = { controller.stopSpeaking() }
                    )
                }

                if (responses.isNotEmpty()) {
                    itemsIndexed(responses, key = { idx, item -> "resp_${idx}_${item.query.hashCode()}" }) { _, item ->
                        VoiceResponseCard(
                            response = item,
                            onSpeak = { controller.speak(item.spokenText) },
                            onActionClick = { target -> onNavigateAction(target) }
                        )
                    }
                }

                item(key = "suggested_prompts") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Try asking",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SUGGESTED_VOICE_PROMPTS.forEachIndexed { idx, prompt ->
                                AssistChip(
                                    onClick = { submitQuery(prompt) },
                                    label = { Text(prompt, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("voice_chip_$idx")
                                )
                            }
                        }
                    }
                }
            }

            // Text fallback input bar (works in noisy environments or when mic permission is denied)
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = textQuery,
                        onValueChange = { textQuery = it },
                        placeholder = { Text("Ask or type a question...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_text_input")
                    )
                    IconButton(
                        onClick = {
                            if (textQuery.isNotBlank()) {
                                submitQuery(textQuery)
                                textQuery = ""
                            }
                        },
                        enabled = textQuery.isNotBlank(),
                        modifier = Modifier.testTag("voice_send_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = "Send voice question"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceMicOrbCard(
    listenState: VoiceListenState,
    partialTranscript: String,
    isSpeaking: Boolean,
    rmsDb: Float,
    onMicTap: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    val isListening = listenState is VoiceListenState.Listening
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary
    val infiniteTransition = rememberInfiniteTransition(label = "micPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    VyaparCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.size(116.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(116.dp)) {
                    val baseR = size.minDimension / 3.1f
                    if (isListening) {
                        val boost = 1f + (rmsDb / 24f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(primary.copy(alpha = 0.28f), Color.Transparent)
                            ),
                            radius = baseR * pulse * boost
                        )
                        drawCircle(
                            color = secondary.copy(alpha = 0.16f),
                            radius = baseR * (pulse * 0.92f)
                        )
                    } else {
                        drawCircle(
                            color = primary.copy(alpha = 0.10f),
                            radius = baseR * 1.18f
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(if (isListening) MaterialTheme.colorScheme.error else primary)
                        .clickable(onClick = onMicTap)
                        .semantics {
                            contentDescription = if (isListening) "Stop listening" else "Start voice question"
                        }
                        .testTag("voice_mic_orb_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Text(
                text = when (listenState) {
                    is VoiceListenState.Listening -> "Listening… tap to stop"
                    is VoiceListenState.Processing -> "Processing your question…"
                    is VoiceListenState.Error -> listenState.message
                    VoiceListenState.Idle -> if (isSpeaking) "Speaking response…" else "Tap the mic & ask a business question"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (listenState is VoiceListenState.Error) LocalVyaparColors.current.loss
                else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            if (partialTranscript.isNotBlank() && isListening) {
                Text(
                    text = "\"$partialTranscript\"",
                    style = MaterialTheme.typography.titleSmall,
                    color = primary,
                    textAlign = TextAlign.Center
                )
            }

            if (isSpeaking) {
                TextButton(onClick = onStopSpeaking, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop Speech")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceResponseCard(
    response: VoiceQueryResponse,
    onSpeak: () -> Unit,
    onActionClick: (VoiceQuickActionTarget) -> Unit
) {
    val semantic = LocalVyaparColors.current
    val (pillIcon, pillFg, pillBg) = when (response.safetyStatus) {
        VoiceSafetyStatus.SAFE_READ_ONLY -> Triple(Icons.Outlined.VerifiedUser, semantic.profit, semantic.profitContainer)
        VoiceSafetyStatus.BLOCKED_TRANSACTION -> Triple(Icons.Outlined.Shield, semantic.warning, semantic.warningContainer)
        VoiceSafetyStatus.ACCESS_DENIED -> Triple(Icons.Outlined.Lock, semantic.loss, semantic.lossContainer)
    }

    VyaparCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_response_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(color = pillBg, shape = RoundedCornerShape(999.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(pillIcon, contentDescription = null, tint = pillFg, modifier = Modifier.size(13.dp))
                    Text(response.safetyStatus.label, style = MaterialTheme.typography.labelSmall, color = pillFg)
                }
            }
            IconButton(onClick = onSpeak) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = "Read response aloud",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Text(
            text = "\"${response.query}\"",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = response.title,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = response.summaryText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        if (response.metrics.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                response.metrics.forEach { metric ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = metric.value,
                                style = VyaparMonoStyle.merge(MaterialTheme.typography.titleSmall),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        if (response.bulletPoints.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            response.bulletPoints.forEach { pt ->
                Text(
                    text = "• $pt",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }

        response.quickAction?.let { target ->
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = { onActionClick(target) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("voice_action_btn_${target.name.lowercase()}")
            ) {
                Text(target.label)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}
