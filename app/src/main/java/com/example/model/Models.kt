package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ChatType {
    DIRECT,
    SELF;

    companion object {
        fun fromRaw(raw: String): ChatType =
            entries.firstOrNull { it.name == raw } ?: DIRECT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val bio: String = "",
    val avatarColorHex: String = "#0B6E75",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PhoneDirectoryEntry(
    @DocumentId val phoneKey: String = "",
    val userId: String = "",
    val displayName: String = "",
    val phoneNumber: String = "",
    val avatarColorHex: String = "#0B6E75",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Chat(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberPhones: Map<String, String> = emptyMap(),
    val memberColors: Map<String, String> = emptyMap(),
    val chatType: String = ChatType.DIRECT.name,
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedChatType(): ChatType = ChatType.fromRaw(chatType)

    fun peerUid(currentUserId: String): String =
        memberUids.firstOrNull { it != currentUserId } ?: currentUserId

    fun displayTitle(currentUserId: String, savedMessagesFallback: String): String =
        if (resolvedChatType() == ChatType.SELF) {
            savedMessagesFallback
        } else {
            val peer = peerUid(currentUserId)
            memberNames[peer]?.takeIf { it.isNotBlank() }
                ?: memberPhones[peer]
                ?: savedMessagesFallback
        }

    fun peerPhone(currentUserId: String): String {
        val peer = peerUid(currentUserId)
        return memberPhones[peer].orEmpty()
    }

    fun avatarHex(currentUserId: String): String {
        val peer = peerUid(currentUserId)
        return memberColors[peer]?.takeIf { it.startsWith("#") && it.length == 7 } ?: "#0B6E75"
    }
}

@Keep
@IgnoreExtraProperties
data class Message(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val edited: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
