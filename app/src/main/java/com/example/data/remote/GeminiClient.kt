package com.example.data.remote

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

object GeminiClient {
    private const val TAG = "GeminiClient"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun Bitmap.toBase64(): String {
        val outputStream = ByteArrayOutputStream()
        // Compress with solid quality for technical schematics
        compress(Bitmap.CompressFormat.JPEG, 85, outputStream)
        val byteArray = outputStream.toByteArray()
        return Base64.encodeToString(byteArray, Base64.NO_WRAP)
    }

    suspend fun analyzeSchematic(
        prompt: String,
        bitmap: Bitmap?
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val apiKey = BuildConfig.GEMINI_API_KEY
            if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY" || apiKey == "GEMINI_API_KEY") {
                Log.e(TAG, "Gemini API Key is blank or placeholder.")
                return@withContext Result.failure(Exception("API Key not set. Please add GEMINI_API_KEY to AI Studio Secrets."))
            }

            // Construct Gemini Request Body natively
            val requestJson = JSONObject()
            val contentsArray = JSONArray()
            val contentObj = JSONObject()
            val partsArray = JSONArray()

            // 1. Prompt text part
            val textPart = JSONObject()
            textPart.put("text", prompt)
            partsArray.put(textPart)

            // 2. Optional Image part
            if (bitmap != null) {
                val imagePart = JSONObject()
                val inlineDataObj = JSONObject()
                inlineDataObj.put("mimeType", "image/jpeg")
                inlineDataObj.put("data", bitmap.toBase64())
                imagePart.put("inlineData", inlineDataObj)
                partsArray.put(imagePart)
            }

            contentObj.put("parts", partsArray)
            contentsArray.put(contentObj)
            requestJson.put("contents", contentsArray)

            // Dynamic configurations if desired
            val generationConfig = JSONObject()
            generationConfig.put("temperature", 0.2) // Low temperature for high precision technical diagnostics
            requestJson.put("generationConfig", generationConfig)

            val requestBody = requestJson.toString().toRequestBody("application/json".toMediaTypeOrNull())
            val url = "$BASE_URL?key=$apiKey"

            val httpRequest = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()

            client.newCall(httpRequest).execute().use { response ->
                val code = response.code
                val responseBody = response.body?.string()

                if (!response.isSuccessful || responseBody == null) {
                    Log.e(TAG, "Request failed: code=$code, body=$responseBody")
                    return@withContext Result.failure(Exception("HTTP Error: $code. Please check API Key status."))
                }

                val responseJson = JSONObject(responseBody)
                val candidates = responseJson.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    val promptFeedback = responseJson.optJSONObject("promptFeedback")
                    if (promptFeedback != null) {
                        return@withContext Result.failure(Exception("Analysis blocked by safety filters. Please try another image."))
                    }
                    return@withContext Result.failure(Exception("No analytical candidates returned from Gemini."))
                }

                val firstCandidate = candidates.getJSONObject(0)
                val content = firstCandidate.optJSONObject("content")
                if (content == null) {
                    return@withContext Result.failure(Exception("Response structure is missing core content parts."))
                }
                
                val parts = content.getJSONArray("parts")
                if (parts.length() == 0) {
                    return@withContext Result.failure(Exception("Response content is empty."))
                }

                val firstPart = parts.getJSONObject(0)
                val generatedText = firstPart.optString("text")

                if (generatedText.isNullOrBlank()) {
                    return@withContext Result.failure(Exception("Empty analytical response generated."))
                }

                return@withContext Result.success(generatedText)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during analysis call", e)
            return@withContext Result.failure(e)
        }
    }
}
