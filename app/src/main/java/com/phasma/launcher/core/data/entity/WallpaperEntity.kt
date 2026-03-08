package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stored wallpaper with its depth layers.
 * The original image and generated layer bitmaps are stored as local files;
 * this entity holds metadata and file paths.
 */
@Entity(tableName = "wallpapers")
data class WallpaperEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val originalImagePath: String,
    val depthMapPath: String? = null,
    val layerCount: Int = 1,
    val layerPathsJson: String = "[]",  // JSON array of file paths per layer
    val createdAt: Long = System.currentTimeMillis(),
)
