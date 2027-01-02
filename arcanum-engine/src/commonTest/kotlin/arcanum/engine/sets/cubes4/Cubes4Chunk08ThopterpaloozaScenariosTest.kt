package arcanum.engine.sets.cubes4

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CUBES4 chunk 08 in play: what its cards give the engine that no scenario had played. */
class Cubes4Chunk08ThopterpaloozaScenariosTest {
    private val bargain = Cards.invent("Herdsman's Bargain", "{W}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Return any number of target creatures you control to their owner's hand.
    """)
    private val sandglass = Cards.invent("Sandglass of the Vanished", "{2}{W}", "Artifact", """
        {T}: Add {W}. Put a time counter on this artifact.
        {T}, Remove X time counters from this artifact and exile it: Return each nonland permanent card with mana value X from your graveyard to the battlefield. Activate only as a sorcery.
    """)
    private val recall = Cards.invent("Recall the Works", "{U}", "Instant", "Return all artifacts you control to their owner's hand.")
    private val summons = Cards.invent("Tolvar's Summons", "{1}{U}", "Instant", "Return all artifacts target player owns to their hand.")
    private val insight = Cards.invent("Cogwise Insight", "{4}{U}", "Sorcery", """
        Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
        Draw two cards.
    """)
    private val thinning = Cards.invent("Thinning the Meek", "{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Add {B}{B}{B}{B}.
    """)
    private val noPeace = Cards.invent("No Peace for the Fallen", "{1}{B}", "Enchantment",
        "Sacrifice this enchantment: Return to your hand all creature cards in your graveyard that were put there from the battlefield this turn.")
    private val dorvane = Cards.invent("Dorvane, Scrap Visionary", "{3}{R}", "Legendary Planeswalker — Daretti", """
        [+2]: Discard up to two cards, then draw that many cards.
        [−2]: Sacrifice an artifact. If you do, return target artifact card from your graveyard to the battlefield.
        [−10]: You get an emblem with "Whenever an artifact is put into your graveyard from the battlefield, return that card to the battlefield at the beginning of the next end step."
        Dorvane, Scrap Visionary can be your commander.
    """, loyalty = "3")
    private val finalThrow = Cards.invent("Final Throw", "{R}", "Instant",
        "Sacrifice any number of creatures. Final Throw deals that much damage to any target.")
    private val levy = Cards.invent("Sporeling Levy", "{2}{G}", "Enchantment", """
        Skip your draw step.
        {1}, Tap two untapped creatures you control: Draw a card.
    """)
    private val vault = Cards.invent("Titanwright Vault", null, "Land", """
        {T}: Add {C}.
        {3}, {T}, Discard a card: Look at the top X cards of your library, where X is the number of artifacts you control. Put one of those cards into your hand and the rest on the bottom of your library in a random order.
    """)
    private val compact = Cards.invent("Ruinous Compact", "{1}{B}{G}", "Enchantment",
        "{X}, Sacrifice this enchantment: Destroy each artifact, creature, and enchantment with mana value X or less.")
    private val strainer = Cards.invent("Hour Strainer", "{U}{B}", "Artifact", "{T}, Sacrifice five artifacts: Take an extra turn after this one.")
    private val flask = Cards.invent("Solder Flask", "{0}", "Artifact", "Sacrifice this artifact: Regenerate target artifact.")

