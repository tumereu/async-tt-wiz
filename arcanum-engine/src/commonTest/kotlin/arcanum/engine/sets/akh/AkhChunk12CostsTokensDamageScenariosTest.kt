package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** AKH chunk 12, played: evasion, uncounterable spells, cost changes, tokens and damage. */
class AkhChunk12CostsTokensDamageScenariosTest {
    private val minusOne = CounterKind.PowerToughness(-1, -1)

    private val slitherer = Cards.invent("Dune Slitherer", "{U}", "Creature — Snake Rogue", "This creature can't be blocked.", "1/2")
    private val hoodcat = Cards.invent("Prowling Hoodcat", "{1}{G}{G}", "Creature — Cat Snake", """
        This spell can't be countered.
        Creature spells you control can't be countered.
    """, "4/3")
    private val pecker = Cards.invent("Marrow Pecker", "{3}{B}", "Creature — Bird", """
        This spell costs {3} less to cast if a creature died this turn.
        Flying, deathtouch
    """, "3/2")
    private val blackMonument = Cards.invent("Kemsa's Monument", "{3}", "Legendary Artifact", """
        Black creature spells you cast cost {1} less to cast.
        Whenever you cast a creature spell, each opponent loses 1 life and you gain 1 life.
    """)
    private val serpent = Cards.invent("Rune-Scaled Serpent", "{5}{U}{U}", "Creature — Serpent",
        "This spell costs {1} less to cast for each instant and sorcery card in your graveyard.", "6/5")
    private val redMonument = Cards.invent("Sekhara's Monument", "{3}", "Legendary Artifact", """
        Red creature spells you cast cost {1} less to cast.
        Whenever you cast a creature spell, you may discard a card. If you do, draw a card.
    """)
    private val blueMonument = Cards.invent("Ibisar's Monument", "{3}", "Legendary Artifact", """
        Blue creature spells you cast cost {1} less to cast.
        Whenever you cast a creature spell, target creature an opponent controls doesn't untap during its controller's next untap step.
    """)
    private val whiteMonument = Cards.invent("Bastara's Monument", "{3}", "Legendary Artifact", """
        White creature spells you cast cost {1} less to cast.
        Whenever you cast a creature spell, create a 1/1 white Warrior creature token with vigilance.
    """)
    private val greenMonument = Cards.invent("Kobraxis's Monument", "{3}", "Legendary Artifact", """
        Green creature spells you cast cost {1} less to cast.
        Whenever you cast a creature spell, target creature you control gets +2/+2 and gains trample until end of turn.
    """)
    private val protester = Cards.invent("Damned Protester", "{1}{B}", "Creature — Human",
        "When this creature dies, create a 2/2 black Zombie creature token.", "1/1")
    private val warren = Cards.invent("Scarab Warren", "{2}{B}", "Enchantment",
        "Whenever you put one or more -1/-1 counters on a creature, create that many 1/1 black Insect creature tokens.")
    private val train = Cards.invent("Dromedary Train", "{4}{W}", "Creature — Camel",
        "When this creature enters, if you control a tapped creature, create a 1/1 white Warrior creature token with vigilance.", "3/5")
    private val might = Cards.invent("Ordeal of Might", "{2}{G}", "Enchantment", """
        When this enchantment enters, create a 4/2 green Beast creature token.
        When a Cartouche you control enters, return this enchantment to its owner's hand.
    """)
    private val waste = Cards.invent("Sunbaked Waste", null, "Land — Desert", """
        When this land enters, it deals 1 damage to target player or planeswalker.
        {T}: Add {C}.
    """)
    private val fervor = Cards.invent("Ordeal of Fervor", "{2}{R}", "Enchantment", """
        When this enchantment enters, it deals 3 damage to any target.
        When a Cartouche you control enters, return this enchantment to its owner's hand.
    """)
    private val hurler = Cards.invent("Warblaze Hurler", "{3}{R}", "Creature — Minotaur Warrior",
        "When this creature enters, it deals X damage to target creature an opponent controls, where X is the number of instant and sorcery cards in your graveyard.", "2/3")

