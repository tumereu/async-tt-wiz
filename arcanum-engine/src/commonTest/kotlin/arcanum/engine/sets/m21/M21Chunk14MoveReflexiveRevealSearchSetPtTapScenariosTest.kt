package arcanum.engine.sets.m21

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFails

/** Chunk 14 of M21 played: exile-and-token by the exiled permanent's controller, last known mana value, "entered from your graveyard", a
 * set-aside card played later, a power from the graveyard with a counted discard, a tapped-for-a-bonus attacker and a reduced activation. */
class M21Chunk14MoveReflexiveRevealSearchSetPtTapScenariosTest {
    private val ascension = Cards.invent("Gilded Ascension", "{1}{W}", "Instant",
        "Exile target creature or planeswalker. Its controller creates a 4/4 white Angel creature token with flying.")
    private val speaker = Cards.invent("Niamba the Speaker", "{W}{U}", "Legendary Creature — Human Cleric", """
        Flash
        When this creature enters, you may return another target creature you control to its owner's hand. If you do, you gain life equal to that creature's mana value.
    """.trimIndent(), "2/1")
    private val vessel = Cards.invent("Hollow Vessel", "{B}", "Creature — Human Cleric", """
        Lifelink
        When this creature enters, if it entered from your graveyard or you cast it from your graveyard, exile it. If you do, create a 5/5 black Demon creature token with flying.
    """.trimIndent(), "1/1")
    private val raise = Cards.invent("Crypt Awakening", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val ghoul = Cards.invent("Silverlight Ghoul", "{2}{B}", "Creature — Zombie Vampire", """
        At the beginning of your end step, if you gained 3 or more life this turn, return this card from your graveyard to the battlefield tapped.
        {1}{B}, Sacrifice this creature: Draw a card.
    """.trimIndent(), "3/1")
    private val balm3 = Cards.invent("Greater Balm", "{W}", "Instant", "You gain 3 life.")
    private val furiousRise = Cards.invent("Blazing Rise", "{2}{R}", "Enchantment", """
        At the beginning of your end step, if you control a creature with power 4 or greater, exile the top card of your library. You may play that card until you exile another card with this enchantment.
    """.trimIndent())
    private val auger = Cards.invent("Kinetic Auger", "{3}{R}", "Creature — Human Shaman", """
        Trample
        Kinetic Auger's power is equal to the number of instant and sorcery cards in your graveyard.
        When this creature enters, discard up to two cards, then draw that many cards.
    """.trimIndent(), "*/4")
    private val striker = Cards.invent("Siege Breaker", "{2}{W}", "Creature — Human Soldier", """
        Double strike
        Whenever this creature attacks, you may tap any number of untapped creatures you control. This creature gets +1/+1 until end of turn for each creature tapped this way.
    """.trimIndent(), "1/1")
    private val shrine = Cards.invent("Shrine of Calm Light", "{W}", "Legendary Enchantment — Shrine",
        "{5}{W}: Tap target creature. This ability costs {1} less to activate for each Shrine you control.")
    private val otherShrine = Cards.invent("Shrine of Still Water", "{W}", "Legendary Enchantment — Shrine", "")
    private val enforcer = Cards.invent("Skyward Enforcer", "{2}{W}", "Creature — Human Cleric",
        "{1}{W}, {T}: Tap target creature. Activate only if you control a creature with flying.", "2/3")
    private val warder = Cards.invent("Seasoned Warder", "{1}{W}", "Creature — Human Warrior",
        "Discard a card: Tap this creature. It gains indestructible until end of turn.", "3/1")
    private val cultivate = Cards.invent("Sow Twice", "{2}{G}", "Sorcery",
        "Search your library for up to two basic land cards, reveal those cards, put one onto the battlefield tapped and the other into your hand, then shuffle.")
    private val herald = Cards.invent("Garruk the Herald", "{4}{G}{G}", "Legendary Planeswalker — Garruk", """
        [+1]: Reveal the top card of your library. If it's a creature card, put it into your hand. Otherwise, put it on the bottom of your library.
    """.trimIndent(), loyalty = "5")

    // CR 608.2h, 111.2: Bob controlled the exiled creature, so Bob (not the caster) gets the Angel; with three players Carol gets nothing
    @Test
    fun ascensionGivesTheAngelToTheExiledCreaturesController() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(ascension)
        bob.battlefield(Plain.bear)
        alice.casts(ascension, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Exile
            bob.battlefield.names.count { it == "Angel Token" } shouldBe 1
            alice.battlefield.names.count { it == "Angel Token" } shouldBe 0
            carol.battlefield.names.count { it == "Angel Token" } shouldBe 0
        }
    }

    // CR 608.2h: the life gained is the returned creature's mana value (3) as it last existed
    @Test
    fun speakerGainsLifeEqualToTheReturnedCreaturesManaValue() = scenario {
        alice.battlefield("Plains", "Island", Plain.ogre)
        alice.hand(speaker)
        alice.casts(speaker)
        playOut(Plain.ogre)
        expect {
            alice.hand has Plain.ogre
            alice.life shouldBe 23
        }
    }

    // CR 603.4: returned from the graveyard it entered from the graveyard, so it is exiled and the Demon appears
    @Test
    fun vesselReturnedFromTheGraveyardMakesADemon() = scenario {
        alice.battlefield("Swamp")
        alice.hand(raise)
        alice.graveyard(vessel)
        alice.casts(raise, target = vessel)
        playOut()
        expect {
            vessel.zone shouldBe Zone.Exile
            alice.battlefield.names.count { it == "Demon Token" } shouldBe 1
        }
    }

