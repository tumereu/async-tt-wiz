package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/**
 * STX chunk 01: magecraft (CR 207.2c is only a label; the trigger is casting or copying an instant or sorcery spell, CR 603.2, 707.10)
 * with three players, spell mana values read from copies, a planeswalker's greatest-power sacrifice and its repeated optional discard,
 * a granted replacement with a granted trigger, and the two faces of a modal double-faced card. Invented cards with the real cards'
 * oracle text.
 */
class StxChunk01MagecraftScenariosTest {
    private val tutor = Cards.invent("Witherbranch Tutor", "{B}{G}", "Creature — Human Druid", """
        Magecraft — Whenever you cast or copy an instant or sorcery spell, each opponent loses 1 life and you gain 1 life.
    """, "2/2")
    private val prismeri = Cards.invent("Prismeri Tutor", "{U}{R}", "Creature — Human Shaman", """
        Magecraft — Whenever you cast or copy an instant or sorcery spell, this creature can't be blocked this turn. If that spell has mana value 5 or greater, put a +1/+1 counter on this creature.
    """, "2/2")
    private val sage = Cards.invent("Symmetric Tutor", "{U}", "Creature — Human Wizard", """
        Flying
        Magecraft — Whenever you cast or copy an instant or sorcery spell, target creature you control has base power 2 until end of turn.
    """, "0/2")
    private val impressionist = Cards.invent("Elemental Impressionist Tutor", "{U/R}{U/R}{U/R}{U/R}", "Creature — Orc Wizard", """
        Magecraft — Whenever you cast or copy an instant or sorcery spell, choose target creature you control. Until end of turn, it gains "If this creature would leave the battlefield, exile it instead of putting it anywhere else" and "When this creature is put into exile, create a 4/4 blue and red Elemental creature token."
    """, "4/4")
    private val forge = Cards.invent("Storm-Forge Tutor", "{3}{R}", "Creature — Dwarf Shaman", """
        This creature gets +1/+0 for each artifact you control.
        Magecraft — Whenever you cast or copy an instant or sorcery spell, create a Treasure token.
    """, "2/2")
    private val quandrax = Cards.invent("Quandrax Tutor", "{G}{U}", "Creature — Human Wizard", """
        Magecraft — Whenever you cast or copy an instant or sorcery spell, look at the top three cards of your library. You may reveal a land card from among them and put that card into your hand. Put the rest on the bottom of your library in any order.
    """, "2/2")
    private val onyx = Cards.invent("Professor Jet Tutor", "{4}{B}{B}", "Legendary Planeswalker — Liliana", """
        Magecraft — Whenever you cast or copy an instant or sorcery spell, each opponent loses 2 life and you gain 2 life.
        [+1]: You lose 1 life. Look at the top three cards of your library. Put one of them into your hand and the rest into your graveyard.
        [−3]: Each opponent sacrifices a creature with the greatest power among creatures that player controls.
        [−8]: Each opponent may discard a card. If they don't, they lose 3 life. Repeat this process six more times.
    """, loyalty = "5")
    private val extus = Cards.inventFaces("ModalDoubleFaced",
        face("Exton Tutor", "{1}{W}{B}{B}", "Legendary Creature — Human Warlock", """
            Double strike
            Magecraft — Whenever you cast or copy an instant or sorcery spell, return target nonlegendary creature card from your graveyard to your hand.
        """, "2/4", null, null),
        face("Rouse the Avatar Tutor", "{6}{B}{R}", "Sorcery", """
            As an additional cost to cast this spell, you may sacrifice any number of creatures. This spell costs {2} less to cast for each creature sacrificed this way.
            Each opponent sacrifices a creature of their choice. Create a 3/6 black and red Avatar creature token with haste and "Whenever this token attacks, it deals 3 damage to each opponent."
        """, null, null, null),
    )
    private val jadzu = Cards.invent("Jadzu Tutor", "{6}{U}{U}", "Legendary Creature — Human Wizard", """
        Discard a card: Return Jadzu Tutor to its owner's hand.
        Magecraft — Whenever you cast or copy an instant or sorcery spell, reveal the top card of your library. If it's a nonland card, you may cast it by paying {1} rather than paying its mana cost. If it's a land card, put it onto the battlefield.
    """, "5/5")

