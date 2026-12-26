package org.asyncttwiz.android

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.game.GameDevice
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the table does with taps, double-taps and drags on a game played on engine state (replacing the old
 * model's table tests): Alice's table on the simulated server ([EngineTableKit]), every gesture made on her scene and
 * handled by her toolkit as the table screen wires it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-port-mdpi")
class EngineTableGesturesTest {
    private val kit = EngineTableKit()
    private val f = kit.f
    private val toolkit = kit.toolkit

    @After fun forget() = AutomatumBoards.reset()

    // TBL-017: the camera is personal: panning the table moves only Alice's own view and sends nothing to the game
    @Test fun theCameraIsPersonal() {
        kit.opening()
        val before = kit.alice.device.session.tip
        kit.alice.take(kit.scenario.sim.now)
        val start = kit.emptyPoint()
        val (gestures, emitted) = kit.gestures()
        gestures.down(start, 0)
        for (i in 1..6) gestures.move(TablePoint(start.x + 10f * i, start.y + 12f * i), 16L * i)
        gestures.up(TablePoint(start.x + 60f, start.y + 72f), 120)
        gestures.tick(2_000)
        assertTrue(emitted.any { it is TableIntent.Camera }, "a pan: $emitted")
        assertTrue(toolkit.layoutState.value.camera != TableCamera(), "Alice's own camera moved")
        assertTrue(kit.alice.take(kit.scenario.sim.now).isEmpty(), "nothing goes to the server")
        assertEquals(before, kit.alice.device.session.tip)
        assertEquals(TableCamera(), kit.bobToolkit.layoutState.value.camera, "Bob's camera is his own")
    }

    // TRN-034: portrait: each player's row holds their life square and their packed piles
    @Test fun eachPlayersRowHoldsTheirLifeAndPiles() {
        kit.opening()
        val items = kit.scene().items
        for (player in listOf(f.a, f.b)) {
            val life = items.single { it.kind == TableItemKind.LIFE && it.owner == player }
            val piles = items.filter { it.kind == TableItemKind.PILE && it.owner == player &&
                it.zone in setOf(PlayZone.LIBRARY, PlayZone.GRAVEYARD, PlayZone.EXILE) }
            assertTrue(piles.isNotEmpty())
            for (pile in piles) assertTrue(pile.bounds.y < life.bounds.bottom && life.bounds.y < pile.bounds.bottom,
                "$player's ${pile.zone} on the life square's row")
        }
    }

    // ZON-004, ZON-104, TBL-044: double-tapping a hand card plays it through Automatum (a land onto the battlefield,
    // untapped); a hand card is never turned
    @Test fun aHandDoubleTapPlaysThroughAutomatumAndNeverTaps() {
        kit.opening()
        val land = kit.atw(kit.hand("Mountain").first())
        val (gestures, emitted) = kit.gestures()
        kit.doubleTap(gestures, kit.item(land, PlayZone.HAND).bounds.center)
        assertTrue(emitted.any { it is TableIntent.Move && it.handDoubleTap }, "$emitted")
        kit.settle()
        assertTrue(land in kit.field("Mountain").map(kit::atw), "played onto the battlefield: ${toolkit.error}")
        assertFalse(kit.alice.play().board.cards.single { it.id == land }.tapped)
        assertEquals(kit.scenario.sim.head, kit.alice.device.session.head, "through Automatum: the server took the land")
    }

    // ZON-078, ZON-130, ZON-093, TBL-118, TBL-212: the other player's library whose top card Automatum offers nothing for shakes on a
    // tap, saying so, and opens no menu; your own opens its menu with View deck; a double-tap draws nothing; ZON-033: an empty
    // Graveyard shakes
    @Test fun aLibraryTapShakesAndADoubleTapDrawsNothing() {
        kit.opening()
        val theirs = kit.pile(PlayZone.LIBRARY, owner = f.b)
        kit.tap(theirs)
        assertEquals(theirs.id, toolkit.shaking?.id, "the other player's library shakes")
        assertEquals(LIBRARY_NOTHING, toolkit.shaking?.reason, "and says why")
        assertNull(toolkit.panel, "no menu")
        assertNull(toolkit.error, "no message")
        val library = kit.pile(PlayZone.LIBRARY)
        val hand = kit.hand("Mountain").size + kit.hand("Storm Spark").size
        kit.tap(library)
        assertEquals("library/${library.id}", toolkit.panel, "your own library's menu: View deck")
        toolkit.dismiss()
        val (gestures, emitted) = kit.gestures()
        kit.doubleTap(gestures, library.bounds.center)
        kit.settle()
        assertTrue(emitted.none { it is TableIntent.Move || it is TableIntent.Submit }, "nothing drawn: $emitted")
        assertEquals(hand, kit.hand("Mountain").size + kit.hand("Storm Spark").size)
        val graveyard = kit.pile(PlayZone.GRAVEYARD)
        kit.tap(graveyard)
        assertEquals(graveyard.id, toolkit.shaking?.id, "an empty Graveyard has nothing to show")
        assertEquals(PILE_EMPTY, toolkit.shaking?.reason)
        assertNull(toolkit.panel, "no menu")
    }

    // ZON-077, ZON-134, ZON-004: a hand card dragged onto the Battlefield is played as with a double-tap; a drag that starts on a
    // Battlefield card (toward the Graveyard) pans the table: nothing is lifted, said or sent
    @Test fun aDragIsWhatItMeansToAutomatum() {
        kit.opening()
        val land = kit.atw(kit.hand("Mountain").first())
        val field = kit.scene().fields.last().bounds.center
        kit.gestures().let { (gestures, emitted) ->
            kit.drag(gestures, kit.item(land, PlayZone.HAND).bounds.center, field)
            assertTrue(emitted.any { it is TableIntent.Move && it.drag }, "$emitted")
        }
        kit.settle()
        assertTrue(land in kit.field("Mountain").map(kit::atw), "played: ${toolkit.error}")
        val tip = kit.alice.device.session.tip
        kit.gestures().let { (gestures, emitted) ->
            kit.drag(gestures, kit.item(land).bounds.center, kit.pile(PlayZone.GRAVEYARD).bounds.center)
            assertTrue(emitted.none { it is TableIntent.Move } && emitted.any { it is TableIntent.Camera }, "$emitted")
        }
        assertNull(toolkit.shaking, "nothing shakes")
        assertNull(toolkit.error, "no message")
        kit.settle()
        assertEquals(tip, kit.alice.device.session.tip, "nothing was sent")
        assertTrue(land in kit.field("Mountain").map(kit::atw))
    }

    // SYS-012, SYS-139, SYS-069, TBL-212 (owner, 2026-11-08, 2026-11-19): a refusal of Alice's own action shakes the card it was
    // made on, saying why in its bubble, never a message; one made on the main button (or on a card the table doesn't show) shakes
    // the main button, saying why
    @Test fun aRefusalShakesWhatItWasMadeOn() {
        kit.opening()
        val land = kit.atw(kit.hand("Mountain").first())
        toolkit.refusedShake(land, AutomatumDrags.MANUAL)
        assertEquals(land, toolkit.shaking?.id, "the card shakes")
        assertEquals(AutomatumDrags.MANUAL, toolkit.shaking?.reason)
        val main = toolkit.mainShakes
        toolkit.refusedShake(null, "An undo request is open: wait for the answer.")
        toolkit.refusedShake("not-on-the-table", AutomatumDrags.MANUAL)
        assertEquals(main + 2, toolkit.mainShakes, "the main button shakes")
        assertEquals(AutomatumDrags.MANUAL, toolkit.mainShakeReason)
        assertNull(toolkit.error, "no message")
    }

    // ZON-079, ZON-101, ZON-103, ZON-102, TBL-118: a tap raises a hand card Automatum lets Alice cast, with the Mountain Autotap would tap
    // outlined; a tap elsewhere lowers it; the raised card's second tap casts it; a card she can't cast now only shakes
    @Test fun aTapRaisesAHandCardAndItsSecondTapCastsIt() {
        kit.opening()
        val spark = kit.atw(kit.hand("Storm Spark").first())
        // No land yet: Storm Spark can't be cast; Inspect says why
        kit.tap(kit.item(spark, PlayZone.HAND))
        assertNull(toolkit.hand.raised, "not raised")
        assertEquals(spark, toolkit.shaking?.id, "it shakes")
        // TBL-212, TBL-252 (owner, 2026-12-24): saying why: its cast is there, but nothing pays for it
        assertEquals("Not enough mana.", toolkit.shaking?.reason)
        assertTrue(toolkit.cardPlays(kit.alice.play())!!.of(spark).none { it.legal }, "Inspect lists why")
        val mountain = kit.playLand()
        kit.tap(kit.item(spark, PlayZone.HAND))
        assertEquals(spark, toolkit.hand.raised, "raised")
        assertEquals(setOf(mountain), toolkit.hand.chips?.sources, "the Mountain Autotap would tap is outlined")
        kit.tap(kit.item(mountain))
        assertNull(toolkit.hand.raised, "a tap elsewhere lowers it")
        toolkit.dismiss(); toolkit.closeAbilities()
        kit.tap(kit.item(spark, PlayZone.HAND))
        kit.tap(kit.item(spark, PlayZone.HAND))
        assertTrue(toolkit.cast.open, "the second tap casts it: its target is asked")
        assertNull(toolkit.hand.raised)
    }

    // TBL-122, TBL-155, TBL-120: one tap on an untapped Mountain adds {R} to Alice's pool at once (no menu, she keeps priority);
    // a tap on a tapped Mountain opens its menu
    @Test fun oneTapActivatesAManaAbility() {
        kit.opening()
        val mountain = kit.playLand()
        kit.tap(kit.item(mountain))
        assertNull(toolkit.panel); assertNull(toolkit.capture, "no menu")
        kit.settle()
        assertEquals(1, kit.state().player(kit.me).manaPool.size, "{R} in Alice's pool")
        assertEquals(kit.me, kit.state().priority.holder, "she keeps priority")
        assertEquals(1, kit.alice.play().board.players.single { it.accountId == f.a }.manaPool.size, "the pool row shows it")
        kit.tap(kit.item(mountain))
        assertNotNull(toolkit.capture, "the tapped Mountain opens its menu")
    }

    // TBL-117, TBL-171: the cards Alice can do something with now glow: Storm Spark with a Mountain untapped; a land whose only use
    // is its mana ability doesn't, Bob's cards never do; nothing glows during the opening or on the timeline
    @Test fun playableCardsGlow() {
        assertEquals(emptySet(), toolkit.playable(kit.alice.play()), "nothing glows during the opening")
        kit.opening()
        val mountain = kit.playLand()
        val sparks = kit.hand("Storm Spark").map(kit::atw).toSet()
        val glowing = toolkit.playable(kit.alice.play())
        assertTrue(sparks.isNotEmpty() && glowing.containsAll(sparks), "$glowing")
        assertFalse(mountain in glowing, "a land with only its mana ability")
        assertTrue(kit.bobToolkit.playable(kit.bob.play()).none { id -> kit.bob.play().board.cards.find { it.id == id }?.owner == f.a },
            "Bob's table never glows Alice's cards")
        kit.routes.enterReview(kit.alice.timeline.events(kit.alice, emptyMap()).first().id)
        assertEquals(emptySet(), toolkit.playable(kit.alice.play()), "nothing glows on the timeline")
    }

    // CMB-001, CMB-053, CMB-028: the combat area appears when an attacker is staged for Automatum's declaration and Automatum closes
    // it when combat is over; nobody opens or closes it by hand
    @Test fun theCombatAreaOpensForStagingAndAutomatumClosesIt() {
        val cub = kit.toReadyCub()
        kit.toAttacks()
        assertNull(kit.alice.play().board.combat)
        kit.tap(kit.item(cub))
        kit.settle()
        assertNotNull(kit.alice.play().board.combat, "staging opened the area")
        assertTrue(toolkit.automatumStep(TableActionIntent.Next(kit.scope)), "Attack (1)")
        kit.playOn("combat over") {
            if (kit.alice.device.status == GameDevice.Status.YourMove && kit.state().priority.holder == kit.me &&
                kit.state().turn.step != TurnStep.PostcombatMain) toolkit.automatumStep(TableActionIntent.Next(kit.scope))
            kit.state().turn.step == TurnStep.PostcombatMain
        }
        assertNull(kit.alice.play().board.combat, "Automatum closed it")
    }

    // CMB-032 (owner, 2026-11-06): a tap on a combat copy selects it; a tap on the selected copy deselects it (no Combat
    // menu); a tap on the empty table clears the selection; the selection lasts only for the combat step it was made in
    @Test fun aCombatCopyIsSelectedByATap() {
        val cub = kit.toReadyCub()
        kit.toAttacks()
        kit.tap(kit.item(cub))
        kit.settle()
        assertTrue(toolkit.automatumStep(TableActionIntent.Next(kit.scope)), "Attack (1)")
        kit.playOn("Bob declaring blockers", bobActs = false) { kit.state().turn.step == TurnStep.DeclareBlockers }
        fun copy() = kit.scene().items.first { it.viewport == "combat" && it.sourceId == cub }
        kit.tap(copy())
        assertEquals(cub, toolkit.combat.selected, "selected")
        assertNull(toolkit.capture)
        kit.emptyTap()
        assertNull(toolkit.combat.selected, "a tap on the empty table clears it")
        kit.tap(copy())
        kit.tap(copy())
        assertNull(toolkit.capture, "no Combat menu")
        assertNull(toolkit.combat.selected, "the selected copy's tap deselects it")
        kit.tap(copy())
        assertEquals(cub, toolkit.combat.selected)
        kit.playOn("the next step") {
            if (kit.alice.device.status == GameDevice.Status.YourMove && kit.state().priority.holder == kit.me &&
                kit.state().turn.step == TurnStep.DeclareBlockers) toolkit.automatumStep(TableActionIntent.Next(kit.scope))
            kit.state().turn.step != TurnStep.DeclareBlockers
        }
        assertNull(toolkit.combat.selected, "it lasts only for its combat step")
        assertTrue(Engine.options(kit.state(), kit.me, org.asyncttwiz.protocol.game.EnginePreferences.of(kit.state())).none { it is Input.DeclareAttackers })
    }

    /** Alice declaring attackers with a ready Cub and one cast this turn, which can't attack (CR 302.6). Returns the latter. */
    private fun declaringWithACubJustCast(): String {
        kit.toReadyCub()
        kit.playLand()
        val fresh = kit.castCub()
        kit.toAttacks()
        toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        return fresh
    }

    // TBL-118, TBL-212, CMB-028 (independent review, 2026-12-24: a refused tap said why in a bar over the hand, a refused drag of the same creature
    // shook it): while attackers are declared a creature that can't attack shakes on a tap, saying why, exactly as when it is dragged to a lane
    @Test fun aRefusedTapInCombatShakesAsTheDragDoes() {
        val fresh = declaringWithACubJustCast()
        kit.tap(kit.item(fresh))
        val tapped = assertNotNull(toolkit.shaking, "the tap shakes it")
        assertNull(toolkit.error, "no bar")
        assertEquals("Ember Cub came under your control this turn.", tapped.reason)
        assertTrue(kit.alice.device.model.table.attackDraft.orEmpty().isEmpty(), "not staged")
        val lane = kit.scene().combatDrops.first { it.destination.role == org.asyncttwiz.protocol.CombatRole.ATTACKER }
        val (gestures, _) = kit.gestures()
        kit.drag(gestures, kit.item(fresh).bounds.center, lane.landing)
        val dragged = assertNotNull(toolkit.shaking)
        assertEquals(tapped.serial + 1, dragged.serial, "the drag shakes it once more")
        assertEquals(tapped.id to tapped.reason, dragged.id to dragged.reason)
        assertNull(toolkit.error, "no bar")
    }

    // TBL-212 (independent review, 2026-12-24): the engine's reason worked out after the refusal (off the main thread in the app) takes the place of
    // the words said meanwhile, for a tap and for a drag: the card doesn't shake again
    @Test fun aReasonThatComesLaterTakesTheWordsPlace() {
        val fresh = declaringWithACubJustCast()
        val waiting = ArrayDeque<() -> Unit>()
        val held = object : AutomatumWork {
            override fun <T> run(work: () -> T, done: (T) -> Unit) { waiting.addLast { done(work()) } }
        }
        val table = TableToolkitController(f.a, { kit.alice.play() }, { kit.routes.canAct() }, { action, _ -> kit.routes.local(listOf(action)) },
            automatumWork = held, playBatch = { actions, id -> kit.routes.local(actions, id) }, engine = kit.routes)
        table.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        val (gestures, _) = kit.gestures(by = table)
        val lane = kit.scene().combatDrops.first { it.destination.role == org.asyncttwiz.protocol.CombatRole.ATTACKER }
        for (refused in listOf({ kit.tap(kit.item(fresh), by = table) }, { kit.drag(gestures, kit.item(fresh).bounds.center, lane.landing) })) {
            waiting.clear()
            refused()
            val shake = assertNotNull(table.shaking, "it shakes at once")
            assertEquals("Ember Cub can't attack Bob now.", shake.reason)
            while (waiting.isNotEmpty()) waiting.removeFirst()()
            assertEquals(shake.copy(reason = "Ember Cub came under your control this turn."), table.shaking, "the reason, no new shake")
            assertNull(table.error, "no bar")
        }
    }

    /** Alice in her declare attackers step with a ready Skyguard (flying), Bob with an Ash Pup and a Thornwall (reach). Returns the Skyguard and the Pup. */
    private fun flyerAgainstPupAndReach(): Pair<EngineTableKit, Pair<String, String>> {
        val his = listOf(EngineGameFixture.Choices.PUP, EngineGameFixture.Choices.THORNWALL)
        val kit = EngineTableKit(EngineCombatScenario(EngineGameFixture(aliceCards = listOf(EngineGameFixture.Choices.SKYGUARD), bobCards = his)))
        kit.bobMain = { s ->
            val next = his.firstOrNull { kit.field(it, kit.other).isEmpty() }
                ?.let { kit.scenario.cards(s, kit.other, s.player(kit.other).hand, it).firstOrNull() }
            next?.let { kit.bob.send(kit.scenario.cast(s, kit.other, Input.Cast(kit.other, it))) }
            next != null
        }
        kit.opening()
        val bird = kit.atw(kit.hand(EngineGameFixture.Choices.SKYGUARD).first())
        assertTrue(kit.toolkit.cast.start(bird), "the Skyguard is cast: ${kit.toolkit.error}")
        kit.playOn("the Skyguard on the battlefield") { kit.aliceMain() && kit.field(EngineGameFixture.Choices.SKYGUARD).isNotEmpty() }
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.End(kit.scope)), "End turn")
        kit.playOn("Alice's next Main 1 with a ready Skyguard", rounds = 40) {
            kit.aliceMain() && kit.field(EngineGameFixture.Choices.SKYGUARD).any { Engine.view(kit.state())[it]?.summoningSick == false }
        }
        assertTrue(his.all { kit.field(it, kit.other).isNotEmpty() }, "Bob's creatures: ${his.map { kit.field(it, kit.other).size }}")
        kit.toAttacks()
        kit.toolkit.combat.show(kit.alice.play(), AutomatumBoards.combat(kit.alice.play()))
        return kit to (bird to kit.atw(kit.field(EngineGameFixture.Choices.PUP, kit.other).first()))
    }

    // TBL-212, CMB-040 (independent review, 2026-12-24: "That can't block there." whatever the reason; owner: "the attacker has flying"): one of Bob's
    // creatures placed to assume a block it can't make shakes with the engine's reason, dragged and tapped alike
    @Test fun aBlockToAssumeIsRefusedInItsOwnWords() {
        val (kit, cards) = flyerAgainstPupAndReach()
        val (bird, pup) = cards
        kit.scenario.online[kit.f.b] = false
        kit.alice.tick(kit.scenario.sim.now + 120_000)
        assertTrue(kit.toolkit.stage(kit.alice.play(), listOf(bird), null), "the Skyguard staged: ${kit.toolkit.error}")
        kit.settle()
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.Next(kit.scope)), "Attack (1)")
        kit.settle()
        kit.alice.tick(kit.scenario.sim.now + 121_000)
        val placed = assertNotNull(kit.routes.assuming(), "she places his blocks to assume")
        kit.toolkit.combat.show(placed.board(kit.alice.play()), AutomatumBoards.combat(placed.board(kit.alice.play())))
        val slot = kit.scene().combatDrops.first { it.destination.role == org.asyncttwiz.protocol.CombatRole.BLOCKER }
        val (gestures, _) = kit.gestures()
        kit.drag(gestures, kit.item(pup).bounds.center, slot.landing)
        val dragged = assertNotNull(kit.toolkit.shaking, "the drag is refused")
        assertEquals(pup to "Ember Skyguard has flying.", dragged.id to dragged.reason)
        kit.tap(kit.item(pup))
        val tapped = assertNotNull(kit.toolkit.shaking)
        assertEquals(dragged.serial + 1, tapped.serial, "a tap is refused too")
        assertEquals(dragged.id to dragged.reason, tapped.id to tapped.reason)
        assertNull(kit.toolkit.error, "no bar")
        assertTrue(placed.blocks.isEmpty(), "no block placed")
    }

    // TBL-118, TBL-212, CMB-034 (owner, 2026-12-24: the engine's reason; the tap said "Ash Pup can't block now." in a bar): on Bob's own table his creature
    // that can't block the one attacker shakes on a tap, saying why
    @Test fun aCreatureThatCantBlockSaysWhyOnATap() {
        val (kit, cards) = flyerAgainstPupAndReach()
        val (bird, pup) = cards
        assertTrue(kit.toolkit.stage(kit.alice.play(), listOf(bird), null), "the Skyguard staged: ${kit.toolkit.error}")
        kit.settle(bobActs = false)
        assertTrue(kit.toolkit.automatumStep(TableActionIntent.Next(kit.scope)), "Attack (1)")
        // His own phone's game, which gets Alice's attack after hers has it
        kit.playOn("Bob declaring blockers", bobActs = false) {
            val his = kit.bob.device.model.engine
            Engine.options(his, kit.other, org.asyncttwiz.protocol.game.EnginePreferences.of(his)).any { it is Input.DeclareBlockers }
        }
        kit.bobToolkit.combat.show(kit.bob.play(), AutomatumBoards.combat(kit.bob.play()))
        kit.tap(kit.item(pup, viewer = kit.f.b), kit.bobToolkit, kit.f.b)
        val shake = assertNotNull(kit.bobToolkit.shaking, "the tap shakes it")
        assertEquals(pup to "Ember Skyguard has flying.", shake.id to shake.reason)
        assertNull(kit.bobToolkit.error, "no bar")
        assertNull(kit.bobToolkit.combat.selected, "not picked")
    }

    // CMB-003, CMB-032, CMB-028 (owner, 2026-11-06): while attackers are declared, a staged attacker's copy is selected by
    // its first tap and unstaged by a tap on it selected, with no Combat menu in between
    @Test fun aStagedAttackersCopyIsSelectedThenUnstaged() {
        val cub = kit.toReadyCub()
        kit.toAttacks()
        kit.tap(kit.item(cub))
        kit.settle()
        fun staged() = kit.alice.device.model.table.attackDraft.orEmpty()
        assertEquals(1, staged().size, "staged")
        fun copy() = kit.scene().items.first { it.viewport == "combat" && it.sourceId == cub }
        kit.tap(copy())
        kit.settle()
        assertEquals(cub, toolkit.combat.selected, "the first tap selects it")
        assertEquals(1, staged().size, "still staged")
        assertNull(toolkit.capture, "no Combat menu")
        kit.tap(copy())
        kit.settle()
        assertEquals(emptyList(), staged(), "the second tap unstages it")
        assertNull(toolkit.combat.selected)
        assertNull(toolkit.capture, "no Combat menu")
    }
}
