package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** M15 chunk 11, played: life lost by the attacked player, Goblins that must attack, counters paid for damage, life lost last turn, copies with
 * an ability of their own, cards revealed by a cast trigger's X, an opponent's search punished, and lands counted. The cards are invented, with
 * the real cards' oracle text. */
class M15Chunk11LifeCombatSearchTypesScenariosTest {
    private val draining = Cards.invent("Draining Sliver", "{1}{B}", "Creature — Sliver",
        "Whenever a Sliver you control attacks, defending player loses 1 life.", "1/1")
    private val horror = Cards.invent("Bile-Winged Horror", "{2}{B}", "Creature — Phyrexian Horror", "Flying\nWhen this creature enters, you lose 3 life.", "3/3")
    private val boss = Cards.invent("Goblin Mob-Boss", "{2}{R}", "Creature — Goblin Warrior", """
        Other Goblin creatures you control attack each combat if able.
        At the beginning of combat on your turn, create a 1/1 red Goblin creature token with haste.
        Whenever this creature attacks, it gets +1/+0 until end of turn for each other attacking Goblin.
    """.trimIndent(), "2/2")
    private val tormentor = Cards.invent("Petty Tormentor", "{B}", "Creature — Human Assassin", """
        {B}, {T}, Pay 1 life: Put a +1/+1 counter on this creature.
        {2}{B}, {T}, Remove X +1/+1 counters from this creature: It deals X damage to target creature.
    """.trimIndent(), "1/1")
    private val banquet = Cards.invent("Banquet of the Fallen", "{2}{B}", "Enchantment",
        "At the beginning of each upkeep, if an opponent lost life last turn, put a +1/+1 counter on target creature you control.")
    private val wall = Cards.invent("Wall of Severed Arms", "{2}{B}", "Creature — Zombie Wall", """
        Defender
        Whenever you gain life, put a +1/+1 counter on this creature.
        {5}{B}{B}, Sacrifice this creature: Target player loses X life, where X is this creature's power.
    """.trimIndent(), "0/3")
    private val crow = Cards.invent("Gravefield Crow", "{2}{B}", "Creature — Zombie Bird", "Flying\nThis creature enters tapped.", "2/2")
    private val pretender = Cards.invent("Shifting Pretender", "{4}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of a creature you control, except it has \"{2}{U}{U}: Return this creature to its owner's hand.\"", "0/0")
    private val revoker = Cards.invent("Nullspike Revoker", "{2}", "Artifact Creature — Phyrexian Horror", """
        As this creature enters, choose a nonland card name.
        Activated abilities of sources with the chosen name can't be activated.
    """.trimIndent(), "2/1")
    private val scavenger = Cards.invent("Moldgrove Scavenger", "{3}{G}", "Creature — Fungus Horror",
        "This creature enters with a number of +1/+1 counters on it equal to the number of creature cards in all graveyards.", "0/0")
    private val rootwyrm = Cards.invent("Primordial Rootwyrm", "{X}{G}{G}", "Creature — Plant Hydra", """
        When you cast this spell, reveal the top X cards of your library. You may put a nonland permanent card with mana value X or less from among them onto the battlefield. Then shuffle the rest into your library.
        This creature enters with X +1/+1 counters on it.
    """.trimIndent(), "0/0")
    private val marelle = Cards.invent("Marelle, Master Shaper", "{3}{U}", "Legendary Creature — Human Wizard",
        "{2}{U}, {T}, Sacrifice another creature: Reveal cards from the top of your library until you reveal a nonlegendary creature card. Put that card onto the battlefield and the rest on the bottom of your library in a random order.", "2/2")
    private val kazrith = Cards.invent("Vor Kazrith, Unchained", "{4}{B}{B}", "Legendary Creature — Demon", """
        Flying, trample
        Whenever an opponent searches their library, that player sacrifices a creature of their choice and loses 10 life.
        Whenever another creature dies, put a +1/+1 counter on Vor Kazrith.
    """.trimIndent(), "4/4")
    private val pilgrim = Cards.invent("Sunforged Pilgrim", "{2}{W}", "Creature — Human Cleric",
        "When this creature enters, you may search your library for an Aura card, reveal it, put it into your hand, then shuffle.", "1/2")
    private val twingrove = Cards.invent("Verdant Twingrove", "{5}{G}", "Creature — Treefolk Warrior", """
        Verdant Twingrove's power and toughness are each equal to the number of Forests you control.
        When this creature enters, create a green Treefolk Warrior creature token with "This token's power and toughness are each equal to the number of Forests you control."
    """.trimIndent(), "*/*")
    private val charger = Cards.invent("Dread Charger", "{5}{B}", "Creature — Nightmare Horse",
        "Flying\nDread Charger's power and toughness are each equal to the number of Swamps you control.", "*/*")
    private val tomb = Cards.invent("Ormendahl, Tomb of the Mire", null, "Legendary Land", "Each land is a Swamp in addition to its other land types.")
    private val kitefins = Cards.invent("Kelpshoal Kitefins", "{4}{U}{U}", "Creature — Fish",
        "Flying\nWhenever this creature or another creature you control enters, tap target creature an opponent controls.", "3/3")
    private val guard = Cards.invent("Vigilant Nightguard", "{2}{W}", "Creature — Human Soldier", "Whenever another creature enters, untap this creature.", "2/3")

