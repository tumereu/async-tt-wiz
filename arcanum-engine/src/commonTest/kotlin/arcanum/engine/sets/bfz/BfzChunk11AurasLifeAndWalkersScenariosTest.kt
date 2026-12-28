package arcanum.engine.sets.bfz

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * BFZ chunk 11: Auras that give and take flying, an emblem that lets entering creatures fight, scry by mana value, a sacrifice as an additional
 * cost, "whenever you gain life", and an ability granted to colorless creatures.
 */
class BfzChunk11AurasLifeAndWalkersScenariosTest {
    private val boon = Cards.invent("Feathered Boon", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, draw a card.
        Enchanted creature has flying.
    """)
    private val daubing = Cards.invent("Goblin Battle Daubing", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+2 and has haste.
    """)
    private val loops = Cards.invent("Constricting Loops", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets -6/-0 and loses flying.
    """)
    private val neria = Cards.invent("Neria, Mistress of the Deeps", "{2}{G}{U}", "Legendary Planeswalker — Kiora", """
        [+1]: Untap up to one target creature and up to one target land.
        [−2]: Reveal the top four cards of your library. You may put a creature card and/or a land card from among them into your hand. Put the rest into your graveyard.
        [−8]: You get an emblem with "Whenever a creature you control enters, you may have it fight target creature." Then create three 8/8 blue Octopus creature tokens.
    """, loyalty = "4")
    private val insight = Cards.invent("Insight of the Unmaker", "{3}{U}{U}", "Sorcery",
        "Scry X, where X is the greatest mana value among permanents you control, then draw three cards.")
    private val patrol = Cards.invent("Galecrest Patrol", "{3}{U}{U}", "Creature — Merfolk Wizard", """
        Flying
        Whenever this creature deals combat damage to a player, scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
    """, "4/3")
    private val reaping = Cards.invent("Reaping at the Altar", "{1}{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Draw two cards.
    """)
    private val splintered = Cards.invent("Splintered Bones", "{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        Destroy target creature.
    """)
    private val culling = Cards.invent("Grisly Culling", "{6}", "Sorcery",
        "Until end of turn, colorless creatures you control gain \"{T}: This creature deals damage equal to its power to target creature.\"")
    private val nightwatch = Cards.invent("Nightwatch of Kalastria", "{4}{B}", "Creature — Vampire Warrior Ally",
        "Whenever you gain life, this creature gains flying until end of turn.", "4/5")
    private val familiar = Cards.invent("Familiar of Malakir", "{2}{B}", "Creature — Bat", """
        Flying, deathtouch
        Whenever you gain life, this creature gets +1/+1 until end of turn.
    """, "2/1")
    private val assassin = Cards.invent("Assassin of Nirkana", "{2}{B}", "Creature — Vampire Assassin Ally",
        "Whenever you gain life, this creature gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)", "2/3")
    private val surge = Cards.invent("Surge of Growth", "{1}{G}", "Instant",
        "Target creature gets +2/+2 until end of turn. You may put a land card from your hand onto the battlefield.")
    private val tactics = Cards.invent("Paired Tactics", "{1}{W}", "Instant",
        "Up to two target creatures each get +1/+2 until end of turn. You gain 2 life.")
    private val lateGolem = Cards.invent("Tardy Rubble Golem", "{4}", "Artifact Creature — Golem", "Haste", "4/4")

    // ---- Auras

    // CR 613.7: of the Aura that gives flying and the one that takes it, the later one decides; CR 613.4c: the power may be negative
    @Test
    fun theLaterAuraDecidesAboutFlying() = listOf(listOf(boon, loops) to false, listOf(loops, boon) to true).forEach { (auras, flies) ->
        scenario {
            alice.library("Plains", "Island")
            alice.battlefield("Plains", "Plains", "Island", "Island")
            alice.hand(boon, loops)
            bob.battlefield(Plain.bear)
            auras.forEach { alice.casts(it, target = Plain.bear); playOut() }
            expect {
                if (flies) Plain.bear hasKeyword Keyword.Flying.kind else Plain.bear lacksKeyword Keyword.Flying.kind
                Plain.bear.power shouldBe -4
                Plain.bear.toughness shouldBe 2
                alice.hand has "Plains"
            }
        }
    }

    // CR 702.10b: with haste the creature that just came attacks
    @Test
    fun theDaubedCreatureAttacksAtOnce() = scenario {
        alice.battlefield(Plain.bear, sick = true)
        alice.battlefield("Mountain", "Mountain")
        alice.hand(daubing)
        alice.casts(daubing, target = Plain.bear)
        playOut()
        hits(Plain.bear)
        expect { bob.life shouldBe 16 }
    }

    // ---- The planeswalker

    // CR 115.1, 701.26b
    @Test
    fun neriaUntapsACreatureAndALand() = scenario {
        alice.battlefield(neria, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(Plain.bear, "Forest", tapped = true)
        alice.activates(neria, ability = 0, targets = listOf(Plain.bear, "Forest"))
        playOut()
        expect {
            Plain.bear.tapped shouldBe false
            "Forest".tapped shouldBe false
            neria.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 608.2c: the emblem is there before the three Octopuses enter, so each of them may fight, an opponent's creature or another's (3 players);
    // CR 701.14a
    @Test
    fun eachOctopusFights() = scenario(players = 3) {
        alice.battlefield(neria, counters = listOf(CounterKind.Loyalty to 8))
        bob.battlefield(Plain.giant, Plain.ogre)
        carol.battlefield(Plain.dragon)
        alice.activates(neria, ability = 2)
        allPass()
        val prey = mutableListOf(Plain.giant, Plain.ogre, Plain.dragon)
        while (prey.isNotEmpty()) when (val open = pending) {
            is Decision.OrderTriggers -> answer(Answer.Order(open.triggers.map { it.index }))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(prey.removeAt(0)))))
            else -> error("Three triggers with a target each, not $open")
        }
        playOut()
        expect {
            neria.zone shouldBe Zone.Graveyard
            bob.graveyard has Plain.giant
            bob.graveyard has Plain.ogre
            carol.graveyard has Plain.dragon
            alice.battlefield.names.count { it == "Octopus Token" } shouldBe 3
        }
    }

    // CR 603.5: the fight may be declined as the ability resolves
    @Test
    fun theFightsMayBeDeclined() = scenario {
        alice.battlefield(neria, counters = listOf(CounterKind.Loyalty to 8))
        bob.battlefield(Plain.giant)
        alice.activates(neria, ability = 2)
        playOut(Plain.giant, may = false)
        expect {
            Plain.giant.zone shouldBe Zone.Battlefield
            Plain.giant.view.obj?.damage shouldBe 0
        }
    }

    // ---- Scry

    // CR 701.22a, 608.2h: X is 3, by Alice's own Golem and not Bob's Giant or the spell itself; the cards kept on top are drawn
    @Test
    fun insightScriesByTheGreatestManaValue() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", Plain.golem)
        bob.battlefield(Plain.giant)
        alice.hand(insight)
        alice.library("Swamp", "Mountain", "Plains", "Forest", Plain.bear, Plain.ogre)
        alice.casts(insight)
        allPass()
        assertEquals(3, (pending as Decision.ChooseObjects).options.size)
        playOut("Swamp", "Mountain")
        expect {
            alice.hand has "Plains"
            alice.hand has "Forest"
            alice.hand has Plain.bear
            alice.library.names.first() shouldBe Plain.ogre
            alice.library.names.takeLast(2).toSet() shouldBe setOf("Swamp", "Mountain")
        }
    }

    // CR 510.2, 603.2, 701.22a
    @Test
    fun patrolScriesWhenItHits() = scenario {
        alice.battlefield(patrol)
        alice.library("Swamp", "Mountain", "Plains")
        hits(patrol)
        playOut("Swamp")
        expect {
            bob.life shouldBe 16
            alice.library.names shouldBe listOf("Mountain", "Plains", "Swamp")
        }
    }

    // ---- A sacrifice as an additional cost

    // CR 601.2h: the creature is sacrificed as the spell is cast, before it resolves
    @Test
    fun reapingSacrificesAsItIsCast() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.elf)
        alice.hand(reaping)
        alice.library("Plains", "Island", "Forest")
        alice.casts(reaping, choosing = listOf(Plain.elf))
        expect {
            alice.graveyard has Plain.elf
            alice.hand lacks "Plains"
        }
        playOut()
        expect {
            alice.hand has "Plains"
            alice.hand has "Island"
            alice.library has "Forest"
        }
    }

    // CR 118.3, 601.2h: without a creature of your own the cost can't be paid
    @Test
    fun splinteredBonesNeedsACreatureToSacrifice() = listOf(true, false).forEach { own ->
        scenario {
            alice.battlefield("Swamp")
            if (own) alice.battlefield(Plain.elf)
            bob.battlefield(Plain.giant)
            alice.hand(splintered)
            assertEquals(own, splintered in castable())
            if (own) {
                alice.casts(splintered, target = Plain.giant, choosing = listOf(Plain.elf))
                playOut()
                expect {
                    alice.graveyard has Plain.elf
                    bob.graveyard has Plain.giant
                }
            }
        }
    }

    // CR 601.2c, 601.2h: targets are chosen before costs are paid, so the target itself may be sacrificed; CR 608.2b: the spell then doesn't resolve
    @Test
    fun theTargetMayBeTheSacrifice() = scenario {
        alice.battlefield("Swamp", Plain.elf)
        bob.battlefield(Plain.giant)
        alice.hand(splintered)
        alice.casts(splintered, target = Plain.elf, choosing = listOf(Plain.elf))
        playOut()
        expect {
            alice.graveyard has Plain.elf
            alice.graveyard has splintered
            bob.battlefield has Plain.giant
        }
    }

    // ---- Until end of turn

    // CR 611.2c: the colorless creatures there as it resolves gain the ability, not a colored one or one that comes later; CR 120.1, 608.2h
    @Test
    fun colorlessCreaturesThereDealDamage() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", Plain.golem, Plain.ogre)
        bob.battlefield(Plain.giant)
        alice.hand(culling, lateGolem)
        alice.casts(culling)
        playOut()
        alice.castsWithoutCosts(lateGolem)
        playOut()
        assertEquals(listOf(true, false, false), listOf(Plain.golem, Plain.ogre, lateGolem).map { it in activatable() })
        alice.activates(Plain.golem, target = Plain.giant)
        playOut()
        expect {
            Plain.golem.tapped shouldBe true
            Plain.giant.view.obj?.damage shouldBe 3
        }
    }

    // CR 119.9: gaining 2 life is one gain, so each ability triggers once; an opponent's gain triggers nothing
    @Test
    fun gainingLifeTriggersOnce() = scenario {
        alice.battlefield(nightwatch, familiar, assassin, "Plains", "Plains")
        alice.hand(tactics)
        bob.hand(Plain.heal)
        bob.castsWithoutCosts(Plain.heal)
        playOut()
        expect { familiar.power shouldBe 2 }
        alice.casts(tactics, targets = listOf(familiar, nightwatch))
        playOut()
        expect {
            alice.life shouldBe 22
            familiar.power shouldBe 4
            familiar.toughness shouldBe 4
            nightwatch.power shouldBe 5
            nightwatch.toughness shouldBe 7
            nightwatch hasKeyword Keyword.Flying.kind
            assassin hasKeyword Keyword.Deathtouch.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            familiar.power shouldBe 2
            nightwatch lacksKeyword Keyword.Flying.kind
            assassin lacksKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 305.4: the land put onto the battlefield isn't the turn's land play
    @Test
    fun surgePutsALandAndLeavesTheLandPlay() = scenario {
        alice.battlefield("Forest", "Forest", Plain.bear)
        alice.hand(surge, "Island", "Swamp")
        alice.casts(surge, target = Plain.bear)
        playOut("Island")
        alice.plays("Swamp")
        expect {
            Plain.bear.power shouldBe 4
            alice.battlefield has "Island"
            alice.battlefield has "Swamp"
        }
    }

    // CR 608.2b: with its only target gone nothing of the spell happens, no land either
    @Test
    fun surgeWithoutItsTargetPutsNoLand() = scenario {
        alice.battlefield("Forest", "Forest", Plain.bear)
        alice.hand(surge, "Island", Plain.doom)
        alice.casts(surge, target = Plain.bear)
        alice.castsWithoutCosts(Plain.doom, target = Plain.bear)
        playOut("Island")
        expect {
            alice.graveyard has surge
            alice.hand has "Island"
        }
    }
}
