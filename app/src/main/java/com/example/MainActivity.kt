package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOutSafely
import com.example.data.FirestoreRepository
import com.example.data.PreferencesManager
import com.example.notifications.AlderNotificationHelper
import com.example.ui.KlaudApp
import com.example.ui.KlaudViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.KlaudTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)
        AlderNotificationHelper.ensureChannel(this)

        enableEdgeToEdge()

        val prefsManager = PreferencesManager(applicationContext)
        val firestoreRepository = FirestoreRepository(applicationContext)

        setContent {
            val preferences by prefsManager.preferences.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            val credentialManager = remember { CredentialManager.create(this@MainActivity) }

            var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose {
                    Firebase.auth.removeAuthStateListener(listener)
                }
            }

            LaunchedEffect(Unit) {
                if (currentUser == null) {
                    attemptAutoSignIn(
                        context = this@MainActivity,
                        credentialManager = credentialManager,
                        scope = scope,
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                        onUnauthenticated = { /* stay on AuthScreen */ }
                    )
                }
            }

            KlaudTheme(themeMode = preferences.themeMode) {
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
                        val alderViewModel: KlaudViewModel = viewModel(
                            key = uid,
                            factory = viewModelFactory {
                                initializer {
                                    KlaudViewModel(
                                        uid = uid,
                                        repository = firestoreRepository,
                                        prefsManager = prefsManager,
                                        appContext = applicationContext
                                    )
                                }
                            }
                        )
                        KlaudApp(
                            viewModel = alderViewModel,
                            onSignOutConfirmed = {
                                signOutSafely(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onComplete = {
                                        prefsManager.clearAccountCache()
                                        currentUser = null
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
