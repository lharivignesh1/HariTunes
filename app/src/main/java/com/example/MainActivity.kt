package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.CloudLibraryRepository
import com.example.data.firebase.configureAppCheck
import com.example.data.firebase.signOutFromHariTunes
import com.example.data.local.HariThemeMode
import com.example.data.local.LocalMusicRepository
import com.example.data.local.PreferencesRepository
import com.example.ui.HariTunesApp
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.HariTunesTheme
import com.example.viewmodel.HariTunesViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)
        com.example.data.music.providers.SpotifyAuthManager.onAuthCallbackIntent(intent)

        enableEdgeToEdge()

        setContent {
            HariTunesRoot()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        com.example.data.music.providers.SpotifyAuthManager.onAuthCallbackIntent(intent)
    }
}

@Composable
private fun HariTunesRoot() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefsRepo = remember { PreferencesRepository(appContext) }
    val settings by prefsRepo.settingsFlow.collectAsStateWithLifecycle(initialValue = com.example.data.local.PlayerSettingsState())

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val scope = rememberCoroutineScope()

    HariTunesTheme(themeMode = settings.themeMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = Firebase.auth.currentUser
                }
            )
        } else {
            val uid = user.uid
            key(uid) {
                val vm: HariTunesViewModel = viewModel(
                    key = uid,
                    factory = viewModelFactory {
                        initializer {
                            HariTunesViewModel(
                                appContext = appContext,
                                userId = uid,
                                cloudRepo = CloudLibraryRepository(appContext),
                                prefsRepo = prefsRepo,
                                localRepo = LocalMusicRepository(appContext)
                            )
                        }
                    }
                )
                HariTunesApp(
                    viewModel = vm,
                    userDisplayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Hari Listener",
                    userEmail = user.email.orEmpty(),
                    onSignOut = {
                        signOutFromHariTunes(
                            credentialManager = CredentialManager.create(context),
                            scope = scope,
                            onSignOutComplete = {
                                currentUser = null
                            }
                        )
                    }
                )
            }
        }
    }
}
