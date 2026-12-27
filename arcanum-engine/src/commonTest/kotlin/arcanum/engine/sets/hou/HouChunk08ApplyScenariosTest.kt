package arcanum.engine.sets.hou

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.payYes
import arcanum.engine.sets.dft.yes
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 08 in play: keywords given to attacking Zombies only, flying for another attacker, a discard paying for power, trample
 * for the creatures there as the spell resolves, a pumped creature's damage (and none once it is gone), a sorcery bought back as a Zombie enters, an
 * artifact that is a copy for the turn (of a creature, of two permanents in turn, of an Aura), and a planeswalker's three abilities. */
class HouChunk08ApplyScenariosTest {
    private val throng = Cards.invent("Hou08 Blighted Throng", "{3}{B}", "Creature — Zombie",
        "{1}{B}: Target attacking Zombie gains indestructible until end of turn.", "3/3")
    private val fraying = Cards.invent("Hou08 Fraying Mummy", "{1}{W}{B}", "Creature — Zombie", """
        {1}{W}: Target attacking Zombie gains lifelink until end of turn.
        {1}{B}: Target attacking Zombie gains deathtouch until end of turn.
    """, "2/3")
    private val drake = Cards.invent("Hou08 Skylane Drake", "{2}{U}", "Creature — Drake", """
        Flying
        Whenever this creature attacks, another target attacking creature gains flying until end of turn.
    """, "2/2")
    private val onward = Cards.invent("Hou08 Barrel Onward", "{R}", "Sorcery", """
        Creatures you control gain trample until end of turn.
        Draw a card.
    """)
    private val minotaur = Cards.invent("Hou08 Cinder-Knuckle Minotaur", "{1}{R}", "Creature — Minotaur Wizard", """
        First strike
        {1}{R}, Discard a card: This creature gets +2/+0 until end of turn.
    """, "2/1")
    private val acolyte = Cards.invent("Hou08 Acolyte of Brawn", "{2}{G}", "Creature — Snake Wizard",
        "{4}{G}: Target creature gets +2/+2 until end of turn.", "3/2")
    private val boon = Cards.invent("Hou08 Boon of Brawn", "{1}{G}", "Instant", "Target creature gets +3/+3 and gains reach until end of turn.")
    private val champion = Cards.invent("Hou08 Embalmed Champion", "{1}{W}", "Creature — Zombie",
        "Whenever another Zombie you control enters, this creature gets +1/+1 until end of turn.", "2/2")
    private val maneuvers = Cards.invent("Hou08 Unorthodox Maneuvers", "{2}{W}", "Sorcery", """
        Target creature gets +3/+3 and gains flying until end of turn.
        Whenever a Zombie you control enters, you may pay {W}. If you do, return this card from your graveyard to your hand.
    """)
    private val waylaying = Cards.invent("Hou08 Thicket Waylaying", "{2}{G}", "Instant",
        "Target creature you control gets +1/+0 until end of turn. It deals damage equal to its power to target creature an opponent controls.")
    private val glass = Cards.invent("Hou08 Heathaze Glass", "{3}", "Artifact",
        "{2}: This artifact becomes a copy of target artifact, creature, enchantment, or land until end of turn.")
    private val tamsin = Cards.invent("Hou08 Tamsin, the Proven", "{2}{R}{G}", "Legendary Planeswalker — Samut", """
        [+1]: Up to one target creature gains double strike until end of turn.
        [−2]: Hou08 Tamsin deals 2 damage divided as you choose among one or two targets.
        [−7]: Search your library for up to two creature and/or planeswalker cards, put them onto the battlefield, then shuffle.
    """, loyalty = "4")

