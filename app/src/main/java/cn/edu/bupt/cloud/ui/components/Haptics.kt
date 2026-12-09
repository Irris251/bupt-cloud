package cn.edu.bupt.cloud.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Ergonomic 4-tier haptic feedback utility tuned for MIUIX/HyperOS tactile comfort:
 * - light: segmented tabs, filter chips, toggles, calendar days, color dots, torch/refresh
 * - medium: bottom navigation tabs, timetable week shifts, quick actions, FAB, todo checkmarks
 * - confirm: saving todos/events, assignment submission, QR sign-in success
 * - reject: delete actions, QR sign-in failure
 */
object Haptics {

    @Volatile
    var enabled: Boolean = true

    @Suppress("DEPRECATION")
    private fun vibrator(context: Context): Vibrator? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (_: Throwable) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateEffect(
        vib: Vibrator?,
        effect: VibrationEffect,
        view: View?,
        fallbackConst: Int
    ): Boolean {
        if (!enabled) return false
        try {
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(effect)
                return true
            }
        } catch (_: Throwable) {
        }
        try {
            view?.performHapticFeedback(fallbackConst)
        } catch (_: Throwable) {
        }
        return false
    }

    fun light(context: Context, view: View? = null) {
        if (!enabled) return
        val vib = vibrator(context)
        val effect = when {
            vib?.hasAmplitudeControl() == true ->
                VibrationEffect.createOneShot(10L, 95)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            else ->
                VibrationEffect.createOneShot(10L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateEffect(vib, effect, view, HapticFeedbackConstants.CLOCK_TICK)
    }

    fun medium(context: Context, view: View? = null) {
        if (!enabled) return
        val vib = vibrator(context)
        val effect = if (vib?.hasAmplitudeControl() == true) {
            VibrationEffect.createOneShot(13L, 135)
        } else {
            VibrationEffect.createOneShot(12L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateEffect(vib, effect, view, HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(context: Context, view: View? = null) {
        if (!enabled) return
        val vib = vibrator(context)
        val effect = if (vib?.hasAmplitudeControl() == true) {
            VibrationEffect.createWaveform(longArrayOf(0L, 10L, 42L, 13L), intArrayOf(0, 105, 0, 145), -1)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0L, 10L, 42L, 12L), -1)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        vibrateEffect(vib, effect, view, fb)
    }

    fun reject(context: Context, view: View? = null) {
        if (!enabled) return
        val vib = vibrator(context)
        val effect = if (vib?.hasAmplitudeControl() == true) {
            VibrationEffect.createWaveform(longArrayOf(0L, 12L, 38L, 10L), intArrayOf(0, 140, 0, 100), -1)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0L, 12L, 38L, 10L), -1)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        vibrateEffect(vib, effect, view, fb)
    }
}
