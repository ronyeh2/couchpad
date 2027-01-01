package io.github.ronyeh2.couchpad.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import io.github.ronyeh2.couchpad.Games
import io.github.ronyeh2.couchpad.R
import io.github.ronyeh2.couchpad.profile.Action
import io.github.ronyeh2.couchpad.profile.Button
import io.github.ronyeh2.couchpad.profile.Profile
import io.github.ronyeh2.couchpad.profile.Side
import io.github.ronyeh2.couchpad.profile.Spot
import io.github.ronyeh2.couchpad.profile.Stick
import kotlin.math.abs
import kotlin.math.hypot

/** Puts gamepad buttons onto a picture of the game. */
@SuppressLint("GestureBackNavigation")   // the manifest keeps Back a key, which the editor needs to tell apart from B
class EditActivity : Screen() {
    private companion object { const val RADIUS = 150 }
    private data class Place(val player: Int, val solo: Boolean)
    private lateinit var profile: Profile
    private lateinit var places: List<Place>
    private lateinit var picture: PictureView
    private var pressedHere = false
    private var place = 0
    private val padId get() = intent.getStringExtra("padId")
    private val padName get() = intent.getStringExtra("padName") ?: ""
    private val input = GamepadInput()
    private var waitingFor: ((Button) -> Unit)? = null     // the next button pressed goes here
    private var rightStick: (() -> Unit)? = null           // and the right stick here
    private var moving: Spot? = null
    private var movingStick: Stick? = null
    private var dx = 0f; private var dy = 0f; private var keyX = 0; private var keyY = 0; private var last = 0L; private var running = false

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); val app = intent.getStringExtra("app") ?: return finish(); profile = Games.profiles(this).get(app)
        places = listOf(Place(1, false)) + listOf(Place(1, true)).filter { profile.hasSolo } + (2..4).map { Place(it, false) }
        picture = PictureView(this, getString(if (Games.takesPictures(this, app)) R.string.no_picture else R.string.no_picture_off), runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(Games.picture(this, app))) { decoder, image, _ -> decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; decoder.setTargetSampleSize((image.size.width + 1919) / 1920) }   // a 4K picture takes 33 MB
        }.getOrNull()); setContentView(FrameLayout(this).apply { addView(picture) }); show()
    }
    override fun onPause() { super.onPause(); stopWaiting(); dx = 0f; dy = 0f; keyX = 0; keyY = 0 }

    private fun show() {
        val p = places[place]; val who = if (p.solo) getString(R.string.player_alone) else getString(R.string.player_n, p.player)
        picture.help = if (waitingFor != null) getString(R.string.press_button) + "\n" + getString(R.string.press_wait) else getString(R.string.editor_help, if (padId == null) who else getString(R.string.editor_for, who, padName))
        picture.waiting = waitingFor != null
        picture.markers = profile.spots.filter { it.player == p.player && (it.solo == p.solo || p.solo && profile.spots.none { s -> s.solo && s.player == 1 && s.name == it.name }) }.filter { it != moving }.map { it to name(it.name) }
        picture.sticks = profile.sticks.filter { it.player == p.player && (it.solo == p.solo || p.solo && profile.sticks.none { s -> s.solo && s.player == 1 && s.side == it.side }) }.filter { it != movingStick }.map { it to name(it.side) }
        picture.moving = moving?.let { name(it.name) } ?: movingStick?.let { name(it.side) }; picture.movingRadius = movingStick?.radius ?: 0; picture.invalidate()
    }
    private fun name(spot: String): String { val b = profile.buttonsFor(spot, padId).map { name(it) }; return when { b.isEmpty() -> spotName(spot); b.size > 2 -> b.take(2).joinToString(", ") + " +${b.size - 2}"; else -> b.joinToString(", ") } }
    private fun name(side: Side) = getString(if (side == Side.LEFT) R.string.joystick_left else R.string.joystick_right)
    private fun change(p: Profile) { profile = p; Games.profiles(this).save(p); show() }

    private fun waitForButton(right: (() -> Unit)? = null, then: (Button) -> Unit) { waitingFor = then; rightStick = right; picture.removeCallbacks(giveUp); picture.postDelayed(giveUp, 6000); show() }
    private val giveUp = Runnable { stopWaiting() }
    private fun stopWaiting() { if (waitingFor == null) return; waitingFor = null; rightStick = null; picture.removeCallbacks(giveUp); show() }
    private fun got(b: Button) { val then = waitingFor ?: return; waitingFor = null; rightStick = null; picture.removeCallbacks(giveUp); then(b); show() }
    private fun gotRightStick() { val then = rightStick ?: return; stopWaiting(); then() }

    private fun press() {
        val p = places[place]; val x = picture.x0.toInt(); val y = picture.y0.toInt(); moving?.let { s -> moving = null; change(if (s.solo == p.solo) profile.move(s, x, y) else profile.copy(spots = profile.spots + s.copy(x = x, y = y, solo = p.solo))); return }
        movingStick?.let { s -> movingStick = null; change(profile.join(s.copy(x = x, y = y, solo = p.solo))); return }
        fun join(side: Side) = change(profile.join(Stick(p.player, side, x, y, RADIUS, p.solo)))
        val near = picture.near() ?: picture.nearStick()?.let { return changeStick(it) } ?: return waitForButton({ join(Side.RIGHT) }) { b ->
            fun button() = change(profile.place(p.player, b, x, y, p.solo, padId, padName))
            if (b.name.startsWith("STICK_")) choose(name(Side.LEFT), getString(R.string.stick_question), listOf(getString(R.string.stick_whole) to { join(Side.LEFT) }, getString(R.string.stick_one_way, name(b)) to { button() })) else button()
        }
        choose(name(near.name), null, listOf(
            getString(R.string.move) to { moving = near; show() },
            getString(R.string.add_button) to { waitForButton { change(profile.bind(it, Action.Spot(near.name), padId, padName)) } },
            getString(R.string.take_off) to { change(profile.remove(near)) },
        ))
    }

    private fun changeStick(s: Stick) {
        fun size(by: Int) { val n = s.copy(radius = (s.radius + by).coerceIn(50, 400)); change(profile.copy(sticks = profile.sticks - s + n)); changeStick(n) }
        choose(name(s.side), null, listOf(getString(R.string.move) to { movingStick = s; show() }, getString(R.string.bigger) to { size(25) }, getString(R.string.smaller) to { size(-25) }, getString(R.string.take_off) to { change(profile.copy(sticks = profile.sticks - s)) }))
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = e.keyCode; val down = e.action == KeyEvent.ACTION_DOWN; val gamepad = e.isFromSource(InputDevice.SOURCE_GAMEPAD) || KeyEvent.isGamepadButton(k)
        if (waitingFor != null) { if (down && e.repeatCount == 0 && gamepad) input.key(k)?.let(::got); return gamepad || k == KeyEvent.KEYCODE_BACK || super.dispatchKeyEvent(e) }
        when (k) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { keyX = if (!down) 0 else if (k == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1; run(); return true }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { keyY = if (!down) 0 else if (k == KeyEvent.KEYCODE_DPAD_UP) -1 else 1; run(); return true }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (down) pressedHere = true else if (pressedHere) { pressedHere = false; press() }; return true }   // on release, so that the press itself isn't taken for the button to map
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT -> return true   // may still be held from taking the picture, and Android would turn Start into OK
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> { if (down && e.repeatCount == 0 && moving == null && movingStick == null) { place = (place + if (k == KeyEvent.KEYCODE_BUTTON_L1) places.size - 1 else 1) % places.size; show() }; return true }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (!down) { if (moving != null || movingStick != null) { moving = null; movingStick = null; show() } else finish() }; return true }
        }
        return super.dispatchKeyEvent(e)
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK)) return super.dispatchGenericMotionEvent(e)
        val pressed = input.motion(e::getAxisValue); if (waitingFor != null) { if (input.rightStick(e::getAxisValue)) gotRightStick() else pressed?.let(::got); return true }
        fun stick(a: Int) = e.getAxisValue(a).takeIf { abs(it) > .18f } ?: 0f
        dx = stick(MotionEvent.AXIS_X) + stick(MotionEvent.AXIS_Z) + e.getAxisValue(MotionEvent.AXIS_HAT_X) * .4f; dy = stick(MotionEvent.AXIS_Y) + stick(MotionEvent.AXIS_RZ) + e.getAxisValue(MotionEvent.AXIS_HAT_Y) * .4f; run(); return true
    }
    private fun run() { if (!running) { running = true; last = SystemClock.uptimeMillis(); picture.postOnAnimation(step) } }
    private val step = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis(); val t = (now - last).coerceAtMost(50) / 1000f; last = now; val x = dx + keyX * .4f; val y = dy + keyY * .4f; if (x == 0f && y == 0f || waitingFor != null) { running = false; if (moving == null && movingStick == null) (picture.near()?.let { it.x to it.y } ?: picture.nearStick()?.let { it.x to it.y })?.let { (x, y) -> picture.x0 = x.toFloat(); picture.y0 = y.toFloat(); picture.invalidate() }; return }   // snaps to a button close by
            picture.x0 = (picture.x0 + x * 800 * t).coerceIn(0f, 1919f); picture.y0 = (picture.y0 + y * 800 * t).coerceIn(0f, 1079f); picture.invalidate(); picture.postOnAnimation(this)
        }
    }

    /** The picture with the buttons on it. Positions are on a 1920 x 1080 screen. */
    private class PictureView(context: Context, private val none: String, private val picture: Bitmap?) : View(context) {
        var markers: List<Pair<Spot, String>> = emptyList(); var sticks: List<Pair<Stick, String>> = emptyList(); var moving: String? = null; var movingRadius = 0; var help = ""; var waiting = false; var x0 = 960f; var y0 = 540f
        private val night = context.getColor(R.color.night); private val cream = context.getColor(R.color.cream); private val accent = context.accent()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }; private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cream; textAlign = Paint.Align.CENTER }
        private val image = Paint(Paint.FILTER_BITMAP_FLAG); private val whole = RectF(0f, 0f, 1920f, 1080f)
        fun near(): Spot? = markers.map { it.first }.minByOrNull { hypot(it.x - x0, it.y - y0) }?.takeIf { hypot(it.x - x0, it.y - y0) < 60 }
        fun nearStick(): Stick? = sticks.map { it.first }.minByOrNull { hypot(it.x - x0, it.y - y0) }?.takeIf { hypot(it.x - x0, it.y - y0) < 60 }
        override fun onDraw(c: Canvas) {
            c.save(); c.scale(width / 1920f, height / 1080f); c.drawColor(night); if (picture != null) c.drawBitmap(picture, null, whole, image)
            if (picture == null) { text.textSize = 34f; lines(c, none, 960f, 480f, 1100f) }
            val near = if (moving == null) near() else null; val stick = if (moving == null && near == null) nearStick() else null
            for ((s, name) in sticks) { ring(c, s.x.toFloat(), s.y.toFloat(), s.radius, if (s == stick) accent else cream); marker(c, s.x.toFloat(), s.y.toFloat(), name, if (s == stick) accent else cream) }; if (movingRadius > 0) ring(c, x0, y0, movingRadius, accent)
            for ((s, name) in markers) marker(c, s.x.toFloat(), s.y.toFloat(), name, if (s == near) accent else cream); moving?.let { marker(c, x0, y0, it, accent) }
            if (moving == null && near == null && stick == null) { for ((w, color) in listOf(9f to night, 4f to accent)) { line.strokeWidth = w; line.color = color; c.drawCircle(x0, y0, 30f, line); c.drawLine(x0 - 52, y0, x0 - 14, y0, line); c.drawLine(x0 + 14, y0, x0 + 52, y0, line); c.drawLine(x0, y0 - 52, x0, y0 - 14, line); c.drawLine(x0, y0 + 14, x0, y0 + 52, line) } }
            text.textSize = if (waiting) 44f else 30f; val rows = help.split('\n'); val w = rows.maxOf { text.measureText(it) } / 2 + 40; val h = rows.size * text.textSize * 1.35f + 30; val top = if (waiting) 540 - h / 2 - 130 else 40f
            fill.color = night; fill.alpha = 235; c.drawRoundRect(960 - w, top, 960 + w, top + h, 22f, 22f, fill); rows.forEachIndexed { i, r -> c.drawText(r, 960f, top + 15 + text.textSize * (1.05f + 1.35f * i), text) }; c.restore()
        }
        private fun ring(c: Canvas, x: Float, y: Float, radius: Int, color: Int) { for ((w, k) in listOf(9f to night, 4f to color)) { line.strokeWidth = w; line.color = k; c.drawCircle(x, y, radius.toFloat(), line) } }
        private fun marker(c: Canvas, x: Float, y: Float, name: String, color: Int) {
            line.strokeWidth = 12f; line.color = night; c.drawCircle(x, y, 44f, line); line.strokeWidth = 6f; line.color = color; c.drawCircle(x, y, 44f, line)
            text.textSize = 26f; val w = text.measureText(name) / 2 + 14; val cx = x.coerceIn(w + 8, 1912 - w); val cy = if (y > 960) y - 62 else y + 84; fill.color = night; fill.alpha = 225; c.drawRoundRect(cx - w, cy - 28, cx + w, cy + 12, 12f, 12f, fill); c.drawText(name, cx, cy, text)
        }
        private fun lines(c: Canvas, s: String, x: Float, y: Float, max: Float) { var at = y; var row = ""; for (word in s.split(' ')) { if (text.measureText("$row $word") > max) { c.drawText(row, x, at, text); at += 48; row = word } else row = "$row $word".trim() }; c.drawText(row, x, at, text) }
    }
}