    private val spark = Cards.invent("Sparkling Jolt", "{R}", "Instant", "This spell deals 2 damage to target player.")
    private val big = Cards.invent("Grand Reverie", "{5}", "Sorcery", "You gain 2 life.")
    private val echo = Cards.invent("Echo Flare Tutor", "{1}{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val zap = Cards.invent("Brisk Zap", "{R}", "Instant", "This spell deals 2 damage to target creature.")
    private val guard = Cards.invent("Fieldmouse Guard", "{1}{W}", "Creature — Mouse", "", "2/2")
    private val brute = Cards.invent("Hillside Brute", "{3}{R}", "Creature — Ogre", "", "5/3")
    private val bear = Cards.invent("Grizzled Tutor Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ghoul = Cards.invent("Legendary Tutor Ghoul", "{1}{B}", "Legendary Creature — Zombie", "", "2/2")
    private val goblin = Cards.invent("Tutor Goblin Scout", "{1}{R}", "Creature — Goblin", "", "2/1")
    private val artifact = Cards.invent("Brass Trinket Tutor", "{1}", "Artifact", "")

    // CR 603.2, 707.10: casting and copying are two events of one trigger; with three players "each opponent" is both of them (CR 119.3)
    @Test
    fun magecraftTriggersOnCastingAndOnCopying() = scenario(players = 3) {
        alice.battlefield(tutor, "Mountain", "Mountain", "Mountain")
        alice.hand(spark, echo)
        alice.casts(spark, target = bob.id.value)
        alice.casts(echo, target = spark)
        playOut(may = false)
        expect {
            // three triggers: casting the Jolt, casting the Flare, copying the Jolt (the copy's target stays bob's); the Jolt and its copy hit bob
            bob.life shouldBe 20 - 3 - 4
            carol.life shouldBe 20 - 3
            alice.life shouldBe 20 + 3
        }
    }

    // CR 603.2, 107.3 (mana value of a spell on the stack): 1 is below 5, no counter
    @Test
    fun smallSpellGivesNoCounter() = scenario {
        alice.battlefield(prismeri, "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = bob.id.value)
        playOut()
        expect { prismeri.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0 }
    }

    // CR 707.10, 707.2: a copy of a spell has the copied spell's mana value, so the copy of a five-mana sorcery adds a second counter, and the
    // two-mana Flare that copies it adds none
    @Test
    fun copyOfAFiveManaSpellCountsItsManaValue() = scenario {
        alice.battlefield(prismeri, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(big, echo)
        alice.casts(big)
        alice.casts(echo, target = big)
        playOut(may = false)
        expect {
            prismeri.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            alice.life shouldBe 20 + 4
        }
    }

    // CR 613.4b: base power 2 replaces the printed 5 until end of turn (CR 514.2); a counter and a bonus still apply after it (613.4c)
    @Test
    fun basePowerLastsUntilEndOfTurn() = scenario {
        alice.battlefield(sage, brute, "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = bob.id.value)
        playOut(brute)
        expect { brute.power shouldBe 2; brute.toughness shouldBe 3 }
        advanceTo(TurnStep.End)
        expect { brute.power shouldBe 2 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { brute.power shouldBe 5 }
    }

    // CR 614.1a: the creature that would die is exiled instead; CR 603.6, 400.7: the granted trigger then makes the token for its controller
    @Test
    fun grantedExileReplacementAndTrigger() = scenario {
        alice.battlefield(impressionist, guard, "Mountain", "Mountain")
        bob.battlefield("Mountain")
        bob.hand(zap)
        alice.hand(spark)
        alice.casts(spark, target = bob.id.value)
        playOut(guard)
        alice.passes()
        bob.casts(zap, target = guard)
        playOut()
        expect {
            guard.zone shouldBe Zone.Exile
            alice.battlefield has "Elemental Token"
            "Elemental Token".power shouldBe 4
            "Elemental Token".toughness shouldBe 4
            alice.graveyard.names.contains(guard) shouldBe false
        }
    }

    // CR 613.4c: +1/+0 for each artifact; the Treasure from the trigger is one more
    @Test
    fun treasureRaisesTheArtifactCount() = scenario {
        alice.battlefield(forge, artifact, artifact, "Mountain")
        alice.hand(spark)
        expect { forge.power shouldBe 4 }
        alice.casts(spark, target = bob.id.value)
        playOut()
        expect { forge.power shouldBe 5; alice.battlefield has "Treasure Token" }
    }

    // CR 701.20 (look, reveal), 401.4: the land is revealed and taken, the other two go to the bottom in any order
    @Test
    fun landFromTheTopThreeGoesToHand() = scenario {
        alice.battlefield(quandrax, "Mountain")
        alice.hand(spark)
        alice.library("Island", "Forest", "Swamp", "Plains")
        alice.casts(spark, target = bob.id.value)
        playOut("Forest")
        expect {
            alice.hand has "Forest"
            alice.hand.size shouldBe 1
            alice.library.size shouldBe 3
            alice.library.names.first() shouldBe "Plains"
        }
    }

    // CR 701.21 (sacrifice), 101.4: each opponent chooses among their own creatures with the greatest power; with three players both do, in turn order
    @Test
    fun minusThreeMakesEachOpponentSacrificeTheirGreatestPower() = scenario(players = 3) {
        alice.battlefield(onyx, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(brute, guard)
        carol.battlefield(bear, guard.let { Cards.invent("Fieldmouse Twin", "{1}{W}", "Creature — Mouse", "", "2/2") })
        alice.activates(onyx, ability = 1)
        playOut(brute, bear)
        expect {
            bob.graveyard has brute
            bob.battlefield has guard
            carol.graveyard.size shouldBe 1
            carol.battlefield.size shouldBe 1
            onyx.loyalty shouldBe 2
        }
    }

    // CR 608.2c, 101.4: each opponent decides for themselves each time; Bob has three cards to discard, Carol none, so Carol loses 3 life seven times
    @Test
    fun minusEightRepeatsForEachOpponentSeparately() = scenario(players = 3) {
        alice.battlefield(onyx, counters = listOf(CounterKind.Loyalty to 8))
        bob.hand("Plains", "Island", "Swamp")
        bob.life = 50
        carol.life = 50
        alice.activates(onyx, ability = 2)
        playOut("Plains", "Island", "Swamp")
        expect {
            bob.hand.size shouldBe 0
            bob.graveyard.size shouldBe 3
            bob.life shouldBe 50 - 3 * 4
            carol.life shouldBe 50 - 3 * 7
            onyx.zone shouldBe Zone.Graveyard
        }
    }

    // CR 701.21: the +1 and the magecraft drain together
    @Test
    fun professorDrainsOnMagecraft() = scenario(players = 3) {
        alice.battlefield(onyx, "Mountain", counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(spark)
        alice.casts(spark, target = bob.id.value)
        playOut()
        expect { bob.life shouldBe 20 - 2 - 2; carol.life shouldBe 20 - 2; alice.life shouldBe 22 }
    }

    // CR 115.1: only nonlegendary creature cards of the graveyard can be chosen
    @Test
    fun legendaryCreatureCardsCannotBeReturned() = scenario {
        alice.battlefield(extus, "Mountain")
        alice.hand(spark)
        alice.graveyard(ghoul, bear)
        alice.casts(spark, target = bob.id.value)
        // the only legal target is chosen on its own: were the legendary card one too, a choice would be asked
        playOut()
        expect { alice.hand has bear; alice.graveyard has ghoul }
    }

    // CR 601.2b, 601.2f: two sacrifices make the {6}{B}{R} sorcery cost {2}{B}{R}; CR 101.4: each opponent sacrifices one of their own, with three players
    @Test
    fun avatarFaceSacrificesReduceTheCostAndEachOpponentSacrifices() = scenario(players = 3) {
        alice.battlefield(guard, bear, "Swamp", "Swamp", "Mountain", "Mountain")
        alice.hand(extus)
        bob.battlefield(brute, goblin)
        carol.battlefield(ghoul)
        alice.casts(extus, way = CastWay(face = 1), choosing = listOf(guard, bear))
        playOut(goblin)
        expect {
            alice.graveyard has guard
            alice.graveyard has bear
            bob.graveyard has goblin
            bob.battlefield has brute
            carol.battlefield.size shouldBe 0
            carol.graveyard has ghoul
            alice.battlefield has "Avatar Token"
            "Avatar Token".power shouldBe 3
            "Avatar Token".toughness shouldBe 6
            "Avatar Token" hasKeyword Keyword.Haste.kind
        }
    }

    // CR 701.20a, 118.9, 305.1: a nonland top card is cast for {1} (it was revealed, so it is a spell, CR 601.2); a land is put onto the battlefield
    @Test
    fun jadzuCastsTheRevealedCardForOne() = scenario {
        alice.battlefield(jadzu, "Mountain", "Island")
        alice.hand(spark)
        alice.library(goblin, "Forest")
        alice.casts(spark, target = bob.id.value)
        playOut()
        expect { alice.battlefield has goblin; alice.library.size shouldBe 1 }
    }

    @Test
    fun jadzuPutsARevealedLandOntoTheBattlefield() = scenario {
        alice.battlefield(jadzu, "Mountain")
        alice.hand(spark)
        alice.library("Forest", goblin)
        alice.casts(spark, target = bob.id.value)
        playOut()
        expect { alice.battlefield has "Forest"; alice.library.size shouldBe 1 }
    }
}
