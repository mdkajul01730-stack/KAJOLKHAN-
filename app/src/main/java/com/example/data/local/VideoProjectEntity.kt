package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "video_projects")
data class VideoProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val videoPath: String,
    val thumbnailPath: String,
    val durationMs: Long,
    val aspectRatio: String,
    val createdAt: Long = System.currentTimeMillis()
)
