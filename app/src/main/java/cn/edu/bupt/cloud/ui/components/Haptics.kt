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

    private fun vibrateEffect(context: Context, effect: VibrationEffect, view: View?, fallbackConst: Int): Boolean {
        try {
            val vib = vibrator(context)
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
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(16L, 165)
        }
        vibrateEffect(context, effect, view, HapticFeedbackConstants.CLOCK_TICK)
    }

    fun medium(context: Context, view: View? = null) {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        } else {
            VibrationEffect.createOneShot(24L, 220)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        vibrateEffect(context, effect, view, fb)
    }

    fun confirm(context: Context, view: View? = null) {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        } else {
            VibrationEffect.createWaveform(longArrayOf(0L, 16L, 50L, 22L), intArrayOf(0, 180, 0, 230), -1)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        vibrateEffect(context, effect, view, fb)
    }

    fun reject(context: Context, view: View? = null) {
        val effect = VibrationEffect.createWaveform(longArrayOf(0L, 20L, 45L, 20L), intArrayOf(0, 200, 0, 150), -1)
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        vibrateEffect(context, effect, view, fb)
    }
}
