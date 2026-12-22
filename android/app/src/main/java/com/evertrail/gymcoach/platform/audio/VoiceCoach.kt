package com.evertrail.gymcoach.platform.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Lightweight TTS voice coach with transient audio ducking (for music/podcasts in earbuds).
 * Gated strictly by `AppModule.VOICE_REST_COACH`.
 */
class VoiceCoach(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var ready = false
    private var focusRequest: AudioFocusRequest? = null

    private val tts: TextToSpeech = TextToSpeech(appContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            runCatching { tts.language = Locale.US }
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { abandonFocus() }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { abandonFocus() }
            })
        }
    }

    fun speak(message: String) {
        if (!ready || message.isBlank()) return
        requestDuckFocus()
        runCatching {
            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "gymcoach_cue_${System.currentTimeMillis()}")
        }
    }

    private fun requestDuckFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .build()
        focusRequest = req
        runCatching { audioManager.requestAudioFocus(req) }
    }

    private fun abandonFocus() {
        focusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        focusRequest = null
    }

    fun shutdown() {
        abandonFocus()
        runCatching { tts.stop(); tts.shutdown() }
    }
}
