package com.example.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceAssistant"

class VoiceAssistant(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val result = tts?.setLanguage(Locale.US)
                    ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                    tts?.setSpeechRate(0.95f)
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            _speakingMessageId.value = null
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            _speakingMessageId.value = null
                        }
                    })
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TTS unavailable: ${e.message}")
        }
    }

    fun speak(text: String, messageId: String? = null) {
        if (!ttsReady) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (_isSpeaking.value && _speakingMessageId.value == messageId && messageId != null) {
            stopSpeaking()
            return
        }
        _speakingMessageId.value = messageId
        _isSpeaking.value = true
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
        _speakingMessageId.value = null
    }

    fun startRecording(): Boolean {
        stopSpeaking()
        stopAndDiscardRecording()
        return try {
            val file = File(context.cacheDir, "prepboard_voice_${System.currentTimeMillis()}.m4a")
            outputFile = file
            val mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(64000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = mediaRecorder
            _isRecording.value = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            stopAndDiscardRecording()
            false
        }
    }

    fun stopRecordingAndReadBytes(): ByteArray? {
        val activeRecorder = recorder ?: return null
        recorder = null
        _isRecording.value = false
        return try {
            activeRecorder.stop()
            activeRecorder.release()
            val file = outputFile
            outputFile = null
            if (file != null && file.exists() && file.length() > 0L) {
                val bytes = file.readBytes()
                file.delete()
                bytes
            } else {
                file?.delete()
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed stopping recording", e)
            try {
                activeRecorder.release()
            } catch (_: Exception) {
            }
            outputFile?.delete()
            outputFile = null
            null
        }
    }

    fun stopAndDiscardRecording() {
        val activeRecorder = recorder
        recorder = null
        _isRecording.value = false
        if (activeRecorder != null) {
            try {
                activeRecorder.stop()
            } catch (_: Exception) {
            }
            try {
                activeRecorder.release()
            } catch (_: Exception) {
            }
        }
        outputFile?.delete()
        outputFile = null
    }

    fun release() {
        stopSpeaking()
        stopAndDiscardRecording()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
