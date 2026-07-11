package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gcam_configs")
data class GcamConfig(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val description: String,
    val isPreset: Boolean = false,
    
    // Core parameters (Gcam Libpatcher style)
    val model: String = "Pixel 8 Pro", 
    val colorProfile: String = "Leica Vibrant", 
    val iso: Int = 0, // 0 for Auto, or 50-6400
    val exposureTime: String = "Auto", 
    val focusDistance: Float = 1.0f, // 0.0f to 1.0f
    val whiteBalance: String = "Auto", 
    
    // Libpatcher settings
    val sharpness: Float = 1.0f, 
    val noiseReduction: Float = 1.0f, 
    val saturationMultiplier: Float = 1.0f, 
    val contrastMultiplier: Float = 1.0f, 
    val chromaNoiseReduction: Float = 1.0f, 
    val hdrFrames: Int = 12, 
    
    val timestamp: Long = System.currentTimeMillis()
)
