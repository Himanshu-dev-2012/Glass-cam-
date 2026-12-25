package com.example.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

class GcamRepository(private val db: GcamDatabase) {
    val allConfigs: Flow<List<GcamConfig>> = db.gcamConfigDao().getAllConfigs()

    suspend fun getAllOnce(): List<GcamConfig> = db.gcamConfigDao().getAllConfigsOnce()

    suspend fun findByName(name: String): GcamConfig? =
        db.gcamConfigDao().findByName(name.trim())

    /**
     * Inserts [config] unless a config with the same (case-insensitive) name
     * already exists. Returns the existing row in that case, so importing the
     * same profile twice is idempotent instead of creating duplicates.
     */
    suspend fun insertIfAbsent(config: GcamConfig): GcamConfig {
        val existing = findByName(config.name)
        if (existing != null) return existing
        // Stored rows always get a fresh id/timestamp on insert.
        val id = db.gcamConfigDao().insertConfig(config.copy(id = 0))
        return config.copy(id = id.toInt())
    }

    suspend fun insert(config: GcamConfig): GcamConfig = insertIfAbsent(config)

    suspend fun update(config: GcamConfig) = db.gcamConfigDao().updateConfig(config)

    suspend fun delete(config: GcamConfig) = db.gcamConfigDao().deleteConfig(config)

    /**
     * Seeds the built-in presets. Idempotent and transactional: only presets
     * whose names are missing are inserted, so a previously interrupted seed
     * or a user who deleted everything still ends up with the full set.
     */
    suspend fun ensurePresets() {
        db.withTransaction {
            val existingNames = db.gcamConfigDao().getAllConfigsOnce()
                .map { it.name.lowercase() }
                .toSet()
            // Preserve insertion order via explicit timestamps so the
            // timestamp-DESC listing is deterministic.
            val now = System.currentTimeMillis()
            presets.forEachIndexed { index, preset ->
                if (preset.name.lowercase() !in existingNames) {
                    db.gcamConfigDao().insertConfig(
                        preset.copy(timestamp = now - (presets.size - index))
                    )
                }
            }
        }
    }

    fun parseConfig(jsonContent: String): GcamConfig {
        require(jsonContent.length <= MAX_CONFIG_BYTES) {
            "Configuration is too large (max ${MAX_CONFIG_BYTES / 1024} KB)."
        }
        val json = try {
            JSONObject(jsonContent)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not valid JSON: ${e.message}", e)
        }

        val name = json.optString("name", "Custom GCam Config").trim()
        require(name.isNotBlank()) { "\"name\" must not be blank." }
        require(name.length <= MAX_NAME_LENGTH) { "\"name\" is too long (max $MAX_NAME_LENGTH characters)." }

        val description = json.optString("description", "Imported .gcamx configuration file").trim()
        val model = json.optString("model", "Pixel 8 Pro").trim().ifBlank { "Pixel 8 Pro" }
        val colorProfile = json.optString("colorProfile", "Pixel Neutral").trim().ifBlank { "Pixel Neutral" }
        val exposureTime = json.optString("exposureTime", "Auto").trim().ifBlank { "Auto" }
        require(exposureTime.length <= 32) { "\"exposureTime\" is too long." }
        val whiteBalance = json.optString("whiteBalance", "Auto").trim().ifBlank { "Auto" }

        val iso = json.optInt("iso", 0)
        require(iso == 0 || iso in 50..6400) { "\"iso\" must be 0 (Auto) or between 50 and 6400, was $iso." }

        val focusDistance = json.optDouble("focusDistance", 1.0).toFloat()
        require(focusDistance.isFinite() && focusDistance in 0f..1f) {
            "\"focusDistance\" must be between 0.0 and 1.0, was $focusDistance."
        }

        fun multiplier(field: String): Float {
            val value = json.optDouble(field, 1.0).toFloat()
            require(value.isFinite() && value in 0.1f..3.0f) {
                "\"$field\" must be between 0.1 and 3.0, was $value."
            }
            return value
        }

        val hdrFrames = json.optInt("hdrFrames", 12)
        require(hdrFrames in 1..MAX_HDR_FRAMES) {
            "\"hdrFrames\" must be between 1 and $MAX_HDR_FRAMES, was $hdrFrames."
        }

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
            sharpness = multiplier("sharpness"),
            noiseReduction = multiplier("noiseReduction"),
            saturationMultiplier = multiplier("saturationMultiplier"),
            contrastMultiplier = multiplier("contrastMultiplier"),
            chromaNoiseReduction = multiplier("chromaNoiseReduction"),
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
        json.put("sharpness", config.sharpness.toDouble())
        json.put("noiseReduction", config.noiseReduction.toDouble())
        json.put("saturationMultiplier", config.saturationMultiplier.toDouble())
        json.put("contrastMultiplier", config.contrastMultiplier.toDouble())
        json.put("chromaNoiseReduction", config.chromaNoiseReduction.toDouble())
        json.put("hdrFrames", config.hdrFrames)
        return json.toString(2)
    }

    companion object {
        const val MAX_CONFIG_BYTES = 64 * 1024
        const val MAX_NAME_LENGTH = 80
        const val MAX_HDR_FRAMES = 30

        val presets: List<GcamConfig> = listOf(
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
    }
}
