package io.github.ronyeh2.couchpad.profile

/** The gamepad buttons that can be mapped, named as in profiles. */
enum class Button {
    A, B, X, Y, L1, R1, L2, R2, L3, R3, START, SELECT, UP, DOWN, LEFT, RIGHT, STICK_UP, STICK_DOWN, STICK_LEFT, STICK_RIGHT;

    /** The same direction on the other control, if this is a direction. */
    val twin: Button? get() = when (this) {
        UP -> STICK_UP; DOWN -> STICK_DOWN; LEFT -> STICK_LEFT; RIGHT -> STICK_RIGHT; STICK_UP -> UP; STICK_DOWN -> DOWN; STICK_LEFT -> LEFT; STICK_RIGHT -> RIGHT; else -> null
    }
}

sealed interface Action {
    /** [stays]: pressed until the button is pressed again. */
    data class Spot(val name: String, val stays: Boolean = false) : Action
    data class Key(val name: String) : Action
    data object None : Action
    /** The mouse button, at the pointer. Held, it drags. */
    data object Click : Action
    companion object { val KEYS = listOf("SPACE", "ENTER", "ESC", "BACK", "TAB") }
}

/** An on-screen button for one player, on a 1920 x 1080 screen. [solo]: where it is when one person plays alone. */
data class Spot(val player: Int, val name: String, val x: Int, val y: Int, val solo: Boolean = false)
enum class Side { LEFT, RIGHT }

/** An on-screen joystick for one of the gamepad's sticks. */
data class Stick(val player: Int, val side: Side, val x: Int, val y: Int, val radius: Int, val solo: Boolean = false)
data class PadMapping(val id: String, val name: String, val actions: Map<Button, Action>)

/** One game's mapping. Without [mapped], the game gets the gamepads itself. [rules] are instructions that only the helper reads; they are kept as they are. */
data class Profile(val app: String, val rules: List<String>, val spots: List<Spot>, val standard: Map<Button, Action>, val pads: List<PadMapping>, val mapped: Boolean = true, val sticks: List<Stick> = emptyList()) {
    fun option(name: String): String? = rules.find { it.substringBefore(' ') == name }?.substringAfter(' ')
    /** Sets an option. Null goes back to what the helper does without it. */
    fun with(name: String, value: String?) = copy(rules = rules.filter { it.substringBefore(' ') != name } + listOfNotNull(value?.let { "$name $it" }))

    /** Puts a joystick on the screen, in place of the one that this player already has for that stick. */
    fun join(stick: Stick) = copy(sticks = sticks.filterNot { it.player == stick.player && it.side == stick.side && it.solo == stick.solo } + stick)
    fun buttonsFrom(other: Profile) = copy(spots = other.spots, sticks = other.sticks, standard = other.standard, pads = other.pads)

    /** The gamepad buttons that press an on-screen button. */
    fun buttonsFor(spot: String, padId: String? = null) = Button.entries.filter { (action(it, padId) as? Action.Spot)?.name == spot }
    val hasSolo get() = rules.any { it.startsWith("solo-when-blue") }

    fun action(button: Button, padId: String? = null): Action? = pads.find { it.id == padId }?.actions?.get(button) ?: standard[button]

    /** Gives a button another action. Null removes it, so that a gamepad falls back to the standard. */
    fun bind(button: Button, action: Action?, padId: String? = null, padName: String = ""): Profile {
        fun Map<Button, Action>.with() = if (action == null) this - button else this + (button to action)
        if (padId == null) return copy(standard = standard.with())
        val old = pads.find { it.id == padId } ?: PadMapping(padId, padName, emptyMap()); val new = old.copy(actions = old.actions.with())
        return copy(pads = (pads.filter { it.id != padId } + listOf(new).filter { it.actions.isNotEmpty() }).takeLast(MAX_PADS))
    }

    /** Puts a button on the screen. A direction is put on both the D-pad and the stick, unless the other one already does something else. */
    fun place(player: Int, button: Button, x: Int, y: Int, solo: Boolean = false, padId: String? = null, padName: String = ""): Profile {
        val known = action(button, padId) as? Action.Spot; val name = known?.name ?: freeName(button); val spot = Spot(player, name, x, y, solo)
        var p = copy(spots = spots.filterNot { it.player == player && it.name == name && it.solo == solo } + spot)
        if (known == null) { p = p.bind(button, Action.Spot(name), padId, padName); button.twin?.let { if (action(it, padId) == null) p = p.bind(it, Action.Spot(name), padId, padName) } }
        return p
    }
    private fun freeName(button: Button): String {
        val base = (if (button.name.startsWith("STICK_")) button.twin!! else button).name.lowercase(); val used = spots.map { it.name }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base$it" }.first { it !in used }
    }

    fun move(spot: Spot, x: Int, y: Int) = copy(spots = spots.map { if (it == spot) it.copy(x = x, y = y) else it })

    /** Takes a button off the screen. Once no player has it, the gamepad buttons for it are free again. */
    fun remove(spot: Spot): Profile {
        val left = spots - spot; if (left.any { it.name == spot.name }) return copy(spots = left)
        fun Map<Button, Action>.without() = filterValues { (it as? Action.Spot)?.name != spot.name }
        return copy(spots = left, standard = standard.without(), pads = pads.map { it.copy(actions = it.actions.without()) }.filter { it.actions.isNotEmpty() })
    }

