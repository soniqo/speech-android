package audio.soniqo.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Load the packaged LiteRT runtime through JNI without downloading speech weights. */
@RunWith(AndroidJUnit4::class)
class LiteRtRuntimeTest {

    @Test
    fun packagedRuntimeLoadsAndClosesModelsThroughJni() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val modelDir = Files.createTempDirectory(
            instrumentation.targetContext.cacheDir.toPath(), "litert-runtime-",
        ).toFile()
        try {
            // These tiny add graphs exercise loading and CPU compilation only.
            // They stand in for the three speech graphs; do not decode audio.
            for (name in listOf("encoder", "decoder", "joint")) {
                instrumentation.context.assets.open("litert/simple_add_op.tflite").use { input ->
                    File(modelDir, "nemotron-multilingual-$name.tflite").outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            File(modelDir, "vocab.json").writeText("""{"0":"test"}""")
            File(modelDir, "languages.json").writeText(
                """{"numPrompts":1,"autoSlot":0,"promptDictionary":{"en-US":0}}""",
            )

            StreamingTranscriber(
                TranscriberConfig(modelDir = modelDir.absolutePath, backend = SttBackend.LITERT),
            ).use { transcriber ->
                assertEquals(16_000, transcriber.sampleRate)
                assertTrue(transcriber.setLanguage("en-US"))
            }
        } finally {
            modelDir.deleteRecursively()
        }
    }
}
