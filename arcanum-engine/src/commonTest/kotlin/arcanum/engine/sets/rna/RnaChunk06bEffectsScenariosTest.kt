package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** RNA chunk 06b, played: every player's hand discarded for as many Zombies each; an enchantment entering under the control of the opponent its
 * caster chooses, its upkeep trigger then that player's; a target and the other permanents of its name its controller has exiled until the
 * exiling creature leaves; any number of creatures exiled until it leaves and counted by its own bonus; a coin for each creature that isn't a
 * Demon, Devil, or Imp, those with tails destroyed together; half X rounded down from a cast trigger; life for the creatures you controlled
 * that a wrath destroyed; and control of X targets from two opponents. */
class RnaChunk06bEffectsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val zombie = "Zombie Token"
    private val rouse = Cards.invent("Rna06b Rouse the Departed", "{3}{B}{B}", "Sorcery",
        "Each player discards all the cards in their hand, then creates that many 2/2 black Zombie creature tokens.")
    private val spectators = Cards.invent("Rna06b Unwilling Spectators", "{5}{B}{R}", "Enchantment", """
        This enchantment enters under the control of an opponent of your choice.
        At the beginning of your upkeep, choose one that hasn't been chosen —
        • Your life total becomes 4.
        • Discard your hand.
        • Each opponent creates five 2/2 black Zombie creature tokens.
    """)
    private val clerk = Cards.invent("Rna06b Clerk of Custody", "{1}{W}{U}", "Creature — Vedalken Wizard",
        "When this creature enters, exile target nonland permanent an opponent controls and all other nonland permanents that player controls with the " +
            "same name as that permanent until this creature leaves the battlefield.", "1/3")
    private val rampart = Cards.invent("Rna06b Plodding Rampart", "{4}{W}", "Creature — Beast", """
        Vigilance
        When this creature enters, exile any number of other nontoken creatures you control until it leaves the battlefield.
        This creature gets +2/+2 for each card exiled with it.
    """, "4/5")
    private val gorvek = Cards.invent("Rna06b Gorvek, the Ringmaster", "{4}{B}{R}", "Legendary Creature — Demon", """
        Flying, trample
        When Rna06b Gorvek enters, flip a coin for each creature that isn't a Demon, Devil, or Imp. Destroy each creature whose coin comes up tails.
    """, "6/6")
    private val medusoid = Cards.invent("Rna06b Abyssal Medusoid", "{X}{G}{U}", "Creature — Jellyfish Hydra Beast", """
        When you cast this spell, you gain half X life and draw half X cards. Round down each time.
        Flying, trample
        This creature enters with X +1/+1 counters on it.
    """, "0/0")
    private val purge = Cards.invent("Rna06b Vorel's Purge", "{W}{W}{B}{B}", "Sorcery",
        "Destroy all creatures. You gain life equal to the number of creatures you controlled that were destroyed this way.")
    private val mesmerism = Cards.invent("Rna06b Crowd Mesmerism", "{X}{X}{U}{U}{U}{U}", "Sorcery", "Gain control of X target creatures and/or planeswalkers.")
    private val cub = Cards.invent("Rna06b Grizzled Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val imp = Cards.invent("Rna06b Cackling Imp", "{B}", "Creature — Imp", "", "1/1")
    private val devil = Cards.invent("Rna06b Ember Devil", "{R}", "Creature — Devil", "", "1/1")
    private val watcher = Cards.invent("Rna06b Grave Watcher", "{1}{B}", "Creature — Human", "Whenever another creature dies, you gain 1 life.", "1/1")
    private val statue = Cards.invent("Rna06b Unyielding Statue", "{3}", "Artifact Creature — Golem", "Indestructible", "1/1")
    private val dismissal = Cards.invent("Rna06b Grim Dismissal", "{1}{B}", "Instant", "Destroy target creature.")
    private val walker = Cards.invent("Rna06b Vessa Lightbringer", "{2}{W}", "Legendary Planeswalker — Teferi", "[+1]: You gain 1 life.", loyalty = "4")

    /** Three players: Alice discards her two other cards, Bob his three, Carol has none; each then creates as many Zombies as they discarded. */
    // CR 608.2e: the discards happen at once, then the tokens are created at once; "that many" is each player's own number (CR 701.9a, 111.1)
    @Test
    fun eachPlayerCreatesAsManyZombiesAsTheyDiscarded() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(rouse, "Island", "Island")
        bob.hand("Plains", "Plains", "Plains")
        alice.casts(rouse)
        allPass()
        expect {
            alice.hand.size shouldBe 0
            bob.hand.size shouldBe 0
            alice.graveyard.size shouldBe 3
            bob.graveyard.size shouldBe 3
            alice.battlefield.names.count { it == zombie } shouldBe 2
            bob.battlefield.names.count { it == zombie } shouldBe 3
            carol.battlefield.names.count { it == zombie } shouldBe 0
        }
    }

    /** Alice casts it and chooses Carol, who then controls it: its upkeep trigger is Carol's, the Zombies go to Carol's opponents (Alice and Bob),
     * and Alice's next upkeep triggers nothing. */
    // CR 614.12a (the opponent chosen before it enters), 616.1b, 110.2a; CR 603.2, 700.2: "your upkeep" and "each opponent" are Carol's
    @Test
    fun spectatorsEnterUnderTheChosenOpponentsControl() = scenario(players = 3) {
        alice.battlefield("Swamp", "Mountain", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(spectators)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.casts(spectators)
        allPass()
        expect { decision<Decision.ChoosePlayer>().player shouldBe alice.id }
        answer(Answer.Player(carol.id))
        expect { spectators.controller shouldBe carol.id }
        advanceTo(TurnStep.Upkeep, turn = 3)
        carol.answers(Answer.Modes(listOf(2)))
        resolveAll()
        expect {
            alice.battlefield.names.count { it == zombie } shouldBe 5
            bob.battlefield.names.count { it == zombie } shouldBe 5
            carol.battlefield.names.count { it == zombie } shouldBe 0
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { stack.size shouldBe 0 }
    }

    /** Three players: the Clerk exiles Bob's Cub it targets and Bob's other Cub, but not Carol's Cub; when the Clerk dies, both come back under Bob's
     * control. */
    // CR 610.3, 610.3c (back under their owner's control), 201.2 (the same name), 608.2c ("that player" is the target's controller)
    @Test
    fun clerkExilesTheTargetAndItsNamesakesThatPlayerControlsUntilItLeaves() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Island")
        alice.hand(clerk)
        bob.battlefield(cub, cub)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(dismissal)
        carol.battlefield(cub)
        alice.casts(clerk)
        allPass()
        alice.answers(Answer.Targets(listOf(TargetRef.Object(card(cub, index = 0, owner = bob)))))
        allPass()
        expect {
            bob.battlefield.names.count { it == cub } shouldBe 0
            bob.exile.size shouldBe 2
            carol.battlefield has cub
        }
        alice.passes()
        bob.casts(dismissal, target = clerk)
        allPass()
        expect {
            clerk.zone shouldBe Zone.Graveyard
            bob.battlefield.names.count { it == cub } shouldBe 2
            bob.exile.size shouldBe 0
        }
    }

    /** Alice is offered her two other creatures, not the Rampart itself, and exiles both: the Rampart is 8/9; when it dies they come back. */
    // CR 610.3, 607.2a (the cards exiled with it), 613.4c (layer 7c), 608.2d (any number, chosen as it resolves)
    @Test
    fun rampartGrowsForEachCardItExiledAndReturnsThemWhenItLeaves() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", cub, imp)
        alice.hand(rampart)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(dismissal)
        alice.casts(rampart)
        allPass()
        resolveAll()
        assertEquals(setOf(card(cub), card(imp)), (pending as Decision.ChooseObjects).options.toSet())
        alice.chooses(cub, imp)
        expect {
            cub.zone shouldBe Zone.Exile
            imp.zone shouldBe Zone.Exile
            rampart.power shouldBe 8
            rampart.toughness shouldBe 9
        }
        alice.passes()
        bob.casts(dismissal, target = rampart)
        allPass()
        expect {
            rampart.zone shouldBe Zone.Graveyard
            cub.zone shouldBe Zone.Battlefield
            imp.zone shouldBe Zone.Battlefield
        }
    }

    /** Three players, all tails: every creature but the Demon, the Imp and the Devil is destroyed, at once: Alice's Grave Watcher, flipped for
     * first, sees the three others die with it. */
    // CR 705.2 (uncalled flips), 608.2c, 701.8a; CR 603.10a: the Watcher dying with them sees them die
    @Test
    fun gorvekDestroysEveryCreatureWhoseCoinComesUpTails() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Mountain", "Mountain", watcher, cub, imp)
        alice.hand(gorvek)
        bob.battlefield(devil, cub)
        carol.battlefield(cub)
        random(Answer.CoinFlip(false), Answer.CoinFlip(false), Answer.CoinFlip(false), Answer.CoinFlip(false))
        alice.casts(gorvek)
        resolveAll()
        expect {
            gorvek.zone shouldBe Zone.Battlefield
            imp.zone shouldBe Zone.Battlefield
            devil.zone shouldBe Zone.Battlefield
            watcher.zone shouldBe Zone.Graveyard
            alice.battlefield.names.count { it == cub } shouldBe 0
            bob.battlefield.names.count { it == cub } shouldBe 0
            carol.battlefield.names.count { it == cub } shouldBe 0
            alice.life shouldBe 23
        }
    }

    /** One coin each, in the creatures' order: heads for the Watcher, tails for Alice's Cub, heads for Bob's, tails for Carol's: just those two die,
     * and the Watcher sees both. */
    // CR 705.2, 608.2c, 701.8a
    @Test
    fun gorvekDestroysOnlyTheCreaturesWhoseOwnCoinCameUpTails() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Mountain", "Mountain", watcher, cub, imp)
        alice.hand(gorvek)
        bob.battlefield(devil, cub)
        carol.battlefield(cub)
        random(Answer.CoinFlip(true), Answer.CoinFlip(false), Answer.CoinFlip(true), Answer.CoinFlip(false))
        alice.casts(gorvek)
        resolveAll()
        expect {
            watcher.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == cub } shouldBe 0
            bob.battlefield.names.count { it == cub } shouldBe 1
            carol.battlefield.names.count { it == cub } shouldBe 0
            alice.life shouldBe 22
        }
    }

    /** X = 3: the cast trigger gains 1 life and draws 1 card (half of 3, rounded down each time); the creature enters with three counters. */
    // CR 107.3i (the trigger's X is the spell's), 107.1a, 107.3m
    @Test
    fun medusoidGainsAndDrawsHalfXRoundedDown() = scenario {
        alice.battlefield("Forest", "Island", "Forest", "Forest", "Forest")
        alice.hand(medusoid)
        alice.library("Island", "Island")
        alice.casts(medusoid, x = 3)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.hand.size shouldBe 1
            medusoid.counters(p1p1) shouldBe 3
            medusoid.power shouldBe 3
        }
    }

    /** Alice controls two Cubs, the Imp she took from Bob and an indestructible Statue; Bob controls two Cubs. Everything but the Statue dies, and
     * Alice gains 3: the creatures she controlled then, the Imp included, not the Statue, which wasn't destroyed. */
    // CR 701.8a, 608.2h (the creatures as they last existed: their controller then), 702.12b (indestructible)
    @Test
    fun purgeGainsLifeForTheCreaturesYouControlledThatWereDestroyed() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp", cub, cub, statue)
        alice.hand(purge)
        bob.battlefield(imp, cub, cub)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(imp), duration = Duration.Indefinitely)
        alice.casts(purge)
        allPass()
        expect {
            statue.zone shouldBe Zone.Battlefield
            imp.zone shouldBe Zone.Graveyard
            bob.graveyard has imp
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
    }

    /** X = 2 with three players: Alice takes Bob's Cub and Carol's planeswalker. */
    // CR 601.2c, 107.3a (exactly X targets), 613.1b (layer 2)
    @Test
    fun mesmerismTakesXTargetsFromTwoOpponents() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(mesmerism)
        bob.battlefield(cub)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        alice.casts(mesmerism, x = 2, targets = listOf(cub, walker))
        allPass()
        expect {
            cub.controller shouldBe alice.id
            walker.controller shouldBe alice.id
        }
    }
}
