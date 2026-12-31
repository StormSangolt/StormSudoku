package no.storm.sudoku

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

enum class Cue { TICK, PLACE, WRONG, UNIT, WIN }

class Feedback(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
    ).build()
    private val sounds = mapOf(
        Cue.PLACE to pool.load(context, R.raw.place, 1),
        Cue.WRONG to pool.load(context, R.raw.wrong, 1),
        Cue.UNIT to pool.load(context, R.raw.unit, 1),
        Cue.WIN to pool.load(context, R.raw.win, 1),
    )

    fun play(cue: Cue, view: View, settings: Settings) {
        if (settings.sound) sounds[cue]?.let { pool.play(it, 0.6f, 0.6f, 1, 0, 1f) }
        if (settings.vibration) view.performHapticFeedback(haptic(cue))
    }

    private fun haptic(cue: Cue) = when {
        cue == Cue.TICK -> HapticFeedbackConstants.CLOCK_TICK
        cue == Cue.PLACE -> HapticFeedbackConstants.KEYBOARD_TAP
        Build.VERSION.SDK_INT < 30 -> HapticFeedbackConstants.LONG_PRESS
        cue == Cue.WRONG -> HapticFeedbackConstants.REJECT
        else -> HapticFeedbackConstants.CONFIRM
    }

    fun release() = pool.release()
}
