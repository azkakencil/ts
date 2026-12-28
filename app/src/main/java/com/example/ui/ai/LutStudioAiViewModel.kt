package com.example.ui.ai

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSuggestedGrading
import com.example.ai.LutStudioAiRepository
import com.example.domain.model.LutCategory
import com.example.domain.model.LutItem
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface AiChatRole {
    data object User : AiChatRole
    data object Assistant : AiChatRole
    data object Error : AiChatRole
}

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: AiChatRole,
    val text: String,
    val recommendedLutIds: List<String> = emptyList(),
    val searchQuery: String? = null,
    val suggestedCategory: LutCategory? = null,
    val suggestedGrading: AiSuggestedGrading? = null,
    val attachedPhoto: Bitmap? = null,
    val failedPrompt: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class LutStudioAiUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val hasStreamActivity: Boolean = false,
    val messages: List<AiChatMessage> = emptyList()
)

class LutStudioAiViewModel(
    private val aiRepository: LutStudioAiRepository = LutStudioAiRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(LutStudioAiUiState())
    val uiState: StateFlow<LutStudioAiUiState> = _uiState.asStateFlow()

    // Store clean plain-text summaries instead of raw JSON to prevent history anchoring/repetition
    private val chatHistory = mutableListOf<Content>()
    private val previouslyRecommendedIds = linkedSetOf<String>()
    private var activeJob: Job? = null

    fun openChat() {
        _uiState.update { it.copy(isOpen = true) }
    }

    fun closeChat() {
        _uiState.update { it.copy(isOpen = false) }
    }

    fun toggleChat() {
        _uiState.update { it.copy(isOpen = !it.isOpen) }
    }

    fun resetChat() {
        activeJob?.cancel()
        activeJob = null
        chatHistory.clear()
        previouslyRecommendedIds.clear()
        _uiState.update {
            it.copy(
                isLoading = false,
                hasStreamActivity = false,
                messages = emptyList()
            )
        }
    }

    fun sendMessage(
        rawText: String,
        catalog: List<LutItem>,
        isIndonesian: Boolean
    ) {
        val text = rawText.trim()
        if (text.isEmpty() || _uiState.value.isLoading) return

        val userMsg = AiChatMessage(role = AiChatRole.User, text = text)
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isLoading = true,
                hasStreamActivity = false
            )
        }

        executeRequest(
            promptText = text,
            catalog = catalog,
            isIndonesian = isIndonesian
        )
    }

    fun sendPhotoForAnalysis(
        photo: Bitmap,
        note: String,
        catalog: List<LutItem>,
        isIndonesian: Boolean
    ) {
        if (_uiState.value.isLoading || photo.isRecycled) return
        val displayLabel = note.trim().ifBlank {
            if (isIndonesian) "Analisis foto ini & rekomendasikan LUT + setelan warna."
            else "Analyze this photo & recommend a LUT + color settings."
        }
        val userMsg = AiChatMessage(
            role = AiChatRole.User,
            text = displayLabel,
            attachedPhoto = photo
        )
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isLoading = true,
                hasStreamActivity = false
            )
        }

        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val result = aiRepository.analyzePhoto(
                    photo = photo,
                    userNote = note.trim(),
                    catalog = catalog,
                    isIndonesian = isIndonesian,
                    onStreamProgress = {
                        if (!_uiState.value.hasStreamActivity) {
                            _uiState.update { it.copy(hasStreamActivity = true) }
                        }
                    }
                )
                result.fold(
                    onSuccess = { rec ->
                        val replyText = rec.reply.ifBlank {
                            if (isIndonesian) "Foto sudah dianalisis! Berikut rekomendasi LUT dan setelan warna terbaik:"
                            else "Photo analyzed! Here are the best matching LUT and grading settings:"
                        }
                        rec.recommendedLutIds.let { previouslyRecommendedIds.addAll(it) }
                        val assistantMsg = AiChatMessage(
                            role = AiChatRole.Assistant,
                            text = replyText,
                            recommendedLutIds = rec.recommendedLutIds,
                            suggestedCategory = rec.suggestedCategory,
                            suggestedGrading = rec.suggestedGrading
                        )
                        _uiState.update {
                            it.copy(
                                messages = it.messages + assistantMsg,
                                isLoading = false,
                                hasStreamActivity = false
                            )
                        }
                    },
                    onFailure = { err ->
                        val fallbackErr = if (isIndonesian) {
                            "Gagal menganalisis foto. Silakan coba lagi."
                        } else {
                            "Failed to analyze photo. Please try again."
                        }
                        val errorMsg = AiChatMessage(
                            role = AiChatRole.Error,
                            text = err.localizedMessage?.takeIf { it.isNotBlank() } ?: fallbackErr
                        )
                        _uiState.update {
                            it.copy(
                                messages = it.messages + errorMsg,
                                isLoading = false,
                                hasStreamActivity = false
                            )
                        }
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                activeJob = null
            }
        }
    }

    fun retryMessage(
        errorMessageId: String,
        failedPrompt: String,
        catalog: List<LutItem>,
        isIndonesian: Boolean
    ) {
        if (_uiState.value.isLoading) return
        _uiState.update { state ->
            state.copy(
                messages = state.messages.filterNot { it.id == errorMessageId },
                isLoading = true,
                hasStreamActivity = false
            )
        }
        executeRequest(
            promptText = failedPrompt,
            catalog = catalog,
            isIndonesian = isIndonesian
        )
    }

    private fun executeRequest(
        promptText: String,
        catalog: List<LutItem>,
        isIndonesian: Boolean
    ) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            try {
                val result = aiRepository.askForRecommendations(
                    userMessage = promptText,
                    catalog = catalog,
                    history = chatHistory.takeLast(8),
                    previouslyRecommendedIds = previouslyRecommendedIds.toSet(),
                    isIndonesian = isIndonesian,
                    onStreamProgress = {
                        if (!_uiState.value.hasStreamActivity) {
                            _uiState.update { it.copy(hasStreamActivity = true) }
                        }
                    }
                )

                result.fold(
                    onSuccess = { rec ->
                        val replyText = rec.reply.ifBlank {
                            if (rec.recommendedLutIds.isNotEmpty()) {
                                if (isIndonesian) "Berikut pilihan LUT terbaik yang paling pas dengan permintaan Anda:"
                                else "Here are the best matching LUTs for your request:"
                            } else {
                                if (isIndonesian) "Maaf, saya belum menemukan LUT yang pas. Coba jelaskan suasana atau warna yang Anda inginkan."
                                else "I couldn't find an exact match yet. Try describing the mood or color style you're going for."
                            }
                        }

                        // Record clean summary (not raw JSON) and remember recommended IDs for variety
                        val pickedNames = rec.recommendedLutIds.mapNotNull { id ->
                            catalog.firstOrNull { it.id == id }?.name
                        }
                        previouslyRecommendedIds.addAll(rec.recommendedLutIds)
                        while (previouslyRecommendedIds.size > 24) {
                            val oldest = previouslyRecommendedIds.first()
                            previouslyRecommendedIds.remove(oldest)
                        }

                        val conciseModelSummary = buildString {
                            append(replyText)
                            if (pickedNames.isNotEmpty()) {
                                append("\n[Picked: ${pickedNames.joinToString(", ")}]")
                            }
                        }
                        chatHistory.add(content("user") { text(promptText) })
                        chatHistory.add(content("model") { text(conciseModelSummary) })
                        while (chatHistory.size > 12) {
                            chatHistory.removeAt(0)
                        }

                        val assistantMsg = AiChatMessage(
                            role = AiChatRole.Assistant,
                            text = replyText,
                            recommendedLutIds = rec.recommendedLutIds,
                            searchQuery = rec.searchQuery,
                            suggestedCategory = rec.suggestedCategory
                        )
                        _uiState.update {
                            it.copy(
                                messages = it.messages + assistantMsg,
                                isLoading = false,
                                hasStreamActivity = false
                            )
                        }
                    },
                    onFailure = { err ->
                        val fallbackErr = if (isIndonesian) {
                            "Gagal menghubungi LutStudio AI. Silakan coba lagi."
                        } else {
                            "Failed to reach LutStudio AI. Please try again."
                        }
                        val errorMsg = AiChatMessage(
                            role = AiChatRole.Error,
                            text = err.localizedMessage?.takeIf { it.isNotBlank() } ?: fallbackErr,
                            failedPrompt = promptText
                        )
                        _uiState.update {
                            it.copy(
                                messages = it.messages + errorMsg,
                                isLoading = false,
                                hasStreamActivity = false
                            )
                        }
                    }
                )
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                activeJob = null
            }
        }
    }
}
