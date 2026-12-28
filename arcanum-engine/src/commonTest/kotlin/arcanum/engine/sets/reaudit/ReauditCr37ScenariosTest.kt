package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.ObjectMark
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.dft.setSpeed
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tla.TlaSet
import arcanum.engine.sets.tmt.sneakOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 37 (push 2026-12-22), played: firebending gained with another card's abilities (CR 702.189b), ∞ abilities gained by
 * another permanent (CR 702.186b), web-slinging with a creature tapped during the cast (CR 702.188a, 601.2g), paradigm as spell abilities (CR
 * 702.192a) and a copy of a sneaked spell (CR 702.190b, 707.10). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr37ScenariosTest {
    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    private val bear = Cards.invent("Harbor Bear C37", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Harbor Ox C37", "{1}{W}", "Creature — Ox", "", "2/3")

    // ---- 3. Firebending gained with all of a card's triggered abilities (CR 702.189b)

    private val cadet = Cards.invent("Cinder Cadet C37", "{1}{R}", "Creature — Human Soldier", "Firebending 2 (Whenever this creature attacks, add {R}{R}. This mana lasts until end of combat.)", "2/2")
    private val sage = Cards.invent("Cinder Sage C37", "{2}{R}", "Creature — Human Monk", "Whenever you waterbend, earthbend, firebend, or airbend, draw a card.", "2/2")

    // CR 702.189b: a firebending ability Alice controls resolved, whichever object it came from
    @Test
    fun aGainedFirebendingAbilityIsFirebending() = scenario(players = 3) {
        libraries()
        alice.battlefield(sage)
        alice.hand(TlaSet.vyrrTheMaskTaker)
        bob.battlefield(cadet)
        alice.castsWithoutCosts(TlaSet.vyrrTheMaskTaker)
        playOut(cadet)
        assertEquals(Zone.Exile, state.objOrThrow(card(cadet)).zone)
        alice.activates(TlaSet.vyrrTheMaskTaker)
        playOut(cadet)
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        val before = state.cardsIn(Zone.Hand, alice.id).size
        alice.attacks(TlaSet.vyrrTheMaskTaker)
        playOut()
        assertEquals(before + 1, state.cardsIn(Zone.Hand, alice.id).size)
    }

    // ---- 4. ∞ abilities gained by another permanent (CR 702.186b)

    private val gem = Cards.invent("Insight Golem C37", "{2}{U}", "Artifact Creature — Golem", """
        {3}{U}, {T}: Harness Insight Golem C37. (Once harnessed, its ∞ ability is active.)
        ∞ — {2}, {T}: Draw a card.
    """, "4/4")
    private val mimic = Cards.invent("Mimic Regent C37", "{3}{U}", "Creature — Shapeshifter", "This creature has all activated abilities of all creatures your opponents control.", "2/2")

    private fun Scenario.harness(name: String) =
        change(arcanum.engine.change.Change.Status(card(name), arcanum.engine.state.StatusFlag.Marked(ObjectMark.Harnessed), before = false, after = true))

    private fun Scenario.activated(name: String): Int = view()[card(name)]!!.characteristics!!.abilities.count { it.ability is Ability.Activated }

    // CR 702.186b: the harnessed Golem has "{2}, {T}: Draw a card", so the Regent has it too, harnessed or not
    @Test
    fun theInfinityAbilityOfAHarnessedPermanentIsGainedAlone() = scenario(players = 3) {
        libraries()
        bob.battlefield(gem)
        alice.battlefield(mimic)
        lands(alice, "Island", 2)
        harness(gem)
        assertEquals(2, activated(mimic))
        alice.activates(mimic, ability = 1)
        playOut()
        expect {
            alice.hand.size shouldBe 1
            mimic.tapped shouldBe true
        }
    }

    // CR 702.186b: a permanent that isn't harnessed doesn't have its ∞ ability, so there is nothing to gain, even for a harnessed one
    @Test
    fun anUnharnessedPermanentsInfinityAbilityIsntGained() = scenario {
        libraries()
        bob.battlefield(gem)
        alice.battlefield(mimic)
        assertEquals(1, activated(mimic))
        harness(mimic)
        assertEquals(1, activated(mimic))
    }

    private val racer = Cards.invent("Harbor Racer C37", "{1}{U}", "Creature — Goblin Pilot", "Max speed — {2}, {T}: Draw a card.", "2/1")

    // CR 702.178a: "as long as your speed is 4, this object has …": the Racer's controller's speed counts, not the Regent's
    @Test
    fun aMaxSpeedAbilityIsGainedWhileItsOwnControllerHasMaxSpeed() = scenario(players = 3) {
        libraries()
        bob.battlefield(racer)
        alice.battlefield(mimic)
        lands(alice, "Island", 2)
        setSpeed(alice, 4)
        assertEquals(0, activated(mimic))
        setSpeed(alice, 1)
        setSpeed(bob, 4)
        assertEquals(1, activated(mimic))
        alice.activates(mimic)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 5. Web-slinging returning a creature tapped for the same cast (CR 702.188a, 601.2g, h)

    private val choir = Cards.invent("Webchoir C37", "{2}{W}", "Enchantment", "Creature spells you cast have convoke.")
    private val slinger = Cards.invent("Alley Slinger C37", "{4}{G}", "Creature — Spider Hero", "Web-slinging {2}{G} (You may cast this spell for {2}{G} if you also return a tapped creature you control to its owner's hand.)", "4/4")
    private val elf = Cards.invent("Alley Elf C37", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")

    // CR 601.2g, h, 702.51a: both creatures are tapped for convoke, then one of them is returned
    @Test
    fun aCreatureTappedForConvokeIsReturnedForWebSlinging() = scenario {
        alice.battlefield(choir, bear, ox, "Forest")
        alice.hand(slinger)
        alice.casts(slinger, way = ownAlternative(slinger), choosing = listOf(bear), paying = listOf("Forest", bear, ox))
        playOut()
        expect {
            alice.battlefield has slinger
            alice.hand has bear
            ox.tapped shouldBe true
        }
    }

    // CR 601.2g: a creature's own mana ability taps it during the cast; the payment suggested does that
    @Test
    fun aCreatureTappedForManaIsReturnedForWebSlinging() = scenario {
        alice.battlefield(elf, bear)
        lands(alice, "Forest", 3)
        alice.hand(slinger)
        perform(Input.Cast(alice.id, card(slinger), ownAlternative(slinger)))
        val pay = decision<Decision.ManaPayment>()
        assertTrue(pay.suggestion.any { it is ManaUse.Ability && it.source == card(elf) }, "${pay.suggestion}")
        answer(Answer.ManaPayment(pay.suggestion))
        playOut()
        expect {
            alice.battlefield has slinger
            alice.hand has elf
            alice.battlefield has bear
        }
    }

    // CR 118.3, 601.2h: a payment that leaves the chosen creature untapped doesn't pay the cost
    @Test
    fun aCreatureLeftUntappedIsntReturnedForWebSlinging() = scenario {
        alice.battlefield(elf)
        lands(alice, "Forest", 3)
        alice.hand(slinger)
        assertFailsWith<IllegalArgumentException> { alice.casts(slinger, way = ownAlternative(slinger), choosing = listOf(elf), paying = List(3) { "Forest" }) }
    }

    // ---- 6, 7. Paradigm (CR 702.192a)

    private val paradigm = "Paradigm (Then exile this spell. After you first resolve a spell with this name, you may cast a copy of it from exile without " +
        "paying its mana cost at the beginning of each of your first main phases.)"
    private val thesis = Cards.invent("Harbor Thesis C37", "{3}{B}{B}", "Sorcery — Lesson", "You gain 2 life.\n$paradigm")
    private val seminar = Cards.invent("Echoing Seminar C37", "{1}{U}", "Instant", "Copy target instant or sorcery spell you control. You may choose new targets for the copy.")
    private val peace = Cards.invent("Harbor Repose C37", "{1}{W}", "Enchantment", "If a card or token would be put into a graveyard from anywhere, exile it instead.")
    private val recalled = Cards.invent("Recalled Thesis C37", "{3}{B}{B}", "Sorcery — Lesson", "You gain 2 life.\n$paradigm\n" +
        "Flashback {2}{B} (You may cast this card from your graveyard for its flashback cost. Then exile it.)")

    /** Alice's next turn's first main phase, the copy cast. */
    private fun Scenario.nextLesson(turn: Int) {
        advanceTo(TurnStep.PrecombatMain, turn = turn)
        playOut()
    }

    // CR 702.192a, 707.10: the copy resolves first and is the first with its name, so it makes the delayed trigger, and the original doesn't
    @Test
    fun aCopyResolvingFirstMakesTheDelayedTrigger() = scenario(players = 3) {
        libraries()
        alice.hand(thesis, seminar)
        alice.castsWithoutCosts(thesis)
        alice.castsWithoutCosts(seminar, target = thesis)
        playOut()
        assertEquals(24, alice.life)
        assertEquals(1, state.delayedTriggers.size)
        expect { alice.exile has thesis }
        nextLesson(turn = 4)
        assertEquals(26, alice.life)
        nextLesson(turn = 7)
        assertEquals(28, alice.life)
        assertEquals(1, state.delayedTriggers.size)
        expect { alice.exile.names.count { it == thesis } shouldBe 1 }
    }

    // CR 702.192a, 614.1a: exiled by its own instruction, never on its way to the graveyard: nothing to order with another replacement
    @Test
    fun paradigmDoesntCompeteWithAReplacementOfTheGraveyard() = scenario {
        libraries()
        alice.battlefield(peace)
        alice.hand(thesis)
        alice.castsWithoutCosts(thesis)
        allPass()
        assertEquals(null, pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(1, state.delayedTriggers.size)
        expect { alice.exile has thesis }
    }

    // CR 702.192a, 702.34a: cast with its flashback, its paradigm is carried out all the same
    @Test
    fun paradigmOfASpellCastWithFlashback() = scenario {
        libraries()
        lands(alice, "Swamp", 3)
        alice.graveyard(recalled)
        alice.casts(recalled)
        playOut()
        assertEquals(1, state.delayedTriggers.size)
        expect { alice.exile has recalled }
    }

    // CR 702.192a, 608.2h: "a copy of this object in exile": the spell, wherever its card has gone since
    @Test
    fun theCopyIsMadeThoughTheCardHasLeftExile() = scenario {
        libraries()
        alice.hand(thesis)
        alice.castsWithoutCosts(thesis)
        playOut()
        assertEquals(22, alice.life)
        move(thesis, Zone.Hand)
        nextLesson(turn = 3)
        assertEquals(24, alice.life)
        expect {
            alice.hand has thesis
            alice.exile lacks thesis
        }
        nextLesson(turn = 5)
        assertEquals(26, alice.life)
    }

    private val nay = Cards.invent("Harbor Nay C37", "{U}", "Instant", "Counter target spell.")

    // CR 702.192a: a countered spell didn't resolve: no trigger
    @Test
    fun aCounteredParadigmSpellDoesNothing() = scenario {
        libraries()
        alice.hand(thesis, nay)
        alice.castsWithoutCosts(thesis)
        alice.castsWithoutCosts(nay, target = thesis)
        playOut()
        assertEquals(0, state.delayedTriggers.size)
        expect { alice.graveyard has thesis }
    }

    // ---- 9. A copy of a sneaked permanent spell (CR 702.190b, 707.10)

    private val ninja = Cards.invent("Backstreet Ninja C37", "{3}{B}", "Creature — Human Ninja",
        "Sneak {1}{B} (You may cast this spell for {1}{B} if you also return an unblocked attacker you control to hand during the declare blockers step. It enters tapped and attacking.)", "3/3")
    private val twin = Cards.invent("Backstreet Twin C37", "{1}{U}", "Instant", "Copy target creature spell you control.")

    // CR 707.10, 608.3f, 702.190b: the token's sneak cost was paid, with the Bear, which attacked Carol
    @Test
    fun aCopyOfASneakedCreatureEntersTappedAndAttacking() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        lands(alice, "Swamp", 2)
        alice.hand(ninja, twin)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        allPass()
        if (state.priority.holder == null) carol.blocks()
        alice.casts(ninja, way = sneakOf(ninja), choosing = listOf(bear))
        alice.castsWithoutCosts(twin, target = ninja)
        playOut()
        val ninjas = state.battlefield.filter { state.objOrThrow(it).let(::nameOfObject) == ninja }
        assertEquals(2, ninjas.size)
        assertTrue(ninjas.all { state.objOrThrow(it).tapped })
        assertEquals(ninjas.toSet(), state.combat!!.attackers.map { it.id }.toSet())
        allPass()
        assertEquals(14, carol.life)
        assertEquals(20, bob.life)
    }

    private fun nameOfObject(o: arcanum.engine.state.GameObject): String = o.definition.faces.first().name
}
