package io.github.ronyeh2.couchpad.ui

import android.view.KeyEvent
import android.view.MotionEvent
import io.github.ronyeh2.couchpad.profile.Button
import kotlin.math.abs
import kotlin.math.max

/** Tells which mappable button was just pressed, whether the gamepad reports it as a key or as an axis. */
class GamepadInput {
    private var held = emptySet<Button>()

    fun key(code: Int): Button? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> Button.A; KeyEvent.KEYCODE_BUTTON_B -> Button.B; KeyEvent.KEYCODE_BUTTON_X -> Button.X; KeyEvent.KEYCODE_BUTTON_Y -> Button.Y
        KeyEvent.KEYCODE_BUTTON_L1 -> Button.L1; KeyEvent.KEYCODE_BUTTON_R1 -> Button.R1; KeyEvent.KEYCODE_BUTTON_L2 -> Button.L2; KeyEvent.KEYCODE_BUTTON_R2 -> Button.R2
        KeyEvent.KEYCODE_BUTTON_THUMBL -> Button.L3; KeyEvent.KEYCODE_BUTTON_THUMBR -> Button.R3; KeyEvent.KEYCODE_BUTTON_START -> Button.START; KeyEvent.KEYCODE_BUTTON_SELECT -> Button.SELECT
        KeyEvent.KEYCODE_DPAD_UP -> Button.UP; KeyEvent.KEYCODE_DPAD_DOWN -> Button.DOWN; KeyEvent.KEYCODE_DPAD_LEFT -> Button.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> Button.RIGHT
        else -> null
    }

    fun motion(axis: (Int) -> Float): Button? {
        val now = buildSet {
            fun pair(a: Int, low: Button, high: Button) { val v = axis(a); if (v < -.5f) add(low); if (v > .5f) add(high) }
            pair(MotionEvent.AXIS_HAT_X, Button.LEFT, Button.RIGHT); pair(MotionEvent.AXIS_HAT_Y, Button.UP, Button.DOWN)
            pair(MotionEvent.AXIS_X, Button.STICK_LEFT, Button.STICK_RIGHT); pair(MotionEvent.AXIS_Y, Button.STICK_UP, Button.STICK_DOWN)
            if (max(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)) > .5f) add(Button.L2)
            if (max(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS)) > .5f) add(Button.R2)
        }
        val pressed = (now - held).firstOrNull(); held = now; return pressed
    }

    fun rightStick(axis: (Int) -> Float) = max(abs(axis(MotionEvent.AXIS_Z)), abs(axis(MotionEvent.AXIS_RZ))) > .5f
}
