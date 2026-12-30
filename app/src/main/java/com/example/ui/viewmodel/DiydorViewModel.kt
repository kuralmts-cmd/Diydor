package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DiydorRepository
import com.example.data.PhoneAlreadyTakenException
import com.example.model.Chat
import com.example.model.PhoneDirectoryEntry
import com.example.model.UiState
import com.example.model.UserProfile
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

sealed interface PhoneLookupState {
    data object Idle : PhoneLookupState
    data object Searching : PhoneLookupState
    data class Found(val entry: PhoneDirectoryEntry) : PhoneLookupState
    data object NotFound : PhoneLookupState
    data class Error(val kind: LookupErrorKind) : PhoneLookupState
}

enum class LookupErrorKind {
    INVALID_PHONE,
    NETWORK_OR_PERMISSION
}

enum class ProfileErrorKind {
    NONE,
    NAME_SHORT,
    NAME_LONG,
    PHONE_INVALID,
    PHONE_TAKEN,
    BIO_LONG,
    SAVE_FAILED
}

data class ProfileFormState(
    val isSaving: Boolean = false,
    val error: ProfileErrorKind = ProfileErrorKind.NONE,
    val savedTick: Int = 0
)

class DiydorViewModel(
    private val repository: DiydorRepository,
    val currentUserId: String
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeMyProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing profile", rootError)
            emit(UiState.Error(rootError.message ?: "Profilni yuklashda xatolik"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val chatsState: StateFlow<UiState<List<Chat>>> = repository.observeChats(currentUserId)
        .map<List<Chat>, UiState<List<Chat>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing chats", rootError)
            emit(UiState.Error(rootError.message ?: "Chatlarni yuklashda xatolik"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _profileFormState = MutableStateFlow(ProfileFormState())
    val profileFormState: StateFlow<ProfileFormState> = _profileFormState.asStateFlow()

    private val _lookupState = MutableStateFlow<PhoneLookupState>(PhoneLookupState.Idle)
    val lookupState: StateFlow<PhoneLookupState> = _lookupState.asStateFlow()

    private val _isCreatingChat = MutableStateFlow(false)
    val isCreatingChat: StateFlow<Boolean> = _isCreatingChat.asStateFlow()

    private val _chatActionError = MutableStateFlow<Boolean>(false)
    val chatActionError: StateFlow<Boolean> = _chatActionError.asStateFlow()

    fun clearProfileError() {
        _profileFormState.value = _profileFormState.value.copy(error = ProfileErrorKind.NONE)
    }

    fun clearLookupState() {
        _lookupState.value = PhoneLookupState.Idle
        _chatActionError.value = false
    }

    fun saveProfile(
        displayName: String,
        rawPhone: String,
        bio: String,
        avatarColorHex: String,
        existingProfile: UserProfile?,
        onSaved: (UserProfile) -> Unit = {}
    ) {
        val trimmedName = displayName.trim()
        val trimmedBio = bio.trim()
        when {
            trimmedName.length < 2 -> {
                _profileFormState.value = ProfileFormState(error = ProfileErrorKind.NAME_SHORT)
                return
            }
            trimmedName.length > 50 -> {
                _profileFormState.value = ProfileFormState(error = ProfileErrorKind.NAME_LONG)
                return
            }
            trimmedBio.length > 120 -> {
                _profileFormState.value = ProfileFormState(error = ProfileErrorKind.BIO_LONG)
                return
            }
            com.example.data.PhoneUtils.normalize(rawPhone) == null -> {
                _profileFormState.value = ProfileFormState(error = ProfileErrorKind.PHONE_INVALID)
                return
            }
        }

        viewModelScope.launch {
            _profileFormState.value = _profileFormState.value.copy(
                isSaving = true,
                error = ProfileErrorKind.NONE
            )
            val result = repository.saveUserProfile(
                displayName = trimmedName,
                rawPhone = rawPhone,
                bio = trimmedBio,
                avatarColorHex = avatarColorHex,
                existingProfile = existingProfile
            )
            result.onSuccess { saved ->
                _profileFormState.value = ProfileFormState(
                    isSaving = false,
                    error = ProfileErrorKind.NONE,
                    savedTick = _profileFormState.value.savedTick + 1
                )
                onSaved(saved)
            }.onFailure { err ->
                val kind = when (err) {
                    is PhoneAlreadyTakenException -> ProfileErrorKind.PHONE_TAKEN
                    is IllegalArgumentException -> ProfileErrorKind.PHONE_INVALID
                    else -> ProfileErrorKind.SAVE_FAILED
                }
                _profileFormState.value = _profileFormState.value.copy(
                    isSaving = false,
                    error = kind
                )
            }
        }
    }

    fun lookupByPhone(rawPhone: String) {
        if (com.example.data.PhoneUtils.normalize(rawPhone) == null) {
            _lookupState.value = PhoneLookupState.Error(LookupErrorKind.INVALID_PHONE)
            return
        }
        viewModelScope.launch {
            _lookupState.value = PhoneLookupState.Searching
            _chatActionError.value = false
            val result = repository.lookupUserByPhone(rawPhone)
            result.onSuccess { entry ->
                _lookupState.value = if (entry == null) {
                    PhoneLookupState.NotFound
                } else {
                    PhoneLookupState.Found(entry)
                }
            }.onFailure {
                _lookupState.value = PhoneLookupState.Error(LookupErrorKind.NETWORK_OR_PERMISSION)
            }
        }
    }

    fun startDirectChat(
        me: UserProfile,
        peer: PhoneDirectoryEntry,
        onOpened: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isCreatingChat.value = true
            _chatActionError.value = false
            val result = repository.getOrCreateDirectChat(me, peer)
            _isCreatingChat.value = false
            result.onSuccess { chatId ->
                _lookupState.value = PhoneLookupState.Idle
                onOpened(chatId)
            }.onFailure {
                _chatActionError.value = true
            }
        }
    }

    fun openSelfChat(
        me: UserProfile,
        onOpened: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isCreatingChat.value = true
            _chatActionError.value = false
            val result = repository.getOrCreateSelfChat(me)
            _isCreatingChat.value = false
            result.onSuccess { chatId ->
                onOpened(chatId)
            }.onFailure {
                _chatActionError.value = true
            }
        }
    }

    fun deleteSelfChat(chatId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteSelfChat(chatId)
            if (result.isSuccess) onDeleted()
        }
    }

    companion object {
        private const val TAG = "DiydorVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
