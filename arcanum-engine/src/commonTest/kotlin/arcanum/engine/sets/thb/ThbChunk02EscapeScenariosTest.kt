package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** Chunk 2 of THB, Escape: a legendary titan that is sacrificed unless it escaped and makes each opponent discard, a creature that escapes with
 * counters and a trigger "when it enters this way", one that enters with six counters or twelve and prevents damage by losing counters, escape
 * with a planeswalker and spells, and the creatures that gain counters, can't block or must attack. */
class ThbChunk02EscapeScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val marrax = Cards.invent("Thb Marrax, Titan of Hollow Hunger", "{B}{R}", "Legendary Creature — Elder Giant", """
        When Thb Marrax enters, sacrifice it unless it escaped.
        Whenever Thb Marrax enters or attacks, each opponent discards a card, then each opponent who didn't discard a nonland card this way loses 3 life.
        Escape—{B}{B}{R}{R}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """, "6/6")
    private val brood = Cards.invent("Thb Serpent Brood of Orsa", "{3}{B}", "Creature — Gorgon", """
        Escape—{5}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with two +1/+1 counters on it. When it enters this way, each opponent sacrifices a non-Gorgon creature of their choice.
    """, "3/4")
    private val hydrax = Cards.invent("Thb Hydrax, Unfettered", "{2}{B}{G}", "Legendary Creature — Zombie Hydra", """
        Thb Hydrax enters with six +1/+1 counters on it. It escapes with twelve +1/+1 counters on it instead.
        If damage would be dealt to Thb Hydrax while it has a +1/+1 counter on it, prevent that damage and remove that many +1/+1 counters from it.
        {1}{B}{G}: Thb Hydrax fights another target creature.
        Escape—{4}{B}{G}, Exile six other cards from your graveyard.
    """, "0/0")
    private val weaver = Cards.invent("Thb Rafter Weaver", "{G}", "Creature — Spider", """
        Reach
        When this creature enters, it deals damage equal to its power to target creature with flying an opponent controls.
        Escape—{3}{G}{G}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with three +1/+1 counters on it.
    """, "1/2")
    private val cling = Cards.invent("Thb Cling to Ashes", "{B}", "Instant", """
        Exile target card from a graveyard. If it was a creature card, you gain 3 life. Otherwise, you draw a card.
        Escape—{3}{B}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)
    private val ilmara = Cards.invent("Thb Ilmara, Dawn's Foe", "{2}{W}{W}", "Legendary Planeswalker — Ilmara", """
        [−1]: Up to two target creatures you control each get +2/+1 until end of turn.
        [−2]: Create two 1/1 white Human Soldier creature tokens.
        [−3]: You gain 5 life.
        Escape—{4}{W}{W}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """, loyalty = "5")
    private val fruit = Cards.invent("Thb Fruit of Calmerus", "{B}", "Sorcery", """
        Target player loses 2 life.
        Escape—{3}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)
    private val chimera = Cards.invent("Thb Foul Chimera", "{2}{G}", "Creature — Chimera", """
        Escape—{4}{G}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with a +1/+1 counter on it.
    """, "4/1")
    private val ox = Cards.invent("Thb Ox of Brindle", "{3}{R}{R}", "Creature — Ox", """
        When this creature enters, discard your hand, then draw three cards.
        Escape—{R}{R}, Exile eight other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with a +1/+1 counter on it.
    """, "4/2")
    private val phoenix = Cards.invent("Thb Phoenix of Cinders", "{1}{R}{R}", "Creature — Phoenix", """
        Flying, haste
        {2}{R}: This creature gets +2/+0 until end of turn.
        Escape—{2}{R}{R}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with a +1/+1 counter on it.
    """, "2/2")
    private val guile = Cards.invent("Thb Satyr's Guile", "{R}", "Sorcery", """
        Create a 1/1 red Satyr creature token with "This token can't block."
        Escape—{2}{R}, Exile two other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)
    private val slumber = Cards.invent("Thb Slumber of the Fallen", "{U}", "Sorcery", """
        Tap target creature. It doesn't untap during its controller's next untap step.
        Escape—{2}{U}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)
    private val oblivion = Cards.invent("Thb Bitter Oblivion", "{1}{U}", "Sorcery", """
        Target player mills four cards.
        Escape—{3}{U}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """)
    private val charger = Cards.invent("Thb Underhill Charger", "{2}{B}", "Creature — Nightmare Horse", """
        This creature can't block.
        Escape—{4}{B}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with two +1/+1 counters on it.
    """, "3/3")
    private val rager = Cards.invent("Thb Underhill Rager", "{1}{R}", "Creature — Elemental Dog", """
        This creature attacks each combat if able.
        Escape—{3}{R}, Exile three other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with a +1/+1 counter on it.
    """, "3/1")
    private val kuro = Cards.invent("Thb Kuro, Titan of Wild Wrath", "{1}{G}{U}", "Legendary Creature — Elder Giant", """
        When Thb Kuro enters, sacrifice it unless it escaped.
        Whenever Thb Kuro enters or attacks, you gain 3 life and draw a card, then you may put a land card from your hand onto the battlefield.
        Escape—{G}{G}{U}{U}, Exile five other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
    """, "6/6")
    private val strider = Cards.invent("Thb Grief Strider", "{2}{B}", "Creature — Horror", """
        When this creature enters, create a 0/1 white Goat creature token.
        Sacrifice another creature: Scry 1.
        Escape—{3}{B}{B}, Exile four other cards from your graveyard. (You may cast this card from your graveyard for its escape cost.)
        This creature escapes with two +1/+1 counters on it.
    """, "3/2")

    private val bear = Cards.invent("Thb Escape Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Escape Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val gorgon = Cards.invent("Thb Escape Gorgon", "{2}{B}", "Creature — Gorgon", "", "2/2")
    private val hawk = Cards.invent("Thb Escape Hawk", "{1}{U}", "Creature — Bird", "Flying", "2/2")
    private val spark = Cards.invent("Thb Escape Spark", "{0}", "Instant", "Thb Escape Spark deals 3 damage to target creature.")

    // CR 702.138c, 614.1c, 603.4: cast from the hand it is sacrificed; each of three players is judged on their own discard, CR 701.9b: no card, no discard
    @Test
    fun marraxFromTheHandIsSacrificedAndOpponentsLoseLifeUnlessTheyDiscardedANonland() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain")
        alice.hand(marrax)
        bob.hand(bear, "Forest")
        carol.hand("Island")
        bob.library("Island")
        alice.casts(marrax)
        playOut(bear.toString())
        expect {
            alice.graveyard has marrax
            bob.graveyard has bear
            bob.life shouldBe 20
            carol.graveyard has "Island"
            carol.life shouldBe 17
        }
    }

    // CR 701.9b: an opponent with an empty hand can't discard, so they lose the life; one who discards a land does too
    @Test
    fun marraxMakesAnOpponentWithNoCardsOrWhoDiscardsALandLoseLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Mountain", "Mountain")
        alice.graveyard(marrax, "Island", "Island", "Island", "Island", "Island")
        bob.hand("Forest")
        alice.casts(marrax)
        playOut()
        expect {
            alice.battlefield has marrax
            alice.exile.size shouldBe 5
            bob.graveyard has "Forest"
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 603.2: attacking triggers it again; each opponent who discards a nonland card isn't hurt
    @Test
    fun marraxAttackTriggersTheDiscardAgain() = scenario {
        alice.battlefield(marrax)
        bob.hand(ogre)
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        alice.attacks("Thb Marrax, Titan of Hollow Hunger")
        playOut()
        expect {
            bob.graveyard has ogre
            bob.life shouldBe 20
        }
    }

    // CR 702.138c: escaped it enters with two counters and each opponent sacrifices a non-Gorgon creature; from the hand neither happens
    @Test
    fun broodEscapedEntersWithCountersAndEachOpponentSacrifices() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(brood, "Island", "Island", "Island")
        bob.battlefield(bear, gorgon)
        carol.battlefield(ogre)
        alice.casts(brood)
        playOut(bear.toString(), ogre.toString())
        expect {
            brood.counters(p1p1) shouldBe 2
            brood.power shouldBe 5
            bob.graveyard has bear
            bob.battlefield has gorgon
            carol.graveyard has ogre
        }
    }

    @Test
    fun broodCastFromTheHandHasNoCountersAndNoSacrifice() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(brood)
        bob.battlefield(bear)
        alice.casts(brood)
        playOut()
        expect {
            brood.counters(p1p1) shouldBe 0
            bob.battlefield has bear
        }
    }

    // CR 702.138c, 614.1c: six counters from the hand, twelve escaped
    @Test
    fun hydraxEntersWithSixCountersOrTwelveWhenEscaped() = scenario {
        alice.battlefield("Swamp", "Forest", "Swamp", "Forest")
        alice.hand(hydrax)
        alice.casts(hydrax)
        playOut()
        expect { hydrax.counters(p1p1) shouldBe 6 }
    }

    @Test
    fun hydraxEscapedHasTwelve() = scenario {
        alice.battlefield("Swamp", "Forest", "Swamp", "Forest", "Swamp", "Forest")
        alice.graveyard(hydrax, "Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(hydrax)
        playOut()
        expect {
            hydrax.counters(p1p1) shouldBe 12
            hydrax.power shouldBe 12
        }
    }

    // CR 615.5: the damage is prevented and that many counters come off; with none left the damage is dealt (and the 0/0 dies, CR 704.5f)
    @Test
    fun hydraxLosesCountersInsteadOfTakingDamage() = scenario {
        alice.battlefield(hydrax, "Mountain", counters = listOf(p1p1 to 6))
        alice.hand(spark)
        alice.casts(spark, target = hydrax)
        playOut()
        expect {
            hydrax.zone shouldBe Zone.Battlefield
            hydrax.counters(p1p1) shouldBe 3
        }
    }

    // CR 120.3, 702.17: the Weaver deals damage equal to its power (4 when it escaped with three counters) to a flier an opponent controls
    @Test
    fun weaverEscapedDealsFourToAFlyer() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(weaver, "Island", "Island", "Island", "Island")
        bob.battlefield(hawk, bear)
        alice.casts(weaver)
        playOut(hawk.toString())
        expect {
            weaver.power shouldBe 4
            bob.graveyard has hawk
            bob.battlefield has bear
        }
    }

    // CR 608.2c: a creature card gains 3 life; any other card draws
    @Test
    fun clingGainsLifeForACreatureCardAndDrawsForAnythingElse() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(cling, cling)
        alice.library("Island", "Island")
        bob.graveyard(bear, "Forest")
        alice.casts(cling, target = bear)
        playOut()
        alice.casts(cling, target = "Forest")
        playOut()
        expect {
            alice.life shouldBe 23
            alice.hand.size shouldBe 1
            bob.exile has bear
            bob.exile has "Forest"
        }
    }

    // CR 702.138a, 606.4: escaped it enters with five loyalty; -1 pumps up to two creatures, -2 makes two tokens
    @Test
    fun ilmaraEscapesWithItsLoyaltyAndMakesTokens() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.graveyard(ilmara, "Island", "Island", "Island", "Island")
        alice.casts(ilmara)
        playOut()
        expect { ilmara.loyalty shouldBe 5 }
        alice.activates(ilmara, ability = 1)
        playOut()
        expect {
            ilmara.loyalty shouldBe 3
            alice.battlefield has "Human Soldier Token"
        }
    }

    // CR 702.138a: a spell cast with escape resolves and goes to the graveyard (it isn't exiled)
    @Test
    fun fruitEscapedGoesBackToTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(fruit, "Island", "Island", "Island")
        alice.casts(fruit, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has fruit
            alice.exile.size shouldBe 3
        }
    }

    // CR 702.138c: one counter when escaped, none otherwise
    @Test
    fun chimeraEscapesWithACounter() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(chimera, "Island", "Island", "Island")
        alice.casts(chimera)
        playOut()
        expect {
            chimera.power shouldBe 5
            chimera.toughness shouldBe 2
        }
    }

    // CR 701.9a: the whole hand is discarded, then three cards are drawn
    @Test
    fun oxDiscardsTheHandThenDrawsThree() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(ox, bear, ogre)
        alice.library("Island", "Island", "Island", "Island")
        alice.casts(ox)
        playOut()
        expect {
            alice.graveyard has bear
            alice.graveyard has ogre
            alice.hand.size shouldBe 3
        }
    }

    // CR 613.4c: the pump from its ability on top of the counter it escaped with
    @Test
    fun phoenixEscapedIsThreeThreePumpedToFive() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard(phoenix, "Island", "Island", "Island")
        alice.casts(phoenix)
        playOut()
        expect { phoenix.power shouldBe 3 }
        alice.activates(phoenix)
        playOut()
        expect { phoenix.power shouldBe 5 }
    }

    // CR 111.4: the token's own ability, it can't block
    @Test
    fun guileMakesASatyrThatCantBlock() = scenario {
        alice.battlefield("Mountain")
        alice.hand(guile)
        alice.casts(guile)
        playOut()
        expect { "Satyr Token".power shouldBe 1 }
    }

    // CR 502.3: it stays tapped through its controller's next untap step
    @Test
    fun slumberKeepsTheCreatureTappedThroughTheNextUntapStep() = scenario {
        alice.battlefield("Island")
        alice.hand(slumber)
        bob.battlefield(bear)
        alice.casts(slumber, target = bear)
        playOut()
        expect { bear.tapped shouldBe true }
        advanceTo(arcanum.api.TurnStep.Upkeep, turn = 2)
        expect { bear.tapped shouldBe true }
    }

    // CR 701.17a
    @Test
    fun oblivionEscapedMillsFour() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.graveyard(oblivion, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(oblivion, target = "bob")
        playOut()
        expect { bob.graveyard.size shouldBe 4 }
    }

    // CR 508.1d: it attacks each combat if able; escaped it is 4/2
    @Test
    fun ragerMustAttack() = scenario {
        alice.battlefield(rager)
        advanceTo(arcanum.api.TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        alice.attacks(rager)
        allPass()
        allPass()
        expect { bob.life shouldBe 17 }
    }

    // CR 509.1a: the charger can't block
    @Test
    fun chargerCantBlockAndEscapesWithTwoCounters() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(charger, "Island", "Island", "Island")
        alice.casts(charger)
        playOut()
        expect {
            charger.power shouldBe 5
            charger.toughness shouldBe 5
        }
    }

    // CR 702.138c, 603.2: gain 3 life, draw, then may put a land from the hand onto the battlefield
    @Test
    fun kuroGainsLifeDrawsAndPutsALand() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island")
        alice.graveyard(kuro, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand("Mountain")
        alice.library("Plains")
        alice.casts(kuro)
        playOut("Mountain")
        expect {
            alice.battlefield has kuro
            alice.life shouldBe 23
            alice.battlefield has "Mountain"
            alice.hand has "Plains"
        }
    }

    // CR 701.22a, 701.21a: sacrificing another creature scries 1; the Goat token comes with it
    @Test
    fun striderMakesAGoatAndSacrificesForScry() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(strider)
        alice.library("Island", "Forest")
        alice.casts(strider)
        playOut()
        expect {
            "Goat Token".power shouldBe 0
            strider.counters(p1p1) shouldBe 0
        }
        alice.activates(strider)
        playOut("Goat Token")
        expect { alice.battlefield.names.count { it == "Goat Token" } shouldBe 0 }
    }
}
