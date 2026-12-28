package arcanum.engine.sets.ori

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Magic Origins chunk 08: lands whose abilities share a tap, additional costs, and costs and limits on attacking and blocking, played. */
class OriChunk08ManaCostsAndBlocksScenariosTest {
    private fun painland(name: String, kinds: String) =
        Cards.invent(name, null, "Land", "{T}: Add {C}.\n{T}: Add $kinds. This land deals 1 damage to you.")

    private val painlands = listOf(
        painland("Shattered Anvilyard", "{R} or {W}") to listOf(Color.Red, Color.White),
        painland("Grottos of Salt", "{W} or {B}") to listOf(Color.White, Color.Black),
        painland("Rotwood Barrens", "{B} or {G}") to listOf(Color.Black, Color.Green),
        painland("Emberwyrm Reef", "{U} or {R}") to listOf(Color.Blue, Color.Red),
        painland("Mistfern Shore", "{G} or {U}") to listOf(Color.Green, Color.Blue),
    )
    private val yard = Cards.invent("Thopterwright Yard", null, "Land",
        "{T}: Add {C}.\n{5}, {T}, Sacrifice this land: Create two 1/1 colorless Thopter artifact creature tokens with flying.")
    private val snarer = Cards.invent("Briarroot Snarer", "{B}", "Creature — Elf Druid",
        "{T}, Pay 1 life: Add {G}. Spend this mana only to cast an Elf creature spell.\n" +
            "{T}: Target attacking Elf you control gains deathtouch until end of turn. " +
            "(Any amount of damage it deals to a creature is enough to destroy it.)", "1/1")
    private val culvert = Cards.invent("Footpad's Culvert", null, "Land", "{T}: Add {C}.\n{4}, {T}: Target creature can't be blocked this turn.")
    private val epilogue = Cards.invent("Scorching Epilogue", "{1}{R}", "Instant",
        "As an additional cost to cast this spell, sacrifice a creature.\nScorching Epilogue deals 5 damage to target creature.")
    private val usher = Cards.invent("Usher of the Riptide", "{U}{U}", "Creature — Merfolk Wizard",
        "You may cast this spell as though it had flash if you pay {2} more to cast it. (You may cast it any time you could cast an instant.)\n" +
            "When this creature enters, you may return target tapped creature an opponent controls to its owner's hand.", "2/2")
    private val insight = Cards.invent("Lavaflow Insight", "{R}", "Sorcery",
        "As an additional cost to cast this spell, discard a land card.\nDraw two cards.")
    private val goliath = Cards.invent("Stitched Goliath", "{5}{U}", "Creature — Zombie Giant",
        "As an additional cost to cast this spell, exile two creature cards from your graveyard.\nTrample", "6/9")
    private val seraph = Cards.invent("Seraph of Levies", "{1}{W}{W}{W}", "Creature — Angel",
        "Flying\nAs long as this creature is untapped, creatures can't attack you or planeswalkers you control unless their controller pays {1} " +
            "for each of those creatures.\nAs long as this creature is attacking, creatures can't block unless their controller pays {1} " +
            "for each of those creatures.", "3/5")
    private val spirit = Cards.invent("Hedgerow Spirit", "{2}{G}", "Creature — Spirit",
        "This creature can't be blocked except by creatures with flying or reach.", "2/2")
    private val drake = Cards.invent("Patchskin Drake", "{2}{U}", "Creature — Zombie Drake",
        "Flying (This creature can't be blocked except by creatures with flying or reach.)\nThis creature can block only creatures with flying.", "2/3")