    private val hatchling = Cards.invent("Tansy Hatchling", "{G}", "Creature — Sliver", pt = "1/1")
    private val goblin = Cards.invent("Tansy Goblin", "{R}", "Creature — Goblin", pt = "1/1")
    private val ox = Cards.invent("Tansy Ox", "{3}{G}", "Creature — Ox", pt = "2/4")
    private val bear = Cards.invent("Tansy Bear", "{1}{G}", "Creature — Bear", pt = "2/2")
    private val hawk = Cards.invent("Tansy Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val golem = Cards.invent("Tansy Golem", "{2}", "Artifact Creature — Golem", pt = "2/2")
    private val hero = Cards.invent("Tansy of the Meadow", "{2}{W}", "Legendary Creature — Human", pt = "3/3")
    private val acolyte = Cards.invent("Tansy Acolyte", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")
    private val mantle = Cards.invent("Tansy Mantle", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")
    private val glyph = Cards.invent("Tansy Glyph", "{W}", "Enchantment", "Creatures you control get +0/+1.")
    private val bolt = Cards.invent("Tansy Bolt", "{0}", "Instant", "Tansy Bolt deals 3 damage to any target.")
    private val hymn = Cards.invent("Tansy Hymn", "{0}", "Instant", "You gain 3 life.")
    private val denial = Cards.invent("Tansy Denial", "{0}", "Instant", "Counter target spell.")
    private val survey = Cards.invent("Tansy Survey", "{0}", "Instant", "Search your library for a basic land card, reveal it, put it into your hand, then shuffle.")
    private val calling = Cards.invent("Tansy Calling", "{0}", "Sorcery", "Create a 1/1 green Elf creature token.")

    private val plusOne = CounterKind.PowerToughness(1, 1)
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries(cards: Int = 6) = players.forEach { it.library(*lands("Island", cards)) }

    // CR 508.5: each Sliver's own defending player; not an Ox
    @Test
    fun eachPlayerASliverAttacksLosesLife() = scenario(players = 3) {
        alice.battlefield(draining, hatchling, ox)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(draining), TargetRef.Player(bob.id)), Attack(card(hatchling), TargetRef.Player(carol.id)),
            Attack(card(ox), TargetRef.Player(carol.id)))))
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    // CR 119.3
    @Test
    fun theHorrorCostsItsControllerLife() = scenario {
        alice.hand(horror)
        alice.castsWithoutCosts(horror)
        playOut()
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // CR 508.1d: the other Goblins, the hasty token too (CR 702.10b), must attack, their boss needn't; attacking, it counts them, not the Ox
    @Test
    fun theMobAttacksWithOrWithoutItsBoss() {
        scenario {
            alice.battlefield(boss, goblin, ox)
            advanceTo(TurnStep.DeclareAttackers)
            assertFails { alice.attacks(boss, goblin) }
            assertFails { alice.attacks(boss, "Goblin Token") }
            alice.attacks(boss, goblin, "Goblin Token", ox)
            playOut()
            expect {
                boss.power shouldBe 4
                boss.toughness shouldBe 2
            }
        }
        scenario {
            alice.battlefield(boss, goblin)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(goblin, "Goblin Token")
            playOut()
            expect { boss.power shouldBe 2 }
        }
    }

    // CR 602.2b: X only in counters; the mana is {2}{B} whatever X is
    @Test
    fun theTormentorDealsAsMuchAsItRemoves() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(tormentor, counters = listOf(plusOne to 3))
        bob.battlefield(ox)
        alice.activates(tormentor, ability = 1, target = ox, x = 2)
        playOut()
        assertEquals(2, state.objOrThrow(card(ox)).damage)
        expect {
            tormentor.counters(plusOne) shouldBe 1
            tormentor.tapped shouldBe true
        }
    }

