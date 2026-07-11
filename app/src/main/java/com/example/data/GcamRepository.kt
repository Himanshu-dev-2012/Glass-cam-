package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

class GcamRepository(private val db: GcamDatabase) {
    val allConfigs: Flow<List<GcamConfig>> = db.gcamConfigDao().getAllConfigs()

    suspend fun insert(config: GcamConfig) = db.gcamConfigDao().insertConfig(config)

    suspend fun delete(config: GcamConfig) = db.gcamConfigDao().deleteConfig(config)

    suspend fun ensurePresets() {
        val count = db.gcamConfigDao().getConfigCount()
        if (count == 0) {
            val presets = listOf(
                GcamConfig(
                    name = "Pixel 8 Pro Sharp",
                    description = "Official Google camera profile with ultra sharpness, neutral colors, and balanced dynamic range.",
                    isPreset = true,
                    model = "Pixel 8 Pro",
                    colorProfile = "Pixel Neutral",
                    iso = 0,
                    exposureTime = "Auto",
                    sharpness = 1.4f,
                    noiseReduction = 0.9f,
                    saturationMultiplier = 1.05f,
                    contrastMultiplier = 1.0f,
                    hdrFrames = 15
                ),
                GcamConfig(
                    name = "Leica Vibrant M11",
                    description = "Leica M11 inspired look with rich dark contrast, vibrant colors, and organic film grain.",
                    isPreset = true,
                    model = "Leica M11 Custom",
                    colorProfile = "Leica Vibrant",
                    iso = 100,
                    exposureTime = "1/125s",
                    sharpness = 1.1f,
                    noiseReduction = 1.1f,
                    saturationMultiplier = 1.30f,
                    contrastMultiplier = 1.25f,
                    hdrFrames = 8
                ),
                GcamConfig(
                    name = "Night Sight Ultra",
                    description = "Astrophotography config with maximum exposure, heavy temporal noise reduction, and cold color balance.",
                    isPreset = true,
                    model = "IMX890",
                    colorProfile = "Astro Cold",
                    iso = 3200,
                    exposureTime = "2.0s",
                    sharpness = 1.2f,
                    noiseReduction = 1.6f,
                    saturationMultiplier = 1.1f,
                    contrastMultiplier = 1.15f,
                    hdrFrames = 25
                ),
                GcamConfig(
                    name = "Cinematic Soft F2.0",
                    description = "Soft, warm tones with reduced digital artifacts. Ideal for portraits and soft cinematic atmosphere.",
                    isPreset = true,
                    model = "Sony IMX989",
                    colorProfile = "Cinematic Soft",
                    iso = 0,
                    exposureTime = "Auto",
                    sharpness = 0.7f,
                    noiseReduction = 1.3f,
                    saturationMultiplier = 0.95f,
                    contrastMultiplier = 0.9f,
                    hdrFrames = 10
                )
            )
            for (preset in presets) {
                db.gcamConfigDao().insertConfig(preset)
            }
        }
    }

    fun parseConfig(jsonContent: String): GcamConfig {
        val json = JSONObject(jsonContent)
        
        // Parse custom structure or direct gcamx format
        val name = json.optString("name", "Custom GCam Config")
        val description = json.optString("description", "Imported .gcamx configuration file")
        val model = json.optString("model", "Pixel 8 Pro")
        val colorProfile = json.optString("colorProfile", "Pixel Neutral")
        val iso = json.optInt("iso", 0)
        val exposureTime = json.optString("exposureTime", "Auto")
        val focusDistance = json.optDouble("focusDistance", 1.0).toFloat()
        val whiteBalance = json.optString("whiteBalance", "Auto")
        
        val sharpness = json.optDouble("sharpness", 1.0).toFloat()
        val noiseReduction = json.optDouble("noiseReduction", 1.0).toFloat()
        val saturationMultiplier = json.optDouble("saturationMultiplier", 1.0).toFloat()
        val contrastMultiplier = json.optDouble("contrastMultiplier", 1.0).toFloat()
        val chromaNoiseReduction = json.optDouble("chromaNoiseReduction", 1.0).toFloat()
        val hdrFrames = json.optInt("hdrFrames", 12)

        return GcamConfig(
            name = name,
            description = description,
            isPreset = false,
            model = model,
            colorProfile = colorProfile,
            iso = iso,
            exposureTime = exposureTime,
            focusDistance = focusDistance,
            whiteBalance = whiteBalance,
            sharpness = sharpness,
            noiseReduction = noiseReduction,
            saturationMultiplier = saturationMultiplier,
            contrastMultiplier = contrastMultiplier,
            chromaNoiseReduction = chromaNoiseReduction,
            hdrFrames = hdrFrames,
            timestamp = System.currentTimeMillis()
        )
    }

    fun exportConfig(config: GcamConfig): String {
        val json = JSONObject()
        json.put("name", config.name)
        json.put("description", config.description)
        json.put("model", config.model)
        json.put("colorProfile", config.colorProfile)
        json.put("iso", config.iso)
        json.put("exposureTime", config.exposureTime)
        json.put("focusDistance", config.focusDistance)
        json.put("whiteBalance", config.whiteBalance)
        json.put("sharpness", config.sharpness)
        json.put("noiseReduction", config.noiseReduction)
        json.put("saturationMultiplier", config.saturationMultiplier)
        json.put("contrastMultiplier", config.contrastMultiplier)
        json.put("chromaNoiseReduction", config.chromaNoiseReduction)
        json.put("hdrFrames", config.hdrFrames)
        return json.toString(2)
    }
}
