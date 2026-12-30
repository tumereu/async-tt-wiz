package arcanum.engine.sets.m15

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** M15 chunk 08, played: regeneration in combat, milling by charge counters, lands and a creature that add mana, additional costs, and restrictions on
 * blocking, countering and casting. The cards are invented, with the real cards' oracle text. */
class M15Chunk08ManaAndCastingScenariosTest {
    private val reprieve = Cards.invent("Venomous Reprieve", "{2}{B}", "Instant", "Target creature gains deathtouch until end of turn. Regenerate it.")
    private val chronometer = Cards.invent("Millstone Chronometer", "{2}", "Artifact",
        "{T}: Put a charge counter on this artifact.\n{T}: Target player mills X cards, where X is the number of charge counters on this artifact.")
    private val spriteling = Cards.invent("Catalyst Spriteling", "{1}{R}", "Creature — Elemental",
        "{T}, Sacrifice this creature: Add {C}{C}. If any of that mana is spent on a creature spell, it gains haste until end of turn.", "2/1")
    private val warren = Cards.invent("Sliver Warren", null, "Land", """
        {T}: Add {C}.
        {T}: Add one mana of any color. Spend this mana only to cast a Sliver spell.
        {5}, {T}: Create a 1/1 colorless Sliver creature token. Activate only if you control a Sliver.
    """.trimIndent())
    private val legacy = Cards.invent("Legacy of the Fallen Beast", "{1}{G}", "Sorcery",
        "As an additional cost to cast this spell, sacrifice a creature.\nDraw cards equal to the sacrificed creature's power.")
    private val scrapburst = Cards.invent("Scrapburst", "{1}{R}", "Instant",
        "As an additional cost to cast this spell, sacrifice an artifact.\nScrapburst deals 5 damage to any target.")
    private val tern = Cards.invent("Cloudline Tern", "{1}{U}", "Creature — Bird", "Flying\nThis creature can block only creatures with flying.", "2/1")
    private val engine = Cards.invent("Skittering Ruin Engine", "{6}", "Artifact Creature — Construct",
        "This creature can't be blocked by creatures with power 2 or less.\nWhen this creature dies, it deals 6 damage to target opponent or planeswalker.", "6/6")
    private val stomper = Cards.invent("Unstoppable Stomper", "{3}{G}{G}{G}", "Creature — Beast", "This spell can't be countered.\nTrample", "8/8")
    private val seraph = Cards.invent("Mirage Seraph", "{2}{U}", "Creature — Angel Illusion", "Cast this spell only if you've cast another spell this turn.\nFlying", "4/4")

    private fun painland(name: String, a: String, b: String) = Cards.invent(name, null, "Land", "{T}: Add {C}.\n{T}: Add {$a} or {$b}. This land deals 1 damage to you.")
    private val painlands = listOf(
        Triple(painland("Cinderlight Smithy", "R", "W"), Color.Red, Color.White),
        Triple(painland("Hollows of Penance", "W", "B"), Color.White, Color.Black),
        Triple(painland("Blightmoss Barrens", "B", "G"), Color.Black, Color.Green),
        Triple(painland("Boilglass Reef", "U", "R"), Color.Blue, Color.Red),
        Triple(painland("Fernwave Coast", "G", "U"), Color.Green, Color.Blue),
    )