    // what the cards are played with: mana values 1 to 3 of each kind
    private val squire = Cards.invent("Palooza Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val calf = Cards.invent("Palooza Calf", "{1}{G}", "Creature — Ox", "", "2/3")
    private val ram = Cards.invent("Palooza Ram", "{1}{R}", "Creature — Sheep", "", "2/2")
    private val hound = Cards.invent("Palooza Hound", "{1}{R}", "Creature — Dog", "", "2/1")
    private val ewe = Cards.invent("Palooza Ewe", "{1}{W}", "Creature — Sheep", "", "1/3")
    private val golem = Cards.invent("Palooza Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val cog = Cards.invent("Palooza Cog", "{1}", "Artifact")
    private val relic = Cards.invent("Palooza Relic", "{2}", "Artifact")
    private val engine = Cards.invent("Palooza Engine", "{3}", "Artifact")
    private val chalice = Cards.invent("Palooza Chalice", "{X}", "Artifact")
    private val wreath = Cards.invent("Palooza Wreath", "{1}{W}", "Enchantment")
    private val foundry = Cards.invent("Palooza Foundry", null, "Artifact Land", "{T}: Add {C}.")
    private val sage = Cards.invent("Palooza Sage", "{1}{W}", "Legendary Planeswalker — Palooza", "[+1]: You gain 1 life.", loyalty = "4")
    private val spark = Cards.invent("Palooza Spark", "{1}{R}", "Instant", "Palooza Spark deals 2 damage to any target.")
    private val demise = Cards.invent("Palooza Demise", "{B}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Palooza Shatter", "{R}", "Instant", "Destroy target artifact.")
    private val scour = Cards.invent("Palooza Scour", "{B}", "Instant", "Exile target card from a graveyard.")
    private val lapse = Cards.invent("Palooza Lapse", "{B}", "Sorcery", "Target player discards a card.")

    /** [player] has gained control of [name] for good. */
    private fun Scenario.controls(player: ScenarioPlayer, name: String) =
        effect(player, Mechanic.ControlledBy(Players.You), on = listOf(name), duration = Duration.Indefinitely)

    /** [player] casts [spell] at [target] for free, and everything resolves. */
    private fun Scenario.play(player: ScenarioPlayer, spell: String, target: String) {
        player.castsWithoutCosts(spell, target = target)
        resolveAll()
    }

    // ---- Herdsman's Bargain

    // CR 115.1, 400.3: her creatures only, one Bob owns too, which goes to Bob's hand
    @Test
    fun creaturesReturnToTheirOwners() = scenario(players = 3) {
        alice.battlefield("Plains", squire, calf)
        bob.battlefield(golem)
        controls(alice, golem)
        carol.battlefield(ram)
        alice.hand(bargain)
        alice.casts(bargain)
        assertEquals(setOf(target(squire), target(calf), target(golem)), decision<Decision.Targets>().options.toSet())
        alice.answers(Answer.Targets(listOf(target(calf), target(golem))))
        playOut(squire)
        expect {
            alice.graveyard has squire
            alice.hand.names shouldBe listOf(calf)
            bob.hand.names shouldBe listOf(golem)
        }
    }

    // CR 601.2c, 601.2h, 608.2b: a target may be the creature sacrificed; the others still return
    @Test
    fun aTargetMayBeTheSacrifice() = scenario {
        alice.battlefield("Plains", squire, calf)
        alice.hand(bargain)
        alice.casts(bargain)
        alice.answers(Answer.Targets(listOf(target(squire), target(calf))))
        playOut(squire)
        expect {
            alice.graveyard has squire
            alice.hand.names shouldBe listOf(calf)
        }
    }

    // CR 115.6, 601.2h: no target at all: cast, and the creature sacrificed
    @Test
    fun noTargetsStillCostsACreature() = scenario {
        alice.battlefield("Plains", squire, calf)
        alice.hand(bargain)
        alice.casts(bargain)
        alice.answers(Answer.Targets(emptyList()))
        playOut(squire)
        expect {
            alice.graveyard has squire
            alice.battlefield has calf
            alice.graveyard has bargain
        }
    }

    // ---- Sandglass of the Vanished

    // CR 605.1a, 605.3b: a mana ability, its counter put on at once
    @Test
    fun theSandglassCountsItsMana() = scenario {
        alice.battlefield(sandglass)
        alice.activates(sandglass, ability = 0)
        expect {
            stack.size shouldBe 0
            alice.pool.size shouldBe 1
            sandglass.counters(CounterKind.Time) shouldBe 1
        }
    }

    // CR 107.3a, 202.3: X is the number removed, not the number there; 110.4a: an instant card isn't a permanent card
    @Test
    fun theSandglassReturnsEverythingOfManaValueX() = scenario {
        alice.battlefield(sandglass, counters = listOf(CounterKind.Time to 3))
        alice.graveyard(calf, relic, wreath, squire, engine, spark, "Plains")
        bob.graveyard(golem)
        alice.activates(sandglass, ability = 1, x = 2)
        expect { alice.exile has sandglass }
        resolveAll()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(calf, relic, wreath)
            alice.graveyard.names.toSet() shouldBe setOf(squire, engine, spark, "Plains")
            bob.graveyard has golem
        }
    }

    // CR 202.3e: a card with {X} in its cost has X = 0 in the graveyard; no counter is needed for X = 0
    @Test
    fun theSandglassAtZero() = scenario {
        alice.battlefield(sandglass)
        alice.graveyard(chalice, squire, "Plains")
        alice.activates(sandglass, ability = 1, x = 0)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(chalice)
            alice.exile has sandglass
        }
    }

