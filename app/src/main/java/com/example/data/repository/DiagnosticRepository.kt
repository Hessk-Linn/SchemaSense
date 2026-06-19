package com.example.data.repository

import com.example.data.local.DiagnosticScan
import com.example.data.local.DiagnosticScanDao
import kotlinx.coroutines.flow.Flow

class DiagnosticRepository(private val diagnosticScanDao: DiagnosticScanDao) {
    val allScans: Flow<List<DiagnosticScan>> = diagnosticScanDao.getAllScans()

    suspend fun insertScan(scan: DiagnosticScan): Long {
        return diagnosticScanDao.insertScan(scan)
    }

    suspend fun deleteScanById(id: Int) {
        diagnosticScanDao.deleteScanById(id)
    }

    suspend fun deleteAllScans() {
        diagnosticScanDao.deleteAllScans()
    }
}
