package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "diagnostic_scans")
data class DiagnosticScan(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val systemType: String, // Electrical, Hydraulic, Pneumatic, Loop, Unknown
    val symptom: String,
    val timestamp: Long = System.currentTimeMillis(),
    val imagePath: String?, // Location of localized image for display
    val reportMarkdown: String
)