    private val ox = Cards.invent("Akh12 Ox", "{1}{W}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Akh12 Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val bat = Cards.invent("Akh12 Bat", "{1}{B}", "Creature — Bat", "Flying", "1/1")
    private val gildedBat = Cards.invent("Akh12 Gilded Bat", "{W}{B}", "Creature — Bat", "Flying", "1/1")
    private val golem = Cards.invent("Akh12 Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val denial = Cards.invent("Akh12 Denial", "{U}", "Instant", "Counter target spell.")
    private val slay = Cards.invent("Akh12 Slay", "{B}", "Instant", "Destroy target creature.")
    private val refresh = Cards.invent("Akh12 Refresh", "{U}", "Instant", "Untap target creature.")
    private val cheer = Cards.invent("Akh12 Cheer", "{W}", "Sorcery", "You gain 1 life.")
    private val blightTwo = Cards.invent("Akh12 Blight", "{B}", "Sorcery", "Put two -1/-1 counters on each creature.")
    private val dart = Cards.invent("Akh12 Dart", "{B}", "Instant", "Put a -1/-1 counter on target creature.")
    private val growth = Cards.invent("Akh12 Growth", "{G}", "Instant", "Put two +1/+1 counters on target creature.")
    private val ascetic = Cards.invent("Akh12 Ascetic", "{1}{B}", "Creature — Human", "Put a -1/-1 counter on this creature: You gain 1 life.", "2/3")
    private val revenant = Cards.invent("Akh12 Revenant", "{1}{B}", "Creature — Spirit", "Persist", "2/2")
    private val blightling = Cards.invent("Akh12 Blightling", "{1}{B}", "Creature — Elemental", "Wither", "2/2")
    private val cartouche = Cards.invent("Akh12 Cartouche", "{G}", "Enchantment — Aura Cartouche", """
        Enchant creature you control
        Enchanted creature gets +1/+1.
    """)
    private val walker = Cards.invent("Akh12 Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")

    /** How many of [count] lands named [land] are tapped. */
    private fun Scenario.tappedLands(land: String, count: Int): Int {
        var tapped = 0
        expect { tapped = List(count) { card(land, it).tapped }.count { it } }
        return tapped
    }

    private fun Scenario.canCast(name: String): Boolean =
        Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(name) }

    // ---- Evasion and spells that can't be countered

    // CR 509.1b: a declaration with the block is illegal
    @Test
    fun slithererCantBeBlocked() = scenario {
        alice.battlefield(slitherer, boar)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(slitherer, boar)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to slitherer) }
        bob.blocks(ox to boar)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 19 }
    }

    // CR 101.2, 113.6, 701.6a: it protects itself on the Stack, before it is on the battlefield; it is still a legal target for the counterspell
    @Test
    fun hoodcatItselfCantBeCountered() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(hoodcat)
        bob.battlefield("Island")
        bob.hand(denial)
        alice.casts(hoodcat)
        alice.passes()
        bob.casts(denial, target = hoodcat)
        playOut()
        expect {
            hoodcat.zone shouldBe Zone.Battlefield
            bob.graveyard has denial
        }
    }

    // CR 101.2, 109.5: Alice's creature spells only: her sorcery is countered
    @Test
    fun hoodcatProtectsOnlyYourCreatureSpells() = scenario {
        alice.battlefield(hoodcat, "Forest", "Forest", "Plains")
        alice.hand(boar, cheer)
        bob.battlefield("Island", "Island")
        bob.hand(denial, denial)
        alice.casts(boar)
        alice.passes()
        bob.casts(denial, target = boar)
        playOut()
        alice.casts(cheer, paying = listOf("Plains"))
        alice.passes()
        bob.casts(denial, target = cheer)
        playOut()
        expect {
            boar.zone shouldBe Zone.Battlefield
            alice.graveyard has cheer
            alice.life shouldBe 20
        }
    }

    // CR 109.5: another player's creature spell isn't one Alice controls
    @Test
    fun hoodcatDoesNotProtectAnOpponentsCreatureSpell() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(hoodcat, "Island")
        alice.hand(denial)
        bob.battlefield("Forest", "Forest")
        bob.hand(boar)
        bob.casts(boar)
        bob.passes()
        alice.casts(denial, target = boar)
        playOut()
        expect { bob.graveyard has boar }
    }

    // ---- Costs

    // CR 601.2f, 700.4: any creature, whoever controlled it; without a death it costs {3}{B}
    @Test
    fun peckerCostsOneBlackAfterAnyCreatureDied() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(pecker, slay)
        bob.battlefield(ox)
        assertFalse(canCast(pecker))
        alice.casts(slay, target = ox)
        playOut()
        assertTrue(canCast(pecker))
        alice.casts(pecker)
        playOut()
        expect {
            pecker.zone shouldBe Zone.Battlefield
            pecker hasKeyword Keyword.Flying.kind
            pecker hasKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 601.2f, 119.3, 102.2: each opponent loses 1 life and Alice gains 1 in all, also for a creature spell that isn't black (3 players)
    @Test
    fun blackMonumentDrainsEachOpponentAndDiscountsBlackOnly() = scenario(players = 3) {
        alice.battlefield(blackMonument, "Swamp", "Plains", "Plains")
        alice.hand(bat, ox)
        alice.casts(bat, paying = listOf("Swamp"))
        playOut()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
        alice.casts(ox)
        playOut()
        assertEquals(2, tappedLands("Plains", 2))
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 601.2f, 118.7a: the reduction takes only generic mana: a white and black {W}{B} spell still costs {W}{B}
    @Test
    fun monumentReducesOnlyGenericMana() = scenario {
        alice.battlefield(blackMonument, whiteMonument, "Swamp", "Plains")
        alice.hand(gildedBat)
        alice.casts(gildedBat)
        assertEquals(1, tappedLands("Swamp", 1))
        assertEquals(1, tappedLands("Plains", 1))
        playOut()
        expect {
            gildedBat.zone shouldBe Zone.Battlefield
            "Warrior Token" hasKeyword Keyword.Vigilance.kind
        }
    }

    // CR 601.2f, 118.7a: two instant or sorcery cards take two; six can't take more than the {5}
    @Test
    fun serpentCostsLessForInstantsAndSorceries() {
        scenario {
            alice.battlefield(*Array(7) { "Island" })
            alice.graveyard(denial, cheer, ox)
            bob.graveyard(cheer)
            alice.hand(serpent)
            alice.casts(serpent)
            assertEquals(5, tappedLands("Island", 7))
        }
        scenario {
            alice.battlefield(*Array(7) { "Island" })
            alice.graveyard(denial, denial, denial, cheer, cheer, slay)
            alice.hand(serpent)
            alice.casts(serpent)
            assertEquals(2, tappedLands("Island", 7))
        }
    }

    // CR 118.12, 601.2i: the trigger resolves before the creature spell; declining draws nothing
    @Test
    fun redMonumentLootsOnlyIfYouDiscard() = scenario {
        alice.battlefield(redMonument, "Forest", "Forest", "Forest", "Forest")
        alice.hand(boar, golem, cheer)
        alice.library("Island", "Island")
        alice.casts(boar)
        playOut(cheer)
        expect {
            alice.graveyard has cheer
            alice.hand has "Island"
            boar.zone shouldBe Zone.Battlefield
        }
        alice.casts(golem)
        playOut(may = false)
        expect {
            alice.hand.size shouldBe 1
            alice.library.size shouldBe 1
            golem.zone shouldBe Zone.Battlefield
        }
    }

    // CR 502.3, 115.1: only an opponent's creature; it stays tapped through its controller's next untap step alone
    @Test
    fun blueMonumentKeepsACreatureTappedForOneUntapStep() = scenario {
        alice.battlefield(blueMonument, golem, "Forest", "Forest")
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        alice.hand(boar)
        bob.battlefield(ox, hoodcat, tapped = true)
        alice.casts(boar)
        assertEquals(setOf(target(ox), target(hoodcat)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            ox.tapped shouldBe true
            hoodcat.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { ox.tapped shouldBe false }
    }

    // CR 603.3d, 601.2i: the creature spell isn't a creature yet, so with no creature the trigger has no target; the next one pumps
    @Test
    fun greenMonumentCantPumpTheCreatureBeingCast() = scenario {
        alice.battlefield(greenMonument, "Forest", "Plains", "Plains")
        alice.hand(boar, ox)
        alice.casts(boar, paying = listOf("Forest"))
        expect { stack.size shouldBe 1 }
        playOut()
        alice.casts(ox)
        playOut(boar)
        expect {
            boar.power shouldBe 4
            boar.toughness shouldBe 4
            boar hasKeyword Keyword.Trample.kind
            ox.power shouldBe 3
        }
    }

    // ---- Tokens

    // CR 603.6c, 603.10a: its controller gets the Zombie
    @Test
    fun protesterLeavesAZombie() = scenario {
        alice.battlefield("Swamp")
        alice.hand(slay)
        bob.battlefield(protester)
        alice.casts(slay, target = protester)
        playOut()
        expect {
            bob.graveyard has protester
            bob.battlefield has "Zombie Token"
            "Zombie Token".power shouldBe 2
            "Zombie Token".colors shouldBe listOf(Color.Black)
        }
    }

    // CR 603.2c, 122.6: two counters on each of three creatures (one of them a 2/2 dying of it, one an opponent's) are three triggers of two Insects
    @Test
    fun warrenCountsTheCountersOnEachCreature() = scenario(players = 3) {
        alice.battlefield(warren, ox, "Swamp")
        bob.battlefield(boar)
        carol.battlefield(hoodcat)
        alice.hand(blightTwo)
        alice.casts(blightTwo)
        playOut()
        expect {
            tokens("Insect Token").size shouldBe 6
            bob.graveyard has boar
            card("Insect Token").power shouldBe 1
            card("Insect Token").colors shouldBe listOf(Color.Black)
        }
    }

    // CR 118.3, 122.6: a counter put as a cost is put by the player who pays; +1/+1 counters and an opponent's -1/-1 counters don't count
    @Test
    fun warrenSeesCostsButNotOtherCountersOrPlayers() = scenario {
        alice.battlefield(warren, ascetic, ox, "Forest")
        alice.hand(growth)
        bob.battlefield("Swamp")
        bob.hand(dart)
        alice.activates(ascetic)
        playOut()
        expect { tokens("Insect Token").size shouldBe 1 }
        alice.casts(growth, target = ox)
        playOut()
        alice.passes()
        bob.casts(dart, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Battlefield
            tokens("Insect Token").size shouldBe 1
        }
    }

    // CR 122.6a, 702.79a: Bob's creature enters with the counter its controller Bob puts on it, though Alice's spell killed it
    @Test
    fun warrenDoesNotSeeAnOpponentsPersist() = scenario {
        alice.battlefield(warren, "Swamp")
        bob.battlefield(revenant)
        alice.hand(slay)
        alice.casts(slay, target = revenant)
        playOut()
        expect {
            bob.battlefield has revenant
            revenant.counters(minusOne) shouldBe 1
            tokens("Insect Token").size shouldBe 0
        }
    }

    // CR 122.6a, 702.79a: a creature entering under Alice's control with the counter: she puts it
    @Test
    fun warrenSeesItsControllersPersist() = scenario {
        alice.battlefield(warren, revenant, "Swamp")
        alice.hand(slay)
        alice.casts(slay, target = revenant)
        playOut()
        expect {
            revenant.counters(minusOne) shouldBe 1
            tokens("Insect Token").size shouldBe 1
        }
    }

    // CR 702.80a: the counters of wither damage are put by the source's controller
    @Test
    fun warrenSeesWitherDamage() = scenario {
        alice.battlefield(warren, blightling)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(blightling)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to blightling)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            ox.counters(minusOne) shouldBe 2
            tokens("Insect Token").size shouldBe 2
        }
    }

    // CR 603.4: checked as it enters (an opponent's tapped creature doesn't count) and again as the trigger resolves
    @Test
    fun trainNeedsATappedCreatureOfYours() {
        scenario {
            alice.battlefield(*Array(5) { "Plains" })
            alice.battlefield(boar)
            bob.battlefield(ox, tapped = true)
            alice.hand(train)
            alice.casts(train)
            playOut()
            expect { tokens("Warrior Token").size shouldBe 0 }
        }
        scenario {
            alice.battlefield(*Array(5) { "Plains" })
            alice.battlefield(boar, tapped = true)
            alice.hand(train)
            alice.casts(train)
            playOut()
            expect {
                tokens("Warrior Token").size shouldBe 1
                "Warrior Token" hasKeyword Keyword.Vigilance.kind
            }
        }
        scenario {
            alice.battlefield(*Array(5) { "Plains" })
            alice.battlefield(boar, tapped = true)
            bob.battlefield("Island")
            bob.hand(refresh)
            alice.hand(train)
            alice.casts(train)
            allPass()
            expect { stack.size shouldBe 1 }
            alice.passes()
            bob.casts(refresh, target = boar)
            playOut()
            expect { tokens("Warrior Token").size shouldBe 0 }
        }
    }

    // CR 603.6a, 400.3: the Beast stays; the Ordeal returns to its owner's hand as a Cartouche its controller controls enters, and can be cast again
    @Test
    fun mightReturnsWithACartouche() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(might, cartouche)
        alice.casts(might)
        playOut()
        expect {
            "Beast Token".power shouldBe 4
            "Beast Token".toughness shouldBe 2
        }
        alice.casts(cartouche, target = "Beast Token")
        playOut()
        expect {
            alice.hand has might
            "Beast Token".power shouldBe 5
        }
        alice.casts(might)
        playOut()
        expect { tokens("Beast Token").size shouldBe 2 }
    }

    // ---- Damage

    // CR 115.4, 120.3c: any target, a planeswalker included; an opponent's Cartouche doesn't return it
    @Test
    fun fervorHitsAPlaneswalkerAndStaysForAnOpponentsCartouche() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(fervor)
        bob.battlefield(boar, "Forest")
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand(cartouche)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.casts(fervor)
        playOut(walker)
        expect { walker.counters(CounterKind.Loyalty) shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(cartouche, target = boar)
        playOut()
        expect {
            boar.power shouldBe 3
            fervor.zone shouldBe Zone.Battlefield
        }
    }

    // CR 305.1, 603.6a, 115.1: playing the land triggers; a player or planeswalker, never a creature
    @Test
    fun wasteDealsOneToAPlayerOrPlaneswalker() = scenario(players = 3) {
        alice.hand(waste)
        bob.battlefield(ox)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.plays(waste)
        assertEquals(setOf(target("alice"), target("bob"), target("carol"), target(walker)), decision<Decision.Targets>().options.toSet())
        targets("carol")
        playOut()
        expect {
            carol.life shouldBe 19
            waste.tapped shouldBe false
        }
    }

    // CR 608.2h: X is counted as the trigger resolves: the instant Alice casts in response is in her graveyard by then (2 + 1 = 3)
    @Test
    fun hurlerCountsAsItsTriggerResolves() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Island")
        alice.graveyard(cheer, slay, boar)
        alice.hand(hurler, refresh)
        bob.battlefield(ox, hoodcat)
        bob.graveyard(cheer)
        alice.casts(hurler, paying = listOf("Mountain", "Mountain", "Mountain", "Mountain"))
        allPass()
        assertEquals(setOf(target(ox), target(hoodcat)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        alice.casts(refresh, target = hurler)
        playOut()
        expect { bob.graveyard has ox }
    }
}