    private val shambler = Cards.invent("Hou08 Dune Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val lingerer = Cards.invent("Hou08 Crypt Lingerer", "{B}", "Creature — Zombie", "", "1/1")
    private val jackal = Cards.invent("Hou08 Sand Jackal", "{R}", "Creature — Jackal", "", "2/2")
    private val healer = Cards.invent("Hou08 Oasis Healer", "{1}{W}", "Creature — Human Cleric", "Lifelink", "2/2")
    private val ogre = Cards.invent("Hou08 Quarry Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val oryx = Cards.invent("Hou08 Salt Oryx", "{2}{W}", "Creature — Antelope", "", "2/3")
    private val hawk = Cards.invent("Hou08 Mesa Hawk", "{3}{U}", "Creature — Bird", "Flying", "4/4")
    private val scorch = Cards.invent("Hou08 Scorch", "{R}", "Instant", "Hou08 Scorch deals 3 damage to any target.")
    private val wreath = Cards.invent("Hou08 Laurel Wreath", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val nerith = Cards.invent("Hou08 Nerith, Vale Keeper", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.", loyalty = "3")

    // ---- Attacking Zombies

    // CR 508.1k (attacking: the two Zombies that attack, not the one at home, nor the attacking Jackal), 702.12b (4 damage doesn't destroy the 2/2)
    @Test
    fun throngMakesAnAttackingZombieIndestructible() = scenario {
        alice.battlefield(throng, shambler, lingerer, jackal, "Swamp", "Swamp")
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(throng, shambler, jackal)
        alice.activates(throng)
        assertEquals(setOf(target(throng), target(shambler)), decision<Decision.Targets>().options.toSet())
        playOut(shambler)
        expect { shambler hasKeyword Keyword.Indestructible.kind }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to shambler)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has shambler
            bob.battlefield has ogre
            bob.life shouldBe 15
        }
    }

    // CR 702.2b, 702.15b: with both abilities on one Zombie its 2 damage destroys the 4/4 and gains 2 life, though it dies too (CR 510.2)
    @Test
    fun frayingMummyGivesLifelinkAndDeathtouch() = scenario {
        alice.battlefield(fraying, shambler, "Plains", "Plains", "Swamp", "Swamp")
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(fraying, shambler)
        alice.activates(fraying, ability = 0, target = shambler, paying = listOf("Plains", "Plains"))
        alice.activates(fraying, ability = 1, target = shambler, paying = listOf("Swamp", "Swamp"))
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to shambler)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has shambler
            bob.graveyard has ogre
            alice.life shouldBe 22
            bob.life shouldBe 18
        }
    }

    // ---- Another attacker flies

