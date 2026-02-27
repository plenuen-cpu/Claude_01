package com.lutcam.data

data class AdjustParams(
    val lutIntensity: Float = 1f,
    val exposure:     Float = 0f,
    val temperature:  Float = 0f,
    val brightness:   Float = 0f,
    val saturation:   Float = 0f,
    val contrast:     Float = 0f,
    val grain:        Float = 0f,
    val chromatic:    Float = 0f,
)

data class LutItem(
    val name:     String,
    val brand:    String,
    val category: String,
    val path:     String,          // "asset:luts/..." or "file:/..."
    val isCustom: Boolean = false,
)
