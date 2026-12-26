package arcanum.engine.sets.rix

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The RIX chunk 08 cards in play: the invented names carry the oracle text of Fathom Fleet Boarder, Gruesome Fate, Vraska's
 * Conquistador, World Shaper, Angrath's Ambusher, Dire Fleet Neckbreaker, Grasping Scoundrel, Hardy Veteran, Legion Lieutenant,
 * Merfolk Mistbinder, Baffling End, Dire Fleet Daredevil, Flood of Recollection, Reaver Ambush and Recover. Vraska's Scorn plays as
 * wordings other sets already play and is a parser test only.
 */
class RixChunk08LifeMillPowerMovesScenariosTest {
    private val boarder = Cards.invent("Bilge Fleet Boarder", "{2}{B}", "Creature — Orc Pirate",
        "When this creature enters, you lose 2 life unless you control another Pirate.", "3/3")
    private val toll = Cards.invent("Ghastly Toll", "{2}{B}", "Sorcery", "Each opponent loses 1 life for each creature you control.")
    private val conquistador = Cards.invent("Morwen's Conquistador", "{1}{B}", "Creature — Vampire Soldier",
        "Whenever this creature attacks or blocks, if you control a Vraska planeswalker, target opponent loses 2 life and you gain 2 life.", "2/1")
    private val molder = Cards.invent("Land Molder", "{3}{G}", "Creature — Merfolk Shaman", """
        Whenever this creature attacks, you may mill three cards.
        When this creature dies, return all land cards from your graveyard to the battlefield tapped.
    """, "3/3")
    private val ambusher = Cards.invent("Varkas's Ambusher", "{2}{B}", "Creature — Orc Pirate",
        "This creature gets +2/+0 as long as you control an Angrath planeswalker.", "2/3")
    private val throatcutter = Cards.invent("Dread Fleet Throatcutter", "{2}{B}{R}", "Creature — Orc Pirate",
        "Attacking Pirates you control get +2/+0.", "3/2")
    private val scoundrel = Cards.invent("Clutching Scoundrel", "{B}", "Creature — Human Pirate",
        "This creature gets +1/+0 as long as it's attacking.", "1/1")
    private val veteran = Cards.invent("Stalwart Veteran", "{1}{G}", "Creature — Human Warrior",
        "During your turn, this creature gets +0/+2.", "2/2")
    private val lieutenant = Cards.invent("Bloodline Lieutenant", "{W}{B}", "Creature — Vampire Knight",
        "Other Vampires you control get +1/+1.", "2/2")
    private val mistbinder = Cards.invent("Tidal Mistbinder", "{G}{U}", "Creature — Merfolk Shaman",
        "Other Merfolk you control get +1/+1.", "2/2")
    private val perplexing = Cards.invent("Perplexing End", "{1}{W}", "Enchantment", """
        When this enchantment enters, exile target creature an opponent controls with mana value 3 or less.
        When this enchantment leaves the battlefield, target opponent creates a 3/3 green Dinosaur creature token with trample.
    """)
    private val daredevil = Cards.invent("Dread Fleet Daredevil", "{1}{R}", "Creature — Human Pirate", """
        First strike
        When this creature enters, exile target instant or sorcery card from an opponent's graveyard. You may cast it this turn, and mana of any type can be spent to cast that spell. If that spell would be put into a graveyard, exile it instead.
    """, "2/1")
    private val tide = Cards.invent("Tide of Recollection", "{U}{U}", "Sorcery",
        "Return target instant or sorcery card from your graveyard to your hand. Exile Tide of Recollection.")
    private val ambush = Cards.invent("Corsair Ambush", "{2}{B}", "Instant", "Exile target creature with power 3 or less.")
    private val regather = Cards.invent("Regather Strength", "{2}{B}", "Sorcery", """
        Return target creature card from your graveyard to your hand.
        Draw a card.
    """)

