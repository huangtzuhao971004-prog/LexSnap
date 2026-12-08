package com.example.domain

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

class TextRecognitionService(private val context: Context) {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val image = InputImage.fromFilePath(context, uri)
            val result = recognizer.process(image).await()
            val cleaned = cleanOcrOutput(result.text)
            Result.success(cleaned)
        } catch (e: Exception) {
            Log.e(TAG, "OCR from Uri failed", e)
            Result.failure(e)
        }
    }

    suspend fun recognizeFromBitmap(bitmap: Bitmap, rotationDegrees: Int = 0): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val image = InputImage.fromBitmap(bitmap, rotationDegrees)
                val result = recognizer.process(image).await()
                val cleaned = cleanOcrOutput(result.text)
                Result.success(cleaned)
            } catch (e: Exception) {
                Log.e(TAG, "OCR from Bitmap failed", e)
                Result.failure(e)
            }
        }

    private fun cleanOcrOutput(raw: String): String {
        return raw
            .replace("\r\n", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .replace(Regex("-\\s+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun close() {
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAG = "TextRecognitionService"
    }
}

class PronunciationSpeaker(context: Context) {
    private var tts: TextToSpeech? = null
    @Volatile
    private var ready = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val langResult = tts?.setLanguage(Locale.US)
                ready = langResult != TextToSpeech.LANG_MISSING_DATA &&
                    langResult != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(0.95f)
            }
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || !ready) return
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "lexsnap_${clean.hashCode()}")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
