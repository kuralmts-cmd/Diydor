package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.signOutFromDiydor
import com.example.data.DiydorRepository
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsListScreen
import com.example.ui.screens.NewChatScreen
import com.example.ui.screens.PhoneProfileScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.DiydorTheme
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.DiydorViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

const val ROUTE_CHATS = "chats"
const val ROUTE_NEW_CHAT = "new_chat"
const val ROUTE_PROFILE = "profile"
const val ROUTE_CHAT_DETAIL = "chat_detail/{chatId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DiydorTheme {
                DiydorRoot()
            }
        }
    }
}

@Composable
private fun DiydorRoot() {
    var firebaseError by remember { mutableStateOf<String?>(null) }
    val authResult = remember { runCatching { Firebase.auth } }
    val auth = authResult.getOrNull()
    var currentUser by remember(auth) { mutableStateOf(auth?.currentUser) }

    if (auth == null) {
        firebaseError = authResult.exceptionOrNull()?.localizedMessage ?: "Firebase sozlamalari topilmadi"
    }

    DisposableEffect(auth) {
        if (auth == null) {
            onDispose {}
        } else {
            val listener = FirebaseAuth.AuthStateListener { updatedAuth ->
                currentUser = updatedAuth.currentUser
            }
            auth.addAuthStateListener(listener)
            onDispose { auth.removeAuthStateListener(listener) }
        }
    }

    if (firebaseError != null) {
        FirebaseSetupError(firebaseError!!)
        return
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        // Key by uid so account switches cleanly tear down listeners & ViewModels
        key(user.uid) {
            AuthenticatedDiydorApp(
                currentUserId = user.uid,
                suggestedName = user.displayName.orEmpty(),
                googleEmail = user.email
            )
        }
    }
}

@Composable
private fun FirebaseSetupError(message: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Ilovani ishga tushirishda Firebase sozlamasi topilmadi.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Google/Firebase konfiguratsiyasi qo‘shilgan bo‘lishi kerak.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun AuthenticatedDiydorApp(
    currentUserId: String,
    suggestedName: String,
    googleEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val diydorViewModel: DiydorViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DiydorViewModel(DiydorRepository(db), currentUserId)
            }
        }
    )

    val profileState by diydorViewModel.profileState.collectAsStateWithLifecycle()
    val profileFormState by diydorViewModel.profileFormState.collectAsStateWithLifecycle()
    val chatsState by diydorViewModel.chatsState.collectAsStateWithLifecycle()
    val lookupState by diydorViewModel.lookupState.collectAsStateWithLifecycle()
    val isCreatingChat by diydorViewModel.isCreatingChat.collectAsStateWithLifecycle()
    val chatActionError by diydorViewModel.chatActionError.collectAsStateWithLifecycle()

    val performSignOut: () -> Unit = {
        signOutFromDiydor(
            credentialManager = credentialManager,
            scope = scope
        )
    }

    when (val state = profileState) {
        UiState.Loading -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        is UiState.Error -> {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.error_profile_save),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = performSignOut) {
                        Text(stringResource(R.string.action_sign_out))
                    }
                }
            }
        }

        is UiState.Success -> {
            val profile = state.data
            if (profile == null) {
                // Step 2: Require phone number + display name before entering chats
                PhoneProfileScreen(
                    suggestedName = suggestedName,
                    googleEmail = googleEmail,
                    formState = profileFormState,
                    onSave = { name, phone, bio, colorHex ->
                        diydorViewModel.saveProfile(
                            displayName = name,
                            rawPhone = phone,
                            bio = bio,
                            avatarColorHex = colorHex,
                            existingProfile = null
                        )
                    },
                    onClearError = diydorViewModel::clearProfileError,
                    onSignOut = performSignOut
                )
            } else {
                DiydorMainNav(
                    currentUserId = currentUserId,
                    profile = profile,
                    googleEmail = googleEmail,
                    chatsState = chatsState,
                    profileFormState = profileFormState,
                    lookupState = lookupState,
                    isCreatingChat = isCreatingChat,
                    chatActionError = chatActionError,
                    diydorViewModel = diydorViewModel,
                    onSignOut = performSignOut
                )
            }
        }
    }
}

