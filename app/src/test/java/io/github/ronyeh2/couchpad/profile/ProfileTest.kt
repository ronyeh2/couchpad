package io.github.ronyeh2.couchpad.profile

import io.github.ronyeh2.couchpad.profile.Button.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProfileTest {
    @get:Rule val folder = TemporaryFolder()
    private val preset = File("src/main/assets/presets/com.dodreams.driveahead.conf").readText()
    private val game = "com.dodreams.driveahead"

    @Test fun roundTripKeepsEverything() {
        val p = Profile.parse(preset); val again = Profile.parse(p.text())
        assertEquals(p, again); assertEquals(game, p.app)
        assertTrue(p.text().contains("menu-when \"QuitGamePopup\" 1389 276 back-clicks")); assertTrue(p.text().contains("solo-when-blue 1715 925"))
        assertEquals(Action.Spot("left"), p.action(L2)); assertEquals(Action.Key("ESC"), p.action(B)); assertNull(p.action(SELECT))
    }
    @Test fun placingAButtonForOnePlayerKeepsTheOther() {
        val p = Profile.empty("a.b").place(1, X, 100, 200).place(2, X, 300, 400)
        assertEquals(listOf(Spot(1, "x", 100, 200), Spot(2, "x", 300, 400)), p.spots); assertEquals(Action.Spot("x"), p.action(X))
        assertEquals(listOf(Spot(1, "x", 1, 2), Spot(2, "x", 300, 400)), p.place(1, X, 1, 2).spots.sortedBy { it.player })
    }
    @Test fun directionsAlsoUseTheStick() {
        val p = Profile.empty("a.b").place(1, LEFT, 1, 1)
        assertEquals(Action.Spot("left"), p.action(STICK_LEFT)); assertEquals(Action.Spot("left"), p.action(LEFT))
        assertEquals(Action.Spot("left"), Profile.empty("a.b").place(1, STICK_LEFT, 1, 1).action(LEFT))
        assertEquals(Action.Key("ESC"), Profile.empty("a.b").bind(STICK_LEFT, Action.Key("ESC")).place(1, LEFT, 1, 1).action(STICK_LEFT))
    }
    @Test fun aNewPlaceForAKeyButtonBecomesASpot() {
        val p = Profile.parse(preset).place(1, A, 5, 5); assertEquals(Action.Spot("a"), p.action(A)); assertTrue(Spot(1, "a", 5, 5) in p.spots)
    }
    @Test fun aloneLayoutIsSeparate() {
        val p = Profile.parse(preset).place(1, LEFT, 7, 8, solo = true)
        assertTrue(Spot(1, "left", 7, 8, true) in p.spots); assertTrue(Spot(1, "left", 212, 965) in p.spots)
    }
    @Test fun movingKeepsTheButtons() { val p = Profile.parse(preset); val q = p.move(p.spots[0], 9, 9); assertEquals(Spot(1, "left", 9, 9), q.spots[0]); assertEquals(listOf(L1, L2, LEFT, STICK_LEFT), q.buttonsFor("left")) }
    @Test fun removingTheLastPlaceFreesItsButtons() {
        val p = Profile.empty("a.b").place(1, LEFT, 1, 1).place(2, LEFT, 2, 2); val one = p.remove(p.spots[0])
        assertEquals(Action.Spot("left"), one.action(LEFT)); val none = one.remove(one.spots[0]); assertNull(none.action(LEFT)); assertNull(none.action(STICK_LEFT)); assertTrue(none.spots.isEmpty())
    }
    @Test fun aGamepadCanDifferAndGoBack() {
        val p = Profile.parse(preset).bind(A, Action.Spot("nitro"), "045e:028e:x", "Xbox pad").bind(LEFT, Action.None, "045e:028e:x", "Xbox pad")
        assertEquals(Action.Spot("nitro"), p.action(A, "045e:028e:x")); assertEquals(Action.None, p.action(LEFT, "045e:028e:x")); assertEquals(Action.Spot("right"), p.action(RIGHT, "045e:028e:x")); assertEquals(Action.Key("SPACE"), p.action(A))
        assertEquals(p, Profile.parse(p.text())); assertEquals("Xbox pad", p.pads.single().name)
        val back = p.bind(A, null, "045e:028e:x").bind(LEFT, null, "045e:028e:x"); assertEquals(Action.Key("SPACE"), back.action(A, "045e:028e:x")); assertTrue(back.pads.isEmpty())
    }
    @Test fun placingForOneGamepadLeavesTheStandard() {
        val p = Profile.parse(preset).place(1, A, 9, 9, padId = "p", padName = "Pad"); assertEquals(Action.Key("SPACE"), p.action(A)); assertEquals(Action.Spot("a"), p.action(A, "p"))
    }
    /** check.sh gives this file to the helper's own parser. */
    @Test fun writesAProfileForTheHelper() {
        val p = Profile.parse(preset).place(2, Y, 10, 20).bind(A, Action.Key("ENTER"), "045e:028e:aa:bb", "Pad \"one\" # 1").bind(X, Action.None, "045e:028e:aa:bb").place(1, STICK_UP, 3, 4)
        File("build/profiles").apply { mkdirs() }.resolve("written.conf").writeText(p.text()); assertEquals("Pad 'one' # 1", Profile.parse(p.text()).pads.single().name)
    }
    @Test fun mappingCanBeOff() {
        assertTrue(Profile.parse(preset).mapped); val off = Profile.parse(preset).copy(mapped = false); assertFalse(Profile.parse(off.text()).mapped); assertEquals(off, Profile.parse(off.text()))
        assertFalse(Profile.parse("app a.b\n").text().contains("mapping"))
    }
    @Test fun theHelperLearnsWhichProcessesBelongToTheGame() {
        val t = Profile.empty("a.b").forHelper(listOf("a.b", "a.b:game", "other.name", "other.name"), listOf("com.home", "my.app"))
        assertEquals("app a.b\nprocess other.name\naway com.home\naway my.app\nend\n", t)
    }
    /** More would be refused by the helper. */
    @Test fun aVeryFullProfileStillFitsTheHelper() {
        var p = Profile.empty("a.b"); for (player in 1..4) for ((i, b) in Button.entries.withIndex()) p = p.place(player, b, i, player); for (b in Button.entries) p = p.place(1, b, 9, 9, solo = true)
        for (n in 1..Profile.MAX_PADS) p = p.bind(A, Action.None, "045e:028e:$n", "Pad $n")
        File("build/profiles").apply { mkdirs() }.resolve("full.conf").writeText(p.text() + (1..Profile.MAX_PROCESSES).joinToString("") { "process p$it\n" }); assertEquals(p, Profile.parse(p.text()))
    }
    @Test fun optionsAreKept() {
        val p = Profile.parse(preset); assertEquals("900", p.option("pointer-speed") ?: "900"); assertNull(p.option("menu"))
        val q = p.with("pointer-speed", "1500").with("menu", "remote").with("players", "one"); assertEquals("1500", q.option("pointer-speed")); assertEquals(q, Profile.parse(q.text()))
        assertEquals("700", q.with("pointer-speed", "700").option("pointer-speed")); assertEquals(1, q.with("pointer-speed", "700").rules.count { it.startsWith("pointer-speed") }); assertEquals(p.rules.filterNot { it.startsWith("pointer-speed") }, q.with("pointer-speed", null).with("menu", null).with("players", null).rules)
        File("build/profiles").apply { mkdirs() }.resolve("options.conf").writeText(q.with("start", "play").with("dead-zone", "30").with("back", "ESC").text())
    }
    @Test fun joysticksCanBePlacedMovedAndTakenOff() {
        val p = Profile.empty("a.b").join(Stick(1, Side.LEFT, 300, 800, 150)).join(Stick(2, Side.LEFT, 1500, 800, 150)); assertEquals(2, p.sticks.size); assertEquals(p, Profile.parse(p.text()))
        val moved = p.join(Stick(1, Side.LEFT, 310, 810, 100)); assertEquals(2, moved.sticks.size); assertTrue(Stick(1, Side.LEFT, 310, 810, 100) in moved.sticks)
        assertEquals(listOf(Stick(2, Side.LEFT, 1500, 800, 150)), moved.copy(sticks = moved.sticks - Stick(1, Side.LEFT, 310, 810, 100)).sticks)
        assertEquals(3, p.join(Stick(1, Side.LEFT, 1, 1, 50, solo = true)).sticks.size); File("build/profiles").apply { mkdirs() }.resolve("sticks.conf").writeText(p.join(Stick(1, Side.RIGHT, 1, 1, 50, solo = true)).text())
    }
    @Test fun aButtonCanStayPressed() {
        val p = Profile.empty("a.b").place(1, A, 5, 5).bind(A, Action.Spot("a", stays = true)); assertEquals(Action.Spot("a", true), Profile.parse(p.text()).action(A)); assertEquals(listOf(A), p.buttonsFor("a")); assertNull(p.remove(p.spots[0]).action(A))
        assertEquals(Action.Spot("a", true), p.place(1, A, 9, 9).action(A)); File("build/profiles").apply { mkdirs() }.resolve("stays.conf").writeText(p.text())
    }
    @Test fun buttonsCanComeFromAnotherGame() {
        val from = Profile.parse(preset).bind(A, Action.None, "pad1", "Pad"); val p = Profile.empty("a.b").with("menu", "remote").buttonsFrom(from)
        assertEquals("a.b", p.app); assertEquals(from.spots, p.spots); assertEquals(from.standard, p.standard); assertEquals(from.pads, p.pads); assertEquals(listOf("menu remote"), p.rules)
    }
    @Test fun theOldestGamepadMakesRoom() {
        var p = Profile.empty("a.b"); for (n in 1..Profile.MAX_PADS + 1) p = p.bind(A, Action.None, "pad$n", "Pad $n")
        assertEquals(Profile.MAX_PADS, p.pads.size); assertEquals("pad2", p.pads.first().id); assertEquals("pad${Profile.MAX_PADS + 1}", p.pads.last().id)
    }
    @Test fun badTextIsRefused() {
        for (t in listOf("", "spot 1 a 1 1", "app x\njump", "app x\nspot 1 a 1", "app x\nbind Q none", "app x\nbind A key Q", "app x\nmapping maybe", "app x\nstick 1 up 1 1 1", "app x\nstick 1 left 1 1", "app x\nbind A spot a twice", "app x\nmenu-when \"open")) assertThrows(t, IllegalArgumentException::class.java) { Profile.parse(t) }
    }

    @Test fun aButtonCanBeTheMouseButton() { val p = Profile.parse("app a.b\nbind L2 click\n"); assertEquals(Action.Click, p.action(L2)); assertEquals(p, Profile.parse(p.text())) }
    /** Nobody changed it, so a better mapping in the next version replaces it. */
    @Test fun anUnchangedReadyMappingIsReplacedByANewerOne() {
        store().run { save(get(game)) }; val newer = preset + "\nbind L2 click\n"; assertEquals(listOf(game), store().all()); assertEquals(Profile.parse(newer), Profiles(folder.root) { newer }.get(game))
        store().save(store().get(game).bind(X, Action.None)); assertEquals(Action.None, Profiles(folder.root) { newer }.get(game).action(X))
    }
    /** Select + Start is for making a mapping, so a game with a ready one doesn't need it. */
    @Test fun theEditingShortcutIsOffForReadyGames() {
        val p = Profile.empty("a.b"); assertTrue("picture off" in p.forHelper(emptyList(), emptyList(), ready = true).lines()); assertFalse("picture" in p.forHelper(emptyList(), emptyList(), ready = false))
        val on = p.with("picture", "hold").forHelper(emptyList(), emptyList(), ready = true); assertTrue("picture hold" in on.lines()); assertFalse("picture off" in on)
    }

    private fun store() = Profiles(folder.root) { if (it == game) preset else null }
    @Test fun savedProfilesComeBack() {
        store().save(Profile.empty("a.b").place(1, X, 1, 2)); assertEquals(listOf("a.b"), store().all()); assertEquals(1, store().get("a.b").spots.size); store().remove("a.b"); assertTrue(store().all().isEmpty())
    }
    @Test fun aNewGameStartsFromItsPreset() { assertEquals(Profile.parse(preset), store().get(game)); assertEquals(Profile.empty("c.d"), store().get("c.d")) }
    /** Someone added the game before CouchPad had a mapping for it. */
    @Test fun anUntouchedGameGetsALaterPreset() {
        store().save(Profile.empty(game)); assertEquals(Profile.parse(preset), store().get(game))
        store().save(Profile.empty(game).copy(mapped = false)); assertFalse(store().get(game).mapped)
        val own = Profile.empty(game).place(1, X, 1, 2); store().save(own); assertEquals(own, store().get(game))
    }
    @Test fun aDamagedFileFallsBack() {
        store().save(Profile.parse(preset)); store().save(Profile.empty("a.b")); File(folder.root, "$game.conf").writeText("app \u0000\u0001"); File(folder.root, "a.b.conf").writeText("")
        assertEquals(Profile.parse(preset), store().get(game)); assertEquals(Profile.empty("a.b"), store().get("a.b"))
    }
}