    // CR 118.3: no more counters than there are
    @Test
    fun theSandglassNeedsTheCounters() = scenario {
        alice.battlefield(sandglass, counters = listOf(CounterKind.Time to 2))
        alice.graveyard(engine)
        assertFailsWith<IllegalArgumentException> { alice.activates(sandglass, ability = 1, x = 3) }
    }

    // CR 602.5d: its return only as a sorcery, its mana at any time
    @Test
    fun theSandglassReturnsOnlyAsASorcery() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(sandglass, counters = listOf(CounterKind.Time to 2))
        alice.graveyard(calf)
        assertEquals(1, activatable().count { it == sandglass })
    }

    // ---- Recall the Works, Tolvar's Summons

    // CR 108.3, 400.3: the artifacts she controls, each to its owner's hand
    @Test
    fun yourArtifactsToTheirOwners() = scenario(players = 3) {
        alice.battlefield("Island", cog, golem, engine, calf)
        bob.battlefield(relic)
        controls(alice, relic)
        controls(carol, engine)
        alice.hand(recall)
        alice.casts(recall)
        playOut()
        expect {
            alice.hand.names.toSet() shouldBe setOf(cog, golem)
            bob.hand.names shouldBe listOf(relic)
            engine.controller shouldBe carol.id
            alice.battlefield has calf
        }
    }

    // CR 108.3, 109.2, 400.3: the artifacts Bob owns, one Carol controls too, not the one of Alice's he controls; a card in a graveyard isn't an artifact
    @Test
    fun theArtifactsAPlayerOwns() = scenario(players = 3) {
        alice.battlefield("Island", "Island", relic)
        bob.battlefield(cog, golem, foundry, engine, calf)
        bob.graveyard(chalice)
        controls(bob, relic)
        controls(carol, engine)
        alice.hand(summons)
        alice.casts(summons, target = "bob")
        playOut()
        expect {
            bob.hand.names.toSet() shouldBe setOf(cog, golem, foundry, engine)
            bob.graveyard has chalice
            relic.controller shouldBe bob.id
            calf.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Cogwise Insight

    // CR 702.41a, 601.2f: {1} less for each artifact, tapped ones too, never less than the {U}
    @Test
    fun theInsightCostsLessForEachArtifact() = listOf(listOf(cog, golem, foundry) to 2, listOf(cog, golem, relic, engine, flask, strainer) to 1)
        .forEach { (artifacts, paid) ->
            scenario {
                alice.battlefield(*artifacts.toTypedArray(), tapped = true)
                alice.battlefield("Island", "Island", "Island")
                bob.battlefield(chalice)
                alice.hand(insight)
                alice.library("Swamp", "Forest", "Plains")
                alice.casts(insight)
                playOut()
                expect { alice.hand.names shouldBe listOf("Swamp", "Forest") }
                assertEquals(artifacts.size + paid, tappedOf(alice))
            }
        }

    // ---- Thinning the Meek

    // CR 601.2h, 701.21a: her own creature, never Bob's
    @Test
    fun aCreatureForFourBlackMana() = scenario {
        alice.battlefield("Swamp", squire)
        bob.battlefield(calf)
        alice.hand(thinning, thinning)
        alice.casts(thinning)
        playOut()
        expect {
            alice.graveyard has squire
            alice.pool.size shouldBe 4
            bob.battlefield has calf
        }
        assertFalse(thinning in castable())
    }

    // ---- No Peace for the Fallen

    // CR 400.3, 700.4: what went there from the battlefield this turn, whoever controlled it; not a card discarded or there before
    @Test
    fun theFallenOfThisTurnReturn() = scenario(players = 3) {
        alice.battlefield(noPeace, calf, golem, cog)
        alice.graveyard(squire)
        alice.hand(hound)
        bob.battlefield(ewe)
        bob.hand(demise, demise, demise, shatter, lapse)
        controls(carol, golem)
        play(bob, demise, calf)
        play(bob, demise, golem)
        play(bob, demise, ewe)
        play(bob, shatter, cog)
        play(bob, lapse, "alice")
        alice.activates(noPeace)
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf(calf, golem)
            alice.graveyard.names.toSet() shouldBe setOf(squire, hound, cog, noPeace)
            bob.graveyard has ewe
        }
    }

    // ---- Dorvane, Scrap Visionary

    private fun Scenario.dorvaneWith(loyalty: Int, vararg artifacts: String) {
        alice.battlefield(dorvane, counters = listOf(CounterKind.Loyalty to loyalty))
        alice.battlefield(*artifacts)
    }

    // CR 602.2b, 601.2c, 701.21a: the card is targeted before the sacrifice, so it's never the artifact sacrificed
    @Test
    fun anArtifactForAnother() = scenario {
        dorvaneWith(3, cog, golem)
        alice.graveyard(engine, relic, calf)
        alice.activates(dorvane, ability = 1)
        assertEquals(setOf(target(engine), target(relic)), decision<Decision.Targets>().options.toSet())
        alice.answers(Answer.Targets(listOf(target(engine))))
        allPass()
        alice.chooses(cog)
        resolveAll()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(dorvane, golem, engine)
            alice.graveyard.names.toSet() shouldBe setOf(cog, relic, calf)
            dorvane.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 608.2c: with nothing to sacrifice, the card stays; the loyalty is paid (CR 606.4)
    @Test
    fun nothingToSacrificeReturnsNothing() = scenario {
        dorvaneWith(3)
        alice.graveyard(engine)
        bob.battlefield(cog)
        alice.activates(dorvane, ability = 1, target = engine)
        resolveAll()
        expect {
            alice.graveyard has engine
            bob.battlefield has cog
            dorvane.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 608.2b: its only target gone, nothing of it happens: no sacrifice either
    @Test
    fun noSacrificeWithoutTheTarget() = scenario {
        dorvaneWith(3, cog, golem)
        alice.graveyard(engine)
        bob.hand(scour)
        alice.activates(dorvane, ability = 1, target = engine)
        play(bob, scour, engine)
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(dorvane, cog, golem)
            alice.exile has engine
        }
    }

    // CR 114.4, 404.1, 603.7c, 110.2a, 400.7: every artifact put into her graveyard, one Bob controlled too, returns under her control at the next end
    // step; one that left the graveyard before then doesn't, nor does Carol's
    @Test
    fun theEmblemReturnsYourArtifacts() = scenario(players = 3) {
        dorvaneWith(10, cog, golem, engine)
        controls(bob, engine)
        carol.battlefield(relic)
        bob.hand(shatter, shatter, shatter, shatter, scour)
        alice.activates(dorvane, ability = 2)
        resolveAll()
        listOf(cog, golem, engine, relic).forEach { play(bob, shatter, it) }
        play(bob, scour, golem)
        expect { alice.graveyard.names.toSet() shouldBe setOf(dorvane, cog, engine) }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(cog, engine)
            engine.controller shouldBe alice.id
            alice.exile has golem
            carol.graveyard has relic
        }
    }

    // ---- Final Throw

    // CR 608.2c, 608.2d, 120.3c: as many as she sacrifices as it resolves, at Carol's planeswalker; none of them is no damage (CR 120.8)
    @Test
    fun asMuchDamageAsCreaturesSacrificed() = listOf(listOf(squire, calf), emptyList()).forEach { thrown ->
        scenario(players = 3) {
            alice.battlefield("Mountain", squire, calf, golem)
            bob.battlefield(ram)
            carol.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
            alice.hand(finalThrow)
            alice.casts(finalThrow, target = sage)
            allPass()
            assertEquals(listOf(squire, calf, golem).map { card(it) }.toSet(), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(*thrown.toTypedArray())
            resolveAll()
            expect {
                sage.counters(CounterKind.Loyalty) shouldBe 4 - thrown.size
                alice.battlefield.names.toSet() shouldBe setOf("Mountain", squire, calf, golem) - thrown.toSet()
            }
        }
    }

    // CR 608.2b: its target gone, nothing is sacrificed
    @Test
    fun nothingThrownAtNothing() = scenario {
        alice.battlefield("Mountain", squire, golem)
        bob.battlefield(calf)
        alice.hand(finalThrow)
        bob.hand(demise)
        alice.casts(finalThrow, target = calf)
        play(bob, demise, calf)
        expect {
            alice.graveyard.names shouldBe listOf(finalThrow)
            alice.battlefield.names.toSet() shouldBe setOf("Mountain", squire, golem)
        }
    }

    // ---- Sporeling Levy

    // CR 614.10, 504.1: no draw step for her, one for Bob; CR 302.6: creatures that just came may be tapped for a cost without {T}
    @Test
    fun cardsFromTwoCreaturesInsteadOfTheDrawStep() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(levy, "Forest")
        alice.library("Island", "Swamp", "Plains")
        bob.library("Island", "Swamp", "Plains")
        alice.battlefield(calf, squire, sick = true)
        alice.activates(levy, choosing = listOf(calf, squire))
        playOut(calf, squire)
        expect {
            alice.hand.names shouldBe listOf("Island")
            calf.tapped shouldBe true
            squire.tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.hand.size shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { bob.hand.size shouldBe 1 }
    }

    // ---- Titanwright Vault

    // CR 608.2h: the artifacts are counted as the ability resolves
    @Test
    fun theVaultCountsArtifactsAsItResolves() = listOf(false, true).forEach { shattered ->
        scenario {
            alice.battlefield(vault, "Mountain", "Mountain", "Mountain", cog, golem)
            alice.hand(calf)
            alice.library("Island", "Swamp", "Plains")
            bob.hand(shatter)
            alice.activates(vault, ability = 1)
            while (pending != null) alice.answers(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            if (shattered) bob.castsWithoutCosts(shatter, target = cog)
            playOut(if (shattered) "Island" else "Swamp")
            expect {
                alice.graveyard has calf
                alice.hand.names shouldBe listOf(if (shattered) "Island" else "Swamp")
                alice.library.names shouldBe if (shattered) listOf("Swamp", "Plains") else listOf("Plains", "Island")
            }
        }
    }

    // ---- Ruinous Compact

    // CR 107.3a, 202.3, 701.8a: on Bob's turn, everyone's artifacts, creatures and enchantments of mana value 2 or less, an artifact land too; not a
    // planeswalker, a land or the mana value 3
    @Test
    fun theCompactDestroysThreeKinds() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(compact, "Swamp", "Swamp", squire)
        bob.battlefield(golem, wreath, engine, "Forest")
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
        carol.battlefield(calf, foundry)
        alice.activates(compact, x = 2)
        expect { alice.graveyard has compact }
        playOut()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf("Swamp")
            bob.battlefield.names.toSet() shouldBe setOf(engine, sage, "Forest")
            carol.battlefield.size shouldBe 0
        }
    }

    // CR 202.3b: for X = 0 only what has mana value 0
    @Test
    fun theCompactAtZero() = scenario {
        alice.battlefield(compact, squire, flask)
        bob.battlefield(foundry, "Forest")
        alice.activates(compact, x = 0)
        playOut()
        expect {
            alice.battlefield.names shouldBe listOf(squire)
            bob.battlefield.names shouldBe listOf("Forest")
        }
    }

    // ---- Hour Strainer

    // CR 601.2h, 602.2b: tapped for its cost, it may be one of the five sacrificed; with only four artifacts it can't be activated. CR 500.7
    @Test
    fun theStrainerIsOneOfTheFive() {
        scenario {
            alice.battlefield(strainer, cog, golem, relic)
            bob.battlefield(engine)
            assertFalse(strainer in activatable())
        }
        scenario {
            alice.battlefield(strainer, cog, golem, relic, engine, calf)
            alice.library("Island", "Island")
            assertTrue(strainer in activatable())
            alice.activates(strainer)
            playOut()
            expect { alice.battlefield.names shouldBe listOf(calf) }
            advanceTo(TurnStep.PrecombatMain, turn = 2)
            assertEquals(alice.id, state.turn.active)
        }
    }

    // ---- Solder Flask

    // CR 701.19a, 701.19b: an artifact that isn't a creature is regenerated too: tapped instead of destroyed, once
    @Test
    fun theFlaskSavesAnArtifactOnce() = scenario {
        alice.battlefield(flask, relic)
        bob.hand(shatter, shatter)
        alice.activates(flask, target = relic)
        resolveAll()
        play(bob, shatter, relic)
        expect {
            alice.battlefield has relic
            relic.tapped shouldBe true
        }
        play(bob, shatter, relic)
        expect { alice.graveyard has relic }
    }
}
