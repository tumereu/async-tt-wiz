package arcanum.engine.sets.frf

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** FRF chunk 04a: abilities that hold only while something is so, a storage land for Dragons, the next spell returned to hand, a creature that passes
 * on the damage it is dealt, and creatures an opponent may keep. */
class FrfChunk04aConditionsAndDamageScenariosTest {
    private val enforcers = Cards.invent("Emberpath Enforcers", "{3}{R}", "Creature — Human Monk",
        "This creature has first strike and trample as long as an instant card and a sorcery card are in your graveyard.", "5/2")
    private val yeti = Cards.invent("Ravening Frost Yeti", "{4}{R}", "Creature — Yeti",
        "As long as you control a green or blue permanent, you may cast this spell as though it had flash. (You may cast it any time you could cast an instant.)", "4/4")
    private val wyrm = Cards.invent("Shieldscale Wyrm", "{4}{W}{W}", "Creature — Dragon",
        "Flying\nAs long as this creature is attacking, defending player can't cast spells.", "4/4")
    private val reliquary = Cards.invent("Reliquary of the Wyrm Spirit", null, "Land",
        "{T}: Add {C}.\n{1}, {T}: Put a storage counter on this land.\n" +
            "{T}, Remove X storage counters from this land: Add X mana in any combination of colors. Spend this mana only to cast Dragon spells or activate abilities of Dragons.")
    private val abbess = Cards.invent("Flamesoul Abbess", "{1}{W}", "Creature — Human Monk",
        "Lifelink\nInstant and sorcery spells you control have lifelink.\n" +
            "{2}{U/R}{U/R}: The next time you cast an instant or sorcery spell from your hand this turn, put that card into your hand instead of into your graveyard as it resolves.",
        "2/2")
    private val painbond = Cards.invent("Painbond", "{2}{R}", "Instant",
        "Choose target creature. Whenever that creature is dealt damage this turn, it deals that much damage to each other creature and each player.")
    private val archfiend = Cards.invent("Archfiend of Dissolution", "{3}{B}{B}", "Creature — Demon",
        "Flying\nAt the beginning of each opponent's end step, that player chooses up to two creatures they control, then sacrifices the rest.", "5/4")

    private val balm = Cards.invent("Frf04a Balm", "{0}", "Instant", "You gain 2 life.")
    private val salve = Cards.invent("Frf04a Salve", "{0}", "Sorcery", "You gain 5 life.")
    private val jolt = Cards.invent("Frf04a Jolt", "{0}", "Instant", "Frf04a Jolt deals 3 damage to any target.")
    private val spark = Cards.invent("Frf04a Spark", "{0}", "Instant", "Frf04a Spark deals 1 damage to any target.")
    private val deny = Cards.invent("Frf04a Deny", "{0}", "Instant", "Counter target spell.")
    private val fell = Cards.invent("Frf04a Fell", "{0}", "Instant", "Destroy target creature.")
    private val echo = Cards.invent("Frf04a Echo", "{0}", "Instant", "You gain 1 life.\nFlashback {0}")
    private val rekindle = Cards.invent("Frf04a Rekindle", "{0}", "Instant", "You gain 1 life.\nRebound")
    private val goat = Cards.invent("Frf04a Goat", "{0}", "Creature — Goat", "", "1/1")
    private val vampire = Cards.invent("Frf04a Vampire", "{0}", "Creature — Vampire", "Lifelink", "2/2")
    private val storage = CounterKind.Named("storage")

    // ---- Emberpath Enforcers

    // CR 611.3a: it isn't enough that an opponent's graveyard has the sorcery card; your own one turns both keywords on as it gets there
    @Test
    fun enforcersNeedBothKindsInYourOwnGraveyard() = scenario {
        alice.battlefield(enforcers)
        alice.graveyard(balm, jolt)
        alice.hand(salve)
        bob.graveyard(Plain.study)
        expect {
            enforcers lacksKeyword Keyword.FirstStrike
            enforcers lacksKeyword Keyword.Trample
        }
        alice.casts(salve)
        resolveAll()
        expect {
            alice.graveyard has salve
            enforcers hasKeyword Keyword.FirstStrike
            enforcers hasKeyword Keyword.Trample
        }
    }