    // CR 603.4: cast from the hand, it entered from the stack and stays
    @Test
    fun vesselCastFromHandStays() = scenario {
        alice.battlefield("Swamp")
        alice.hand(vessel)
        alice.casts(vessel)
        playOut()
        expect {
            vessel.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == "Demon Token" } shouldBe 0
        }
    }

    // CR 603.4, 603.6c: with 3 life gained the Ghoul comes back tapped at the end step
    @Test
    fun ghoulReturnsAfterGainingThreeLife() = scenario {
        alice.battlefield("Plains")
        alice.hand(balm3)
        alice.graveyard(ghoul)
        alice.casts(balm3)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            ghoul.zone shouldBe Zone.Battlefield
            ghoul.tapped shouldBe true
        }
    }

    // CR 603.4: only 2 life gained, the trigger's intervening if fails and the Ghoul stays in the graveyard
    @Test
    fun ghoulStaysAfterGainingTwoLife() = scenario {
        alice.battlefield("Plains")
        alice.hand(Plain.heal)
        alice.graveyard(ghoul)
        alice.casts(Plain.heal)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { ghoul.zone shouldBe Zone.Graveyard }
    }

    // CR 603.4, 607.2a: at the end step with a power-4 creature the top card is exiled
    @Test
    fun furiousRiseExilesTheTopCard() = scenario {
        alice.battlefield(furiousRise, Plain.giant)
        alice.library("Forest", "Island")
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.exile has "Forest"
            alice.library.size shouldBe 1
        }
    }

    // CR 603.4: with no creature of power 4 or more the trigger doesn't happen
    @Test
    fun furiousRiseDoesNothingWithoutABigCreature() = scenario {
        alice.battlefield(furiousRise, Plain.ogre)
        alice.library("Forest", "Island")
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.library.size shouldBe 2 }
    }

    // CR 604.3, 613.4a, 701.9, 121.1: power counts the instants and sorceries in the graveyard; discarding one card draws one
    @Test
    fun augerDiscardsOneAndDrawsOne() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(auger, "Forest", "Swamp")
        alice.graveyard(Plain.shock, Plain.study)
        alice.library("Plains", "Island")
        alice.casts(auger)
        playOut("Forest")
        expect {
            alice.graveyard has "Forest"
            alice.hand has "Swamp"
            alice.hand has "Plains"
            alice.hand.size shouldBe 2
            auger.power shouldBe 2
        }
    }

    // CR 508.1, 701.26a: tapping the two others gives +2/+2 (the Striker is itself tapped by attacking and isn't offered)
    @Test
    fun strikerGetsABonusForEachCreatureTapped() = scenario {
        alice.battlefield(striker, Plain.bear, Plain.elf)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(striker)
        playOut(Plain.bear, Plain.elf)
        expect {
            Plain.bear.tapped shouldBe true
            Plain.elf.tapped shouldBe true
            striker.power shouldBe 3
            striker.toughness shouldBe 3
        }
    }

    // CR 602.5b: the activation is refused without a creature with flying, allowed with one
    @Test
    fun enforcerNeedsAFlyer() = scenario {
        alice.battlefield("Plains", "Plains", enforcer)
        bob.battlefield(Plain.bear)
        assertFails { alice.activates(enforcer, target = Plain.bear) }
    }

    @Test
    fun enforcerTapsWithAFlyer() = scenario {
        alice.battlefield("Plains", "Plains", enforcer, Plain.flyer)
        bob.battlefield(Plain.bear)
        alice.activates(enforcer, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.tapped shouldBe true }
    }

    // CR 601.2f: two Shrines make the {5}{W} ability cost {3}{W}: four lands pay it
    @Test
    fun shrineAbilityCostsOneLessForEachShrine() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", shrine, otherShrine)
        bob.battlefield(Plain.bear)
        alice.activates(shrine, target = Plain.bear)
        playOut()
        expect { Plain.bear.tapped shouldBe true }
    }

    // CR 702.12b: tapped for the discard, the Warder survives destroy
    @Test
    fun warderBecomesIndestructible() = scenario {
        alice.battlefield(warder, "Swamp")
        alice.hand("Forest", Plain.doom)
        alice.activates(warder)
        playOut("Forest")
        expect {
            warder.tapped shouldBe true
            alice.graveyard has "Forest"
        }
        alice.casts(Plain.doom, target = warder)
        playOut()
        expect { warder.zone shouldBe Zone.Battlefield }
    }

    // CR 701.23, 701.20a: the two lands found are shown, one goes onto the battlefield tapped and the other into the hand
    @Test
    fun cultivateSplitsTheTwoLands() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(cultivate)
        alice.library("Island", "Mountain", "Swamp")
        alice.casts(cultivate)
        playOut("Island", "Mountain")
        expect {
            alice.hand.size shouldBe 1
            alice.library.size shouldBe 1
            alice.battlefield.names.count { it == "Island" || it == "Mountain" } shouldBe 1
            alice.hand.names.count { it == "Island" || it == "Mountain" } shouldBe 1
        }
    }

    // CR 701.20a, 400.2: a creature goes into the hand
    @Test
    fun heraldRevealsACreatureIntoHand() = scenario {
        alice.battlefield(herald, counters = listOf(arcanum.api.CounterKind.Loyalty to 5))
        alice.library(Plain.bear, "Island")
        alice.activates(herald, ability = 0)
        resolveAll()
        expect {
            alice.hand has Plain.bear
            alice.library.size shouldBe 1
        }
    }

    // CR 701.20a, 401.4: a noncreature goes to the bottom of the library
    @Test
    fun heraldPutsANonCreatureOnTheBottom() = scenario {
        alice.battlefield(herald, counters = listOf(arcanum.api.CounterKind.Loyalty to 5))
        alice.library("Island", Plain.bear)
        alice.activates(herald, ability = 0)
        resolveAll()
        expect {
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 2
            alice.library.names.last() shouldBe "Island"
        }
    }
}