    private val boar = Cards.invent("Bramble Boar O8", "{1}{G}", "Creature — Boar", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre O8", "{3}{R}", "Creature — Ogre", "", "3/4")
    private val elf = Cards.invent("Glade Elf O8", "{G}", "Creature — Elf", "", "1/1")
    private val heron = Cards.invent("Reed Heron O8", "{1}{U}", "Creature — Bird", "Flying", "1/2")
    private val spider = Cards.invent("Loft Spider O8", "{1}{G}", "Creature — Spider", "Reach", "1/4")
    private val verse = Cards.invent("Quiet Verse O8", "{1}{U}", "Sorcery", "You gain 2 life.")

    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.canActivate(name: String) = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.canCast(name: String) = Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(name) }
    private fun Scenario.tappedLands(name: String, count: Int) = (0 until count).count { state.obj(card(name, it))?.tapped == true }

    /** Pays the open cost to attack or block as suggested (CR 508.1i, 509.1e). */
    private fun Scenario.paysTheToll() {
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // ---- Lands and mana

    // CR 605.3b, 120.3, 602.5a: each colour costs its controller alone 1 life, and the tapped land has no second ability to use
    @Test
    fun painlandsHurtTheirControllerForEitherColour() = painlands.forEach { (land, colors) ->
        colors.forEach { color ->
            scenario(players = 3) {
                alice.battlefield(land)
                alice.activates(land, ability = 1, color = color)
                if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(color))
                expect {
                    alice.pool.size shouldBe 1
                    alice.life shouldBe 19
                    bob.life shouldBe 20
                    carol.life shouldBe 20
                }
                assertFalse(canActivate(land), "$land is tapped")
            }
        }
    }

    // CR 605.1a: the colourless ability is free
    @Test
    fun painlandsAddColourlessForFree() = painlands.forEach { (land, _) ->
        scenario {
            alice.battlefield(land)
            alice.activates(land, ability = 0)
            expect {
                alice.pool.size shouldBe 1
                alice.life shouldBe 20
            }
            assertFalse(canActivate(land), "$land is tapped")
        }
    }

    // CR 602.2b, 601.2h, 111.4: five other lands pay the mana, the Yard its own tap and sacrifice
    @Test
    fun yardIsSacrificedForTwoThopters() = scenario {
        alice.battlefield(yard, *lands("Island", 5))
        alice.activates(yard, ability = 1)
        expect { alice.graveyard has yard }
        resolveAll()
        expect {
            alice.battlefield.names.count { it?.startsWith("Thopter") == true } shouldBe 2
            "Thopter Token" hasKeyword Keyword.Flying
        }
        assertEquals(5, tappedLands("Island", 5))
    }

    // CR 118.3, 602.2b: its own {C} can't be the fifth mana, since {T} is part of the same cost
    @Test
    fun yardCantPayForItself() = scenario {
        alice.battlefield(yard, *lands("Island", 4))
        alice.activates(yard, ability = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "it can't be paid")
    }

    // CR 106.6, 119.4: 1 life and the tap for a {G} that pays for an Elf creature spell
    @Test
    fun snarerPaysLifeForAnElf() = scenario {
        alice.battlefield(snarer)
        alice.hand(elf)
        alice.activates(snarer, ability = 0)
        expect { alice.life shouldBe 19 }
        alice.casts(elf)
        resolveAll()
        expect {
            alice.battlefield has elf
            alice.pool.size shouldBe 0
        }
    }

