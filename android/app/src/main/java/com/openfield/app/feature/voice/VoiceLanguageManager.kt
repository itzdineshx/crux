package com.openfield.app.feature.voice

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executor

data class VoiceLanguage(
    val tag: String,
    val displayName: String,
    val isDefault: Boolean = false,
    val isPrimary: Boolean = false
)

sealed interface VoiceLanguageStatus {
    data object Installed : VoiceLanguageStatus
    data object NotInstalled : VoiceLanguageStatus
    data class Downloading(val progress: Float? = null, val isWaitingForWifi: Boolean = false) : VoiceLanguageStatus
    data object Unsupported : VoiceLanguageStatus
    data object Unknown : VoiceLanguageStatus
}

enum class VoiceNetworkState {
    UNMETERED,    // Wi-Fi or unmetered connection
    METERED,      // Mobile data / metered
    DISCONNECTED  // No active network
}

/**
 * Abstraction for system speech recognition support and model download.
 * Decouples Android platform APIs for unit testability without Robolectric.
 */
interface SpeechRecognitionSupportProvider {
    fun isAvailable(): Boolean
    fun checkSupport(
        languageTag: String,
        onResult: (installed: Boolean, pending: Boolean, supported: Boolean, resolvedTag: String?) -> Unit,
        onError: (Int) -> Unit
    )
    fun checkAllSupport(
        onResult: (installed: List<String>, pending: List<String>, supported: List<String>) -> Unit,
        onError: (Int) -> Unit
    ) {
        onError(-1)
    }
    fun triggerDownload(
        languageTag: String,
        onProgress: (Float) -> Unit,
        onSuccess: () -> Unit,
        onScheduled: () -> Unit,
        onError: (Int) -> Unit
    )
    fun openSystemSpeechSettings(context: Context): Boolean
}

/**
 * Android system implementation of speech support detection and model download.
 */