    private val gorgon = Cards.invent("Rix08 Gorgon", "{4}{B}{G}", "Legendary Planeswalker — Vraska", "[+2]: You gain 1 life.", loyalty = "5")
    private val minotaur = Cards.invent("Rix08 Minotaur", "{3}{B}{R}", "Legendary Planeswalker — Angrath", "[+1]: You gain 1 life.", loyalty = "4")
    private val ogre = Cards.invent("Rix08 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Rix08 Giant", "{3}{R}", "Creature — Giant", "", "4/4")
    private val pirate = Cards.invent("Rix08 Pirate", "{1}{B}", "Creature — Human Pirate", "", "2/2")
    private val vampire = Cards.invent("Rix08 Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val merfolk = Cards.invent("Rix08 Merfolk", "{1}{U}", "Creature — Merfolk", "", "2/2")
    private val unmake = Cards.invent("Rix08 Unmake", "{B}", "Instant", "Destroy target permanent.")
    private val hollowZap = Cards.invent("Rix08 Hollow Zap", "{C}{R}", "Instant", "Rix08 Hollow Zap deals 2 damage to any target.")
    private val scour = Cards.invent("Rix08 Scour", "{B}", "Instant", "Exile target card from a graveyard.")

    // CR 608.2c: an opponent's Pirate and the Boarder itself don't count
    @Test
    fun boarderCostsLifeWithoutAnotherPirateOfYours() = scenario {
        alice.hand(boarder)
        bob.battlefield(pirate)
        alice.castsWithoutCosts(boarder)
        playOut()
        expect {
            alice.battlefield has boarder
            alice.life shouldBe 18
        }
    }

    @Test
    fun boarderIsFreeWithAnotherPirate() = scenario {
        alice.battlefield(pirate)
        alice.hand(boarder)
        alice.castsWithoutCosts(boarder)
        playOut()
        expect {
            alice.battlefield has boarder
            alice.life shouldBe 20
        }
    }

    // CR 119.3, 608.2h: each opponent loses life for the caster's creatures, counted as the spell resolves
    @Test
    fun tollCountsYourCreaturesAsItResolves() = scenario(players = 3) {
        alice.battlefield(ogre, pirate, vampire)
        alice.hand(toll)
        bob.battlefield(giant)
        bob.hand(unmake)
        alice.castsWithoutCosts(toll)
        alice.passes()
        bob.castsWithoutCosts(unmake, target = ogre)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 508.1m, 115.1: any opponent may be the target, not just the defending player
    @Test
    fun conquistadorDrainsAnyOpponentAsItAttacks() = scenario(players = 3) {
        alice.battlefield(conquistador)
        alice.battlefield(gorgon, counters = listOf(CounterKind.Loyalty to 5))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(conquistador, defender = "bob")
        targets("carol")
        playOut()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 20
            carol.life shouldBe 18
        }
    }

    // CR 509.1i: the same ability triggers as it blocks
    @Test
    fun conquistadorDrainsAsItBlocks() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(conquistador)
        alice.battlefield(gorgon, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(conquistador to ogre)
        playOut()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 18
        }
    }