    // ---- Ravening Frost Yeti

    // CR 601.3d: with a blue permanent, on another player's turn
    @Test
    fun yetiFlashesInWithABluePermanent() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", Plain.turtle)
        alice.hand(yeti)
        toPriorityOf(alice)
        alice.casts(yeti)
        playOut()
        expect { alice.battlefield has yeti }
    }

    // CR 601.3d: neither an opponent's green permanent nor a green card in hand will do; as a sorcery it needs none (CR 302.1)
    @Test
    fun yetiWaitsForYourTurnWithoutOne() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", Plain.ogre)
        alice.hand(yeti, Plain.bear)
        alice.library("Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.bear)
        bob.library("Mountain", "Mountain", "Mountain")
        carol.library("Mountain", "Mountain", "Mountain")
        assertTrue(yeti in castable())
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        toPriorityOf(alice)
        assertFails { alice.casts(yeti) }
    }

    private fun Scenario.toPriorityOf(player: ScenarioPlayer) { while (state.priority.holder != player.id) passPriority() }

    // ---- Shieldscale Wyrm

    // CR 508.5a: of the two players attacked, only the one the Wyrm attacks can't cast spells; before attackers were declared he could, and once the
    // Wyrm has left combat he can again (CR 611.3a)
    @Test
    fun wyrmSilencesOnlyThePlayerItAttacks() = scenario(players = 3) {
        alice.battlefield(wyrm, Plain.bear)
        bob.hand(balm, jolt)
        carol.hand(fell)
        toPriorityOf(bob)
        assertTrue(balm in castable(bob))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(wyrm), TargetRef.Player(bob.id)),
            Attack(card(Plain.bear), TargetRef.Player(carol.id)),
        )))
        resolveAll()
        toPriorityOf(bob)
        assertEquals(emptyList(), castable(bob))
        toPriorityOf(carol)
        assertTrue(fell in castable(carol))
        carol.casts(fell, target = wyrm)
        resolveAll()
        expect { alice.graveyard has wyrm }
        toPriorityOf(bob)
        assertTrue(balm in castable(bob))
        bob.casts(balm)
        resolveAll()
        expect { bob.life shouldBe 22 }
    }

    // CR 508.5: attacking a planeswalker, its controller is the defending player; a Wyrm that stays home stops nobody
    @Test
    fun wyrmAttackingAPlaneswalkerSilencesItsController() = scenario(players = 3) {
        alice.battlefield(wyrm)
        carol.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
        bob.hand(jolt)
        carol.hand(balm)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(wyrm), TargetRef.Object(card(Plain.walker, owner = carol))))))
        resolveAll()
        toPriorityOf(bob)
        assertTrue(jolt in castable(bob))
        toPriorityOf(carol)
        assertEquals(emptyList(), castable(carol))
    }

    // ---- Reliquary of the Wyrm Spirit

    // CR 106.6, 107.3a, 605.3b: as many counters as announced, a color for each mana; a Dragon spell takes the mana, another spell doesn't
    @Test
    fun reliquaryPaysForADragon() = scenario {
        alice.battlefield(reliquary, counters = listOf(storage to 5))
        alice.hand(Plain.dragon, Plain.ogre)
        alice.activates(reliquary, ability = 2, x = 4)
        repeat(4) { if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(if (it == 0) Color.Red else Color.Green)) }
        assertEquals(listOf<Color?>(Color.Red, Color.Green, Color.Green, Color.Green), alice.pool.map { it.color })
        expect { reliquary.counters(storage) shouldBe 1 }
        assertTrue(Plain.dragon in castable())
        assertTrue(Plain.ogre !in castable())
        alice.casts(Plain.dragon)
        playOut()
        expect {
            alice.battlefield has Plain.dragon
            alice.pool.size shouldBe 0
        }
    }

    // CR 118.3: X can't be more than the counters there are
    @Test
    fun reliquaryGivesNoMoreThanItsCounters() = scenario {
        alice.battlefield(reliquary, counters = listOf(storage to 2))
        assertFails { alice.activates(reliquary, ability = 2, x = 3) }
    }

    // ---- Flamesoul Abbess

    private fun Scenario.abbessReady(activations: Int = 1) {
        repeat(activations) {
            alice.activates(abbess)
            playOut()
        }
    }

    // CR 608.2n, 614.1a, 611.2f: the spell goes back to hand as it resolves; cast again it goes to the graveyard, as the effect was for one spell.
    // CR 702.15b, 120.3f: both times its damage gains you life
    @Test
    fun abbessReturnsTheNextSpellOnce() = scenario {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(jolt)
        abbessReady()
        alice.casts(jolt, target = "bob")
        playOut()
        expect {
            jolt.zone shouldBe Zone.Hand
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
        alice.casts(jolt, target = "bob")
        playOut()
        expect {
            jolt.zone shouldBe Zone.Graveyard
            bob.life shouldBe 14
            alice.life shouldBe 26
        }
    }

    // CR 608.2n, 701.6a: a countered spell isn't put anywhere "as it resolves": it goes to the graveyard, and the effect was used up by it
    @Test
    fun abbessDoesntReturnACounteredSpell() = scenario {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(jolt, balm)
        bob.hand(deny)
        abbessReady()
        alice.casts(jolt, target = "bob")
        alice.passes()
        bob.casts(deny, target = jolt)
        playOut()
        expect {
            alice.graveyard has jolt
            bob.life shouldBe 20
        }
        alice.casts(balm)
        playOut()
        expect { alice.graveyard has balm }
    }

    // CR 608.2b: nor one whose only target is gone, as it doesn't resolve
    @Test
    fun abbessDoesntReturnASpellThatDoesntResolve() = scenario {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(jolt)
        bob.battlefield(goat)
        bob.hand(fell)
        abbessReady()
        alice.casts(jolt, target = goat)
        alice.passes()
        bob.casts(fell, target = goat)
        playOut()
        expect { alice.graveyard has jolt }
    }

    // CR 611.2f: a creature spell, a spell cast from the graveyard and another player's spell aren't the one it waits for
    @Test
    fun abbessWaitsForAnInstantOrSorceryFromYourHand() = scenario(players = 3) {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(goat, salve)
        alice.graveyard(echo)
        carol.hand(balm)
        abbessReady()
        alice.casts(goat)
        playOut()
        alice.casts(echo)
        playOut()
        toPriorityOf(carol)
        carol.casts(balm)
        playOut()
        expect {
            alice.battlefield has goat
            alice.exile has echo
            carol.graveyard has balm
        }
        alice.casts(salve)
        playOut()
        expect { alice.hand has salve }
    }

    // CR 611.2f: two activations wait for the same spell, so the one after it isn't returned
    @Test
    fun twoActivationsOfTheAbbessReturnOneSpell() = scenario {
        alice.battlefield(abbess, *Array(8) { "Mountain" })
        alice.hand(balm, salve)
        abbessReady(activations = 2)
        alice.casts(balm)
        playOut()
        expect { alice.hand has balm }
        alice.casts(salve)
        playOut()
        expect { alice.graveyard has salve }
    }

    // CR 514.2: "this turn"
    @Test
    fun abbessForgetsAtEndOfTurn() = scenario {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(balm)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        abbessReady()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        toPriorityOf(alice)
        alice.casts(balm)
        playOut()
        expect { alice.graveyard has balm }
    }

    // CR 616.1e, 702.88a: rebound would exile it as it resolves: its controller chooses which applies, each told in plain words
    @Test
    fun abbessOrRebound() = scenario {
        alice.battlefield(abbess, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(rekindle)
        abbessReady()
        alice.casts(rekindle)
        playOut()
        val choice = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, choice.player)
        assertEquals(2, choice.options.size)
        val toHand = choice.options.single { it.text == "Put it into its owner's hand instead" }
        answer(Answer.Replacement(toHand.index))
        playOut()
        expect {
            rekindle.zone shouldBe Zone.Hand
            alice.life shouldBe 21
        }
    }

    // ---- Painbond

    // CR 603.7a, 608.2c, 120.3f: the creature deals it, to each other creature, not itself, and each player, its lifelink counting though it died
    // (CR 608.2h); damage it was dealt before doesn't count
    @Test
    fun painbondPassesOnTheDamageOfADeadCreature() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", Plain.giant)
        alice.hand(painbond, spark, jolt)
        bob.battlefield(vampire)
        carol.battlefield(goat, Plain.turtle)
        alice.casts(spark, target = vampire)
        playOut()
        alice.casts(painbond, target = vampire)
        playOut()
        expect { alice.life shouldBe 20 }
        alice.casts(jolt, target = vampire)
        playOut()
        expect {
            bob.graveyard has vampire
            carol.graveyard has goat
            carol.battlefield has Plain.turtle
            alice.life shouldBe 17
            carol.life shouldBe 17
            // 3 lost, and 3 for each of the giant, the goat, the turtle and the three players
            bob.life shouldBe 20 - 3 + 18
            Plain.giant.view.obj?.damage shouldBe 3
            Plain.turtle.view.obj?.damage shouldBe 3
        }
    }

    // CR 603.2c, 510.2: two blockers deal it damage at once: one trigger for all of it
    @Test
    fun painbondCountsTheDamageOfAllBlockersAtOnce() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", Plain.giant)
        alice.hand(painbond)
        bob.battlefield(Plain.ogre, Plain.golem)
        alice.casts(painbond, target = Plain.giant)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.giant)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.ogre to Plain.giant, Plain.golem to Plain.giant)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        playOut()
        expect {
            alice.life shouldBe 14
            bob.life shouldBe 14
        }
    }

    // CR 603.7b: two bonded creatures answer each other's damage until both are dead: eight times 1 damage to each player
    @Test
    fun twoPainbondsAnswerEachOther() = scenario(players = 3) {
        alice.battlefield(*Array(6) { "Mountain" })
        alice.battlefield(Plain.turtle)
        alice.hand(painbond, painbond, spark)
        bob.battlefield(Plain.wall)
        alice.casts(painbond, target = Plain.turtle)
        playOut()
        alice.casts(painbond, target = Plain.wall)
        playOut()
        alice.casts(spark, target = Plain.turtle)
        playOut()
        expect {
            alice.graveyard has Plain.turtle
            bob.graveyard has Plain.wall
            alice.life shouldBe 12
            bob.life shouldBe 12
            carol.life shouldBe 12
        }
    }

    // ---- Archfiend of Dissolution

    // CR 608.2d, 701.21a: bob chooses which two of his creatures stay in his end step, nothing else of his or anyone else's goes; carol in hers may
    // keep none; nothing happens in alice's own
    @Test
    fun archfiendLeavesEachOpponentUpToTwo() = scenario(players = 3) {
        alice.battlefield(archfiend, goat, Plain.elf, Plain.bear)
        bob.battlefield(Plain.ogre, Plain.giant, Plain.turtle, Plain.idol)
        carol.battlefield(Plain.wall)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island") }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.battlefield has goat; alice.battlefield has Plain.bear; alice.battlefield has Plain.elf }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals(setOf(card(Plain.ogre), card(Plain.giant), card(Plain.turtle)), choice.options.toSet())
        assertEquals(0 to 2, choice.min to choice.max)
        // it says what becomes of the others
        assertEquals("Choose up to two creatures you control, then sacrifice the rest.", choice.text)
        bob.chooses(Plain.ogre, Plain.turtle)
        resolveAll()
        expect {
            bob.graveyard has Plain.giant
            bob.battlefield has Plain.ogre
            bob.battlefield has Plain.turtle
            bob.battlefield has Plain.idol
            carol.battlefield has Plain.wall
        }
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses()
        resolveAll()
        expect {
            carol.graveyard has Plain.wall
            alice.battlefield has goat
        }
    }
}
