package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.GcamConfig
import com.example.data.GcamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CameraMode {
    PHOTO, PORTRAIT, VIDEO, PRO_GCAM
}

/** A photo captured in this session. [uri] points at the real saved image. */
data class GcamCapturedPhoto(
    val id: String,
    val configName: String,
    val model: String,
    val iso: Int,
    val exposureTime: String,
    val sharpness: Float,
    val saturation: Float,
    val hdrFrames: Int,
    val timestamp: Long,
    val photoStyle: String,
    val uri: String? = null
)

data class CameraUiState(
    val activeConfig: GcamConfig? = null,
    val selectedMode: CameraMode = CameraMode.PRO_GCAM,
    val isFlashOn: Boolean = false,
    val isHdrOn: Boolean = true,
    val currentZoom: Float = 1.0f,
    val isProcessing: Boolean = false,
    val processingMessage: String = "",
    val processingProgress: Float = 0.0f,
    val showConfigManager: Boolean = false,
    val showAdvancedSettings: Boolean = false,
    val capturedPhotoUri: String? = null,

    // Manual adjustments are transient overrides layered on top of the
    // persisted activeConfig row; the row itself is never mutated by sliders.
    val manualIso: Int = 0, // 0 for Auto
    val manualExposure: String = "Auto",
    val manualFocus: Float = 1.0f, // 1.0f for Auto Focus/Infinity
    val manualSharpness: Float = 1.0f,
    val manualSaturation: Float = 1.0f,

    val discoverableConfigs: List<GcamConfig> = emptyList(),
    val isLoadingDiscoverableConfigs: Boolean = false,

    /** Captures taken this session; survives rotation because it lives here. */
    val capturedPhotos: List<GcamCapturedPhoto> = emptyList(),

    /** Incremented on every successful import so the UI can close its dialog. */
    val lastImportSuccessAt: Long = 0L,

    val errorMessage: String? = null
) {
    /** Active config with the current manual overrides applied. */
    val effectiveConfig: GcamConfig?
        get() = activeConfig?.copy(
            iso = manualIso,
            exposureTime = manualExposure,
            focusDistance = manualFocus,
            sharpness = manualSharpness,
            saturationMultiplier = manualSaturation
        )
}

