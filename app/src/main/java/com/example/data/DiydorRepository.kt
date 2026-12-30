package com.example.data

import android.content.Context
import com.example.R
import com.example.model.Chat
import com.example.model.ChatType
import com.example.model.Message
import com.example.model.PhoneDirectoryEntry
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PhoneAlreadyTakenException : IllegalStateException("Phone number already registered by another user")

class DiydorRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    // --- User Profile ---

    fun observeMyProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection(USERS_COLLECTION).document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    suspend fun saveUserProfile(
        displayName: String,
        rawPhone: String,
        bio: String,
        avatarColorHex: String,
        existingProfile: UserProfile?
    ): Result<UserProfile> {
        var logPath = USERS_COLLECTION
        return try {
            val uid = requireUserId()
            val trimmedName = displayName.trim()
            val trimmedBio = bio.trim()
            require(trimmedName.length in 2..50) { "Display name must be 2..50 chars" }
            require(trimmedBio.length <= 120) { "Bio must be <= 120 chars" }
            val normalized = PhoneUtils.normalize(rawPhone)
                ?: throw IllegalArgumentException("Invalid phone number")
            require(Regex("^#[0-9A-Fa-f]{6}$").matches(avatarColorHex)) { "Invalid avatar hex" }

            // Check phone directory ownership so one number isn't silently hijacked
            val dirRef = db.collection(PHONE_DIRECTORY_COLLECTION).document(normalized.key)
            logPath = dirRef.path
            val existingDir = dirRef.get().await()
            if (existingDir.exists()) {
                val ownerUid = existingDir.getString("userId")
                if (!ownerUid.isNullOrBlank() && ownerUid != uid) {
                    throw PhoneAlreadyTakenException()
                }
            }

            val userRef = db.collection(USERS_COLLECTION).document(uid)
            logPath = userRef.path
            val batch = db.batch()

            val oldPhoneKey = existingProfile?.phoneNumber?.let { PhoneUtils.normalize(it)?.key }

            if (existingProfile == null) {
                val userPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", trimmedName)
                    put("phoneNumber", normalized.formatted)
                    if (trimmedBio.isNotEmpty()) put("bio", trimmedBio)
                    put("avatarColorHex", avatarColorHex)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(userRef, userPayload)
            } else {
                val updatePayload = mapOf<String, Any>(
                    "displayName" to trimmedName,
                    "phoneNumber" to normalized.formatted,
                    "bio" to trimmedBio,
                    "avatarColorHex" to avatarColorHex,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.update(userRef, updatePayload)
            }

            if (existingDir.exists() && existingDir.getString("userId") == uid) {
                batch.update(
                    dirRef,
                    mapOf<String, Any>(
                        "displayName" to trimmedName,
                        "phoneNumber" to normalized.formatted,
                        "avatarColorHex" to avatarColorHex,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    dirRef,
                    mapOf<String, Any>(
                        "userId" to uid,
                        "displayName" to trimmedName,
                        "phoneNumber" to normalized.formatted,
                        "avatarColorHex" to avatarColorHex,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (oldPhoneKey != null && oldPhoneKey != normalized.key) {
                val oldDirRef = db.collection(PHONE_DIRECTORY_COLLECTION).document(oldPhoneKey)
                batch.delete(oldDirRef)
            }

            batch.commit().await()

            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = trimmedName,
                    phoneNumber = normalized.formatted,
                    bio = trimmedBio,
                    avatarColorHex = avatarColorHex,
                    createdAt = existingProfile?.createdAt ?: Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: PhoneAlreadyTakenException) {
            Result.failure(e)
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, logPath)
            Result.failure(e)
        }
    }

    // --- Phone Directory Lookup ---

    suspend fun lookupUserByPhone(rawPhone: String): Result<PhoneDirectoryEntry?> {
        val normalized = PhoneUtils.normalize(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Invalid phone number"))
        val path = "$PHONE_DIRECTORY_COLLECTION/${normalized.key}"
        return try {
            requireUserId()
            val snapshot = db.collection(PHONE_DIRECTORY_COLLECTION)
                .document(normalized.key)
                .get()
                .await()
            if (!snapshot.exists()) {
                Result.success(null)
            } else {
                val entry = snapshot.toObject(
                    PhoneDirectoryEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                Result.success(entry)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    // --- Chats ---

    fun observeChats(userId: String): Flow<List<Chat>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        emitAll(
            db.collection(CHATS_COLLECTION)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Chat::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.LIST, CHATS_COLLECTION)
                    throw error
                }
        )
    }

    fun observeChat(chatId: String, userId: String): Flow<Chat?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection(CHATS_COLLECTION).document(chatId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        Chat::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    suspend fun getOrCreateDirectChat(
        me: UserProfile,
        peer: PhoneDirectoryEntry
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (peer.userId == uid) {
            return getOrCreateSelfChat(me)
        }
        val sortedUids = listOf(uid, peer.userId).sorted()
        val chatId = "${sortedUids[0]}_${sortedUids[1]}"
        val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
        return try {
            val existing = chatRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf<String, Any>(
                    "memberUids" to sortedUids,
                    "memberNames" to mapOf(
                        uid to me.displayName,
                        peer.userId to peer.displayName
                    ),
                    "memberPhones" to mapOf(
                        uid to me.phoneNumber,
                        peer.userId to peer.phoneNumber
                    ),
                    "memberColors" to mapOf(
                        uid to me.avatarColorHex,
                        peer.userId to peer.avatarColorHex
                    ),
                    "chatType" to ChatType.DIRECT.name,
                    "lastMessageText" to "",
                    "lastMessageSenderId" to "",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                chatRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun getOrCreateSelfChat(me: UserProfile): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val chatId = "self_$uid"
        val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
        return try {
            val existing = chatRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf<String, Any>(
                    "memberUids" to listOf(uid),
                    "memberNames" to mapOf(uid to me.displayName),
                    "memberPhones" to mapOf(uid to me.phoneNumber),
                    "memberColors" to mapOf(uid to me.avatarColorHex),
                    "chatType" to ChatType.SELF.name,
                    "lastMessageText" to "",
                    "lastMessageSenderId" to "",
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                chatRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, chatRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteSelfChat(chatId: String): Result<Unit> {
        val path = "$CHATS_COLLECTION/$chatId"
        return try {
            requireUserId()
            db.collection(CHATS_COLLECTION).document(chatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Messages ---

    fun observeMessages(chatId: String, userId: String): Flow<List<Message>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION"
        emitAll(
            db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Message::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    suspend fun sendMessage(
        chat: Chat,
        senderName: String,
        rawText: String
    ): Result<Unit> {
        val text = rawText.trim()
        if (text.isEmpty() || text.length > 2000) {
            return Result.failure(IllegalArgumentException("Message text must be 1..2000 chars"))
        }
        val path = "$CHATS_COLLECTION/${chat.id}/$MESSAGES_SUBCOLLECTION"
        return try {
            val uid = requireUserId()
            require(chat.id.isNotBlank()) { "Chat ID required" }
            val safeSenderName = senderName.trim().ifEmpty { "Foydalanuvchi" }.take(50)
            val chatRef = db.collection(CHATS_COLLECTION).document(chat.id)
            val messageRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document()
            val preview = text.take(500)

            val batch = db.batch()
            batch.set(
                messageRef,
                mapOf<String, Any>(
                    "chatId" to chat.id,
                    "senderId" to uid,
                    "senderName" to safeSenderName,
                    "memberUids" to chat.memberUids,
                    "text" to text,
                    "edited" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                chatRef,
                mapOf<String, Any>(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(
        chatId: String,
        messageId: String,
        rawText: String,
        updateChatPreview: Boolean
    ): Result<Unit> {
        val text = rawText.trim()
        if (text.isEmpty() || text.length > 2000) {
            return Result.failure(IllegalArgumentException("Message text must be 1..2000 chars"))
        }
        val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        return try {
            val uid = requireUserId()
            val chatRef = db.collection(CHATS_COLLECTION).document(chatId)
            val msgRef = chatRef.collection(MESSAGES_SUBCOLLECTION).document(messageId)
            val batch = db.batch()
            batch.update(
                msgRef,
                mapOf<String, Any>(
                    "text" to text,
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (updateChatPreview) {
                batch.update(
                    chatRef,
                    mapOf<String, Any>(
                        "lastMessageText" to text.take(500),
                        "lastMessageSenderId" to uid,
                        "lastMessageAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMessage(
        chatId: String,
        messageId: String
    ): Result<Unit> {
        val path = "$CHATS_COLLECTION/$chatId/$MESSAGES_SUBCOLLECTION/$messageId"
        return try {
            requireUserId()
            db.collection(CHATS_COLLECTION)
                .document(chatId)
                .collection(MESSAGES_SUBCOLLECTION)
                .document(messageId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        uid: String,
        error: Throwable,
        op: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, op, path)
        }
    }

    companion object {
        const val USERS_COLLECTION = "users"
        const val PHONE_DIRECTORY_COLLECTION = "phoneDirectory"
        const val CHATS_COLLECTION = "chats"
        const val MESSAGES_SUBCOLLECTION = "messages"
    }
}