    // CR 118.3: three counters can't pay for X = 4
    @Test
    fun theTormentorCantRemoveMoreThanItHas() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.battlefield(tormentor, counters = listOf(plusOne to 3))
        bob.battlefield(ox)
        assertFails { alice.activates(tormentor, ability = 1, target = ox, x = 4) }
    }

    // CR 119.4: the life is paid as it is activated
    @Test
    fun theTormentorGrowsForLife() = scenario {
        alice.battlefield(tormentor, "Swamp")
        alice.activates(tormentor)
        expect { alice.life shouldBe 19 }
        playOut()
        expect { tormentor.counters(plusOne) shouldBe 1 }
    }

    // CR 603.4: once however many opponents lost life, at the next turn's upkeep only, whoever's it is; not for its controller's own loss
    @Test
    fun theBanquetAsksForAnOpponentsLossLastTurn() = scenario(players = 3) {
        alice.battlefield(banquet, ox)
        alice.hand(bolt, bolt, bolt)
        libraries()
        alice.casts(bolt, target = "bob")
        playOut()
        alice.casts(bolt, target = "carol")
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut(ox)
        expect { ox.counters(plusOne) shouldBe 1 }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut(ox)
        expect { ox.counters(plusOne) shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.passes()
        alice.casts(bolt, target = "alice")
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut(ox)
        expect {
            alice.life shouldBe 17
            ox.counters(plusOne) shouldBe 1
        }
    }

    // CR 608.2h: the power it had, counters included, as it was sacrificed
    @Test
    fun theWallIsWorthThePowerItHad() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 7))
        alice.battlefield(wall, counters = listOf(plusOne to 2))
        alice.hand(hymn)
        alice.casts(hymn)
        playOut()
        expect { wall.power shouldBe 3 }
        alice.activates(wall, target = "carol")
        expect { alice.graveyard has wall }
        playOut()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 23
        }
    }

    // CR 614.1d
    @Test
    fun theCrowEntersTapped() = scenario {
        alice.hand(crow)
        alice.castsWithoutCosts(crow)
        playOut()
        expect { crow.tapped shouldBe true }
    }

    // CR 707.9a: a copy of its controller's creature only, with the ability; back in hand it is itself again (CR 400.7)
    @Test
    fun thePretenderCopiesAndGoesBack() = scenario {
        alice.battlefield(ox, *lands("Island", 4))
        bob.battlefield(hero)
        alice.hand(pretender)
        alice.castsWithoutCosts(pretender)
        playOut(hero, ox)
        expect {
            pretender.power shouldBe 2
            pretender.toughness shouldBe 4
            pretender.subtypes shouldBe listOf(Subtype("Ox"))
        }
        alice.activates(pretender)
        playOut()
        expect { alice.hand has pretender }
    }

    // CR 614.1c, 704.5f: "you may": as itself it is a 0/0
    @Test
    fun thePretenderAsItselfDies() = scenario {
        alice.battlefield(ox)
        alice.hand(pretender)
        alice.castsWithoutCosts(pretender)
        playOut(may = false)
        expect { alice.graveyard has pretender }
    }

    // CR 201.4: no land's name; CR 605.1a: mana abilities are activated abilities too, either player's
    @Test
    fun theRevokerStopsManaAbilitiesToo() = scenario {
        alice.battlefield(acolyte, "Forest")
        bob.battlefield(acolyte)
        alice.hand(revoker)
        alice.castsWithoutCosts(revoker)
        resolve()
        decision<Decision.ChooseCardName>()
        assertFails { alice.answers(Answer.CardName("Forest")) }
        alice.answers(Answer.CardName(acolyte))
        assertFails { alice.activates(acolyte) }
        alice.activates("Forest")
        assertEquals(1, alice.pool.size)
    }

    // CR 404.1, 614.1c: creature cards in each player's graveyard, artifact creatures too
    @Test
    fun theScavengerCountsEveryGraveyard() = scenario(players = 3) {
        alice.graveyard(ox)
        bob.graveyard(hawk, bolt)
        carol.graveyard(golem, "Forest")
        alice.hand(scavenger)
        alice.castsWithoutCosts(scavenger)
        playOut()
        expect {
            scavenger.counters(plusOne) shouldBe 3
            scavenger.power shouldBe 3
        }
    }

    // CR 107.3i, 601.2i: three cards for X = 3, before the spell resolves; not a land, not mana value 4, not the fourth card; the rest is shuffled in
    @Test
    fun theRootwyrmBringsAPermanent() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.library(ox, "Island", bear, hawk, "Swamp")
        alice.hand(rootwyrm)
        alice.casts(rootwyrm, x = 3)
        allPass()
        assertEquals(listOf(card(bear)), decision<Decision.ChooseObjects>().options)
        alice.chooses(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            rootwyrm.zone shouldBe Zone.Stack
            alice.library.names.toSet() shouldBe setOf(ox, "Island", hawk, "Swamp")
        }
        playOut()
        expect { rootwyrm.power shouldBe 3 }
    }

    // CR 113.7a, 608.2h: countered in response, the spell's X is still 3 for the ability
    @Test
    fun theCounteredRootwyrmStillReveals() = scenario {
        alice.battlefield(*lands("Forest", 5))
        alice.library(ox, "Island", bear, hawk, "Swamp")
        alice.hand(rootwyrm)
        bob.hand(denial)
        alice.casts(rootwyrm, x = 3)
        alice.passes()
        bob.casts(denial, target = rootwyrm)
        allPass()
        expect { alice.graveyard has rootwyrm }
        allPass()
        assertEquals(listOf(card(bear)), decision<Decision.ChooseObjects>().options)
        alice.chooses(bear)
        expect { bear.zone shouldBe Zone.Battlefield }
    }

    // CR 701.20a, 205.4: past the legendary creature to the next one; the cards on the way go to the bottom
    @Test
    fun marelleSkipsTheLegend() = scenario {
        alice.battlefield(marelle, hawk, "Island", "Island", "Island")
        alice.library("Forest", hero, ox, "Swamp")
        alice.activates(marelle, choosing = listOf(hawk))
        playOut()
        expect {
            alice.graveyard has hawk
            ox.zone shouldBe Zone.Battlefield
            alice.library.names.first() shouldBe "Swamp"
            alice.library.names.drop(1).toSet() shouldBe setOf("Forest", hero)
        }
    }

    // CR 701.21a: the searcher picks their own creature and loses 10, creature or not (CR 609.3); its controller's search is free
    @Test
    fun kazrithPunishesTheSearcher() = scenario(players = 3) {
        alice.battlefield(kazrith)
        bob.battlefield(ox, hawk)
        libraries()
        listOf(alice, bob, carol).forEach { it.hand(survey) }
        alice.casts(survey)
        playOut("Island")
        expect { alice.life shouldBe 20 }
        alice.passes()
        bob.casts(survey)
        playOut("Island", hawk)
        expect {
            bob.life shouldBe 10
            bob.graveyard has hawk
            bob.battlefield has ox
            carol.life shouldBe 20
            kazrith.counters(plusOne) shouldBe 1
        }
        alice.passes()
        bob.passes()
        carol.casts(survey)
        playOut("Island")
        expect {
            carol.life shouldBe 10
            kazrith.counters(plusOne) shouldBe 1
        }
    }

    // CR 701.23a: an Aura card, not another enchantment (offered, the Glyph would be taken)
    @Test
    fun thePilgrimFindsAnAura() = scenario {
        alice.library("Island", glyph, mantle)
        alice.hand(pilgrim)
        alice.castsWithoutCosts(pilgrim)
        playOut(glyph, mantle)
        expect {
            alice.hand has mantle
            alice.library.size shouldBe 2
        }
    }

    // CR 604.3, 613.4a: both count their controller's Forests, a new one at once
    @Test
    fun theTwingroveAndItsTwinCountForests() = scenario {
        alice.battlefield("Forest", "Forest", "Island")
        bob.battlefield("Forest")
        alice.hand(twingrove, "Forest")
        alice.castsWithoutCosts(twingrove)
        playOut()
        expect {
            twingrove.power shouldBe 2
            "Treefolk Warrior Token".toughness shouldBe 2
        }
        alice.plays("Forest")
        expect {
            twingrove.toughness shouldBe 3
            "Treefolk Warrior Token".power shouldBe 3
        }
    }

    // CR 305.6, 613.8: the Tomb's Swamps, itself one of them, are counted; without it the Horse is a 0/0 (CR 704.5f)
    @Test
    fun theChargerCountsTheTombsSwamps() = scenario {
        alice.battlefield(charger, tomb, "Forest", "Plains")
        bob.battlefield("Island")
        expect {
            charger.power shouldBe 3
            charger.toughness shouldBe 3
        }
        move(tomb, Zone.Graveyard)
        settle()
        expect { alice.graveyard has charger }
    }

    // CR 603.2: itself first, then a token
    @Test
    fun theKitefinsTapForEachCreature() = scenario {
        bob.battlefield(ox, hawk)
        alice.hand(kitefins, calling)
        alice.castsWithoutCosts(kitefins)
        playOut(ox)
        expect {
            ox.tapped shouldBe true
            hawk.tapped shouldBe false
        }
        alice.castsWithoutCosts(calling)
        playOut(hawk)
        expect { hawk.tapped shouldBe true }
    }

    // CR 603.6a: an opponent's creature untaps it too
    @Test
    fun theNightguardWakesForAnyCreature() = scenario {
        turn(2, active = bob)
        alice.battlefield(guard, tapped = true)
        bob.hand(calling)
        bob.casts(calling)
        playOut()
        expect { guard.tapped shouldBe false }
    }
}