    private val hatchling = Cards.invent("Barley Hatchling", "{G}", "Creature — Sliver", pt = "1/1")
    private val sprite = Cards.invent("Barley Sage", "{G}", "Creature — Elf", pt = "1/1")
    private val ox = Cards.invent("Barley Ox", "{3}{G}", "Creature — Ox", pt = "2/4")
    private val colossus = Cards.invent("Barley Colossus", "{5}", "Artifact Creature — Golem", pt = "3/3")
    private val hawk = Cards.invent("Barley Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val walker = Cards.invent("Barley Archivist", "{3}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "7")
    private val denial = Cards.invent("Barley Denial", "{0}", "Instant", "Counter target spell.")
    private val whim = Cards.invent("Barley Whim", "{0}", "Instant", "You gain 1 life.")
    private val verdict = Cards.invent("Barley Verdict", "{0}", "Instant", "Destroy target creature.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.chooseColor(color: Color) { if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(color)) }

    // CR 702.2b, 704.5h: one deathtouch damage destroys the colossus; CR 701.19a: the regenerated creature is tapped, removed from combat, and stays
    @Test
    fun theReprievedBlockerKillsAndSurvives() = scenario {
        alice.battlefield(colossus)
        bob.battlefield(sprite)
        bob.hand(reprieve)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(colossus)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sprite to colossus)
        alice.passes()
        bob.castsWithoutCosts(reprieve, target = sprite)
        resolveAll()
        expect { sprite hasKeyword Keyword.Deathtouch.kind }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has colossus
            bob.battlefield has sprite
            sprite.tapped shouldBe true
        }
        assertTrue(state.combat?.blockers.orEmpty().none { it.id == card(sprite) })
    }

    // CR 608.2h: X is counted as the ability resolves; CR 701.17a: any player can be the target
    @Test
    fun theChronometerMillsAsManyAsItsCounters() = scenario(players = 3) {
        alice.battlefield(chronometer, counters = listOf(CounterKind.Named("charge") to 3))
        carol.library(*lands("Swamp", 5))
        alice.activates(chronometer, ability = 1, target = "carol")
        resolveAll()
        expect {
            carol.graveyard.size shouldBe 3
            carol.library.size shouldBe 2
            chronometer.counters(CounterKind.Named("charge")) shouldBe 3
        }
    }

    // CR 122.1, 602.5a: either ability taps it, so the counter it gets counts from its next untap; with none it mills nothing
    @Test
    fun theChronometerCountsOrMillsEachTurn() = scenario {
        alice.battlefield(chronometer)
        bob.library("Swamp", "Swamp")
        alice.activates(chronometer, ability = 0)
        resolveAll()
        expect { chronometer.counters(CounterKind.Named("charge")) shouldBe 1 }
        assertFails { alice.activates(chronometer, ability = 1, target = "bob") }
    }

    // CR 605.3b, 120.3: each colour costs 1 damage; CR 602.5a, 107.5: tapped for one ability, the land can't pay for the other
    @Test
    fun aPainlandTapsForOneManaOnly() = painlands.forEach { (land, first, second) ->
        for (color in listOf(first, second)) scenario {
            alice.battlefield(land)
            alice.activates(land, ability = 1, color = color)
            chooseColor(color)
            expect {
                alice.pool.size shouldBe 1
                alice.pool.single().color shouldBe color
                alice.life shouldBe 19
                land.tapped shouldBe true
            }
            assertFails { alice.activates(land, ability = 0) }
        }
    }

    // CR 106.6: the two mana spent on two creature spells give both haste
    @Test
    fun theSpritelingHastensEachCreatureItsManaPaysFor() = scenario {
        val runner = Cards.invent("Barley Runner", "{1}", "Artifact Creature — Construct", pt = "1/1")
        val dasher = Cards.invent("Barley Dasher", "{1}", "Artifact Creature — Construct", pt = "1/1")
        alice.battlefield(spriteling)
        alice.hand(runner, dasher)
        alice.activates(spriteling)
        expect {
            alice.graveyard has spriteling
            alice.pool.size shouldBe 2
        }
        alice.casts(runner)
        resolveAll()
        alice.casts(dasher)
        resolveAll()
        expect {
            runner hasKeyword Keyword.Haste.kind
            dasher hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runner, dasher)
        expect { dasher.tapped shouldBe true }
    }

    // CR 106.6: "any of that mana": one of the two is enough, the rest from a land; without it there is no haste
    @Test
    fun theSpritelingsManaNeedsOnlyToBePartOfThePayment() = scenario {
        alice.battlefield(spriteling, "Forest", "Forest", "Forest")
        alice.hand(ox, sprite)
        alice.activates(spriteling)
        alice.casts(ox)
        resolveAll()
        alice.casts(sprite)
        resolveAll()
        expect {
            alice.pool.size shouldBe 0
            ox hasKeyword Keyword.Haste.kind
            sprite.zone shouldBe Zone.Battlefield
            sprite lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 106.6, 106.1b: a coloured mana for a Sliver spell
    @Test
    fun theWarrenPaysForASliver() = scenario {
        alice.battlefield(warren)
        alice.hand(hatchling)
        alice.activates(warren, ability = 1, color = Color.Green)
        chooseColor(Color.Green)
        alice.casts(hatchling)
        resolveAll()
        expect { hatchling.zone shouldBe Zone.Battlefield }
    }

    // CR 106.6: not for another creature spell
    @Test
    fun theWarrenPaysForNoOtherCreature() = scenario {
        alice.battlefield(warren)
        alice.hand(sprite)
        alice.activates(warren, ability = 1, color = Color.Green)
        chooseColor(Color.Green)
        perform(Input.Cast(alice.id, card(sprite)))
        assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Pool })
    }

    // CR 602.5: with a Sliver of your own the third ability makes another
    @Test
    fun theWarrenBreedsSlivers() = scenario {
        alice.battlefield(warren, hatchling, *lands("Forest", 5))
        alice.activates(warren, ability = 2)
        resolveAll()
        expect {
            alice.battlefield has "Sliver Token"
            "Sliver Token".colors shouldBe emptyList()
            warren.tapped shouldBe true
        }
    }

    // CR 602.5: an opponent's Sliver doesn't count
    @Test
    fun theWarrenNeedsYourOwnSliver() = scenario {
        alice.battlefield(warren, *lands("Forest", 5))
        bob.battlefield(hatchling)
        assertFails { alice.activates(warren, ability = 2) }
    }

    // CR 601.2h, 608.2h: sacrificed as the spell is cast; its power as it last existed, counters included
    @Test
    fun theLegacyDrawsTheSacrificedPower() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.battlefield(ox, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        alice.hand(legacy)
        alice.library(*lands("Swamp", 5))
        alice.casts(legacy, choosing = listOf(ox))
        expect { alice.graveyard has ox }
        resolveAll()
        expect { alice.hand.size shouldBe 3 }
    }

    // CR 118.8, 601.2h: the artifact is gone even before the spell resolves
    @Test
    fun scrapburstSacrificesAnArtifact() = scenario {
        alice.battlefield(colossus, sprite, "Mountain", "Mountain")
        alice.hand(scrapburst)
        alice.casts(scrapburst, target = "bob", choosing = listOf(colossus))
        expect { alice.graveyard has colossus }
        resolveAll()
        expect {
            bob.life shouldBe 15
            alice.battlefield has sprite
        }
    }

    // CR 601.2h: a cost that can't be paid: no artifact, no spell
    @Test
    fun scrapburstNeedsAnArtifact() = scenario {
        alice.battlefield(sprite, "Mountain", "Mountain")
        alice.hand(scrapburst)
        assertFails { alice.casts(scrapburst, target = "bob") }
    }

    // CR 509.1b: it blocks a flying creature
    @Test
    fun theTernBlocksAFlier() = scenario {
        alice.battlefield(hawk, sprite)
        bob.battlefield(tern)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hawk, sprite)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(tern to hawk)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has hawk
            bob.life shouldBe 19
        }
    }

    // CR 509.1b: but not one on the ground
    @Test
    fun theTernBlocksNothingOnTheGround() = scenario {
        alice.battlefield(hawk, sprite)
        bob.battlefield(tern)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hawk, sprite)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(tern to sprite) }
    }

    // CR 509.1b: power 2 can't block it, power 3 can
    @Test
    fun theRuinEngineIsBlockedOnlyByPowerThree() = scenario {
        alice.battlefield(engine)
        bob.battlefield(colossus, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(engine)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(colossus to engine)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has colossus
            bob.life shouldBe 20
        }
    }

    // CR 509.1b
    @Test
    fun theRuinEngineIsNotBlockedByPowerTwo() = scenario {
        alice.battlefield(engine)
        bob.battlefield(colossus, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(engine)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ox to engine) }
    }

    // CR 115.1, 120.3c: any opponent or any planeswalker, never yourself; the damage removes loyalty
    @Test
    fun theDyingRuinEngineHitsAPlaneswalker() = scenario(players = 3) {
        alice.battlefield(engine)
        alice.hand(verdict)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 7))
        alice.casts(verdict, target = engine)
        resolveAll()
        val options = decision<Decision.Targets>().options
        assertTrue(target("bob") in options && target("carol") in options && target("alice") !in options)
        playOut(walker)
        expect { walker.counters(CounterKind.Loyalty) shouldBe 1 }
    }

    // CR 701.6a, 101.2: it is a legal target, but the counterspell does nothing to it
    @Test
    fun theStomperIsNotCountered() = scenario {
        alice.hand(stomper)
        bob.hand(denial)
        alice.battlefield(*lands("Forest", 6))
        alice.casts(stomper)
        alice.passes()
        bob.casts(denial, target = stomper)
        resolveAll()
        expect {
            alice.battlefield has stomper
            bob.graveyard has denial
        }
    }

    // CR 601.3: a spell you cast earlier this turn is enough, even a countered one
    @Test
    fun theSeraphFollowsAnotherSpell() = scenario {
        alice.battlefield(*lands("Island", 3))
        alice.hand(whim, seraph)
        bob.hand(denial)
        alice.casts(whim)
        alice.passes()
        bob.casts(denial, target = whim)
        resolveAll()
        alice.casts(seraph)
        resolveAll()
        expect {
            alice.battlefield has seraph
            alice.life shouldBe 20
        }
    }

    // CR 601.3: an opponent's spell doesn't count
    @Test
    fun theSeraphIsNotTheFirstSpell() = scenario {
        alice.battlefield(*lands("Island", 3))
        alice.hand(seraph)
        bob.hand(whim)
        alice.passes()
        bob.casts(whim)
        resolveAll()
        assertFails { alice.casts(seraph) }
    }
}
