package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DiagnosticScanDao {
    @Query("SELECT * FROM diagnostic_scans ORDER BY timestamp DESC")
    fun getAllScans(): Flow<List<DiagnosticScan>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: DiagnosticScan): Long

    @Query("DELETE FROM diagnostic_scans WHERE id = :id")
    suspend fun deleteScanById(id: Int)

    @Query("DELETE FROM diagnostic_scans")
    suspend fun deleteAllScans()
}
