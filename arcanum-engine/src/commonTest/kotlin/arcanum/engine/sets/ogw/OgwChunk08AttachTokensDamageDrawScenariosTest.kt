package arcanum.engine.sets.ogw

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.fra.payIfAsked
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/*
 * OGW chunk 08 in play: an Equipment attached for {0}, spells that can't be countered, tokens exiled at the end step, a hand discarded and redrawn,
 * X damage paid with loyalty, additional loyalty as a planeswalker enters, an X/X token counted as it is made, damage to an opponent or
 * planeswalker, a planeswalker that entered this turn, the second spell of a turn, a power limit checked again, hexproof and indestructible lost,
 * a hand filled to seven as a spell is cast, and a card discarded for its mana value to counter a spell of that mana value.
 */
class OgwChunk08AttachTokensDamageDrawScenariosTest {
    private val titheTaker = Cards.invent("Bridgegate Tithe-Taker", "{2}{R}", "Creature — Ogre Warrior",
        "{0}: Attach target Equipment you control to this creature. Activate only as a sorcery.", "3/2")
    private val oracle = Cards.invent("Oracle of Last Words", "{5}{U}{U}", "Creature — Sphinx", """
        This spell can't be countered.
        Flying
        Hexproof (This creature can't be the target of spells or abilities your opponents control.)
        Instant and sorcery spells you control can't be countered.
    """, "5/5")
    private val caldera = Cards.invent("Weeping Caldera", "{1}{R}", "Instant", """
        This spell can't be countered.
        Weeping Caldera deals 5 damage to target creature with flying.
    """)
    private val ignia = Cards.invent("Ignia, Blazecaller", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Create two 3/1 red Elemental creature tokens with haste. Exile them at the beginning of the next end step.
        [0]: Discard all the cards in your hand, then draw that many cards plus one.
        [−X]: Ignia deals X damage to each creature.
    """, loyalty = "4")
    private val shieldVow = Cards.invent("Vow of the Shieldbearer", "{2}{W}", "Legendary Enchantment", """
        When Vow of the Shieldbearer enters, create two 1/1 white Kor Ally creature tokens.
        Each planeswalker you control enters with an additional loyalty counter on it.
    """)
    private val warden = Cards.invent("Acorn Warden", "{2}{G}{G}", "Creature — Elemental", """
        Reach
        When this creature dies, create an X/X green Elemental creature token, where X is the number of creature cards in your graveyard.
    """, "3/4")
    private val hellion = Cards.invent("Slagmaw Hellion", "{4}{R}", "Creature — Hellion", """
        Trample
        When this creature enters, it deals 2 damage to target opponent or planeswalker.
    """, "4/4")
    private val fireVow = Cards.invent("Vow of the Firebrand", "{1}{R}", "Legendary Enchantment", """
        When Vow of the Firebrand enters, it deals 3 damage to target creature an opponent controls.
        At the beginning of each end step, if a planeswalker entered the battlefield under your control this turn, Vow of the Firebrand deals 2 damage to each opponent.
    """)
    private val barrage = Cards.invent("Spellburst Barrage", "{3}{R}", "Enchantment",
        "Whenever you cast your second spell each turn, this enchantment deals 2 damage to any target.")
    private val dawnlight = Cards.invent("Scouring Dawnlight", "{W}", "Instant",
        "Destroy target attacking or blocking creature with power 2 or less.")
    private val fetters = Cards.invent("Fetters of Frailty", "{1}{G}", "Enchantment", """
        When this enchantment enters, draw a card.
        {G}: Creatures your opponents control lose hexproof and indestructible until end of turn.
    """)
    private val nerissa = Cards.invent("Nerissa Vey, Wreck Diver", "{1}{U}{R}", "Legendary Creature — Merfolk Wizard",
        "Whenever you cast your second spell each turn, draw a card.", "2/3")
    private val ozhkir = Cards.invent("Ozhkir, the Great Warping", "{8}{C}{C}", "Legendary Creature — Eldrazi", """
        When you cast this spell, if you have fewer than seven cards in hand, draw cards equal to the difference.
        Menace
        Discard a card with mana value X: Counter target spell with mana value X.
    """, "12/12")

    private val cudgel = Cards.invent("Tollgate Cudgel", "{2}", "Artifact — Equipment", "Equipped creature gets +2/+1.\nEquip {5}")
    private val maul = Cards.invent("Tollgate Maul", "{2}", "Artifact — Equipment", "Equipped creature gets +3/+0.\nEquip {5}")
    private val mourner = Cards.invent("Cinderfall Mourner", "{2}", "Artifact", "Whenever a creature you control dies, you gain 1 life.")
    private val stalker = Cards.invent("Mossveil Stalker", "{1}{G}", "Creature — Cat", "Hexproof", "2/2")
    private val titan = Cards.invent("Gravestone Titan", "{3}{B}", "Creature — Giant", "Indestructible", "4/4")
    private val elder = Cards.invent("Mossveil Elder", "{2}{G}", "Creature — Elf", "Hexproof, indestructible", "2/3")
    private val ambusher = Cards.invent("Thicket Ambusher", "{1}{G}", "Creature — Snake", "Flash\nHexproof", "2/1")
    private val trinket = Cards.invent("Hushed Trinket", "{0}", "Artifact", "")
    private val slagstream = Cards.invent("Rushing Slagstream", "{X}{R}", "Sorcery", "Rushing Slagstream deals X damage to any target.")

    private fun Scenario.offered(): Set<TargetRef> = decision<Decision.Targets>().options.toSet()
    private fun Scenario.attachedTo(name: String): TargetRef? = state.objOrThrow(card(name)).attachedTo

    // ---- Attach

    // CR 701.3a, 301.5b: it moves from the creature it was on, whatever its equip cost; only your own Equipment can be targeted
    @Test
    fun titheTakerTakesAnEquipmentFromAnotherCreature() = scenario {
        alice.battlefield(titheTaker, Plain.bear, cudgel)
        bob.battlefield(maul)
        attach(cudgel, Plain.bear)
        expect { Plain.bear.power shouldBe 4 }
        alice.activates(titheTaker)
        assertEquals(setOf(target(cudgel)), offered())
        targets(cudgel)
        resolveAll()
        assertEquals(target(titheTaker), attachedTo(cudgel))
        expect {
            titheTaker.power shouldBe 5
            titheTaker.toughness shouldBe 3
            Plain.bear.power shouldBe 2
        }
    }

    // CR 602.5d: not on another player's turn; on yours, not with a spell on the Stack
    @Test
    fun titheTakerWorksOnlyAsASorcery() = scenario {
        alice.battlefield(titheTaker, cudgel, "Plains")
        alice.hand(Plain.heal)
        assertTrue(titheTaker in activatable())
        alice.casts(Plain.heal)
        assertFalse(titheTaker in activatable())
        resolveAll()
        assertTrue(titheTaker in activatable())
    }

    @Test
    fun titheTakerWaitsForItsControllersTurn() = scenario {
        alice.battlefield(titheTaker, cudgel)
        turn(2, active = bob, priority = alice)
        assertFalse(titheTaker in activatable())
    }

    // ---- Can't be countered

    // CR 101.2, 701.6a: it may be targeted, but the counterspell does nothing to it; CR 115.1: only creatures with flying are targets
    @Test
    fun calderaResolvesThroughACounterspell() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(caldera)
        bob.battlefield(Plain.flyer, Plain.dragon, Plain.ogre, "Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(caldera)
        assertEquals(setOf(target(Plain.flyer), target(Plain.dragon)), offered())
        targets(Plain.dragon)
        payIfAsked()
        alice.passes()
        bob.casts(Plain.counterspell, target = caldera)
        allPass()
        expect {
            bob.graveyard has Plain.counterspell
            stack.names shouldBe listOf(caldera)
        }
        resolveAll()
        expect {
            bob.graveyard has Plain.dragon
            bob.battlefield has Plain.flyer
            alice.graveyard has caldera
        }
    }

    // CR 101.2, 113.6: its own rule works on the Stack, though it protects no creature spells once on the battlefield
    @Test
    fun oracleEntersThroughACounterspell() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(oracle)
        bob.battlefield("Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(oracle)
        alice.passes()
        bob.casts(Plain.counterspell, target = oracle)
        resolveAll()
        expect {
            bob.graveyard has Plain.counterspell
            oracle.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Ignia, Blazecaller

    // CR 603.7b, 302.6 (haste), 406.1: both tokens are exiled at the end step, so neither dies
    @Test
    fun igniasElementalsAttackAndAreExiled() = scenario {
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(mourner)
        alice.activates(ignia, ability = 0)
        resolveAll()
        val elementals = tokens("Elemental Token")
        expect {
            elementals.size shouldBe 2
            elementals.map { CardRef(it, "Elemental").power } shouldBe listOf(3, 3)
            elementals.forEach { CardRef(it, "Elemental") hasKeyword Keyword.Haste }
            ignia.counters(CounterKind.Loyalty) shouldBe 5
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Elemental Token")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.life shouldBe 17
            tokens("Elemental Token").size shouldBe 0
            alice.life shouldBe 20
        }
    }

    // CR 701.9a, 608.2c, 121.2: every card in the hand, not one; as many plus one are drawn
    @Test
    fun igniaDiscardsTheWholeHand() = scenario {
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(Plain.bear, Plain.ogre, Plain.giant)
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.activates(ignia, ability = 1)
        resolveAll()
        expect {
            alice.graveyard.names.toSet() shouldBe setOf(Plain.bear, Plain.ogre, Plain.giant)
            alice.hand.names shouldBe listOf("Island", "Island", "Island", "Island")
            alice.library.size shouldBe 2
            ignia.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 609.3: nothing discarded, zero plus one drawn
    @Test
    fun igniaDrawsOneWithAnEmptyHand() = scenario {
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        alice.library("Island", "Island")
        alice.activates(ignia, ability = 1)
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Island") }
    }

    // CR 606.6: X is at most her loyalty; CR 704.5i, 113.7a: with all of it paid she is gone and her ability still deals the damage; each
    // creature of every player
    @Test
    fun igniaPaysAllHerLoyalty() = scenario(players = 3) {
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(Plain.bear)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.dragon)
        alice.activates(ignia, ability = 2)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(5)) }
        answer(Answer.Number(4))
        resolveAll()
        expect {
            alice.graveyard has ignia
            alice.graveyard has Plain.bear
            carol.graveyard has Plain.dragon
            bob.battlefield has Plain.giant
            bob.life shouldBe 20
        }
    }

    // ---- Vow of the Shieldbearer

    // CR 614.1c, 306.5b: a planeswalker entering gets one more than its printed loyalty; one already there gets nothing
    @Test
    fun shieldVowGivesAnEnteringPlaneswalkerOneMoreLoyalty() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(shieldVow, Plain.walker)
        alice.casts(shieldVow)
        resolveAll()
        val allies = tokens("Kor Ally Token")
        expect {
            allies.size shouldBe 2
            allies.forEach { id ->
                CardRef(id, "Kor Ally").power shouldBe 1
                CardRef(id, "Kor Ally").colors shouldBe listOf(Color.White)
            }
        }
        alice.casts(Plain.walker)
        resolveAll()
        expect {
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 4
            ignia.counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 614.12: "you control" is judged as the planeswalker would exist on the battlefield: an opponent's gets its printed loyalty
    @Test
    fun shieldVowDoesNothingForAnOpponentsPlaneswalker() = scenario {
        alice.battlefield(shieldVow)
        bob.battlefield("Plains", "Plains", "Plains")
        bob.hand(Plain.walker)
        turn(2, active = bob)
        bob.casts(Plain.walker)
        resolveAll()
        expect { Plain.walker.counters(CounterKind.Loyalty) shouldBe 3 }
    }

    // ---- Acorn Warden

    // CR 608.2h: the creature cards are counted as the ability resolves, itself and one that died in response among them, not other players' or
    // noncreature cards; the token's size is fixed then
    @Test
    fun wardensTokenCountsCreatureCardsAsItIsMade() = scenario {
        alice.battlefield(warden, Plain.bear, Plain.elf, "Swamp", "Swamp", "Mountain")
        alice.graveyard(Plain.ogre, "Forest")
        alice.hand(Plain.doom, Plain.doom, Plain.shock)
        bob.graveyard(Plain.giant)
        alice.casts(Plain.doom, target = warden)
        allPass()
        expect {
            alice.graveyard has warden
            stack.size shouldBe 1
        }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            "Elemental Token".power shouldBe 3
            "Elemental Token".toughness shouldBe 3
        }
        alice.casts(Plain.shock, target = Plain.elf)
        resolveAll()
        expect {
            alice.graveyard has Plain.elf
            "Elemental Token".power shouldBe 3
        }
    }

    // ---- Slagmaw Hellion

    // CR 115.1, 102.3: any opponent and any planeswalker, its controller's own too, but not that player or a creature; CR 120.3c
    @Test
    fun hellionBurnsAnOpponentOrAnyPlaneswalker() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(hellion)
        bob.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(Plain.bear)
        alice.casts(hellion)
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol"), target(Plain.walker), target(ignia)), offered())
        targets(ignia)
        resolveAll()
        expect {
            ignia.counters(CounterKind.Loyalty) shouldBe 2
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // ---- Vow of the Firebrand

    // CR 603.4, 603.6a: the planeswalker entered before the Vow did and is gone by the end step: it still entered under your control this turn
    @Test
    fun fireVowSeesAPlaneswalkerThatEnteredAndLeft() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Mountain", "Mountain", "Mountain", "Mountain", Plain.elf)
        alice.hand(Plain.walker, Plain.shock, Plain.bolt, fireVow)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.giant)
        alice.casts(Plain.walker, paying = listOf("Plains", "Plains", "Plains"))
        resolveAll()
        alice.casts(Plain.shock, target = Plain.walker)
        resolveAll()
        alice.casts(Plain.bolt, target = Plain.walker)
        resolveAll()
        expect { alice.graveyard has Plain.walker }
        alice.casts(fireVow)
        resolveAll()
        assertEquals(setOf(target(Plain.ogre), target(Plain.giant)), offered())
        targets(Plain.ogre)
        resolveAll()
        expect { bob.graveyard has Plain.ogre }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 603.4: a planeswalker that entered under an opponent's control, or yours from an earlier turn, isn't one: it doesn't trigger
    @Test
    fun fireVowIgnoresOtherPlaneswalkers() = scenario {
        alice.battlefield(fireVow)
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield("Plains", "Plains", "Plains")
        bob.hand(Plain.walker)
        turn(2, active = bob)
        bob.casts(Plain.walker)
        resolveAll()
        advanceTo(TurnStep.End)
        expect {
            Plain.walker.zone shouldBe Zone.Battlefield
            stack.isEmpty()
            bob.life shouldBe 20
        }
    }

    // ---- The second spell each turn

    // CR 603.2, 601.2i: the enchantment itself was the first spell this turn; the next is the second, the one after it no longer
    @Test
    fun barrageCountsItselfAsTheFirstSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(barrage, Plain.shock, Plain.shock)
        alice.casts(barrage)
        resolveAll()
        expect { stack.isEmpty() }
        alice.casts(Plain.shock, target = "bob")
        targets("bob")
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect { bob.life shouldBe 16 }
        alice.casts(Plain.shock, target = "bob")
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect { bob.life shouldBe 14 }
    }

    // CR 601.2i, 701.6a: a countered spell was cast all the same; an opponent's second spell isn't yours
    @Test
    fun nerissaCountsACounteredSpellAndNotAnOpponentsSpells() = scenario {
        alice.battlefield(nerissa, "Island", "Plains")
        alice.hand(Plain.study, Plain.heal)
        alice.library("Forest", "Forest")
        bob.battlefield("Island", "Island", "Mountain")
        bob.hand(Plain.counterspell, Plain.shock)
        alice.casts(Plain.study)
        alice.passes()
        bob.casts(Plain.counterspell, target = Plain.study)
        bob.casts(Plain.shock, target = "alice")
        expect { stack.size shouldBe 3 }
        resolveAll()
        expect {
            alice.life shouldBe 18
            alice.graveyard has Plain.study
            alice.hand.names shouldBe listOf(Plain.heal)
        }
        alice.casts(Plain.heal)
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Forest")
            alice.life shouldBe 20
        }
    }

    // ---- Scouring Dawnlight

    // CR 115.1: attackers and blockers with power 2 or less only; CR 608.2b: with power 3 by the time it resolves the target is illegal
    @Test
    fun dawnlightChecksThePowerAgain() = scenario {
        alice.battlefield(Plain.bear, Plain.giant, Plain.elf, "Forest")
        alice.hand(Plain.pump)
        bob.battlefield(Plain.flyer, Plain.turtle, "Plains")
        bob.hand(dawnlight)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.giant)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.flyer to Plain.bear)
        alice.passes()
        bob.casts(dawnlight)
        assertEquals(setOf(target(Plain.bear), target(Plain.flyer)), offered())
        targets(Plain.bear)
        payIfAsked()
        bob.passes()
        alice.casts(Plain.pump, target = Plain.bear)
        resolveAll()
        expect {
            bob.graveyard has dawnlight
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.power shouldBe 3
        }
    }

    // ---- Fetters of Frailty

    // CR 613.1f, 611.2c: every opponent's creatures there as it resolves lose both, yours keep them, and so does one that enters later
    @Test
    fun fettersLeaveOpponentsCreaturesVulnerable() = scenario(players = 3) {
        alice.battlefield(fetters, elder, "Forest", "Swamp", "Swamp")
        alice.hand(Plain.doom, Plain.doom)
        bob.battlefield(stalker, "Forest", "Forest")
        bob.hand(ambusher)
        carol.battlefield(titan)
        alice.activates(fetters)
        resolveAll()
        alice.casts(Plain.doom, target = stalker)
        resolveAll()
        alice.casts(Plain.doom, target = titan)
        resolveAll()
        expect {
            bob.graveyard has stalker
            carol.graveyard has titan
            elder hasKeyword Keyword.Hexproof
            elder hasKeyword Keyword.Indestructible
        }
        alice.passes()
        bob.casts(ambusher)
        resolveAll()
        expect { ambusher hasKeyword Keyword.Hexproof }
    }

    // ---- Ozhkir, the Great Warping

    // CR 601.2i, 603.4, 121.2: cast with two other cards in hand it draws five, also when the spell is countered (its trigger is separate, 113.7a)
    @Test
    fun ozhkirFillsTheHandToSeven() = scenario {
        val barren = OgwPlain.barren
        alice.battlefield(barren, barren, barren, barren, barren, barren, barren, barren, barren, barren)
        alice.hand(ozhkir, Plain.bear, Plain.ogre)
        alice.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.battlefield("Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(ozhkir)
        expect { stack.size shouldBe 2 }
        alice.passes()
        bob.casts(Plain.counterspell, target = ozhkir)
        resolveAll()
        expect {
            alice.graveyard has ozhkir
            alice.hand.size shouldBe 7
            alice.library.size shouldBe 2
        }
    }

    // CR 603.4: with seven other cards in hand it doesn't trigger
    @Test
    fun ozhkirDrawsNothingWithAFullHand() = scenario {
        val barren = OgwPlain.barren
        alice.battlefield(barren, barren, barren, barren, barren, barren, barren, barren, barren, barren)
        alice.hand(ozhkir, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.library("Forest")
        alice.casts(ozhkir)
        expect { stack.names shouldBe listOf(ozhkir) }
        resolveAll()
        expect {
            ozhkir.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 7
        }
    }

    // CR 107.3a, 601.2b, 602.2b: X is announced first; the spell targeted and the card discarded must both have that mana value
    @Test
    fun ozhkirCountersASpellOfTheDiscardedCardsManaValue() = scenario {
        alice.battlefield(ozhkir)
        alice.hand(Plain.golem, Plain.elf, "Forest")
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(Plain.ogre)
        turn(2, active = bob)
        bob.casts(Plain.ogre)
        bob.passes()
        alice.activates(ozhkir)
        // an Elf of mana value 1 to discard, but no such spell
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(1)) }
        answer(Answer.Number(3))
        targetsIfAsked(Plain.ogre)
        expect { alice.graveyard has Plain.golem }
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            alice.hand.names shouldBe listOf(Plain.elf, "Forest")
        }
    }

    // CR 118.3, 602.2b: a spell of that mana value, but no such card to discard: the cost can't be paid
    @Test
    fun ozhkirNeedsACardOfTheSpellsManaValue() = scenario {
        alice.battlefield(ozhkir)
        alice.hand(Plain.elf, "Forest")
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(Plain.ogre)
        turn(2, active = bob)
        bob.casts(Plain.ogre)
        bob.passes()
        alice.activates(ozhkir)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(3)) }
    }

    // CR 202.3a: a land card's mana value is 0, as is that of a spell that costs {0}
    @Test
    fun ozhkirCountersAFreeSpellForALand() = scenario {
        alice.battlefield(ozhkir)
        alice.hand("Forest", Plain.elf)
        bob.hand(trinket)
        turn(2, active = bob)
        bob.casts(trinket)
        bob.passes()
        alice.activates(ozhkir, x = 0, target = trinket)
        resolveAll()
        expect {
            bob.graveyard has trinket
            alice.graveyard has "Forest"
            alice.hand.names shouldBe listOf(Plain.elf)
        }
    }

    // CR 202.3e: on the Stack the X chosen counts: {X}{R} with X = 2 has mana value 3, not 1
    @Test
    fun ozhkirReadsTheChosenXOfASpell() = scenario {
        alice.battlefield(ozhkir)
        alice.hand(Plain.golem, Plain.elf)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(slagstream)
        turn(2, active = bob)
        bob.casts(slagstream, target = "alice", x = 2)
        bob.passes()
        alice.activates(ozhkir)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Number(1)) }
        answer(Answer.Number(3))
        targetsIfAsked(slagstream)
        resolveAll()
        expect {
            bob.graveyard has slagstream
            alice.graveyard has Plain.golem
            alice.life shouldBe 20
        }
    }
}