    // CR 106.6: a creature spell that is no Elf can't be paid with it
    @Test
    fun snarerManaPaysForNoOtherCreature() = scenario {
        alice.battlefield(snarer, "Forest", "Forest")
        alice.hand(boar)
        alice.activates(snarer, ability = 0)
        perform(Input.Cast(alice.id, card(boar)))
        assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Pool })
    }

    // CR 702.2b, 508.1k, 115.1: only an attacking Elf; its 1 damage destroys the larger blocker
    @Test
    fun snarerGivesAnAttackingElfDeathtouch() = scenario {
        alice.battlefield(snarer, elf, boar)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elf, boar)
        alice.activates(snarer, ability = 1, target = elf)
        resolveAll()
        expect {
            elf hasKeyword Keyword.Deathtouch
            boar lacksKeyword Keyword.Deathtouch
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to elf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has ogre
            alice.graveyard has elf
        }
    }

    // CR 115.1, 508.1k: an Elf that isn't attacking isn't a legal target
    @Test
    fun snarerNeedsAnAttackingElf() = scenario {
        alice.battlefield(snarer, elf)
        assertFails { alice.activates(snarer, ability = 1, target = elf) }
    }

    // CR 115.1: a creature that attacks but is no Elf isn't a legal target
    @Test
    fun snarerCantTargetAnotherAttacker() = scenario {
        alice.battlefield(snarer, elf, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elf, boar)
        assertFails { alice.activates(snarer, ability = 1, target = boar) }
    }

    // CR 509.1b, 602.5a: the creature can't be blocked; the Culvert, tapped for it, gives no mana
    @Test
    fun culvertLetsACreatureThrough() = scenario {
        alice.battlefield(culvert, ogre, *lands("Island", 4))
        bob.battlefield(boar)
        alice.activates(culvert, ability = 1, target = ogre)
        resolveAll()
        assertFalse(canActivate(culvert), "it is tapped")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 118.3: its own {C} can't pay for its second ability
    @Test
    fun culvertCantPayForItself() = scenario {
        alice.battlefield(culvert, ogre, *lands("Island", 3))
        alice.activates(culvert, ability = 1, target = ogre)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "it can't be paid")
    }

    // ---- Additional costs

    // CR 601.2b, 601.2h: the creature is sacrificed as the spell is cast; 5 damage to the target
    @Test
    fun epilogueSacrificesThenBurns() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", elf, boar)
        alice.hand(epilogue)
        carol.battlefield(ogre)
        alice.casts(epilogue, target = ogre, choosing = listOf(elf))
        expect { alice.graveyard has elf }
        resolveAll()
        expect {
            carol.graveyard has ogre
            alice.battlefield has boar
        }
    }

    // CR 118.3, 701.21a: an opponent's creature can't be sacrificed for it
    @Test
    fun epilogueNeedsACreatureOfYourOwn() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(epilogue)
        bob.battlefield(ogre)
        assertFalse(canCast(epilogue))
    }

    // CR 702.8a, 601.2f, 506.4, 3 players: flashed in on Bob's turn for {2} more, it returns his tapped attacker, which deals no damage
    @Test
    fun usherReturnsAnAttackerOnAnotherPlayersTurn() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(*lands("Island", 4))
        alice.hand(usher)
        bob.battlefield(ogre)
        carol.battlefield(boar)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        bob.passes()
        carol.passes()
        alice.casts(usher, kicked = 1)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(ogre))))
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            alice.battlefield has usher
            bob.hand has ogre
            carol.battlefield has boar
        }
        assertEquals(4, tappedLands("Island", 4))
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.life shouldBe 20 }
    }

    // CR 601.2b, 701.9a: a land card is discarded as a cost, then two cards are drawn
    @Test
    fun insightDiscardsALandAndDrawsTwo() = scenario {
        alice.battlefield("Mountain")
        alice.hand(insight, "Forest", "Swamp", boar)
        alice.library(elf, ogre, heron)
        alice.casts(insight, choosing = listOf("Swamp"))
        expect { alice.graveyard has "Swamp" }
        resolveAll()
        expect {
            alice.hand has "Forest"
            alice.hand has boar
            alice.hand has elf
            alice.hand has ogre
            alice.hand.size shouldBe 4
        }
    }

    // CR 118.3: a hand without a land card can't pay
    @Test
    fun insightNeedsALandCard() = scenario {
        alice.battlefield("Mountain")
        alice.hand(insight, boar)
        assertFalse(canCast(insight))
    }

    // CR 601.2b, 601.2h: two creature cards from Alice's graveyard are exiled; Bob's graveyard is no part of it
    @Test
    fun goliathExilesFromItsCastersGraveyard() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.hand(goliath)
        alice.graveyard(elf, boar, verse)
        bob.graveyard(ogre, heron)
        alice.casts(goliath, choosing = listOf(elf, boar))
        resolveAll()
        expect {
            alice.battlefield has goliath
            alice.exile has elf
            alice.exile has boar
            alice.graveyard has verse
            bob.graveyard.size shouldBe 2
        }
    }

    // CR 118.3 ("your graveyard"): creature cards in an opponent's graveyard don't make up the number
    @Test
    fun goliathCantUseAnOpponentsGraveyard() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.hand(goliath)
        alice.graveyard(elf, verse)
        bob.graveyard(ogre, heron)
        assertFalse(canCast(goliath))
    }

    // ---- Costs to attack and block

    // CR 508.1h: the costs of two untapped Seraphs add up: {2} for one attacker
    @Test
    fun twoUntappedSeraphsChargeTwice() = scenario {
        alice.battlefield(boar, *lands("Forest", 3))
        bob.battlefield(seraph, seraph)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        paysTheToll()
        assertEquals(2, tappedLands("Forest", 3))
    }

    // CR 508.1h, 611.3a: a tapped Seraph charges nothing
    @Test
    fun aTappedSeraphLetsCreaturesAttackForFree() = scenario {
        alice.battlefield(boar, "Forest")
        bob.battlefield(seraph, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        assertEquals(null, pending)
        assertEquals(listOf(card(boar)), state.combat?.attackers?.map { it.id })
        assertEquals(0, tappedLands("Forest", 1))
    }

    // CR 509.1d, 509.1f, 3 players: while the Seraph attacks Bob, Carol pays {1} for each of two creatures blocking another attacker
    @Test
    fun anAttackingSeraphChargesEveryBlocker() = scenario(players = 3) {
        alice.battlefield(seraph, boar)
        carol.battlefield(ogre, elf, *lands("Plains", 3))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(seraph), TargetRef.Player(bob.id)),
            Attack(card(boar), TargetRef.Player(carol.id)),
        )))
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(ogre to boar, elf to boar)
        paysTheToll()
        assertEquals(setOf(card(ogre), card(elf)), state.combat?.blockers?.map { it.id }?.toSet())
        assertEquals(2, tappedLands("Plains", 3))
    }

    // CR 509.1d: a block that can't be paid for can't be declared
    @Test
    fun anAttackingSeraphStopsABlockThatCantBePaid() = scenario {
        alice.battlefield(seraph, boar)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seraph, boar)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ogre to boar) }
    }

    // CR 509.1d, 611.3a: a Seraph that stayed home charges no blocker
    @Test
    fun aSeraphAtHomeLetsCreaturesBlockForFree() = scenario {
        alice.battlefield(seraph, boar)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to boar)
        assertEquals(listOf(card(ogre)), state.combat?.blockers?.map { it.id })
    }

    // ---- Limits on blocking

    // CR 509.1b: a ground creature can't block the Spirit; nor can the Drake, a flyer that may block only flyers
    @Test
    fun spiritIsBlockedOnlyByFlyingOrReach() {
        fun blockedBy(blocker: String) = scenario {
            alice.battlefield(spirit)
            bob.battlefield(boar, heron, spider, drake)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(spirit)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(blocker to spirit)
            assertEquals(listOf(card(blocker)), state.combat?.blockers?.map { it.id })
        }
        blockedBy(heron)
        blockedBy(spider)
        assertFails { blockedBy(boar) }
        assertFails { blockedBy(drake) }
    }

    // CR 509.1b: the Drake blocks a flyer, not a creature with reach
    @Test
    fun drakeBlocksOnlyFlyers() {
        fun drakeBlocks(attacker: String) = scenario {
            alice.battlefield(heron, spider)
            bob.battlefield(drake)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(attacker)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(drake to attacker)
            assertEquals(listOf(card(drake)), state.combat?.blockers?.map { it.id })
        }
        drakeBlocks(heron)
        assertFails { drakeBlocks(spider) }
    }
}