class CameraViewModel(private val repository: GcamRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    val allConfigs: StateFlow<List<GcamConfig>> = repository.allConfigs
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        viewModelScope.launch {
            repository.ensurePresets()
            repository.allConfigs.collect { configs ->
                if (configs.isNotEmpty() && _uiState.value.activeConfig == null) {
                    val defaultPreset = configs.find { it.name.contains("Pixel 8 Pro") } ?: configs.first()
                    selectConfig(defaultPreset)
                }
            }
        }
    }

    fun selectConfig(config: GcamConfig) {
        _uiState.value = _uiState.value.copy(
            activeConfig = config,
            manualIso = config.iso,
            manualExposure = config.exposureTime,
            manualFocus = config.focusDistance,
            manualSharpness = config.sharpness,
            manualSaturation = config.saturationMultiplier
        )
    }

    fun setMode(mode: CameraMode) {
        _uiState.value = _uiState.value.copy(selectedMode = mode)
    }

    fun toggleFlash() {
        _uiState.value = _uiState.value.copy(isFlashOn = !_uiState.value.isFlashOn)
    }

    fun toggleHdr() {
        _uiState.value = _uiState.value.copy(isHdrOn = !_uiState.value.isHdrOn)
    }

    fun setZoom(zoom: Float) {
        _uiState.value = _uiState.value.copy(currentZoom = zoom.coerceAtLeast(1.0f))
    }

    // Manual overrides touch only the override fields (see effectiveConfig);
    // they deliberately do not write through to the persisted config row.

    fun setManualIso(iso: Int) {
        _uiState.value = _uiState.value.copy(manualIso = iso.coerceIn(0, 6400))
    }

    fun setManualExposure(exp: String) {
        _uiState.value = _uiState.value.copy(manualExposure = exp)
    }

    fun setManualFocus(focus: Float) {
        _uiState.value = _uiState.value.copy(manualFocus = focus.coerceIn(0f, 1f))
    }

    fun setManualSharpness(sharpness: Float) {
        _uiState.value = _uiState.value.copy(manualSharpness = sharpness.coerceIn(0.5f, 2.0f))
    }

    fun setManualSaturation(saturation: Float) {
        _uiState.value = _uiState.value.copy(manualSaturation = saturation.coerceIn(0.5f, 2.0f))
    }

    fun showConfigManager(show: Boolean) {
        _uiState.value = _uiState.value.copy(showConfigManager = show)
    }

    fun showAdvancedSettings(show: Boolean) {
        _uiState.value = _uiState.value.copy(showAdvancedSettings = show)
    }

    fun clearErrorMessage() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun showErrorMessage(message: String) {
        _uiState.value = _uiState.value.copy(errorMessage = message)
    }

    fun importConfigFromJson(jsonString: String) {
        viewModelScope.launch {
            try {
                val parsed = repository.parseConfig(jsonString)
                val stored = repository.insertIfAbsent(parsed)
                selectConfig(stored)
                _uiState.value = _uiState.value.copy(
                    errorMessage = null,
                    showConfigManager = false,
                    lastImportSuccessAt = System.currentTimeMillis()
                )
            } catch (e: IllegalArgumentException) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Invalid config: ${e.message}"
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to import .gcamx configuration: ${e.localizedMessage}"
                )
            }
        }
    }

    fun loadDiscoverableConfigs(context: Context) {
        if (_uiState.value.isLoadingDiscoverableConfigs) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoadingDiscoverableConfigs = true)
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val assetManager = context.applicationContext.assets
                    val files = assetManager.list("configs") ?: emptyArray()
                    val result = mutableListOf<GcamConfig>()
                    for (file in files) {
                        if (!file.endsWith(".gcamx")) continue
                        try {
                            val content = assetManager.open("configs/$file")
                                .bufferedReader().use { it.readText() }
                            result += repository.parseConfig(content)
                        } catch (e: Exception) {
                            // One bad bundled file must not hide the rest.
                            Log.w("CameraViewModel", "Skipping invalid bundled config $file", e)
                        }
                    }
                    result
                }
                _uiState.value = _uiState.value.copy(
                    discoverableConfigs = loaded,
                    isLoadingDiscoverableConfigs = false
                )
            } catch (e: Exception) {
                Log.e("CameraViewModel", "Error loading discoverable configs", e)
                _uiState.value = _uiState.value.copy(
                    discoverableConfigs = emptyList(),
                    isLoadingDiscoverableConfigs = false,
                    errorMessage = "Could not list bundled configs: ${e.localizedMessage}"
                )
            }
        }
    }

    fun importDiscoverableConfig(config: GcamConfig) {
        viewModelScope.launch {
            try {
                val stored = repository.insertIfAbsent(config)
                selectConfig(stored)
                _uiState.value = _uiState.value.copy(
                    errorMessage = null,
                    showConfigManager = false
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to import discoverable config: ${e.localizedMessage}"
                )
            }
        }
    }

    fun deleteConfig(config: GcamConfig) {
        viewModelScope.launch {
            if (config.isPreset) return@launch // Don't delete presets
            repository.delete(config)
            if (_uiState.value.activeConfig?.id == config.id) {
                // Query fresh state rather than a possibly stale StateFlow snapshot.
                val remaining = repository.getAllOnce()
                val fallback = remaining.firstOrNull { it.isPreset } ?: remaining.firstOrNull()
                if (fallback != null) {
                    selectConfig(fallback)
                } else {
                    _uiState.value = _uiState.value.copy(activeConfig = null)
                }
            }
        }
    }

    /* ---------------- Real capture lifecycle ---------------- */

    fun onCaptureStarted() {
        val frames = _uiState.value.effectiveConfig?.hdrFrames ?: 12
        _uiState.value = _uiState.value.copy(
            isProcessing = true,
            processingProgress = 0.3f,
            processingMessage = "Capturing photo ($frames-frame HDR+ config)…"
        )
    }

    fun onCaptureFinished() {
        _uiState.value = _uiState.value.copy(
            isProcessing = false,
            processingProgress = 0f,
            processingMessage = ""
        )
    }

    fun onCaptureError(message: String) {
        _uiState.value = _uiState.value.copy(
            isProcessing = false,
            processingProgress = 0f,
            processingMessage = "",
            errorMessage = message
        )
    }

    fun addCapturedPhoto(photo: GcamCapturedPhoto) {
        _uiState.value = _uiState.value.copy(
            capturedPhotos = listOf(photo) + _uiState.value.capturedPhotos,
            capturedPhotoUri = photo.uri
        )
    }

    fun setCapturedPhotoUri(uri: String?) {
        _uiState.value = _uiState.value.copy(capturedPhotoUri = uri)
    }

    class Factory(private val repository: GcamRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(CameraViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return CameraViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