    fun text(): String = buildString {
        appendLine("app $app"); if (!mapped) appendLine("mapping off"); rules.forEach { appendLine(it) }
        spots.forEach { appendLine("spot ${it.player} ${it.name} ${it.x} ${it.y}${if (it.solo) " solo" else ""}") }
        sticks.forEach { appendLine("stick ${it.player} ${it.side.name.lowercase()} ${it.x} ${it.y} ${it.radius}${if (it.solo) " solo" else ""}") }
        fun binds(m: Map<Button, Action>) = m.toSortedMap().forEach { (b, a) -> appendLine("bind $b " + when (a) { is Action.Spot -> "spot ${a.name}" + if (a.stays) " toggle" else ""; is Action.Key -> "key ${a.name}"; Action.None -> "none"; Action.Click -> "click" }) }
        binds(standard); pads.forEach { appendLine("pad ${it.id} \"${it.name.replace('"', '\'')}\""); binds(it.actions) }
    }

    /** What the helper reads: the profile, the names of the game's processes, and those of the screens that mean the game has been left. */
    /** [ready]: its mapping came with CouchPad, so taking pictures for editing is off unless it was asked for. */
    fun forHelper(processes: List<String>, away: List<String>, ready: Boolean = false) = buildString {
        append((if (ready && option("picture") == null) with("picture", "off") else this@Profile).text()); processes.distinct().filter { it != app && !it.startsWith("$app:") }.take(MAX_PROCESSES).forEach { appendLine("process $it") }
        away.distinct().take(MAX_PROCESSES).forEach { appendLine("away $it") }; appendLine("end")
    }

    companion object {
        /** As in the helper's profile.h. */
        const val MAX_PADS = 32
        const val MAX_PROCESSES = 16
        fun empty(app: String) = Profile(app, emptyList(), emptyList(), emptyMap(), emptyList())
        private val RULES = setOf("log-tag", "pointer-speed", "back", "start", "menu", "dead-zone", "players", "picture", "solo-when-blue", "play-when", "menu-when", "look-when", "menu-when-color", "play-when-color")

        /** Throws IllegalArgumentException when the text isn't a profile. */
        fun parse(text: String): Profile {
            var app = ""; var mapped = true; val sticks = mutableListOf<Stick>(); val rules = mutableListOf<String>(); val spots = mutableListOf<Spot>(); val standard = mutableMapOf<Button, Action>(); val pads = mutableListOf<Pair<List<String>, MutableMap<Button, Action>>>()
            text.lines().forEachIndexed { i, line ->
                runCatching {
                    val w = words(line); if (w.isEmpty()) return@forEachIndexed
                    when (w[0]) {
                        "app" -> { require(w.size == 2 && w[1].all { it.isLetterOrDigit() || it in "._" }); app = w[1] }
                        "mapping" -> { require(w.size == 2 && w[1] in listOf("on", "off")); mapped = w[1] == "on" }
                        "spot" -> { require(w.size == 5 || w.size == 6 && w[5] == "solo"); spots += Spot(w[1].toInt().also { require(it in 1..4) }, w[2], w[3].toInt(), w[4].toInt(), w.size == 6) }
                        "stick" -> { require(w.size == 6 || w.size == 7 && w[6] == "solo"); sticks += Stick(w[1].toInt().also { require(it in 1..4) }, Side.valueOf(w[2].uppercase()), w[3].toInt(), w[4].toInt(), w[5].toInt().also { require(it > 0) }, w.size == 7) }
                        "pad" -> { require(w.size >= 2); pads += listOf(w[1], w.drop(2).joinToString(" ")) to mutableMapOf() }
                        "bind" -> (pads.lastOrNull()?.second ?: standard)[Button.valueOf(w[1])] = when (w[2]) {
                            "none" -> Action.None.also { require(w.size == 3) }; "click" -> Action.Click.also { require(w.size == 3) }; "spot" -> { require(w.size == 4 || w.size == 5 && w[4] == "toggle"); Action.Spot(w[3], w.size == 5) } "key" -> Action.Key(w[3].also { require(it in Action.KEYS) }); else -> throw IllegalArgumentException()
                        }
                        in RULES -> rules += line.trim()
                        else -> throw IllegalArgumentException()
                    }
                }.onFailure { throw IllegalArgumentException("line ${i + 1} not understood: $line", it) }
            }
            require(app.isNotEmpty()) { "no app line" }
            return Profile(app, rules, spots, standard, pads.map { PadMapping(it.first[0], it.first[1], it.second) }, mapped, sticks)
        }
        private val WORD = Regex("\\s*(?:\"([^\"]*)\"|([^\\s\"#]\\S*)|(#.*))")
        private fun words(line: String): List<String> {
            val out = mutableListOf<String>(); var at = 0
            while (line.substring(at).isNotBlank()) { val m = WORD.matchAt(line, at); requireNotNull(m); at = m.range.last + 1; if (m.groups[3] != null) break; out += (m.groups[1] ?: m.groups[2])!!.value }
            return out
        }
    }
}