class DefaultSpeechRecognitionSupportProvider(
    private val context: Context,
    private val executor: Executor = ContextCompat.getMainExecutor(context)
) : SpeechRecognitionSupportProvider {

    private val tag = "VoiceLangProvider"

    override fun isAvailable(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override fun checkAllSupport(
        onResult: (installed: List<String>, pending: List<String>, supported: List<String>) -> Unit,
        onError: (Int) -> Unit
    ) {
        if (!isAvailable()) {
            onResult(emptyList(), emptyList(), emptyList())
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoiceLanguageManager.DEFAULT_LANGUAGE_TAG)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }

                recognizer.checkRecognitionSupport(
                    intent,
                    executor,
                    object : RecognitionSupportCallback {
                        override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                            try { recognizer.destroy() } catch (_: Exception) {}
                            val installedLangs = recognitionSupport.installedOnDeviceLanguages
                            val pendingLangs = recognitionSupport.pendingOnDeviceLanguages
                            val supportedLangs = recognitionSupport.supportedOnDeviceLanguages
                            Log.i(tag, "checkAllSupport: installed=$installedLangs pending=$pendingLangs supported=$supportedLangs")
                            onResult(installedLangs, pendingLangs, supportedLangs)
                        }

                        override fun onError(error: Int) {
                            try { recognizer.destroy() } catch (_: Exception) {}
                            Log.w(tag, "checkAllSupport onError: $error")
                            onError(error)
                        }
                    }
                )
            } catch (e: Throwable) {
                Log.w(tag, "checkAllSupport threw exception", e)
                onError(-1)
            }
        } else {
            onError(-2)
        }
    }

    override fun checkSupport(
        languageTag: String,
        onResult: (installed: Boolean, pending: Boolean, supported: Boolean, resolvedTag: String?) -> Unit,
        onError: (Int) -> Unit
    ) {
        if (!isAvailable()) {
            onResult(false, false, false, null)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }

                recognizer.checkRecognitionSupport(
                    intent,
                    executor,
                    object : RecognitionSupportCallback {
                        override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                            try { recognizer.destroy() } catch (_: Exception) {}

                            val installedLangs = recognitionSupport.installedOnDeviceLanguages
                            val pendingLangs = recognitionSupport.pendingOnDeviceLanguages
                            val supportedLangs = recognitionSupport.supportedOnDeviceLanguages

                            Log.i(tag, "checkSupport($languageTag): installed=$installedLangs pending=$pendingLangs supported=$supportedLangs")

                            fun matches(langs: List<String>): Boolean {
                                val cleanTag = languageTag.replace("-", "_").lowercase()
                                val baseLang = languageTag.split("-", "_").first().lowercase()
                                return langs.any {
                                    val candidate = it.replace("-", "_").lowercase()
                                    candidate == cleanTag || candidate == baseLang || cleanTag.startsWith(candidate) || (baseLang == "en" && candidate.startsWith("en"))
                                }
                            }

                            val isInstalled = matches(installedLangs)
                            val isPending = matches(pendingLangs)
                            val isSupported = matches(supportedLangs) || isInstalled || isPending

                            val baseLang = languageTag.split("-", "_").first().lowercase()
                            val resolvedTag = if (isInstalled && baseLang == "en") {
                                val normalized = installedLangs.associateBy { it.replace("_", "-").lowercase() }
                                normalized[languageTag.lowercase()]
                                    ?: normalized["en-in"]
                                    ?: normalized["en-us"]
                                    ?: normalized["en-gb"]
                                    ?: normalized["en"]
                                    ?: installedLangs.firstOrNull { it.lowercase().startsWith("en") }?.replace("_", "-")
                            } else {
                                null
                            }

                            onResult(isInstalled, isPending, isSupported, resolvedTag)
                        }

                        override fun onError(error: Int) {
                            try { recognizer.destroy() } catch (_: Exception) {}
                            Log.w(tag, "checkRecognitionSupport onError: $error")
                            onError(error)
                        }
                    }
                )
            } catch (e: Throwable) {
                Log.w(tag, "checkRecognitionSupport threw exception", e)
                onError(-1)
            }
        } else {
            // Android 12 and below don't have checkRecognitionSupport API
            onError(-2)
        }
    }

    override fun triggerDownload(
        languageTag: String,
        onProgress: (Float) -> Unit,
        onSuccess: () -> Unit,
        onScheduled: () -> Unit,
        onError: (Int) -> Unit
    ) {
        if (!isAvailable()) {
            onError(-1)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) { // API 34
            try {
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }

                recognizer.triggerModelDownload(
                    intent,
                    executor,
                    object : android.speech.ModelDownloadListener {
                        override fun onProgress(completedPercent: Int) {
                            onProgress(completedPercent / 100f)
                        }

                        override fun onSuccess() {
                            try { recognizer.destroy() } catch (_: Exception) {}
                            onSuccess()
                        }

                        override fun onScheduled() {
                            onScheduled()
                        }

                        override fun onError(error: Int) {
                            try { recognizer.destroy() } catch (_: Exception) {}
                            Log.w(tag, "triggerModelDownload onError: $error")
                            onError(error)
                        }
                    }
                )
            } catch (e: Throwable) {
                Log.e(tag, "triggerModelDownload API 34 threw exception", e)
                onError(-1)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { // API 33
            try {
                val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                recognizer.triggerModelDownload(intent)
                onScheduled()
                try { recognizer.destroy() } catch (_: Exception) {}
            } catch (e: Throwable) {
                Log.e(tag, "triggerModelDownload API 33 threw exception", e)
                onError(-1)
            }
        } else {
            // API 26-32: No in-app download trigger API
            onError(-2)
        }
    }

    override fun openSystemSpeechSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent("com.google.android.voicesearch.SPEECH_SETTINGS"),
            Intent("android.settings.VOICE_INPUT_SETTINGS"),
            Intent(Settings.ACTION_LOCALE_SETTINGS)
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: Exception) {}
        }
        return false
    }
}

/**
 * Single source of truth for offline speech pack management in OpenField / CRUX.
 */
