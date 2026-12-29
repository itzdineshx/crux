package com.openfield.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.openfield.app.core.theme.OpenFieldBackground
import com.openfield.app.core.theme.OpenFieldNavyText
import com.openfield.app.core.theme.OpenFieldPrimaryBlue
import com.openfield.app.core.theme.OpenFieldSecondaryText
import com.openfield.app.core.theme.OpenFieldTheme
import com.openfield.app.data.repository.OpenFieldRepository
import com.openfield.app.navigation.AppNavigation
import com.openfield.app.navigation.AppRoutes
import com.openfield.app.navigation.NavigationDispatcher

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Set window background before Compose renders to prevent theme flash.
        // Reads the already-cached StateFlow value — synchronous, no blocking.
        val cachedTheme = try {
            OpenFieldRepository.getInstance().settings.value.themeMode
        } catch (_: Exception) { "" }
        val isDarkSplash = cachedTheme.contains("Dark", ignoreCase = true) ||
                           cachedTheme.contains("AMOLED", ignoreCase = true)
        window.decorView.setBackgroundColor(
            if (isDarkSplash) android.graphics.Color.rgb(14, 14, 16)
            else android.graphics.Color.WHITE
        )

        handleIntent(intent)
        setContent {
            val settings by OpenFieldRepository.getInstance().settings.collectAsState()
            val systemInDark = isSystemInDarkTheme()
            val isDark = when {
                settings.themeMode.contains("Dark", ignoreCase = true) ||
                settings.themeMode.contains("Obsidian", ignoreCase = true) ||
                settings.themeMode.contains("AMOLED", ignoreCase = true) -> true
                settings.themeMode.equals("Light", ignoreCase = true) -> false
                else -> systemInDark
            }
            if (BuildConfig.DEBUG) {
                android.util.Log.i("CruxTheme", "themeMode='${settings.themeMode}', systemInDark=$systemInDark, isDark=$isDark")
            }

            OpenFieldTheme(darkTheme = isDark) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = OpenFieldBackground
                ) {
                    val prefs = remember { getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE) }
                    val lockEnabled = remember { prefs.getBoolean("biometric_lock_enabled", false) }
                    var isUnlocked by remember { mutableStateOf(!lockEnabled) }

                    fun triggerBiometricPrompt() {
                        val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                        val status = BiometricManager.from(this@MainActivity).canAuthenticate(authenticators)
                        if (status != BiometricManager.BIOMETRIC_SUCCESS) {
                            isUnlocked = true
                            return
                        }
                        val prompt = BiometricPrompt(
                            this@MainActivity,
                            ContextCompat.getMainExecutor(this@MainActivity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    isUnlocked = true
                                }
                            }
                        )
                        val info = BiometricPrompt.PromptInfo.Builder()
                            .setTitle(getString(R.string.biometric_lock_title))
                            .setSubtitle(getString(R.string.biometric_lock_subtitle))
                            .setAllowedAuthenticators(authenticators)
                            .build()
                        prompt.authenticate(info)
                    }

                    LaunchedEffect(lockEnabled) {
                        if (lockEnabled && !isUnlocked) {
                            triggerBiometricPrompt()
                        }
                    }

                    if (isUnlocked) {
                        AppNavigation()
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = OpenFieldPrimaryBlue,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.biometric_lock_title),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = OpenFieldNavyText
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.biometric_lock_subtitle),
                                style = MaterialTheme.typography.bodyMedium.copy(color = OpenFieldSecondaryText),
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(
                                onClick = { triggerBiometricPrompt() },
                                colors = ButtonDefaults.buttonColors(containerColor = OpenFieldPrimaryBlue)
                            ) {
                                Text(stringResource(R.string.biometric_unlock_button), color = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val type = intent.type

        when {
            // App Launcher Shortcuts
            action == "com.openfield.app.ACTION_CHAT" -> {
                NavigationDispatcher.navigateTo(AppRoutes.CHATS)
            }
            action == "com.openfield.app.ACTION_IMAGE" -> {
                NavigationDispatcher.navigateTo(AppRoutes.IMAGE_ANALYSIS)
            }
            action == "com.openfield.app.ACTION_DOCUMENT" -> {
                NavigationDispatcher.navigateTo(AppRoutes.DOCUMENT_QA)
            }
            action == "com.openfield.app.ACTION_PROBLEM" -> {
                NavigationDispatcher.navigateTo(AppRoutes.PROBLEM_SOLVER)
            }
            action == "com.openfield.app.ACTION_LEARN" -> {
                NavigationDispatcher.navigateTo(AppRoutes.LEARN_EXPLAIN)
            }
            action == "com.openfield.app.ACTION_WRITE" -> {
                NavigationDispatcher.navigateTo(AppRoutes.CREATE_WRITE)
            }

            // Android System Share Target (ACTION_SEND)
            action == Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                }

                if (type?.startsWith("image/") == true && streamUri != null) {
                    OpenFieldRepository.getInstance().imageAnalysisController.setImage(this, streamUri)
                    NavigationDispatcher.navigateTo(AppRoutes.IMAGE_ANALYSIS)
                } else if ((type == "application/pdf" || type?.contains("pdf") == true) && streamUri != null) {
                    OpenFieldRepository.getInstance().documentQaController.importPdf(this, streamUri)
                    NavigationDispatcher.navigateTo(AppRoutes.DOCUMENT_QA)
                } else if (type == "text/plain") {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    if (!sharedText.isNullOrBlank()) {
                        OpenFieldRepository.getInstance().sharedContextManager.handoffToWriter(
                            title = "Shared Text",
                            initialDraft = sharedText
                        )
                        NavigationDispatcher.navigateTo(AppRoutes.CREATE_WRITE)
                    }
                }
            }
        }
    }
}
