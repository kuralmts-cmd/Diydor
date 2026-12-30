package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DiydorRepository
import com.example.model.Chat
import com.example.model.Message
import com.example.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MessageActionError {
    SEND,
    EDIT,
    DELETE
}

class ChatViewModel(
    private val repository: DiydorRepository,
    val chatId: String,
    val currentUserId: String
) : ViewModel() {

    val chatState: StateFlow<UiState<Chat?>> = repository.observeChat(chatId, currentUserId)
        .map<Chat?, UiState<Chat?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing chat $chatId", rootError)
            emit(UiState.Error(rootError.message ?: "Suhbatni yuklashda xatolik"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val messagesState: StateFlow<UiState<List<Message>>> =
        repository.observeMessages(chatId, currentUserId)
            .map<List<Message>, UiState<List<Message>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing messages in $chatId", rootError)
                emit(UiState.Error(rootError.message ?: "Xabarlarni yuklashda xatolik"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _actionError = MutableStateFlow<MessageActionError?>(null)
    val actionError: StateFlow<MessageActionError?> = _actionError.asStateFlow()

    fun clearError() {
        _actionError.value = null
    }

    fun sendMessage(
        chat: Chat,
        senderName: String,
        text: String,
        onSent: () -> Unit
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSending.value = true
            _actionError.value = null
            val result = repository.sendMessage(chat, senderName, trimmed)
            _isSending.value = false
            result.onSuccess {
                onSent()
            }.onFailure {
                _actionError.value = MessageActionError.SEND
            }
        }
    }

    fun editMessage(
        message: Message,
        newText: String,
        isLatestMessage: Boolean,
        onEdited: () -> Unit
    ) {
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSending.value = true
            _actionError.value = null
            val result = repository.editMessage(
                chatId = chatId,
                messageId = message.id,
                rawText = trimmed,
                updateChatPreview = isLatestMessage
            )
            _isSending.value = false
            result.onSuccess {
                onEdited()
            }.onFailure {
                _actionError.value = MessageActionError.EDIT
            }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            _actionError.value = null
            val result = repository.deleteMessage(chatId, messageId)
            if (result.isFailure) {
                _actionError.value = MessageActionError.DELETE
            }
        }
    }

    companion object {
        private const val TAG = "ChatVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
