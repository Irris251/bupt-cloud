package cn.edu.bupt.cloud.ui.components

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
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

    private fun supportsPrimitives(vib: Vibrator, vararg ids: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            vib.areAllPrimitivesSupported(*ids)
        } catch (_: Throwable) {
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateEffect(
        context: Context,
        vib: Vibrator?,
        effect: VibrationEffect,
        view: View?,
        fallbackConst: Int
    ): Boolean {
        try {
            if (vib != null && vib.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                    vib.vibrate(effect, attrs)
                } else {
                    vib.vibrate(effect)
                }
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
        val vib = vibrator(context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null &&
                supportsPrimitives(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.22f)
                    .compose()
            vib?.hasAmplitudeControl() == true ->
                VibrationEffect.createOneShot(6L, 45)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            else ->
                VibrationEffect.createOneShot(6L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateEffect(context, vib, effect, view, HapticFeedbackConstants.CLOCK_TICK)
    }

    fun medium(context: Context, view: View? = null) {
        val vib = vibrator(context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null &&
                supportsPrimitives(vib, VibrationEffect.Composition.PRIMITIVE_CLICK) ->
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.36f)
                    .compose()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null &&
                supportsPrimitives(vib, VibrationEffect.Composition.PRIMITIVE_TICK) ->
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f)
                    .compose()
            vib?.hasAmplitudeControl() == true ->
                VibrationEffect.createOneShot(9L, 85)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            else ->
                VibrationEffect.createOneShot(9L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        vibrateEffect(context, vib, effect, view, HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(context: Context, view: View? = null) {
        val vib = vibrator(context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null &&
                supportsPrimitives(
                    vib,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK
                ) ->
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.26f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.44f, 34)
                    .compose()
            vib?.hasAmplitudeControl() == true ->
                VibrationEffect.createWaveform(longArrayOf(0L, 7L, 34L, 9L), intArrayOf(0, 65, 0, 100), -1)
            else ->
                VibrationEffect.createWaveform(longArrayOf(0L, 7L, 34L, 9L), -1)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        vibrateEffect(context, vib, effect, view, fb)
    }

    fun reject(context: Context, view: View? = null) {
        val vib = vibrator(context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib != null &&
                supportsPrimitives(
                    vib,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK
                ) ->
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.40f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.24f, 28)
                    .compose()
            vib?.hasAmplitudeControl() == true ->
                VibrationEffect.createWaveform(longArrayOf(0L, 9L, 28L, 7L), intArrayOf(0, 95, 0, 65), -1)
            else ->
                VibrationEffect.createWaveform(longArrayOf(0L, 9L, 28L, 7L), -1)
        }
        val fb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        vibrateEffect(context, vib, effect, view, fb)
    }
}