    // CR 603.4: the condition is checked again as the ability resolves
    @Test
    fun conquistadorDoesNothingOnceTheWalkerIsGone() = scenario {
        alice.battlefield(conquistador)
        alice.battlefield(gorgon, counters = listOf(CounterKind.Loyalty to 5))
        bob.hand(unmake)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(conquistador)
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.castsWithoutCosts(unmake, target = gorgon)
        playOut()
        expect {
            alice.graveyard has gorgon
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 603.4: without the planeswalker (another type of walker doesn't count) it doesn't trigger at all
    @Test
    fun conquistadorNeedsItsOwnWalker() = scenario {
        alice.battlefield(conquistador)
        alice.battlefield(minotaur, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(conquistador)
        assertTrue(state.stack.isEmpty())
    }

    // CR 701.17a, 700.4, 110.5b: the milled lands and those already there come back tapped; other cards and players' lands stay
    @Test
    fun molderReturnsTheLandsItMilled() = scenario {
        alice.battlefield(molder)
        alice.graveyard("Swamp")
        alice.library("Island", ogre, "Forest", "Plains")
        bob.graveyard("Mountain")
        bob.hand(unmake)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(molder)
        playOut()
        expect { alice.library.names shouldBe listOf("Plains") }
        alice.passes()
        bob.castsWithoutCosts(unmake, target = molder)
        playOut()
        expect {
            alice.battlefield.names.sortedBy { it } shouldBe listOf("Forest", "Island", "Swamp")
            "Forest".tapped shouldBe true
            "Island".tapped shouldBe true
            "Swamp".tapped shouldBe true
            alice.graveyard.names.sortedBy { it } shouldBe listOf(molder, ogre).sorted()
            bob.graveyard has "Mountain"
        }
    }

    // CR 611.3a: only your own planeswalker of that type counts, and only while it is there
    @Test
    fun ambusherGrowsWithItsWalker() = scenario {
        alice.battlefield(ambusher)
        alice.battlefield(minotaur, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(unmake)
        expect {
            ambusher.power shouldBe 4
            ambusher.toughness shouldBe 3
        }
        alice.castsWithoutCosts(unmake, target = minotaur)
        playOut()
        expect { ambusher.power shouldBe 2 }
    }

    @Test
    fun ambusherIgnoresAnOpponentsWalker() = scenario {
        alice.battlefield(ambusher)
        bob.battlefield(minotaur, counters = listOf(CounterKind.Loyalty to 4))
        expect { ambusher.power shouldBe 2 }
    }

    // CR 508.1k, 511.3: attacking Pirates only, itself among them, until combat ends
    @Test
    fun throatcutterPumpsAttackingPirates() = scenario {
        alice.battlefield(throatcutter, pirate, scoundrel, vampire)
        advanceTo(TurnStep.DeclareAttackers)
        expect { throatcutter.power shouldBe 3 }
        alice.attacks(throatcutter, scoundrel, vampire)
        expect {
            throatcutter.power shouldBe 5
            scoundrel.power shouldBe 4
            pirate.power shouldBe 2
            vampire.power shouldBe 2
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 9
            throatcutter.power shouldBe 3
            scoundrel.power shouldBe 1
        }
    }

    // CR 508.1k, 511.3
    @Test
    fun scoundrelIsStrongerOnlyWhileAttacking() = scenario {
        alice.battlefield(scoundrel)
        expect { scoundrel.power shouldBe 1 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scoundrel)
        expect {
            scoundrel.power shouldBe 2
            scoundrel.toughness shouldBe 1
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 18
            scoundrel.power shouldBe 1
        }
    }

    // CR 611.3a: its controller's turn only
    @Test
    fun veteranIsTougherOnlyOnItsControllersTurn() = scenario {
        alice.battlefield(veteran)
        bob.battlefield(veteran)
        bob.library("Island", "Island")
        expect {
            card(veteran, 0).toughness shouldBe 4
            card(veteran, 1).toughness shouldBe 2
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            card(veteran, 0).toughness shouldBe 2
            card(veteran, 1).toughness shouldBe 4
            card(veteran, 1).power shouldBe 2
        }
    }

    // CR 613.4c: "other" leaves out only the source itself, so two of them pump each other
    @Test
    fun lieutenantsPumpEachOtherAndYourVampires() = scenario {
        alice.battlefield(lieutenant, lieutenant, vampire, ogre)
        bob.battlefield(conquistador)
        expect {
            card(lieutenant, 0).power shouldBe 3
            card(lieutenant, 1).toughness shouldBe 3
            vampire.power shouldBe 4
            vampire.toughness shouldBe 4
            ogre.power shouldBe 3
            conquistador.power shouldBe 2
        }
    }

    @Test
    fun mistbinderPumpsYourOtherMerfolk() = scenario {
        alice.battlefield(mistbinder, merfolk, ogre)
        bob.battlefield(molder)
        expect {
            mistbinder.power shouldBe 2
            merfolk.power shouldBe 3
            merfolk.toughness shouldBe 3
            ogre.power shouldBe 3
            molder.power shouldBe 3
        }
    }

    // CR 406.2, 603.6c: the creature stays exiled when the enchantment leaves; CR 111.2: the chosen opponent creates (and owns) the
    // token, whether or not the exiled creature was theirs
    @Test
    fun perplexingEndExilesForGoodAndGivesADinosaur() = scenario(players = 3) {
        alice.hand(perplexing, unmake)
        bob.battlefield(ogre, giant)
        alice.castsWithoutCosts(perplexing)
        playOut()
        expect {
            ogre.zone shouldBe Zone.Exile
            bob.battlefield has giant
        }
        alice.castsWithoutCosts(unmake, target = perplexing)
        playOut("carol")
        expect {
            ogre.zone shouldBe Zone.Exile
            carol.battlefield.names shouldBe listOf("Dinosaur Token")
            "Dinosaur Token".power shouldBe 3
            "Dinosaur Token" hasKeyword Keyword.Trample
            bob.battlefield lacks "Dinosaur Token"
            alice.battlefield lacks "Dinosaur Token"
        }
    }

    // CR 118.14: mana of any type pays {C} as well as coloured costs; CR 614.1a: exiled instead of put into its owner's graveyard
    @Test
    fun daredevilCastsAnOpponentsSpellWithAnyMana() = scenario(players = 3) {
        alice.battlefield("Plains", "Island")
        alice.hand(daredevil)
        alice.graveyard(unmake)
        bob.graveyard(hollowZap, ogre)
        carol.graveyard(scour)
        alice.castsWithoutCosts(daredevil)
        while (pending == null) resolve()
        // each opponent's instants, not Alice's own nor a creature card
        assertEquals(setOf(target(hollowZap), target(scour)), decision<Decision.Targets>().options.toSet())
        targets(hollowZap)
        playOut()
        expect { hollowZap.zone shouldBe Zone.Exile }
        alice.casts(hollowZap, target = "carol", way = permitted(hollowZap), paying = listOf("Plains", "Island"))
        playOut()
        expect {
            carol.life shouldBe 18
            bob.exile has hollowZap
            bob.graveyard.names shouldBe listOf(ogre)
        }
    }

    // CR 514.2, 611.2a: the permission lasts only this turn; the card stays exiled
    @Test
    fun daredevilsPermissionEndsWithTheTurn() = scenario {
        alice.battlefield("Plains", "Island")
        alice.hand(daredevil)
        alice.library("Island", "Island")
        bob.graveyard(hollowZap)
        bob.library("Island", "Island")
        alice.castsWithoutCosts(daredevil)
        playOut(hollowZap)
        val zap = card(hollowZap)
        fun castable() = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == zap }
        assertTrue(castable())
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(!castable())
        expect { hollowZap.zone shouldBe Zone.Exile }
    }

    // CR 608.2n
    @Test
    fun tideReturnsACardAndExilesItself() = scenario {
        alice.hand(tide)
        alice.graveyard(unmake, ogre)
        alice.castsWithoutCosts(tide, target = unmake)
        playOut()
        expect {
            alice.hand.names shouldBe listOf(unmake)
            alice.exile has tide
            alice.graveyard.names shouldBe listOf(ogre)
        }
    }

    // CR 608.2b: with its only target gone it doesn't resolve, so it goes to the graveyard instead of exiling itself
    @Test
    fun tideWithoutItsTargetGoesToTheGraveyard() = scenario {
        alice.hand(tide)
        alice.graveyard(unmake)
        bob.hand(scour)
        alice.castsWithoutCosts(tide, target = unmake)
        alice.passes()
        bob.castsWithoutCosts(scour, target = unmake)
        playOut()
        expect {
            alice.hand.isEmpty()
            alice.exile.names shouldBe listOf(unmake)
            alice.graveyard.names shouldBe listOf(tide)
        }
    }

    // CR 115.1, 608.2b: power as it is now, so a Pirate raised to 4 power isn't a legal target
    @Test
    fun ambushTakesOnlySmallCreatures() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(ambush)
        bob.battlefield(ambusher, giant, ogre, pirate)
        bob.battlefield(minotaur, counters = listOf(CounterKind.Loyalty to 4))
        val card = card(ambush)
        perform(Input.Cast(alice.id, card))
        assertEquals(setOf(target(ogre), target(pirate)), decision<Decision.Targets>().options.toSet())
        targets(ogre)
        playOut()
        expect {
            bob.exile.names shouldBe listOf(ogre)
        }
    }

    // CR 608.2c: the card comes back, then a card is drawn
    @Test
    fun regatherReturnsACreatureAndDraws() = scenario {
        alice.hand(regather)
        alice.graveyard(ogre, unmake)
        alice.library("Island", "Forest")
        alice.castsWithoutCosts(regather, target = ogre)
        playOut()
        expect {
            alice.hand.names.sortedBy { it } shouldBe listOf("Island", ogre).sorted()
            alice.graveyard.names.sortedBy { it } shouldBe listOf(regather, unmake).sorted()
        }
    }
}