@Composable
private fun DiydorMainNav(
    currentUserId: String,
    profile: UserProfile,
    googleEmail: String?,
    chatsState: UiState<List<com.example.model.Chat>>,
    profileFormState: com.example.ui.viewmodel.ProfileFormState,
    lookupState: com.example.ui.viewmodel.PhoneLookupState,
    isCreatingChat: Boolean,
    chatActionError: Boolean,
    diydorViewModel: DiydorViewModel,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_CHATS
    ) {
        composable(ROUTE_CHATS) {
            ChatsListScreen(
                currentUserId = currentUserId,
                profile = profile,
                chatsState = chatsState,
                onChatClick = { chatId ->
                    navController.navigate("chat_detail/$chatId")
                },
                onNewChatClick = {
                    diydorViewModel.clearLookupState()
                    navController.navigate(ROUTE_NEW_CHAT)
                },
                onOpenSavedClick = {
                    diydorViewModel.openSelfChat(profile) { chatId ->
                        navController.navigate("chat_detail/$chatId")
                    }
                },
                onProfileClick = {
                    diydorViewModel.clearProfileError()
                    navController.navigate(ROUTE_PROFILE)
                }
            )
        }

        composable(ROUTE_NEW_CHAT) {
            NewChatScreen(
                currentUserId = currentUserId,
                lookupState = lookupState,
                isCreatingChat = isCreatingChat,
                hasChatActionError = chatActionError,
                onSearchPhone = diydorViewModel::lookupByPhone,
                onClearLookup = diydorViewModel::clearLookupState,
                onStartChat = { peer ->
                    diydorViewModel.startDirectChat(profile, peer) { chatId ->
                        navController.navigate("chat_detail/$chatId") {
                            popUpTo(ROUTE_CHATS)
                        }
                    }
                },
                onOpenSavedChat = {
                    diydorViewModel.openSelfChat(profile) { chatId ->
                        navController.navigate("chat_detail/$chatId") {
                            popUpTo(ROUTE_CHATS)
                        }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(ROUTE_PROFILE) {
            ProfileScreen(
                profile = profile,
                googleEmail = googleEmail,
                formState = profileFormState,
                onSave = { name, phone, bio, colorHex ->
                    diydorViewModel.saveProfile(
                        displayName = name,
                        rawPhone = phone,
                        bio = bio,
                        avatarColorHex = colorHex,
                        existingProfile = profile
                    )
                },
                onClearError = diydorViewModel::clearProfileError,
                onSignOut = onSignOut,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = ROUTE_CHAT_DETAIL,
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { backStackEntry ->
            val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
            if (chatId.isNotBlank()) {
                val chatViewModel: ChatViewModel = viewModel(
                    key = "${currentUserId}_$chatId",
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            val databaseId = app.getString(R.string.firestore_database_id)
                            val db = FirebaseFirestore.getInstance(databaseId)
                            ChatViewModel(DiydorRepository(db), chatId, currentUserId)
                        }
                    }
                )
                val chatState by chatViewModel.chatState.collectAsStateWithLifecycle()
                val messagesState by chatViewModel.messagesState.collectAsStateWithLifecycle()
                val isSending by chatViewModel.isSending.collectAsStateWithLifecycle()
                val actionError by chatViewModel.actionError.collectAsStateWithLifecycle()

                ChatDetailScreen(
                    currentUserId = currentUserId,
                    currentUserName = profile.displayName,
                    chatState = chatState,
                    messagesState = messagesState,
                    isSending = isSending,
                    actionError = actionError,
                    onClearError = chatViewModel::clearError,
                    onSendMessage = { chat, text, onSent ->
                        chatViewModel.sendMessage(chat, profile.displayName, text, onSent)
                    },
                    onEditMessage = { msg, newText, isLatest, onEdited ->
                        chatViewModel.editMessage(msg, newText, isLatest, onEdited)
                    },
                    onDeleteMessage = chatViewModel::deleteMessage,
                    onDeleteSelfChat = {
                        diydorViewModel.deleteSelfChat(chatId) {
                            navController.popBackStack()
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
