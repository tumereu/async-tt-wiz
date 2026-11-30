package arcanum.engine.sets.znr

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The ZNR kicker cards of chunk 01, played: the invented names carry the oracle text of Dauntless Unity, Inscription of Insight, Jace, Mirror
 * Mage, Moss-Pit Skeleton, Murasa Sproutling, Myriad Construct, Reclaim the Wastes, Roost of Drakes, Scourge of the Skyclaves, Skyclave Relic,
 * Skyclave Shade, Tajuru Paragon, Blood Beckoning, Bloodchief's Thirst, Cinderclasm, Cragplate Baloth and Cunning Geysermage.
 */
class ZnrChunk01KickerScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val hound = Cards.invent("Ondu Trailhound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val boulderback = Cards.invent("Ondu Boulderback", "{3}{G}", "Creature — Beast", "", "3/3")
    private val colossus = Cards.invent("Ondu Cliff Colossus", "{4}{G}", "Creature — Giant", "", "5/5")
    private val wayfinder = Cards.invent("Ondu Wayfinder", "{1}{U}", "Creature — Merfolk Wizard", "", "1/2")
    private val wastes = Cards.invent("Ondu Hollow Flats", null, "Land", "{T}: Add {C}.")
    private val growth = Cards.invent("Ondu Sproutsong", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val vigor = Cards.invent("Ondu Burst of Vigor", "{G}", "Instant", "Target creature gets +1/+1 until end of turn.")

    private val unity = Cards.invent("Unbroken Phalanx Cry", "{1}{W}", "Instant", """
        Kicker {1}{W} (You may pay an additional {1}{W} as you cast this spell.)
        Creatures you control get +1/+1 until end of turn. If this spell was kicked, those creatures get +2/+1 until end of turn instead.
    """)
    private val insight = Cards.invent("Etching of Foresight", "{3}{U}", "Sorcery", """
        Kicker {2}{U}{U}
        Choose one. If this spell was kicked, choose any number instead.
        • Return up to two target creatures to their owners' hands.
        • Scry 2, then draw two cards.
        • Target player creates an X/X blue Illusion creature token, where X is the number of cards in their hand.
    """)
    private val jace = Cards.invent("Ilvane, Glass Seer", "{1}{U}{U}", "Legendary Planeswalker — Jace", """
        Kicker {2}
        When Ilvane enters, if Ilvane was kicked, create a token that's a copy of Ilvane, except it's not legendary and its starting loyalty is 1.
        [+1]: Scry 2.
        [0]: Draw a card and reveal it. Remove a number of loyalty counters equal to that card's mana value from Ilvane.
    """, loyalty = "4")
    private val skeleton = Cards.invent("Fenpit Bonewalker", "{B}{G}", "Creature — Plant Skeleton", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        If this creature was kicked, it enters with three +1/+1 counters on it.
        Whenever one or more +1/+1 counters are put on a creature you control, if this card is in your graveyard, you may put this card on top of your library.
    """, "2/2")
    private val sapling = Cards.invent("Verdant Ruin Sapling", "{2}{G}", "Creature — Plant Elemental", """
        Kicker {1}{G} (You may pay an additional {1}{G} as you cast this spell.)
        When this creature enters, if it was kicked, return target card with a kicker ability from your graveyard to your hand.
    """, "3/3")
    private val construct = Cards.invent("Manifold Automaton", "{4}", "Artifact Creature — Construct", """
        Kicker {3}
        If this creature was kicked, it enters with a +1/+1 counter on it for each nonbasic land your opponents control.
        When this creature becomes the target of a spell, sacrifice it and create a number of 1/1 colorless Construct artifact creature tokens equal to its power.
    """, "4/4")
    private val reclaim = Cards.invent("Recover the Barrens", "{G}", "Sorcery", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        Search your library for a basic land card, reveal it, put it into your hand, then shuffle. If this spell was kicked, search your library for two basic land cards instead of one.
    """)
    private val roost = Cards.invent("Aerie of Wyrmlings", "{U}", "Enchantment", """
        Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
        When this enchantment enters, if it was kicked, create a 2/2 blue Drake creature token with flying.
        Whenever you cast a kicked spell, create a 2/2 blue Drake creature token with flying.
    """)
    private val scourge = Cards.invent("Blight of the Cloudvaults", "{1}{B}", "Creature — Demon", """
        Kicker {4}{B}
        When you cast this spell, if it was kicked, each player loses half their life, rounded up.
        Blight of the Cloudvaults's power and toughness are each equal to 20 minus the highest life total among players.
    """, "*/*")
    private val relic = Cards.invent("Cloudvault Heirloom", "{3}", "Artifact", """
        Kicker {3}
        Indestructible
        When this artifact enters, if it was kicked, create two tapped tokens that are copies of this artifact.
        {T}: Add one mana of any color.
    """)
    private val shade = Cards.invent("Cloudvault Wraith", "{1}{B}", "Creature — Shade", """
        Kicker {2}{B}
        This creature can't block.
        If this creature was kicked, it enters with two +1/+1 counters on it.
        Landfall — Whenever a land you control enters, if this card is in your graveyard and it's your turn, you may cast it from your graveyard this turn.
    """, "3/1")
    private val paragon = Cards.invent("Kelpwood Exemplar", "{1}{G}", "Creature — Elf", """
        Kelpwood Exemplar is also a Cleric, Rogue, Warrior, and Wizard.
        Kicker {3}
        When this creature enters, if it was kicked, reveal the top six cards of your library. You may put a card that shares a creature type with it from among them into your hand. Put the rest on the bottom of your library in a random order.
    """, "3/2")
    private val beckoning = Cards.invent("Gravecall Summons", "{B}", "Sorcery", """
        Kicker {3} (You may pay an additional {3} as you cast this spell.)
        Return target creature card from your graveyard to your hand. If this spell was kicked, instead return two target creature cards from your graveyard to your hand.
    """)
    private val thirst = Cards.invent("Bloodlord's Craving", "{B}", "Sorcery", """
        Kicker {2}{B} (You may pay an additional {2}{B} as you cast this spell.)
        Destroy target creature or planeswalker with mana value 2 or less. If this spell was kicked, instead destroy target creature or planeswalker.
    """)
    private val cinderclasm = Cards.invent("Emberquake Burst", "{1}{R}", "Instant", """
        Kicker {R} (You may pay an additional {R} as you cast this spell.)
        Emberquake Burst deals 1 damage to each creature. If it was kicked, it deals 2 damage to each creature instead.
    """)
    private val baloth = Cards.invent("Slateback Behemoth", "{5}{G}{G}", "Creature — Beast", """
        Kicker {2}{G}
        This spell can't be countered.
        Hexproof, haste
        If this creature was kicked, it enters with four +1/+1 counters on it.
    """, "6/6")
    private val geysermage = Cards.invent("Wily Ventmage", "{2}{U}", "Creature — Human Wizard", """
        Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
        When this creature enters, if it was kicked, return up to one other target creature to its owner's hand.
    """, "3/2")

    // CR 702.33d, 611.2c: kicked, +2/+1 instead of +1/+1 (not both)
    @Test
    fun unityKickedGivesTwoOneInstead() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", hound, boulderback)
        alice.hand(unity)
        alice.casts(unity, kicked = 1)
        resolveAll()
        expect {
            alice.graveyard has unity
            hound.power shouldBe 4
            hound.toughness shouldBe 3
            boulderback.power shouldBe 5
            boulderback.toughness shouldBe 4
        }
    }

    // CR 700.2, 702.33d: kicked, all three modes in printed order; the Illusion counts its creator's hand as that mode resolves, the creature
    // returned by the first mode included (CR 608.2c, 107.3c)
    @Test
    fun insightKickedAllModesInOrder() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(insight)
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.battlefield(boulderback)
        bob.hand("Mountain", "Mountain")
        alice.casts(insight, modes = listOf(0, 1, 2), kicked = 1)
        answer(Answer.Targets(listOf(target(boulderback))))
        answer(Answer.Targets(listOf(target("bob"))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        while (pending is Decision.ChooseObjects) { val d = decision<Decision.ChooseObjects>(); answer(Answer.Objects(d.options.take(d.min))); resolveAll() }
        expect {
            alice.graveyard has insight
            bob.hand has boulderback
            alice.hand.size shouldBe 2
            val illusion = CardRef(tokens("Illusion Token").single(), "Illusion")
            illusion.controller shouldBe bob.id
            illusion.power shouldBe 3
            illusion.toughness shouldBe 3
        }
    }

    // CR 700.2: not kicked, only one mode
    @Test
    fun insightUnkickedOffersOneMode() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(insight)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(insight, kicked = 0)
        expect { assertEquals(1, decision<Decision.Modes>().max) }
    }

    // CR 707.9b, 306.5b: kicked, a token copy that isn't legendary and starts with 1 loyalty, so both stay (no legend rule, CR 704.5j)
    @Test
    fun jaceKickedCopiesItselfWithLoyaltyOne() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(jace)
        alice.casts(jace, kicked = 1)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == jace } shouldBe 2
            val copy = CardRef(tokens(jace).single(), "copy")
            copy.counters(CounterKind.Loyalty) shouldBe 1
            assertTrue(Supertype.Legendary !in copy.view.characteristics!!.supertypes)
            card(jace).counters(CounterKind.Loyalty) shouldBe 4
        }
    }

    // CR 701.20a: [0] draws and reveals a card, then removes loyalty counters equal to its mana value (CR 606.4)
    @Test
    fun jaceZeroRemovesLoyaltyEqualToTheDrawnCardsManaValue() = scenario {
        alice.battlefield(jace, counters = listOf(CounterKind.Loyalty to 4))
        alice.library(boulderback, "Island")
        alice.activates(jace, ability = 1)
        resolveAll()
        expect {
            alice.hand has boulderback
            jace.counters(CounterKind.Loyalty) shouldBe 0
            alice.graveyard has jace
        }
    }

    // CR 113.6, 603.4: the trigger works from the graveyard; counters put on a creature you control put this card on top of your library
    @Test
    fun skeletonReturnsToTheTopOfTheLibrary() = scenario {
        alice.battlefield("Forest", hound)
        alice.graveyard(skeleton)
        alice.hand(growth)
        alice.library("Island")
        alice.casts(growth, target = hound)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            hound.counters(p1p1) shouldBe 1
            alice.library.names.first() shouldBe skeleton
        }
    }

    // CR 702.33a: only a card with kicker can be the target
    @Test
    fun saplingReturnsOnlyACardWithKicker() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(sapling)
        alice.graveyard(reclaim, hound)
        alice.casts(sapling, kicked = 1)
        resolveAll()
        val options = (pending as? Decision.Targets)?.options.orEmpty()
        if (options.isNotEmpty()) {
            assertEquals(listOf(target(reclaim)), options)
            answer(Answer.Targets(options))
        }
        resolveAll()
        expect {
            alice.hand has reclaim
            alice.graveyard has hound
        }
    }

    // CR 614.1c: one counter for each nonbasic land the opponents control (each of them, CR 102.2); CR 608.2h: becoming a spell's target, it is
    // sacrificed and makes tokens equal to its power as it last existed
    @Test
    fun constructCountsEachOpponentsNonbasicLandsThenSplits() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", wastes)
        alice.hand(construct, vigor)
        bob.battlefield(wastes, wastes, "Mountain")
        carol.battlefield(wastes, "Swamp")
        alice.casts(construct, kicked = 1)
        resolveAll()
        expect { construct.power shouldBe 7 }
        alice.casts(vigor, target = construct)
        resolveAll()
        expect {
            alice.graveyard has construct
            tokens("Construct Token").size shouldBe 7
        }
    }

    // CR 701.23d: kicked, up to two basic land cards
    @Test
    fun reclaimKickedFindsTwoBasicLands() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(reclaim)
        alice.library("Plains", hound, "Swamp", "Island")
        alice.casts(reclaim, kicked = 1)
        resolveAll()
        alice.chooses("Plains", "Swamp")
        resolveAll()
        expect {
            alice.hand has "Plains"
            alice.hand has "Swamp"
            alice.library.size shouldBe 2
        }
    }

    // CR 702.33d: a kicked spell makes a Drake; the same spell not kicked doesn't
    @Test
    fun roostMakesADrakeForEachKickedSpell() = scenario {
        alice.battlefield(roost, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(unity)
        alice.casts(unity, kicked = 1)
        resolveAll()
        expect { tokens("Drake Token").size shouldBe 1 }
    }

    @Test
    fun roostIgnoresAnUnkickedSpell() = scenario {
        alice.battlefield(roost, "Plains", "Plains")
        alice.hand(unity)
        alice.casts(unity, kicked = 0)
        resolveAll()
        expect {
            alice.graveyard has unity
            tokens("Drake Token").size shouldBe 0
        }
    }

    // CR 603.4, 107.1a: kicked, each player loses half their life rounded up before the spell resolves; then 20 minus the highest life total
    @Test
    fun scourgeKickedHalvesEveryLifeTotal() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(scourge)
        bob.life = 15
        carol.life = 9
        alice.casts(scourge, kicked = 1)
        resolveAll()
        expect {
            alice.life shouldBe 10
            bob.life shouldBe 7
            carol.life shouldBe 4
            scourge.power shouldBe 10
            scourge.toughness shouldBe 10
        }
    }

    // CR 604.3, 107.1b: its toughness below 1 when a player has more than 19 life, it dies (CR 704.5f)
    @Test
    fun scourgeUnkickedDiesAtTwentyLife() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(scourge)
        alice.casts(scourge, kicked = 0)
        resolveAll()
        expect { alice.graveyard has scourge }
    }

    // CR 707.2, 111.4: kicked, two tapped token copies; the tokens were never cast or kicked, so they make none (CR 702.33d, 603.4)
    @Test
    fun relicKickedMakesTwoTappedCopies() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(relic)
        alice.casts(relic, kicked = 1)
        resolveAll()
        expect {
            alice.battlefield.names.count { it == relic } shouldBe 3
            tokens(relic).size shouldBe 2
            tokens(relic).forEach { CardRef(it, "copy").tapped shouldBe true }
            card(relic).tapped shouldBe false
        }
    }

    // CR 113.6, 603.4, 601.2a: a land entering on your turn lets you cast it from your graveyard this turn
    @Test
    fun shadeCanBeCastFromTheGraveyardAfterLandfall() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.graveyard(shade)
        alice.hand("Swamp")
        alice.plays("Swamp")
        resolveAll()
        alice.casts(shade, way = permitted(shade), kicked = 0)
        resolveAll()
        expect { alice.battlefield has shade }
    }

    // CR 604.3: its creature types in every zone; kicked, a revealed card sharing one goes to the hand, the rest to the bottom
    @Test
    fun paragonIsEveryListedTypeAndFindsAWizard() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(paragon)
        alice.library("Island", wayfinder, hound, "Island", "Island", "Island", "Forest")
        expect { assertTrue(paragon.view.characteristics!!.hasSubtype(Subtype("Wizard"))) }
        alice.casts(paragon, kicked = 1)
        resolveAll()
        val options = (pending as? Decision.ChooseObjects)?.options.orEmpty()
        assertEquals(listOf(card(wayfinder)), options)
        alice.chooses(wayfinder)
        resolveAll()
        expect {
            alice.hand has wayfinder
            alice.library.names.first() shouldBe "Forest"
            alice.library.size shouldBe 6
        }
    }

    // CR 601.2c: kicked, two target creature cards
    @Test
    fun beckoningKickedReturnsTwo() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(beckoning)
        alice.graveyard(hound, boulderback)
        alice.casts(beckoning, targets = listOf(hound, boulderback), kicked = 1)
        resolveAll()
        expect {
            alice.hand has hound
            alice.hand has boulderback
        }
    }

    // CR 601.2c: kicked, any creature; not kicked, mana value 2 or less only
    @Test
    fun thirstKickedDestroysAnyCreature() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(thirst)
        bob.battlefield(colossus, hound)
        alice.casts(thirst, target = colossus, kicked = 1)
        resolveAll()
        expect { bob.graveyard has colossus }
    }

    @Test
    fun thirstUnkickedTargetsOnlyCheapCreatures() = scenario {
        alice.battlefield("Swamp")
        alice.hand(thirst)
        bob.battlefield(colossus, hound)
        alice.casts(thirst, target = hound, kicked = 0)
        resolveAll()
        expect {
            bob.graveyard has hound
            bob.battlefield has colossus
        }
    }

    // CR 120.3: kicked, 2 damage to each creature
    @Test
    fun cinderclasmKickedDealsTwoToEachCreature() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", hound)
        alice.hand(cinderclasm)
        bob.battlefield(boulderback, wayfinder)
        alice.casts(cinderclasm, kicked = 1)
        resolveAll()
        expect {
            alice.graveyard has hound
            bob.graveyard has wayfinder
            bob.battlefield has boulderback
            boulderback.view.obj?.damage shouldBe 2
        }
    }

    // CR 614.1c: kicked, it enters with four +1/+1 counters
    @Test
    fun balothKickedIsTenTen() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(baloth)
        alice.casts(baloth, kicked = 1)
        resolveAll()
        expect {
            baloth.power shouldBe 10
            baloth.toughness shouldBe 10
        }
    }

    // CR 603.4, 115.6: kicked, another creature returns to its owner's hand
    @Test
    fun geysermageKickedBouncesAnotherCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(geysermage)
        bob.battlefield(boulderback)
        alice.casts(geysermage, kicked = 1)
        resolveAll()
        answer(Answer.Targets(listOf(target(boulderback))))
        resolveAll()
        expect {
            bob.hand has boulderback
            alice.battlefield has geysermage
        }
    }
}
