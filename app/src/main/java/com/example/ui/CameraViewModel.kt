package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.GcamConfig
import com.example.data.GcamRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class CameraMode {
    PHOTO, PORTRAIT, VIDEO, PRO_GCAM
}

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
    
    // Manual adjustments
    val manualIso: Int = 0, // 0 for Auto
    val manualExposure: String = "Auto",
    val manualFocus: Float = 1.0f, // 1.0f for Auto Focus/Infinity
    val manualSharpness: Float = 1.0f,
    val manualSaturation: Float = 1.0f,
    
    val discoverableConfigs: List<GcamConfig> = emptyList(),
    
    val errorMessage: String? = null
)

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
            // Default to first preset (Pixel 8 Pro Style)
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
        _uiState.value = _uiState.value.copy(currentZoom = zoom)
    }

    fun setManualIso(iso: Int) {
        _uiState.value = _uiState.value.copy(
            manualIso = iso,
            activeConfig = _uiState.value.activeConfig?.copy(iso = iso)
        )
    }

    fun setManualExposure(exp: String) {
        _uiState.value = _uiState.value.copy(
            manualExposure = exp,
            activeConfig = _uiState.value.activeConfig?.copy(exposureTime = exp)
        )
    }

    fun setManualFocus(focus: Float) {
        _uiState.value = _uiState.value.copy(
            manualFocus = focus,
            activeConfig = _uiState.value.activeConfig?.copy(focusDistance = focus)
        )
    }

    fun setManualSharpness(sharpness: Float) {
        _uiState.value = _uiState.value.copy(
            manualSharpness = sharpness,
            activeConfig = _uiState.value.activeConfig?.copy(sharpness = sharpness)
        )
    }

    fun setManualSaturation(saturation: Float) {
        _uiState.value = _uiState.value.copy(
            manualSaturation = saturation,
            activeConfig = _uiState.value.activeConfig?.copy(saturationMultiplier = saturation)
        )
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

    fun importConfigFromJson(jsonString: String) {
        viewModelScope.launch {
            try {
                val parsed = repository.parseConfig(jsonString)
                repository.insert(parsed)
                selectConfig(parsed)
                _uiState.value = _uiState.value.copy(
                    errorMessage = null,
                    showConfigManager = false
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    errorMessage = "Failed to parse .gcamx configuration: ${e.localizedMessage}"
                )
            }
        }
    }

    fun loadDiscoverableConfigs(context: Context) {
        viewModelScope.launch {
            try {
                val assetManager = context.assets
                val files = assetManager.list("configs") ?: emptyArray()
                val loaded = mutableListOf<GcamConfig>()
                for (file in files) {
                    if (file.endsWith(".gcamx")) {
                        val content = assetManager.open("configs/$file").bufferedReader().use { it.readText() }
                        val config = repository.parseConfig(content)
                        loaded.add(config)
                    }
                }
                _uiState.value = _uiState.value.copy(discoverableConfigs = loaded)
            } catch (e: Exception) {
                Log.e("CameraViewModel", "Error loading discoverable configs", e)
            }
        }
    }

    fun importDiscoverableConfig(config: GcamConfig) {
        viewModelScope.launch {
            try {
                repository.insert(config)
                selectConfig(config)
                _uiState.value = _uiState.value.copy(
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
                // Reset to preset
                val presets = allConfigs.value.filter { it.isPreset }
                if (presets.isNotEmpty()) {
                    selectConfig(presets.first())
                }
            }
        }
    }

    fun simulatePhotoCapture(onCaptureComplete: () -> Unit) {
        val config = _uiState.value.activeConfig ?: return
        val totalFrames = config.hdrFrames
        val multiplier = if (totalFrames > 15) 1.5f else 1.0f

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                processingMessage = "Capturing payload: 0 / $totalFrames RAW frames...",
                processingProgress = 0.0f
            )

            // Step 1: Capture frames
            for (i in 1..totalFrames) {
                delay((100 * multiplier).toLong())
                _uiState.value = _uiState.value.copy(
                    processingMessage = "Capturing payload: $i / $totalFrames RAW frames...",
                    processingProgress = (i.toFloat() / totalFrames) * 0.3f
                )
            }

            // Step 2: Merge frames / HDR+ alignment
            _uiState.value = _uiState.value.copy(processingMessage = "Aligning raw frames (HDR+ merger)...")
            delay(500)
            _uiState.value = _uiState.value.copy(processingProgress = 0.5f)

            // Step 3: Run Libpatcher adjustments
            val modelName = config.model
            val sharpVal = config.sharpness
            _uiState.value = _uiState.value.copy(
                processingMessage = "Invoking Libpatcher: $modelName, Sharpness = ${sharpVal}x..."
            )
            delay(600)
            _uiState.value = _uiState.value.copy(processingProgress = 0.7f)

            // Step 4: De-noising & Color Grading
            val noiseVal = config.noiseReduction
            val profile = config.colorProfile
            _uiState.value = _uiState.value.copy(
                processingMessage = "Applying $profile LUT & Spatial Denoise (${noiseVal}x)..."
            )
            delay(600)
            _uiState.value = _uiState.value.copy(processingProgress = 0.9f)

            // Step 5: Save
            _uiState.value = _uiState.value.copy(processingMessage = "Encoding high-contrast JPEG...")
            delay(300)
            _uiState.value = _uiState.value.copy(
                processingProgress = 1.0f,
                isProcessing = false
            )
            onCaptureComplete()
        }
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