class VoiceLanguageManager(
    private val context: Context,
    private val supportProvider: SpeechRecognitionSupportProvider = DefaultSpeechRecognitionSupportProvider(context),
    private val sharedPreferences: SharedPreferences = context.getSharedPreferences("openfield_prefs", Context.MODE_PRIVATE),
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
) {
    private val tag = "VoiceLangManager"

    companion object {
        const val PREF_VOICE_LANGUAGE = "pref_voice_language"
        const val PREF_VOICE_LANGUAGES_SET = "pref_voice_languages_set"
        const val PREF_VOICE_ONLINE_FALLBACK = "pref_voice_online_fallback_opt_in"
        const val PREF_STATUS_PREFIX = "pref_voice_pack_status_"
        const val PREF_WORKING_ENGLISH_TAG = "pref_working_english_tag"
        const val DEFAULT_LANGUAGE_TAG = "en-IN"

        val LANGUAGES = listOf(
            VoiceLanguage("en-IN", "English (India)", isDefault = true, isPrimary = true),
            VoiceLanguage("en-US", "English (US)", isPrimary = true),
            VoiceLanguage("hi-IN", "Hindi", isPrimary = true),
            VoiceLanguage("ta-IN", "Tamil", isPrimary = true),
            VoiceLanguage("te-IN", "Telugu"),
            VoiceLanguage("kn-IN", "Kannada"),
            VoiceLanguage("ml-IN", "Malayalam"),
            VoiceLanguage("bn-IN", "Bengali"),
            VoiceLanguage("mr-IN", "Marathi"),
            VoiceLanguage("gu-IN", "Gujarati"),
            VoiceLanguage("es-ES", "Spanish"),
            VoiceLanguage("fr-FR", "French"),
            VoiceLanguage("de-DE", "German"),
            VoiceLanguage("ja-JP", "Japanese"),
            VoiceLanguage("ko-KR", "Korean")
        )

        fun findByTag(tag: String): VoiceLanguage {
            return LANGUAGES.firstOrNull { it.tag.equals(tag, ignoreCase = true) }
                ?: LANGUAGES.first { it.isDefault }
        }
    }

    @Volatile
    private var resolvedEnglishTag: String? = sharedPreferences.getString(PREF_WORKING_ENGLISH_TAG, null)

    private var autoPreparedEnglish = false

    @Volatile
    private var isCheckingSupport = false

    private val _offlineMode = MutableStateFlow(sharedPreferences.getBoolean("pref_offline_mode", true))
    val offlineMode: StateFlow<Boolean> = _offlineMode.asStateFlow()

    fun setOfflineMode(enabled: Boolean) {
        _offlineMode.value = enabled
        sharedPreferences.edit().putBoolean("pref_offline_mode", enabled).apply()
    }

    private val lastOfflineFailure = java.util.concurrent.ConcurrentHashMap<String, Long>()

    internal fun recordOfflineFailure(locale: java.util.Locale) {
        lastOfflineFailure[locale.language] = android.os.SystemClock.elapsedRealtime()
    }

    internal fun shouldTryOnlineFirst(locale: java.util.Locale): Boolean {
        val failedAt = lastOfflineFailure[locale.language] ?: return false
        return android.os.SystemClock.elapsedRealtime() - failedAt < 120_000
    }

    internal fun clearOfflineFailure(locale: java.util.Locale) {
        lastOfflineFailure.remove(locale.language)
    }

    fun canUseOnlineRecognition(): Boolean = !_offlineMode.value && _allowOnlineFallback.value

    private val _allowOnlineFallback = MutableStateFlow(
        sharedPreferences.getBoolean(PREF_VOICE_ONLINE_FALLBACK, false)
    )
    val allowOnlineFallback: StateFlow<Boolean> = _allowOnlineFallback.asStateFlow()

    private val initialSelectedTags: Set<String> = run {
        val savedSet = sharedPreferences.getStringSet(PREF_VOICE_LANGUAGES_SET, null)
            ?.map { findByTag(it).tag }
            ?.toSet()
        if (!savedSet.isNullOrEmpty()) {
            savedSet
        } else {
            val legacy = sharedPreferences.getString(PREF_VOICE_LANGUAGE, DEFAULT_LANGUAGE_TAG) ?: DEFAULT_LANGUAGE_TAG
            setOf(findByTag(legacy).tag)
        }
    }

    private val _selectedLanguageTags = MutableStateFlow(initialSelectedTags)
    val selectedLanguageTags: StateFlow<Set<String>> = _selectedLanguageTags.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(
        run {
            val savedActive = findByTag(
                sharedPreferences.getString(PREF_VOICE_LANGUAGE, DEFAULT_LANGUAGE_TAG) ?: DEFAULT_LANGUAGE_TAG
            )
            if (initialSelectedTags.contains(savedActive.tag)) savedActive
            else findByTag(initialSelectedTags.first())
        }
    )
    val selectedLanguage: StateFlow<VoiceLanguage> = _selectedLanguage.asStateFlow()

    private val _languageStatuses = MutableStateFlow<Map<String, VoiceLanguageStatus>>(
        LANGUAGES.associate { lang ->
            val cached = sharedPreferences.getString(PREF_STATUS_PREFIX + lang.tag, null)
            val initial = when (cached) {
                "Installed" -> VoiceLanguageStatus.Installed
                "NotInstalled" -> VoiceLanguageStatus.NotInstalled
                "Unsupported" -> VoiceLanguageStatus.Unsupported
                else -> if (lang.isDefault && supportProvider.isAvailable()) VoiceLanguageStatus.Installed else VoiceLanguageStatus.Unknown
            }
            lang.tag to initial
        }
    )
    val languageStatuses: StateFlow<Map<String, VoiceLanguageStatus>> = _languageStatuses.asStateFlow()

    private var pollingJob: Job? = null
    private val activeDownloads = mutableSetOf<String>()

    init {
        // Automatically check initial status for all languages on startup
        refreshAllLanguageStatuses()
    }

    fun isRecognitionAvailable(): Boolean = supportProvider.isAvailable()

    fun getStatus(languageTag: String): VoiceLanguageStatus {
        return _languageStatuses.value[languageTag] ?: VoiceLanguageStatus.Unknown
    }

    fun isLanguageInstalled(languageTag: String): Boolean {
        return getStatus(languageTag) is VoiceLanguageStatus.Installed
    }

    fun isLanguageUsable(languageTag: String): Boolean {
        return isLanguageInstalled(languageTag) || canUseOnlineRecognition()
    }

    fun setAllowOnlineFallback(enabled: Boolean) {
        _allowOnlineFallback.value = enabled
        sharedPreferences.edit().putBoolean(PREF_VOICE_ONLINE_FALLBACK, enabled).apply()
    }

    fun setActiveLanguage(languageTag: String): Boolean {
        val target = findByTag(languageTag)
        if (!isLanguageUsable(target.tag)) return false
        val updatedSet = _selectedLanguageTags.value.toMutableSet().apply { add(target.tag) }
        _selectedLanguageTags.value = updatedSet
        _selectedLanguage.value = target
        sharedPreferences.edit()
            .putStringSet(PREF_VOICE_LANGUAGES_SET, updatedSet)
            .putString(PREF_VOICE_LANGUAGE, target.tag)
            .apply()
        return true
    }

    fun toggleLanguageSelection(languageTag: String): Boolean {
        val target = findByTag(languageTag)
        val currentSet = _selectedLanguageTags.value.toMutableSet()
        if (currentSet.contains(target.tag)) {
            if (currentSet.size <= 1) return false // Always keep at least 1 language selected
            currentSet.remove(target.tag)
            _selectedLanguageTags.value = currentSet
            val nextActive = if (_selectedLanguage.value.tag == target.tag) {
                findByTag(currentSet.first())
            } else {
                _selectedLanguage.value
            }
            _selectedLanguage.value = nextActive
            sharedPreferences.edit()
                .putStringSet(PREF_VOICE_LANGUAGES_SET, currentSet)
                .putString(PREF_VOICE_LANGUAGE, nextActive.tag)
                .apply()
            return true
        } else {
            if (!isLanguageUsable(target.tag)) return false
            currentSet.add(target.tag)
            _selectedLanguageTags.value = currentSet
            _selectedLanguage.value = target
            sharedPreferences.edit()
                .putStringSet(PREF_VOICE_LANGUAGES_SET, currentSet)
                .putString(PREF_VOICE_LANGUAGE, target.tag)
                .apply()
            return true
        }
    }

    fun selectLanguage(languageTag: String): Boolean {
        val target = findByTag(languageTag)
        if (isLanguageUsable(target.tag)) {
            return setActiveLanguage(target.tag)
        }
        return false
    }

    /**
     * Updates and caches observed status from runtime recognition events
     * (e.g. error 13/12 -> NotInstalled, onReadyForSpeech -> Installed).
     */
    fun recordRuntimeObservation(languageTag: String, isInstalled: Boolean) {
        val normalizedTag = findByTag(languageTag).tag
        val newStatus = if (isInstalled) VoiceLanguageStatus.Installed else VoiceLanguageStatus.NotInstalled
        updateStatus(normalizedTag, newStatus)
    }

    fun recordWorkingEnglishTag(tag: String) {
        if (tag.startsWith("en", ignoreCase = true) && tag.contains("-")) {
            resolvedEnglishTag = tag
            sharedPreferences.edit().putString(PREF_WORKING_ENGLISH_TAG, tag).apply()
        }
    }

    fun clearWorkingEnglishTag() {
        resolvedEnglishTag = null
        sharedPreferences.edit().remove(PREF_WORKING_ENGLISH_TAG).apply()
    }

    fun getRecognitionLocale(language: VoiceLanguage = _selectedLanguage.value): java.util.Locale {
        val effectiveTag = if (language.tag.startsWith("en", ignoreCase = true) && isLanguageInstalled(language.tag)) {
            resolvedEnglishTag ?: language.tag
        } else {
            language.tag
        }
        return java.util.Locale.forLanguageTag(effectiveTag)
    }

    private fun updateStatus(languageTag: String, status: VoiceLanguageStatus) {
        val current = _languageStatuses.value.toMutableMap()
        current[languageTag] = status
        _languageStatuses.value = current

        // Cache persistent states
        val cachedString = when (status) {
            is VoiceLanguageStatus.Installed -> "Installed"
            is VoiceLanguageStatus.NotInstalled -> "NotInstalled"
            is VoiceLanguageStatus.Unsupported -> "Unsupported"
            else -> null
        }
        if (cachedString != null) {
            sharedPreferences.edit().putString(PREF_STATUS_PREFIX + languageTag, cachedString).apply()
        }
    }

    fun getNetworkState(): VoiceNetworkState {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return VoiceNetworkState.DISCONNECTED

        val activeNetwork = cm.activeNetwork ?: return VoiceNetworkState.DISCONNECTED
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return VoiceNetworkState.DISCONNECTED

        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) return VoiceNetworkState.DISCONNECTED

        val isMetered = cm.isActiveNetworkMetered
        return if (isMetered) VoiceNetworkState.METERED else VoiceNetworkState.UNMETERED
    }

    private fun matchesLanguageList(languageTag: String, langs: List<String>): Boolean {
        val cleanTag = languageTag.replace("-", "_").lowercase()
        val baseLang = languageTag.split("-", "_").first().lowercase()
        return langs.any {
            val candidate = it.replace("-", "_").lowercase()
            candidate == cleanTag || candidate == baseLang || cleanTag.startsWith(candidate) || (baseLang == "en" && candidate.startsWith("en"))
        }
    }

    private fun resolveEnglishVariant(langs: List<String>): String? {
        val normalized = langs.associateBy { it.replace("_", "-").lowercase() }
        return normalized["en-in"]
            ?: normalized["en-us"]
            ?: normalized["en-gb"]
            ?: normalized["en"]
            ?: langs.firstOrNull { it.lowercase().startsWith("en") }?.replace("_", "-")
    }

    fun refreshAllLanguageStatuses() {
        if (isCheckingSupport) return
        isCheckingSupport = true
        supportProvider.checkAllSupport(
            onResult = { installedLangs, pendingLangs, supportedLangs ->
                isCheckingSupport = false
                val isUnmetered = getNetworkState() == VoiceNetworkState.UNMETERED
                LANGUAGES.forEach { lang ->
                    val isInstalled = matchesLanguageList(lang.tag, installedLangs)
                    val isPending = matchesLanguageList(lang.tag, pendingLangs)
                    val isSupported = matchesLanguageList(lang.tag, supportedLangs) || isInstalled || isPending

                    if (isInstalled && lang.tag.startsWith("en", ignoreCase = true)) {
                        resolveEnglishVariant(installedLangs)?.let { recordWorkingEnglishTag(it) }
                    }

                    val status = when {
                        isInstalled -> VoiceLanguageStatus.Installed
                        isPending -> VoiceLanguageStatus.Downloading(
                            progress = null,
                            isWaitingForWifi = !activeDownloads.contains(lang.tag) && !isUnmetered
                        )
                        isSupported -> VoiceLanguageStatus.NotInstalled
                        else -> VoiceLanguageStatus.Unsupported
                    }
                    updateStatus(lang.tag, status)
                }

                // Auto-prepare default English pack silently when Wi-Fi is available
                val enStatus = getStatus(DEFAULT_LANGUAGE_TAG)
                if ((enStatus is VoiceLanguageStatus.NotInstalled ||
                        (enStatus is VoiceLanguageStatus.Downloading && enStatus.isWaitingForWifi)) &&
                    !autoPreparedEnglish &&
                    isUnmetered
                ) {
                    autoPreparedEnglish = true
                    Log.i(tag, "Auto-preparing default offline English speech pack on Wi-Fi")
                    startDownload(DEFAULT_LANGUAGE_TAG, forceOnMetered = false)
                }
            },
            onError = { err ->
                if (err == 14) {
                    // Binder/service temporarily busy at startup — retry single query cleanly after 350 ms
                    coroutineScope.launch {
                        delay(350)
                        supportProvider.checkAllSupport(
                            onResult = { installedLangs, pendingLangs, supportedLangs ->
                                isCheckingSupport = false
                                val isUnmetered = getNetworkState() == VoiceNetworkState.UNMETERED
                                LANGUAGES.forEach { lang ->
                                    val isInstalled = matchesLanguageList(lang.tag, installedLangs)
                                    val isPending = matchesLanguageList(lang.tag, pendingLangs)
                                    val isSupported = matchesLanguageList(lang.tag, supportedLangs) || isInstalled || isPending
                                    if (isInstalled && lang.tag.startsWith("en", ignoreCase = true)) {
                                        resolveEnglishVariant(installedLangs)?.let { recordWorkingEnglishTag(it) }
                                    }
                                    val status = when {
                                        isInstalled -> VoiceLanguageStatus.Installed
                                        isPending -> VoiceLanguageStatus.Downloading(
                                            progress = null,
                                            isWaitingForWifi = !activeDownloads.contains(lang.tag) && !isUnmetered
                                        )
                                        isSupported -> VoiceLanguageStatus.NotInstalled
                                        else -> VoiceLanguageStatus.Unsupported
                                    }
                                    updateStatus(lang.tag, status)
                                }
                            },
                            onError = {
                                isCheckingSupport = false
                            }
                        )
                    }
                } else {
                    isCheckingSupport = false
                    LANGUAGES.forEach { checkLanguageStatus(it.tag) }
                }
            }
        )
    }

    fun checkLanguageStatus(languageTag: String) {
        val isUnmetered = getNetworkState() == VoiceNetworkState.UNMETERED
        supportProvider.checkSupport(
            languageTag = languageTag,
            onResult = { installed, pending, supported, resolvedTag ->
                if (!resolvedTag.isNullOrBlank()) {
                    recordWorkingEnglishTag(resolvedTag)
                }
                val status = when {
                    installed -> VoiceLanguageStatus.Installed
                    pending -> VoiceLanguageStatus.Downloading(
                        progress = null,
                        isWaitingForWifi = !activeDownloads.contains(languageTag) && !isUnmetered
                    )
                    supported -> VoiceLanguageStatus.NotInstalled
                    else -> VoiceLanguageStatus.Unsupported
                }
                updateStatus(languageTag, status)

                // Silently prepare default English offline pack on unmetered Wi-Fi if not installed yet
                if (languageTag == DEFAULT_LANGUAGE_TAG &&
                    status is VoiceLanguageStatus.NotInstalled &&
                    !autoPreparedEnglish &&
                    getNetworkState() == VoiceNetworkState.UNMETERED
                ) {
                    autoPreparedEnglish = true
                    Log.i(tag, "Auto-preparing default offline English speech pack on Wi-Fi")
                    startDownload(languageTag, forceOnMetered = false)
                }
            },
            onError = { _ ->
                // Keep cached status or leave as Unknown
                if (getStatus(languageTag) is VoiceLanguageStatus.Unknown) {
                    updateStatus(languageTag, VoiceLanguageStatus.Unknown)
                }
            }
        )
    }

    /**
     * Triggers speech model download for a language.
     * Enforces the unmetered network rule unless forceOnMetered is explicitly true.
     */
    fun startDownload(
        languageTag: String,
        forceOnMetered: Boolean = false,
        onNetworkPromptNeeded: (VoiceNetworkState) -> Unit = {}
    ): Boolean {
        val networkState = getNetworkState()
        if (networkState == VoiceNetworkState.DISCONNECTED) {
            onNetworkPromptNeeded(VoiceNetworkState.DISCONNECTED)
            return false
        }
        if (networkState == VoiceNetworkState.METERED && !forceOnMetered) {
            onNetworkPromptNeeded(VoiceNetworkState.METERED)
            return false
        }

        activeDownloads.add(languageTag)
        updateStatus(languageTag, VoiceLanguageStatus.Downloading(0f, isWaitingForWifi = false))

        supportProvider.triggerDownload(
            languageTag = languageTag,
            onProgress = { progress ->
                updateStatus(languageTag, VoiceLanguageStatus.Downloading(progress, isWaitingForWifi = false))
            },
            onSuccess = {
                activeDownloads.remove(languageTag)
                updateStatus(languageTag, VoiceLanguageStatus.Installed)
                stopPolling()
            },
            onScheduled = {
                val isUnmetered = getNetworkState() == VoiceNetworkState.UNMETERED
                if (!isUnmetered) {
                    // Google's speech download manager enforces Wi-Fi for scheduled packs; do not spin forever on mobile data.
                    activeDownloads.remove(languageTag)
                    updateStatus(languageTag, VoiceLanguageStatus.Downloading(null, isWaitingForWifi = true))
                    stopPolling()
                } else {
                    updateStatus(languageTag, VoiceLanguageStatus.Downloading(null, isWaitingForWifi = false))
                    startPollingStatus(languageTag)
                }
            },
            onError = { err ->
                activeDownloads.remove(languageTag)
                Log.w(tag, "triggerDownload failed for $languageTag: err=$err")
                // If API < 33, open system settings
                if (err == -2) {
                    openSystemSpeechSettings()
                }
                updateStatus(languageTag, VoiceLanguageStatus.NotInstalled)
                stopPolling()
            }
        )
        return true
    }

    private fun startPollingStatus(languageTag: String) {
        stopPolling()
        pollingJob = coroutineScope.launch {
            var elapsedMs = 0L
            val pollIntervalMs = 5000L
            val maxPollDurationMs = 30_000L // Stop spinning after 30s if Google holds it in pending

            while (isActive && elapsedMs < maxPollDurationMs) {
                delay(pollIntervalMs)
                elapsedMs += pollIntervalMs
                checkLanguageStatus(languageTag)
                if (isLanguageInstalled(languageTag)) {
                    activeDownloads.remove(languageTag)
                    break
                }
            }
            if (isActive && !isLanguageInstalled(languageTag)) {
                activeDownloads.remove(languageTag)
                val current = getStatus(languageTag)
                if (current is VoiceLanguageStatus.Downloading) {
                    updateStatus(languageTag, VoiceLanguageStatus.Downloading(null, isWaitingForWifi = true))
                }
            }
        }
    }

    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
    }

    fun openSystemSpeechSettings(): Boolean {
        return supportProvider.openSystemSpeechSettings(context)
    }
}
