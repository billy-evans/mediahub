package local.mediahub.tv.ui.components

import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import local.mediahub.tv.ui.AppViewModel

/**
 * The one place the remote's microphone is heard.
 *
 * A mic press is not a navigation. The app stays exactly where it is — a film
 * pauses on its current frame, a page keeps its focus — and this panel opens
 * over it. Words take the viewer to the results; no words, or Back, close the
 * panel and hand the screen back untouched.
 *
 * Google's recogniser does the listening; the app never opens a private audio
 * stream of its own.
 */
@Composable
fun VoiceSearchHost(vm: AppViewModel) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    // Zero, not the current id: a mic press that cold-starts the app has
    // already bumped the id before this host is composed, and it must still be
    // heard. A normal launch leaves the id at zero, so nothing opens.
    var seenRequest by remember { mutableStateOf(0) }

    fun stop() {
        listening = false
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    // Cancelled, timed out or failed: the screen goes back exactly as it was,
    // and a film that paused for the mic carries on from the same frame.
    fun cancel() {
        stop()
        vm.endVoiceSession()
    }

    fun doStart() {
        runCatching { recognizer?.destroy() }
        val fresh = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = fresh
        fresh.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(results: android.os.Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                stop()
                if (spoken.isNullOrBlank()) {
                    vm.toasts.show("Voice search didn't catch that")
                    vm.endVoiceSession()
                } else {
                    vm.sendVoiceQuery(spoken)
                    // Keep the return: Back from the results lands on the
                    // title page of whatever was playing.
                    vm.endVoiceSession(keepReturn = true)
                }
            }

            override fun onError(error: Int) {
                stop()
                vm.toasts.show("Voice search didn't catch that")
                vm.endVoiceSession()
            }

            override fun onReadyForSpeech(params: android.os.Bundle?) {}
            override fun onBeginningOfSpeech() { heard = true }
            override fun onRmsChanged(rmsdB: Float) { if (rmsdB > 0f) heard = true }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: android.os.Bundle?) {}
            override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
        })
        val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search MediaHub")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        heard = false
        listening = true
        runCatching { fresh.startListening(intent) }
            .onFailure {
                vm.toasts.show("Voice search isn't available on this TV")
                cancel()
            }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            doStart()
        } else {
            vm.toasts.show("Microphone permission is needed for voice search")
            cancel()
        }
    }

    fun start() {
        if (!runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)) {
            vm.toasts.show("Voice search isn't available on this TV")
            cancel()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) doStart() else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    // Every mic press bumps the request id. The first value this host sees is
    // the one it was built with, so arriving on a screen can never open the
    // microphone; only a fresh press does.
    LaunchedEffect(vm.voiceRequestId) {
        if (vm.voiceRequestId == seenRequest) return@LaunchedEffect
        seenRequest = vm.voiceRequestId
        if (listening) return@LaunchedEffect
        vm.beginVoiceSession()
        start()
    }

    // A mic press where no audio ever arrives must not hold the screen for
    // ever. Twelve seconds of complete silence closes it; any sound at all
    // disables that guard and leaves the end to Google's own service.
    LaunchedEffect(listening) {
        if (!listening) return@LaunchedEffect
        delay(12_000)
        if (listening && !heard) {
            vm.toasts.show("Voice search didn't catch that")
            cancel()
        }
    }

    // Last-resort guard: a recogniser that neither answers nor errors must not
    // leave the panel up for ever.
    LaunchedEffect(listening) {
        if (!listening) return@LaunchedEffect
        delay(20_000)
        if (listening) {
            vm.toasts.show("Voice search didn't catch that")
            cancel()
        }
    }

    // Back cancels the search and nothing else: the viewer stays exactly where
    // the mic press found them.
    BackHandler(enabled = listening) { cancel() }

    ListeningOverlay(visible = listening, onCancel = { cancel() })
}
