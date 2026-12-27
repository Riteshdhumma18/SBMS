package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.di.AppContainer
import com.example.core.di.DefaultAppContainer
import com.example.core.network.authStateFlow
import com.example.core.preferences.ThemePreference
import com.example.core.security.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.navigation.OfflinePreviewShell
import com.example.ui.navigation.VyaparAppShell
import com.example.ui.theme.VyaparTheme
import com.example.ui.viewmodel.WorkspaceViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Step 1: Configure App Check with launch Intent BEFORE any UI, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val appContainer: AppContainer = DefaultAppContainer(applicationContext)

        setContent {
            VyaparRoot(appContainer = appContainer)
        }
    }
}

@Composable
private fun VyaparRoot(appContainer: AppContainer) {
    val auth = appContainer.auth
    val currentUser by remember(auth) { auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var offlinePreview by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null && offlinePreview) {
            offlinePreview = false
        }
    }

    val user = currentUser
    if (user == null) {
        VyaparTheme {
            if (offlinePreview) {
                OfflinePreviewShell(
                    onExitToSignIn = { offlinePreview = false }
                )
            } else {
                AuthScreen(
                    onAuthSuccess = { offlinePreview = false },
                    onExploreSampleWorkspace = { offlinePreview = true }
                )
            }
        }
    } else {
        val uid = user.uid
        key(uid) {
            val workspaceViewModel: WorkspaceViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        WorkspaceViewModel(
                            currentUserId = uid,
                            businessRepository = appContainer.businessRepository,
                            snapshotRepository = appContainer.workspaceSnapshotRepository,
                            purchaseRepository = appContainer.purchaseRepository,
                            teamBranchRepository = appContainer.teamBranchRepository,
                            preferencesRepository = appContainer.preferencesRepository
                        )
                    }
                }
            )
            val preferences by workspaceViewModel.preferences.collectAsStateWithLifecycle()
            val darkTheme = when (preferences.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }
            VyaparTheme(darkTheme = darkTheme) {
                VyaparAppShell(
                    currentUserId = uid,
                    appContainer = appContainer,
                    workspaceViewModel = workspaceViewModel
                )
            }
        }
    }
}
