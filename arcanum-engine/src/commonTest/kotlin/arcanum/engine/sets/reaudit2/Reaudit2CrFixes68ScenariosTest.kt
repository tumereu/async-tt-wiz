package arcanum.engine.sets.reaudit2

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 68, played: protection from each of an exiled creature's colors and from a player (CR 702.16i, k), ward judged
 * as the targets are chosen (702.21a, 601.2c), rampage after a removal from combat (702.23a, 506.4), evidence collected for each age counter (702.24a, 118.3),
 * kicker and a creature that becomes a copy (702.33e, 607.5), echo of a creature that is gone (702.30a, 603.4), a face-down permanent turned face up (603.2,
 * 708.8, 708.11) and storm given to the next spell (702.40a, 611.2f). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes68ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val age = CounterKind.Named("age")
    private val bear = Cards.invent("Brook Bear C68", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Tilled Ox C68", "{1}{W}", "Creature — Ox", "", "1/4")
    private val hawk = Cards.invent("Cleft Hawk C68", "{1}{W}", "Creature — Bird", "", "1/2")
    private val stone = Cards.invent("Hewn Stone C68", "{1}", "Artifact", "")
    private val altar = Cards.invent("Bone Altar C68", "{1}", "Artifact", "Sacrifice a creature: You gain 1 life.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.upkeepOf(player: ScenarioPlayer) {
        turn(number = 2, active = player)
        beginStep(TurnStep.Upkeep, player)
    }
    private fun Scenario.counters(name: String): Int = state.objOrThrow(card(name)).counters(p1p1)
    private fun Scenario.faceUp(name: String) {
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(name) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // ---- 1. "That creature's colors" are those of the permanent that was exiled

    private val absorption = Cards.invent("Hue Banishment C68", "{1}{W}", "Sorcery",
        "Exile target creature an opponent controls. Creatures you control gain protection from each of that creature's colors until end of turn.")
    private val lizard = Cards.invent("Kiln Lizard C68", "{3}{R}", "Creature — Lizard", "Morph {2}{R}", "5/5")

    private fun Scenario.protections(name: String) = view()[card(name)]!!.characteristics!!.abilities.mapNotNull { (it.ability as? Keyword.Protection)?.from }

    private fun protectedAfterExiling(faceDown: Boolean) = mutableListOf<ObjectFilter>().also { found -> scenario(players = 3) {
        alice.battlefield(bear)
        carol.battlefield(lizard, faceDown = faceDown)
        alice.hand(absorption)
        alice.castsWithoutCosts(absorption, target = lizard)
        playOut()
        expect { carol.exile has lizard }
        found += protections(bear)
    } }

    // CR 702.16i, 608.2h, 708.2a: a face-down creature had no color, whatever the card in exile has
    @Test
    fun protectionFromTheColorsTheExiledPermanentHad() {
        assertEquals(listOf<ObjectFilter>(ObjectFilter.OfColor(Color.Red)), protectedAfterExiling(faceDown = false))
        assertEquals(emptyList(), protectedAfterExiling(faceDown = true))
    }

    // ---- 2. Protection from a player: from the abilities that player controls

    private val shelter = Cards.invent("Shelter of Oaths C68", "{2}{W}", "Enchantment", "You have protection from each of your opponents.")
    private val grindstone = Cards.invent("Communal Grindstone C68", "{2}", "Artifact", "{0}: Target player mills three cards. Any player may activate this ability.")

    // CR 702.16k, 113.8, 602.2a: Bob's activation of Alice's artifact is his ability; her own isn't an opponent's
    @Test
    fun anOpponentsAbilityOfYourOwnPermanentCantTargetYou() = scenario(players = 3) {
        libraries()
        alice.battlefield(shelter, grindstone)
        alice.passes()
        bob.activates(grindstone)
        val options = decision<Decision.Targets>().options
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        playOut()
        assertEquals(9, state.cardsIn(Zone.Library, carol.id).size)
        alice.activates(grindstone, target = "alice")
        playOut()
        assertEquals(9, state.cardsIn(Zone.Library, alice.id).size)
    }

    private val pact = Cards.invent("Seized Shelter C68", "{W}", "Instant", "Gain control of target artifact. You gain protection from each of your opponents until your next turn.")

    // CR 702.16k, 608.2b: judged again as it resolves, when Alice controls the artifact but not Bob's ability
    @Test
    fun theAbilityStaysItsControllersAfterItsSourceChangesHands() = scenario(players = 3) {
        libraries()
        bob.battlefield(grindstone)
        alice.hand(pact)
        alice.passes()
        bob.activates(grindstone, target = "alice")
        bob.passes()
        carol.passes()
        alice.castsWithoutCosts(pact, target = grindstone)
        playOut()
        expect { grindstone.controller shouldBe alice.id }
        assertEquals(12, state.cardsIn(Zone.Library, alice.id).size)
    }

    // ---- 3. Ward as the targets were chosen (already right: BNG sweep)

    private val sentinel = Cards.invent("Tollgate Sentinel C68", "{2}{W}", "Creature — Golem", "As long as an opponent controls an artifact, this creature has ward {2}.", "3/3")
    private val reckoning = Cards.invent("Last Reckoning C68", "{1}{B}", "Instant", "As an additional cost to cast this spell, sacrifice an artifact.\nDestroy target creature.")

    // CR 601.2c, 702.21a: it had ward as it became the target, before the artifact was sacrificed for the cost
    @Test
    fun wardItHadAsItWasTargeted() = scenario(players = 3) {
        libraries()
        alice.battlefield(stone, "Swamp", "Swamp")
        bob.battlefield(sentinel)
        alice.hand(reckoning)
        alice.casts(reckoning, target = sentinel, choosing = listOf(stone))
        playOut()
        expect {
            bob.battlefield has sentinel
            alice.graveyard has reckoning
        }
    }

    // ---- 4. Rampage of a creature removed from combat (already right: CR fixes 43)

    private val brute = Cards.invent("Stampeding Brute C68", "{3}{R}", "Creature — Beast", "Rampage 3", "3/3")
    private val spire = Cards.invent("Mistveil Spire C68", null, "Land", "{T}: Untap target attacking creature an opponent controls and remove it from combat.")

    // CR 702.23b, 506.4: no creature blocks it any more as the bonus is worked out
    @Test
    fun rampageCountsNoBlockersOnceRemovedFromCombat() = scenario(players = 3) {
        libraries()
        alice.battlefield(brute)
        bob.battlefield(bear, ox, hawk, spire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to brute, ox to brute, hawk to brute)
        alice.passes()
        bob.activates(spire, target = brute)
        playOut()
        assertEquals(3, view()[card(brute)]!!.power)
    }

    // ---- 5. Evidence for each age counter

    private val warden = Cards.invent("Archive Warden C68", "{2}{U}", "Creature — Spirit", "Cumulative upkeep—Collect evidence 3.", "4/4")
    private val three = Cards.invent("Third Ledger C68", "{3}", "Artifact", "")
    private val two = Cards.invent("Second Ledger C68", "{2}", "Artifact", "")

    private fun Scenario.owesTwice(vararg graveyard: String) {
        libraries()
        alice.battlefield(warden, counters = listOf(age to 1))
        alice.graveyard(*graveyard)
        upkeepOf(alice)
    }

    // CR 702.24a, 118.3, 701.59b: 4 is enough for one of the two, so none is paid; nor are 2, 2 and 2 enough, which make 3 only once
    @Test
    fun evidenceForOneAgeCounterOfTwoPaysNothing() {
        scenario(players = 3) {
            owesTwice(two, two)
            playOut(two, two)
            expect { alice.graveyard has warden }
            assertEquals(3, state.cardsIn(Zone.Graveyard, alice.id).size)
        }
        scenario(players = 3) {
            owesTwice(two, two, two)
            playOut(two, two, two)
            expect { alice.graveyard has warden }
            assertEquals(4, state.cardsIn(Zone.Graveyard, alice.id).size)
        }
    }

    // CR 702.24a: with 3 and 3 both can't go for the first counter
    @Test
    fun evidenceLeavesEnoughForTheNextAgeCounter() = scenario(players = 3) {
        owesTwice(three, three)
        allPass()
        answer(Answer.YesNo(true))
        val offered = decision<Decision.ChooseObjects>().options
        assertEquals(2, offered.size)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(offered)) }
        answer(Answer.Objects(offered.take(1)))
        playOut(three)
        expect { alice.battlefield has warden }
        assertEquals(2, state.cardsIn(Zone.Exile, alice.id).size)
    }

    // CR 702.24a: 3 and 2 and 1 pay twice: the 3, then the others
    @Test
    fun evidenceFromSeveralCards() = scenario(players = 3) {
        owesTwice(three, two, stone)
        allPass()
        answer(Answer.YesNo(true))
        val offered = decision<Decision.ChooseObjects>().options
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(listOf(card(three), card(stone)))) }
        assertEquals(3, offered.size)
        answer(Answer.Objects(listOf(card(two), card(stone))))
        playOut(three)
        expect { alice.battlefield has warden }
        assertEquals(3, state.cardsIn(Zone.Exile, alice.id).size)
    }

    // ---- 6. Kicker and becoming a copy (already right: CR fixes 50)

    private val adept = Cards.invent("Lorekeeper Adept C68", "{1}{U}", "Creature — Human Wizard", "Kicker {1}\nWhen this creature enters, if it was kicked, draw a card.", "1/1")
    private val sweepling = Cards.invent("Cinder Sweepling C68", "{3}{R}", "Creature — Elemental",
        "Kicker {R}\nAt the beginning of the end step, if this creature wasn't kicked, sacrifice it.", "5/3")
    private val shape = Cards.invent("Borrowed Shape C68", "{1}{U}", "Instant", "Target creature you control becomes a copy of another target creature until end of turn.")

    // CR 607.5, 702.33e: the Adept's {1} isn't the copied kicker's cost
    @Test
    fun aKickedCreatureBecomingACopyWasntKickedForTheCopiedAbility() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island", "Island")
        bob.battlefield(sweepling)
        alice.hand(adept, shape)
        alice.casts(adept, kicked = 1)
        playOut()
        assertEquals(2, alice.hand.size)
        alice.castsWithoutCosts(shape, targets = listOf(adept, sweepling))
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has adept }
    }

    // ---- 7. Echo of a creature that is gone or has changed hands

    private val showman = Cards.invent("Pit Showman C68", "{B}{R}", "Creature — Devil", "Haste\nEcho—Discard a card.", "3/3")
    private val seize = Cards.invent("Sudden Seizure C68", "{R}", "Instant", "Gain control of target creature.")

    /** Alice cast the Showman in turn 1; its echo ability is on the Stack in her next upkeep. */
    private fun Scenario.showmansEcho() {
        libraries()
        alice.battlefield(altar)
        alice.hand(showman, bear)
        bob.hand(seize)
        alice.castsWithoutCosts(showman)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(1, state.stack.size)
    }

    // CR 702.30a, 603.4, 118.12a: that it came under her control stays true, so she may still discard
    @Test
    fun echoOfASacrificedCreatureMayStillBePaid() = scenario(players = 3) {
        showmansEcho()
        alice.activates(altar, choosing = listOf(showman))
        playOut(bear)
        expect {
            alice.graveyard has showman
            alice.graveyard has bear
        }
    }

    // CR 702.30a, 701.21a: and when another player controls it; unpaid, she can't sacrifice what she doesn't control
    @Test
    fun echoOfACreatureAnotherPlayerTook() {
        for (pays in listOf(true, false)) scenario(players = 3) {
            showmansEcho()
            alice.passes()
            bob.castsWithoutCosts(seize, target = showman)
            allPass()
            expect { showman.controller shouldBe bob.id }
            allPass()
            assertTrue(pending is Decision.May, "$pending")
            playOut(bear, may = pays)
            expect { bob.battlefield has showman }
            assertEquals(pays, runCatching { state.obj(card(bear))!!.zone }.getOrNull() == Zone.Graveyard)
        }
    }

    // ---- 8, 9. Turned face up

    private val lookout = Cards.invent("Hedge Lookout C68", "{1}{G}{W}", "Creature — Elf Archer",
        "Whenever a face-down permanent you control is turned face up, put a +1/+1 counter on it and a +1/+1 counter on this creature.", "1/3")
    private val brawler = Cards.invent("Scaled Brawler C68", "{3}{G}", "Creature — Beast", "Megamorph {0}", "3/3")
    private val elder = Cards.invent("Drumming Elder C68", "{3}{G}", "Creature — Elf Shaman", "Whenever a creature you control with power 4 or greater is turned face up, you gain 3 life.", "2/2")
    private val mimic = Cards.invent("Veiled Mimic C68", "{3}{U}{U}", "Creature — Shapeshifter",
        "As this creature is turned face up, you may have it become a copy of another creature you control until end of turn.\nMorph {0}", "0/0")
    private val drake = Cards.invent("Gust Drake C68", "{3}{U}", "Creature — Drake", "When this creature is turned face up, you gain 5 life.", "2/2")

    // CR 603.2, 708.8: "face-down" is what it was as it was turned; Bob's isn't one Alice controls
    @Test
    fun aFaceDownPermanentTurnedFaceUp() = scenario(players = 3) {
        libraries()
        alice.battlefield(lookout)
        bob.battlefield(lookout)
        alice.battlefield(lizard, faceDown = true)
        alice.battlefield("Mountain", "Mountain", "Mountain")
        faceUp(lizard)
        playOut()
        assertEquals(1, counters(lizard))
        assertEquals(listOf(1, 0), listOf(alice, bob).map { p -> state.objOrThrow(card(lookout, owner = p)).counters(p1p1) })
    }

    // CR 702.37b: it is a 4/4 as it is turned face up (already right: CR fixes 66)
    @Test
    fun megamorphsCounterIsThereAsItIsTurned() = scenario(players = 3) {
        alice.battlefield(elder)
        alice.battlefield(brawler, faceDown = true)
        faceUp(brawler)
        playOut()
        assertEquals(1, counters(brawler))
        assertEquals(23, alice.life)
    }

    // CR 708.11: the Mimic is turned face up as the Drake it became (already right: CR fixes 66)
    @Test
    fun turnedFaceUpAsTheCopyItBecame() = scenario(players = 3) {
        alice.battlefield(drake)
        alice.battlefield(mimic, faceDown = true)
        faceUp(mimic)
        playOut(drake)
        assertEquals(25, alice.life)
    }

    // ---- 10. What the next spell has as it becomes cast

    private val squall = Cards.invent("Squall Totem C68", "{2}{U}{R}", "Artifact", "{0}: The next instant or sorcery spell you cast this turn has storm.")
    private val spark = Cards.invent("Spark Jolt C68", "{R}", "Instant", "Spark Jolt C68 deals 2 damage to any target.")
    private val drip = Cards.invent("Slow Drip C68", "{R}", "Instant", "You gain 1 life.")

    // CR 702.40a, 611.2f, 601.2i: storm triggers as it is cast, for the two spells before it; the spell after it has none
    @Test
    fun stormOfTheNextSpell() = scenario(players = 3) {
        alice.battlefield(squall, *Array(4) { "Mountain" })
        alice.hand(drip, drip, spark, spark)
        repeat(2) { alice.casts(drip); playOut() }
        alice.activates(squall)
        playOut()
        alice.casts(spark, target = "bob")
        playOut(may = false)
        assertEquals(20 - 6, bob.life)
        alice.casts(spark, target = "carol")
        playOut(may = false)
        assertEquals(18, carol.life)
        assertFalse(state.effects.values.any { it.affects is arcanum.api.Affected.NextSpells })
    }

    private val rift = Cards.invent("Rift Totem C68", "{2}{U}{R}", "Artifact", "{0}: The next spell you cast this turn has cascade.")

    // CR 702.85a: cascade likewise
    @Test
    fun cascadeOfTheNextSpell() = scenario(players = 3) {
        alice.library("Island", bear, "Island", "Island")
        alice.battlefield(rift, *Array(4) { "Mountain" })
        alice.hand(three)
        alice.activates(rift)
        playOut()
        alice.casts(three)
        playOut()
        expect {
            alice.battlefield has bear
            alice.battlefield has three
        }
    }
}
