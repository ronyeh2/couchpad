package io.github.ronyeh2.couchpad.ui

import android.view.KeyEvent
import android.view.MotionEvent
import io.github.ronyeh2.couchpad.profile.Button
import org.junit.Assert.*
import org.junit.Test

class GamepadInputTest {
    private val input = GamepadInput()
    private fun axes(vararg v: Pair<Int, Float>) = input.motion { a -> v.toMap()[a] ?: 0f }

    @Test fun keys() { assertEquals(Button.A, input.key(KeyEvent.KEYCODE_BUTTON_A)); assertEquals(Button.L3, input.key(KeyEvent.KEYCODE_BUTTON_THUMBL)); assertEquals(Button.LEFT, input.key(KeyEvent.KEYCODE_DPAD_LEFT)); assertNull(input.key(KeyEvent.KEYCODE_VOLUME_UP)) }
    @Test fun aDirectionCountsOnceUntilReleased() {
        assertEquals(Button.LEFT, axes(MotionEvent.AXIS_HAT_X to -1f)); assertNull(axes(MotionEvent.AXIS_HAT_X to -1f)); assertNull(axes()); assertEquals(Button.LEFT, axes(MotionEvent.AXIS_HAT_X to -1f))
    }
    @Test fun sticksAndTriggers() {
        assertEquals(Button.STICK_DOWN, axes(MotionEvent.AXIS_Y to .8f)); assertNull(axes(MotionEvent.AXIS_Y to .2f)); assertEquals(Button.R2, axes(MotionEvent.AXIS_GAS to 1f)); axes(); assertEquals(Button.L2, axes(MotionEvent.AXIS_LTRIGGER to .9f))
    }
}
