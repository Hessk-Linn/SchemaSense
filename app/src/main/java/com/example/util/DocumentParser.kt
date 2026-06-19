package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader

object DocumentParser {
    private const val TAG = "DocumentParser"

    /**
     * Renders the first page of a PDF file into a high-resolution Bitmap.
     */
    fun parsePdfToBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val parcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            val pdfRenderer = PdfRenderer(parcelFileDescriptor)
            if (pdfRenderer.pageCount > 0) {
                val page = pdfRenderer.openPage(0)
                
                // Render at 2x resolution for high legibility of schematics
                val width = page.width * 2
                val height = page.height * 2
                
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE) // PDF backgrounds are typically white
                
                page.render(
                    bitmap, 
                    null, 
                    null, 
                    PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                )
                
                page.close()
                pdfRenderer.close()
                parcelFileDescriptor.close()
                bitmap
            } else {
                pdfRenderer.close()
                parcelFileDescriptor.close()
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed parsing PDF to bitmap rendering", e)
            null
        }
    }

    /**
     * Extracts text content from text-based file uploads (plain text, CSV, or layout lists).
     */
    fun parseTextFromUri(context: Context, uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val reader = BufferedReader(InputStreamReader(inputStream))
            val stringBuilder = StringBuilder()
            var line: String? = reader.readLine()
            var lineCount = 0
            while (line != null && lineCount < 200) { // Limit to 200 lines to preserve token bounds
                stringBuilder.append(line).append("\n")
                line = reader.readLine()
                lineCount++
            }
            reader.close()
            inputStream.close()
            stringBuilder.toString()
        } catch (e: Exception) {
            Log.e(TAG, "Failed reading text document content", e)
            null
        }
    }
}