    // CR 508.3a, 115.1 (another attacking creature: not the Drake, nor the one at home), 702.9b (a creature without flying or reach can't block it)
    @Test
    fun drakeLiftsAnotherAttacker() = scenario {
        alice.battlefield(drake, ogre, jackal, healer)
        bob.battlefield(oryx)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drake, ogre, jackal)
        assertEquals(setOf(target(ogre), target(jackal)), decision<Decision.Targets>().options.toSet())
        targets(ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(oryx to ogre) }
        bob.blocks(oryx to jackal)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 14 }
    }

    // CR 603.3d: attacking alone there is no legal target, so the trigger is removed
    @Test
    fun drakeAloneLiftsNothing() = scenario {
        alice.battlefield(drake, jackal)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drake)
        assertEquals(null, pending)
        expect {
            stack.isEmpty()
            jackal lacksKeyword Keyword.Flying.kind
        }
    }

    // ---- Trample for the team

    // CR 611.2c (the creatures you control as it resolves: not one cast later), 702.19b (lethal damage to the 2/3, 1 to Bob), 121.1
    @Test
    fun onwardGivesTrampleToTheCreaturesThereAndDraws() = scenario {
        alice.battlefield(ogre, "Mountain", "Mountain")
        alice.hand(onward, jackal)
        alice.library("Island")
        bob.battlefield(oryx)
        alice.casts(onward)
        resolveAll()
        alice.casts(jackal)
        resolveAll()
        expect {
            alice.hand has "Island"
            ogre hasKeyword Keyword.Trample.kind
            jackal lacksKeyword Keyword.Trample.kind
            oryx lacksKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(oryx to ogre)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            bob.graveyard has oryx
            bob.life shouldBe 19
        }
    }

    // ---- Power and toughness

    // CR 602.2b, 601.2h (the discard is paid as it's activated), 702.7b (first strike: the 4/4 dies before it deals damage)
    @Test
    fun minotaurDiscardsForPower() = scenario {
        alice.battlefield(minotaur, "Mountain", "Mountain")
        alice.hand("Plains")
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(minotaur)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to minotaur)
        alice.activates(minotaur, choosing = listOf("Plains"))
        expect {
            alice.graveyard has "Plains"
            minotaur.power shouldBe 2
        }
        resolveAll()
        expect { minotaur.power shouldBe 4 }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has minotaur
            bob.graveyard has ogre
        }
    }

    // CR 602.2b, 118.3: with no card to discard the cost can't be paid
    @Test
    fun minotaurNeedsACardToDiscard() = scenario {
        alice.battlefield(minotaur, "Mountain", "Mountain")
        assertFailsWith<Throwable> { alice.activates(minotaur) }
    }

    // CR 613.4c (two activations add up, on any creature), 514.2 (over in the cleanup step)
    @Test
    fun acolytePumpsAnyCreatureUntilEndOfTurn() = scenario {
        alice.battlefield(acolyte, *Array(10) { "Forest" })
        bob.battlefield(jackal)
        alice.activates(acolyte, target = jackal)
        alice.activates(acolyte, target = jackal)
        resolveAll()
        expect {
            jackal.power shouldBe 6
            jackal.toughness shouldBe 6
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            jackal.power shouldBe 2
            jackal.toughness shouldBe 2
        }
    }

    // CR 702.17b (with reach it can block a flying creature), 613.4c (5/5 against 4/4)
    @Test
    fun boonLetsACreatureBlockAFlyer() = scenario {
        alice.battlefield(hawk)
        bob.battlefield(jackal, "Forest", "Forest")
        bob.hand(boon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hawk)
        alice.passes()
        bob.casts(boon, target = jackal)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(jackal to hawk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has hawk
            bob.battlefield has jackal
            jackal.power shouldBe 5
        }
    }

    // CR 603.6a: another Zombie under your control entering; not itself, another player's Zombie or a creature that isn't a Zombie (3 players)
    @Test
    fun championGrowsWithYourOtherZombiesOnly() = scenario(players = 3) {
        alice.hand(champion, shambler, lingerer, jackal)
        carol.hand(throng)
        alice.castsWithoutCosts(champion)
        resolveAll()
        carol.castsWithoutCosts(throng)
        resolveAll()
        alice.castsWithoutCosts(jackal)
        resolveAll()
        expect { champion.power shouldBe 2 }
        alice.castsWithoutCosts(shambler)
        resolveAll()
        alice.castsWithoutCosts(lingerer)
        resolveAll()
        expect {
            champion.power shouldBe 4
            champion.toughness shouldBe 4
        }
    }

    // ---- A sorcery that comes back

    // CR 113.6m (it triggers from the graveyard), 118.12 (paid as the trigger resolves); then cast on the Zombie: 5/5 with flying
    @Test
    fun maneuversComesBackForWhiteMana() = scenario {
        alice.battlefield("Swamp", "Swamp", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(maneuvers)
        alice.hand(shambler)
        alice.casts(shambler, paying = listOf("Swamp", "Swamp"))
        resolveAll()
        payYes()
        expect {
            alice.hand has maneuvers
            alice.graveyard.isEmpty()
        }
        alice.casts(maneuvers, target = shambler)
        resolveAll()
        expect {
            shambler.power shouldBe 5
            shambler.toughness shouldBe 5
            shambler hasKeyword Keyword.Flying.kind
            alice.graveyard has maneuvers
        }
    }

    // CR 118.12 (not paid, it stays), 603.2 (another player's Zombie doesn't trigger it)
    @Test
    fun maneuversStaysWhenNotPaidOrForAnotherPlayersZombie() = scenario(players = 3) {
        alice.battlefield("Plains")
        alice.graveyard(maneuvers)
        alice.hand(shambler)
        carol.hand(lingerer)
        carol.castsWithoutCosts(lingerer)
        resolveAll()
        assertEquals(null, pending)
        alice.castsWithoutCosts(shambler)
        resolveAll()
        yes(false)
        expect {
            alice.graveyard has maneuvers
            alice.hand.isEmpty()
        }
    }

    // ---- Damage by the pumped creature

    // CR 608.2c, 120.3 (2 + 1 damage from the creature itself, so its lifelink gains 3), 115.1 (a creature of either opponent)
    @Test
    fun waylayingDealsThePumpedPower() = scenario(players = 3) {
        alice.battlefield(healer, "Forest", "Forest", "Forest")
        alice.hand(waylaying)
        bob.battlefield(ogre)
        carol.battlefield(oryx)
        alice.casts(waylaying, targets = listOf(healer, oryx))
        resolveAll()
        expect {
            carol.graveyard has oryx
            bob.battlefield has ogre
            healer.power shouldBe 3
            alice.life shouldBe 23
        }
    }

    // CR 608.2b: with your creature gone the spell still resolves for its other target, but the illegal target deals no damage
    @Test
    fun waylayingDealsNothingWhenYourCreatureIsGone() = scenario {
        alice.battlefield(healer, "Forest", "Forest", "Forest")
        alice.hand(waylaying)
        bob.battlefield(oryx, "Mountain")
        bob.hand(scorch)
        alice.casts(waylaying, targets = listOf(healer, oryx))
        alice.passes()
        bob.casts(scorch, target = healer)
        resolveAll()
        expect {
            alice.graveyard has healer
            alice.graveyard has waylaying
            bob.battlefield has oryx
            alice.life shouldBe 20
        }
    }

    // ---- A copy for the turn

    // CR 707.2, 302.6 (a creature you controlled all turn may attack), 514.2 (its own self again next turn)
    @Test
    fun glassIsACreatureForTheTurn() = scenario {
        alice.battlefield(glass, "Island", "Island")
        bob.battlefield(ogre)
        alice.activates(glass, target = ogre)
        resolveAll()
        expect {
            glass.types shouldBe listOf(CardType.Creature)
            glass.power shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(glass)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            glass.types shouldBe listOf(CardType.Artifact)
            glass.power shouldBe null
        }
    }

    // CR 115.1: an artifact, creature, enchantment or land, whoever controls it, itself included; not a planeswalker
    @Test
    fun glassTargetsAnyOfFourTypesButNotAPlaneswalker() = scenario {
        alice.battlefield(glass, "Island", "Island")
        bob.battlefield(ogre, "Forest", wreath)
        attach(wreath, ogre)
        bob.battlefield(nerith, counters = listOf(CounterKind.Loyalty to 3))
        alice.activates(glass)
        val options = decision<Decision.Targets>().options
        listOf(glass, ogre, "Forest", wreath).forEach { assertTrue(target(it) in options, it) }
        assertFalse(target(nerith) in options)
    }

    // CR 613.7b (the later timestamp applies): activated twice before either resolves, it is the land first, then the creature targeted first
    @Test
    fun glassTakesTheShapeThatResolvedLast() = scenario {
        alice.battlefield(glass, "Island", "Island", "Island", "Island")
        bob.battlefield(ogre, "Forest")
        alice.activates(glass, target = ogre)
        alice.activates(glass, target = "Forest")
        allPass()
        expect {
            glass.types shouldBe listOf(CardType.Land)
            glass.subtypes shouldBe listOf(Subtype("Forest"))
        }
        allPass()
        expect {
            glass.types shouldBe listOf(CardType.Creature)
            glass.toughness shouldBe 4
        }
    }

    // CR 704.5m: a copy of an Aura that is attached to nothing goes to the graveyard
    @Test
    fun glassAsAnAuraIsPutIntoTheGraveyard() = scenario {
        alice.battlefield(glass, "Island", "Island")
        bob.battlefield(ogre, wreath)
        attach(wreath, ogre)
        alice.activates(glass, target = wreath)
        resolveAll()
        expect {
            alice.graveyard has glass
            bob.battlefield has wreath
        }
    }

    // ---- The planeswalker

    // CR 702.4b: 4 damage in each combat damage step
    @Test
    fun tamsinGivesDoubleStrike() = scenario {
        alice.battlefield(tamsin, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(ogre)
        alice.activates(tamsin, ability = 0, target = ogre)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 12
            tamsin.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 115.6: "up to one target" may be none, with a creature there or not
    @Test
    fun tamsinMayTargetNoCreature() = scenario {
        alice.battlefield(tamsin, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(ogre)
        alice.activates(tamsin, ability = 0)
        if (pending is Decision.Targets) targets()
        resolveAll()
        expect {
            tamsin.counters(CounterKind.Loyalty) shouldBe 5
            ogre lacksKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 601.2d, 606.3: 1 damage to one opponent's creature and 1 to the other opponent (3 players)
    @Test
    fun tamsinDividesTwoDamage() = scenario(players = 3) {
        alice.battlefield(tamsin, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(lingerer)
        alice.activates(tamsin, ability = 1, targets = listOf(lingerer, "carol"))
        if (pending is Decision.Divide) answer(Answer.Division(listOf(Share(target(lingerer), 1), Share(target("carol"), 1))))
        resolveAll()
        expect {
            bob.graveyard has lingerer
            bob.life shouldBe 20
            carol.life shouldBe 19
            tamsin.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 701.23a, 701.23b (a creature card and a planeswalker card, or fewer), 306.5b (the planeswalker enters with its loyalty), 704.5i
    @Test
    fun tamsinFindsACreatureAndAPlaneswalker() = scenario {
        alice.battlefield(tamsin, counters = listOf(CounterKind.Loyalty to 7))
        alice.library("Island", ogre, scorch, nerith)
        alice.activates(tamsin, ability = 2)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(ogre), card(nerith)), search.options.toSet())
        assertEquals(0 to 2, search.min to search.max)
        alice.chooses(ogre, nerith)
        resolveAll()
        expect {
            alice.battlefield has ogre
            alice.battlefield has nerith
            nerith.counters(CounterKind.Loyalty) shouldBe 3
            ogre.tapped shouldBe false
            alice.library.size shouldBe 2
            alice.graveyard has tamsin
        }
    }
}
