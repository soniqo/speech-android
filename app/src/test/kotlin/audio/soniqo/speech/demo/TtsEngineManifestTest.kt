package audio.soniqo.speech.demo

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import audio.soniqo.speech.service.SpeechTextToSpeechService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TtsEngineManifestTest {

    @Suppress("DEPRECATION")
    @Test
    fun demoManifest_resolvesVoiceDataCheckForThisEngine() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val check = Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA).setPackage(context.packageName)
        val activity = context.packageManager.resolveActivity(check, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo

        assertNotNull("Settings must be able to check this engine's voice data", activity)
        assertEquals(context.packageName, activity!!.packageName)
        assertEquals(CheckTtsDataActivity::class.java.name, activity.name)
        assertTrue(activity.exported)
        assertEquals(android.R.style.Theme_NoDisplay, activity.theme)
    }

    @Test
    fun voiceDataCheck_advertisesBothOnDemandVoicesOnFirstUse() {
        val intent = Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA)
        val activity = Robolectric.buildActivity(CheckTtsDataActivity::class.java, intent).create().get()
        val result = shadowOf(activity)

        assertTrue(activity.isFinishing)
        assertEquals(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS, result.resultCode)
        assertEquals(
            listOf("eng-USA", "deu-DEU"),
            result.resultIntent.getStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES),
        )
        assertEquals(
            emptyList<String>(),
            result.resultIntent.getStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES),
        )
    }

    @Test
    fun voiceDataCheck_ignoresUnrelatedExplicitIntents() {
        val intent = Intent(Intent.ACTION_VIEW)
        val activity = Robolectric.buildActivity(CheckTtsDataActivity::class.java, intent).create().get()

        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        assertNull(shadowOf(activity).resultIntent)
    }

    @Suppress("DEPRECATION")
    @Test
    fun demoManifest_registersEngineForDefaultOnlyLookup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Android's TtsEngines.getEngines() only lists services in the DEFAULT category.
        val services = context.packageManager.queryIntentServices(
            Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
            PackageManager.MATCH_DEFAULT_ONLY or PackageManager.GET_META_DATA,
        )

        val service = services.firstOrNull {
            it.serviceInfo.name == SpeechTextToSpeechService::class.java.name
        }

        assertNotNull("TTS engine service should be discoverable", service)
        assertEquals(context.packageName, service!!.serviceInfo.packageName)
        assertTrue(service.serviceInfo.exported)
        assertTrue(service.serviceInfo.metaData.containsKey(TextToSpeech.Engine.SERVICE_META_DATA))
        assertTrue(service.serviceInfo.metaData.getInt(TextToSpeech.Engine.SERVICE_META_DATA) != 0)
    }
}
