package dev.lelonio.square.playback

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The one effect the listener still has a control for: how much of the singing to take out.
 *
 * A process-wide object rather than something passed through the media session: the service and the UI
 * run in the same process here, and this is not part of the Media3 player interface, so there is no
 * session command that carries it. Persisted: a mood set on purpose is not lost on the next launch.
 *
 * Speed, pitch and reverb were here too. Their panel had gone and the machinery had stayed: nothing in
 * the app could set them, but a controller outside it could still slow the music down, for good and with
 * nothing on screen to put it right (F-4). What an old install left saved is not read any more.
 *
 * [load] has to be called once before the value means anything, and it is called from the application
 * object rather than from the service. Nothing may write before it: a value set while the file has not
 * been read is a value written over what was saved.
 */
object AudioEffects {

    private var prefs: android.content.SharedPreferences? = null

    private val _karaoke = MutableStateFlow(0f)

    /**
     * How much of the singing to take out, 0 (as recorded) to 1 (as far as this
     * can go).
     *
     * Not what Apple does. Their karaoke is separate recordings — the label's
     * own stems, one per instrument — and there is no such thing to ask Spotify
     * for. What this does is the oldest trick in the book and the only one
     * available to a player holding a finished stereo mix: a voice is almost
     * always mixed dead centre, so taking away what the two channels have in
     * common takes the voice with it. See AudioOutput.
     */
    val karaoke: StateFlow<Float> = _karaoke.asStateFlow()

    fun setKaraoke(amount: Float) {
        val wanted = amount.coerceIn(0f, 1f)
        if (wanted == _karaoke.value) return
        _karaoke.value = wanted
        prefs?.edit()?.putFloat(KEY_KARAOKE, wanted)?.commit()
    }

    fun load(context: Context) {
        if (prefs != null) return
        val store = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
        prefs = store
        _karaoke.value = store.getFloat(KEY_KARAOKE, 0f)
    }

    private const val FILE_NAME = "spot_audio_effects"
    private const val KEY_KARAOKE = "karaoke"
}
