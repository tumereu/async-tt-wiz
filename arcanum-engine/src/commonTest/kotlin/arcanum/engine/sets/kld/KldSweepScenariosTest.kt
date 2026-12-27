package arcanum.engine.sets.kld

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** KLD sweep: siblings of the faults and widened rules the set's cards showed, played with invented cards before a card shows them. */
class KldSweepScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val energy = CounterKind.Energy

    private val tether = Cards.invent("Kld Sweep Refit", "{2}{U}{U}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice an artifact or creature.
        Search your library for an Equipment or Vehicle card, put that card onto the battlefield, then shuffle. If it has mana value less than the sacrificed permanent's mana value, scry 2.
    """.trimIndent())
    private val peek = Cards.invent("Kld Sweep Appraisal", "{U}", "Sorcery", "Reveal the top card of your library. If its mana value is 3 or less, you gain 5 life.")
    private val raceway = Cards.invent("Kld Sweep Cinder Verdict", "{R}", "Sorcery",
        "Kld Sweep Cinder Verdict deals 6 damage to target player or planeswalker and each creature that player or that planeswalker's controller controls.")
    private val captain = Cards.invent("Kld Sweep Iron Captain", "{2}{W}", "Legendary Planeswalker — Gideon",
        "During your turn, Kld Sweep Iron Captain is a 4/9 Human Soldier creature that's still a planeswalker.\n[+1]: You gain 1 life.", loyalty = "4")
    private val wrecker = Cards.invent("Kld Sweep Wrecker", "{B}", "Creature — Construct",
        "When this creature enters, you may destroy another target creature. If a creature is destroyed this way, its controller loses 3 life.", "1/1")
    private val salvager = Cards.invent("Kld Sweep Salvager", "{B}", "Creature — Construct",
        "When this creature enters, you may destroy another target creature. If a creature is destroyed this way, you gain life equal to its toughness.", "1/1")
    private val leash = Cards.invent("Kld Sweep Leash", "{U}", "Enchantment — Aura", "Enchant creature\nYou control enchanted creature.")
    private val herd = Cards.invent("Kld Sweep Herd", "{G}", "Sorcery", "Create a 3/3 green Elephant creature token.")
    private val mourner = Cards.invent("Kld Sweep Mourner", "{B}", "Creature — Human",
        "Whenever this creature or another creature you control dies, each opponent loses life equal to this creature's power.", "1/1")
    private val martyr = Cards.invent("Kld Sweep Martyr", "{B}", "Creature — Human",
        "Sacrifice this creature: Target opponent loses life equal to this creature's power.", "1/1")
    private val pilot = Cards.invent("Kld Sweep Pilot", "{W}", "Creature — Human Pilot", "Whenever this creature crews a Vehicle, that Vehicle gets +1/+1 until end of turn.", "2/2")
    private val cart = Cards.invent("Kld Sweep Cart", "{2}", "Artifact — Vehicle", "Crew 2", "3/2")
    private val barge = Cards.invent("Kld Sweep Barge", "{2}", "Artifact — Vehicle", "Crew 1", "5/5")
    private val decoy = Cards.invent("Kld Sweep Decoy", "{W}", "Creature — Wall", "Whenever an opponent casts a spell, if it has a single target, change the target to this creature if able.", "0/5")
    private val sage = Cards.invent("Kld Sweep Sage", "{G}{U}", "Creature — Elf",
        "Whenever you cast your first spell each turn, reveal the top card of your library. You may cast it without paying its mana cost if it's a spell with lesser mana value. If you don't cast it, put it into your hand.", "2/3")
    private val blaze = Cards.invent("Kld Sweep Blaze", "{X}{R}", "Sorcery", "Kld Sweep Blaze deals X damage to target player.")
    private val bloom = Cards.invent("Kld Sweep Bloom Call", "{G}", "Sorcery",
        "Search your library and graveyard for a card named Steppe Ogre, reveal it, put it into your hand, then shuffle.")
    private val seal = Cards.invent("Kld Sweep Sealed Archive", "{W}", "Artifact", "Spells and abilities your opponents control can't cause their controller to search their library.")
    private val works = Cards.invent("Kld Sweep Works", "{4}", "Artifact", "Whenever a permanent you control is put into a graveyard, you get {E}.")
    private val gleaner = Cards.invent("Kld Sweep Gleaner", "{B}", "Creature — Rogue",
        "When this creature enters, move any number of +1/+1 counters from other permanents you control onto this creature.", "2/2")
    private val winds = Cards.invent("Kld Sweep Tradewinds", "{U}", "Instant", "Return target permanent you control and target permanent you don't control to their owners' hands.")
    private val bellower = Cards.invent("Kld Sweep Bellower", "{R}", "Creature — Construct",
        "When this creature enters, target opponent may have you draw three cards. If the player doesn't, you mill three cards, then this creature deals damage to that player equal to the total mana value of those cards.", "1/1")
    private val planar = Cards.invent("Kld Sweep Void", "{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")

    // ---- A number of a card that doesn't exist (the class of "the greatest power" of no creature)

    // CR 701.23b, 608.2c: Alice finds no Vehicle: nothing was put onto the battlefield, so no "it" has a lesser mana value than the Golem: no scry
    @Test
    fun aCardNotFoundHasNoLesserManaValue() = scenario {
        alice.battlefield(Plain.golem, "Island", "Island", "Island", "Island")
        alice.hand(tether)
        alice.library(Plain.bear, Plain.ogre, Plain.elf)
        alice.casts(tether, choosing = listOf(Plain.golem))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses()
        assertEquals(null, pending)
        expect { alice.library.size shouldBe 3 }
    }

    // CR 701.20a, 202.3: with an empty library no card is revealed and nothing has mana value 3 or less: no life
    @Test
    fun noCardRevealedHasNoManaValue() = scenario {
        alice.battlefield("Island")
        alice.hand(peek)
        alice.casts(peek)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // CR 202.3: a land revealed has mana value 0, so 3 or less: 5 life
    @Test
    fun aRevealedLandHasManaValueZero() = scenario {
        alice.battlefield("Island")
        alice.hand(peek)
        alice.library("Forest")
        alice.casts(peek)
        resolveAll()
        expect { alice.life shouldBe 25 }
    }

    // ---- One amount to a target and a group

    // CR 120.1, 120.3c, 120.3e: a planeswalker that is a creature too is the target and one of its controller's creatures: the spell deals it 6 once
    @Test
    fun aCreaturePlaneswalkerIsDealtTheDamageOnce() = scenario {
        alice.battlefield(captain, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(Plain.bear, "Mountain")
        alice.hand(raceway)
        alice.casts(raceway, target = captain)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            captain.zone shouldBe Zone.Battlefield
            captain.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // ---- "destroyed this way"

    // CR 608.2h, 108.4: Bob controlled Carol's Bear as it was destroyed: "its controller" is Bob, not its owner
    @Test
    fun theDestroyedCreaturesControllerIsTheOneItLastHad() = scenario(players = 3) {
        carol.battlefield(Plain.bear)
        bob.battlefield(leash)
        attach(leash, Plain.bear)
        alice.battlefield("Swamp")
        alice.hand(wrecker)
        alice.casts(wrecker)
        resolveAll()
        targetsIfAsked(Plain.bear)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
            carol.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 111.7, 608.2h: a destroyed token was a creature destroyed this way, though it has ceased to exist: its last toughness, 3
    @Test
    fun aDestroyedTokenCounts() = scenario {
        alice.battlefield("Forest", "Swamp")
        alice.hand(herd, salvager)
        alice.casts(herd)
        resolveAll()
        alice.casts(salvager)
        resolveAll()
        targetsIfAsked("Elephant Token")
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // ---- "loses life equal to this creature's power"

    // CR 603.10a, 113.7a: the Mourner dies itself, in an event that names other creatures too: its power as it last existed (three counters: 4),
    // for each opponent
    @Test
    fun aTriggerOfItselfOrAnotherDyingReadsItsLastPower() = scenario(players = 3) {
        alice.battlefield(mourner, counters = listOf(p1p1 to 3))
        alice.battlefield("Swamp")
        alice.hand(Plain.doom)
        alice.casts(Plain.doom, target = mourner)
        resolveAll()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 16
            alice.life shouldBe 20
        }
    }

    // CR 113.7a, 602.2b: sacrificed for its own cost, its power is the one it had on the battlefield (two counters: 3)
    @Test
    fun anAbilityThatSacrificesItsSourceReadsItsLastPower() = scenario(players = 3) {
        alice.battlefield(martyr, counters = listOf(p1p1 to 2))
        alice.activates(martyr, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // ---- "crews a Vehicle, that Vehicle"

    // CR 702.122b, 208.3a: the trigger resolves before the crew ability, on the Vehicle crewed and no other; the Vehicle has the bonus once it is a
    // creature. The Elf tapped with nothing of the kind gives the Barge none
    @Test
    fun onlyTheVehicleThePilotCrewedGetsTheBonus() = scenario {
        alice.battlefield(pilot, Plain.elf, cart, barge)
        alice.activates(cart, choosing = listOf(pilot))
        resolveAll()
        alice.activates(barge, choosing = listOf(Plain.elf))
        resolveAll()
        expect {
            cart.power shouldBe 4
            cart.toughness shouldBe 3
            barge.power shouldBe 5
        }
    }

    // ---- "change the target to … if able"

    // CR 115.7a: the ability's own source is the new target, when it is a legal one: Carol's Doom at Alice's Elf destroys the Decoy
    @Test
    fun theTargetIsChangedToTheAbilitysSource() = scenario(players = 3) {
        alice.battlefield(decoy, Plain.elf)
        carol.battlefield("Swamp")
        carol.hand(Plain.doom)
        turn(1, carol)
        carol.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Battlefield
            decoy.zone shouldBe Zone.Graveyard
        }
    }

    // ---- "a spell with lesser mana value"

    private fun Scenario.blazeForThree() {
        alice.battlefield(sage, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(blaze)
        alice.library(Plain.ogre, "Forest")
        bob.battlefield("Island", "Island")
        bob.hand(Plain.counterspell)
        alice.casts(blaze, target = "bob", x = 3)
    }

    // CR 202.3e: on the Stack X is 3, so the Blaze's mana value is 4 and the revealed Ogre's 3 is lesser
    @Test
    fun theSpellsManaValueCountsItsX() = scenario {
        blazeForThree()
        resolveAll()
        may(true)
        resolveAll()
        expect { Plain.ogre.zone shouldBe Zone.Battlefield }
    }

    // CR 608.2h: the Blaze is countered before the trigger resolves: its mana value as it last existed on the Stack, 4
    @Test
    fun aCounteredSpellsManaValueStillCountsItsX() = scenario {
        blazeForThree()
        alice.passes()
        bob.casts(Plain.counterspell, target = blaze)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            Plain.ogre.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
        }
    }

    // ---- "Search your library and graveyard"

    // CR 701.23b: a card in the graveyard, a public zone, must be found when no other is
    @Test
    fun aCardInTheGraveyardMustBeFound() = scenario {
        alice.battlefield("Forest")
        alice.hand(bloom)
        alice.library(Plain.bear, Plain.elf)
        alice.graveyard(Plain.ogre)
        alice.casts(bloom)
        resolveAll()
        (pending as? Decision.ChooseObjects)?.let {
            assertEquals(1, it.min)
            alice.chooses(Plain.ogre)
        }
        resolveAll()
        expect { alice.hand.names shouldBe listOf("Steppe Ogre") }
    }

    // CR 101.2, 609.3: Alice's spell can't make her search her library, but her graveyard is still searched
    @Test
    fun theGraveyardIsSearchedWhenTheLibraryCantBe() = scenario {
        alice.battlefield("Forest")
        bob.battlefield(seal)
        alice.hand(bloom)
        alice.library(Plain.bear, Plain.ogre)
        alice.graveyard(Plain.ogre)
        alice.casts(bloom)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(Plain.ogre)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf("Steppe Ogre")
            alice.library.size shouldBe 2
            alice.graveyard.names shouldBe listOf("Kld Sweep Bloom Call")
        }
    }

    // ---- "a permanent you control is put into a graveyard"

    // CR 111.7, 404.1, 603.10a: a token of Alice's and Carol's Bear that Alice controlled, put into Carol's graveyard, both count; Bob's Ogre doesn't
    @Test
    fun tokensAndStolenPermanentsArePutIntoAGraveyard() = scenario(players = 3) {
        carol.battlefield(Plain.bear)
        alice.battlefield(leash, works, "Forest", "Swamp", "Swamp", "Swamp")
        attach(leash, Plain.bear)
        bob.battlefield(Plain.ogre)
        alice.hand(herd, Plain.doom, Plain.doom, Plain.doom)
        alice.casts(herd)
        resolveAll()
        expect { alice.counters(energy) shouldBe 0 }
        alice.casts(Plain.doom, target = "Elephant Token")
        resolveAll()
        expect { alice.counters(energy) shouldBe 1 }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.counters(energy) shouldBe 1 }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        // the Bear, then the Leash it leaves attached to nothing (CR 704.5m)
        expect { alice.counters(energy) shouldBe 3 }
    }

    // ---- Counters moved, two targets, milled cards

    // CR 122.5: the Gleaner left before its trigger resolved: counters can't be moved onto it, so none are removed from the Bear
    @Test
    fun countersStayWhenTheirReceiverHasLeft() = scenario {
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 2))
        alice.battlefield("Swamp")
        alice.hand(gleaner)
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.casts(gleaner)
        allPass()
        alice.passes()
        bob.casts(Plain.doom, target = gleaner)
        allPass()
        resolveAll()
        while (pending is Decision.ChooseNumber) answer(Answer.Number(decision<Decision.ChooseNumber>().max ?: 0))
        resolveAll()
        expect {
            gleaner.zone shouldBe Zone.Graveyard
            Plain.bear.counters(p1p1) shouldBe 2
        }
    }

    // CR 608.2b: one of the two targets has become illegal; the other is still returned
    @Test
    fun theOtherTargetIsReturnedWhenOneHasLeft() = scenario {
        alice.battlefield(Plain.bear, "Island")
        alice.hand(winds)
        bob.battlefield(Plain.ogre, "Swamp")
        bob.hand(Plain.doom)
        alice.casts(winds, targets = listOf(Plain.bear, Plain.ogre))
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Hand
        }
    }

    // CR 701.17c, 614.6: milled cards a replacement exiled are still "those cards": 3 + 0 + 5
    @Test
    fun milledCardsThatWereExiledStillCount() = scenario {
        alice.battlefield(planar, "Mountain")
        alice.hand(bellower)
        alice.library(Plain.ogre, "Forest", Plain.giant, Plain.bear)
        alice.casts(bellower)
        resolveAll()
        targetsIfAsked("bob")
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        expect {
            alice.exile.size shouldBe 3
            bob.life shouldBe 12
        }
    }
}
