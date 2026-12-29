package audio.soniqo.speech.demo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech.Engine
import audio.soniqo.speech.service.SpeechTextToSpeechService

/** Answers the system TTS picker without starting synthesis or downloading voice packs. */
class CheckTtsDataActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.action == Engine.ACTION_CHECK_TTS_DATA) {
            // Both voices are selectable on first use. The service fetches each pack on demand.
            val voices = listOf(
                SpeechTextToSpeechService.DEFAULT_LOCALE,
                SpeechTextToSpeechService.GERMAN_LOCALE,
            ).mapTo(ArrayList()) { "${it.getISO3Language()}-${it.getISO3Country()}" }
            setResult(
                Engine.CHECK_VOICE_DATA_PASS,
                Intent()
                    .putStringArrayListExtra(Engine.EXTRA_AVAILABLE_VOICES, voices)
                    .putStringArrayListExtra(Engine.EXTRA_UNAVAILABLE_VOICES, arrayListOf()),
            )
        }
        finish()
    }
}
