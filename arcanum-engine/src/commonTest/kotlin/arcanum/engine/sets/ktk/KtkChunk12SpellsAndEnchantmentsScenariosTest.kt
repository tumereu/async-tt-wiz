package arcanum.engine.sets.ktk

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** KTK chunk 12: an additional cost, spells that can't be countered, a counterspell, tokens, damage, charms, draws and granted abilities. */
class KtkChunk12SpellsAndEnchantmentsScenariosTest {
    private val temptation = Cards.invent("Nagging Temptation", "{1}{R}", "Sorcery",
        "As an additional cost to cast this spell, discard a card.\nDraw two cards.")
    private val torrak = Cards.invent("Torrak, Wyrmfist", "{2}{G}{U}{R}", "Legendary Creature — Human Warrior",
        "Flash\nThis spell can't be countered.\nCreature spells you control can't be countered.\nOther creatures you control have trample.", "6/6")
    private val snare = Cards.invent("Snare the Spirit", "{G}{U}{R}", "Instant",
        "Counter target creature spell. Put two +1/+1 counters on up to one target creature.")
    private val rockfall = Cards.invent("Goblin Rockfall", "{2}{R}", "Enchantment",
        "Whenever you cast a noncreature spell, you may pay {1}. If you do, create a 1/1 red Goblin creature token with haste.")
    private val summons = Cards.invent("Elder-Tree Summons", "{B}{G}", "Sorcery",
        "Create an X/X black and green Spirit Warrior creature token, where X is the greatest toughness among creatures you control.")
    private val supremacy = Cards.invent("Warband Supremacy", "{R}{W}{B}", "Enchantment",
        "Whenever a nontoken creature you control attacks, create a 1/1 red Goblin creature token that's tapped and attacking.\n" +
            "Sacrifice this enchantment: Creatures you control get +0/+3 until end of turn.")
    private val topple = Cards.invent("Topple the Tall", "{3}{R}", "Instant",
        "Topple the Tall deals 3 damage to target creature. If that creature has a +1/+1 counter on it, Topple the Tall deals 5 damage to it instead.")
    private val verdict = Cards.invent("Thunderous Verdict", "{R}{W}{B}", "Instant",
        "Thunderous Verdict deals 2 damage to each opponent. Each opponent sacrifices a creature with the greatest power among creatures that player controls.")
    private val warbandCharm = Cards.invent("Warband Charm", "{R}{W}{B}", "Instant", """
        Choose one —
        • Warband Charm deals 4 damage to target creature.
        • Create two 1/1 white Warrior creature tokens. They gain first strike until end of turn.
        • Target opponent reveals their hand. You choose a noncreature, nonland card from it. That player discards that card.
    """)
    private val gale = Cards.invent("Downburst Gale", "{X}{G}", "Instant", "Downburst Gale deals X damage to each creature with flying.")
    private val mirebroodCharm = Cards.invent("Mirebrood Charm", "{B}{G}{U}", "Instant", """
        Choose one —
        • Destroy target monocolored creature.
        • Destroy target artifact or enchantment.
        • Draw two cards, then discard a card.
    """)
    private val current = Cards.invent("Follow the Current", "{3}{U}{R}", "Sorcery",
        "Draw a card. Follow the Current deals damage to any target equal to the number of cards in your hand.")
    private val dunes = Cards.invent("Withstand the Dunes", "{1}{W}", "Enchantment",
        "Creatures you control have vigilance.\nEach creature you control can block an additional creature each combat.")
    private val frontier = Cards.invent("Frontier Supremacy", "{G}{U}{R}", "Enchantment",
        "Creatures you control have haste.\nWhenever a creature you control with power 4 or greater enters, you may draw a card.")

    private val goblinToken = "Goblin Token"

    /** Three lands of each basic type. */
    private fun ScenarioPlayer.lands() = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEach { battlefield(it, it, it) }

    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    // CR 601.2h, 701.6a: the discard is paid as it is cast, and stays paid when the spell is countered
    @Test
    fun theTemptationsDiscardIsPaidEvenIfItIsCountered() {
        for (countered in listOf(false, true)) scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(temptation, Plain.heal, Plain.bear)
            alice.library("Island", "Forest", "Swamp")
            bob.battlefield("Island", "Island")
            bob.hand(Plain.counterspell)
            alice.casts(temptation, choosing = listOf(Plain.heal))
            expect {
                alice.graveyard.names shouldBe listOf(Plain.heal)
                stack.size shouldBe 1
            }
            if (countered) {
                alice.passes()
                bob.casts(Plain.counterspell, target = temptation)
            }
            resolveAll()
            expect {
                alice.hand.names.toSet() shouldBe if (countered) setOf(Plain.bear) else setOf(Plain.bear, "Island", "Forest")
                alice.library.size shouldBe if (countered) 3 else 1
            }
        }
    }

    // CR 118.3, 601.2a: the spell itself is on the Stack, so it can't be the card discarded
    @Test
    fun theTemptationNeedsAnotherCardInHand() {
        for (another in listOf(true, false)) scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand(temptation)
            if (another) alice.hand(Plain.giant)
            assertEquals(another, temptation in castable())
        }
    }

    // CR 113.6g, 101.2, 701.6a: Torrak itself (cast in an opponent's turn, CR 702.8a) and its controller's creature spells resolve; an artifact spell is countered
    @Test
    fun torraksCreatureSpellsAreNotCountered() {
        for (spell in listOf(torrak, Plain.bear, Plain.idol)) scenario {
            if (spell == torrak) turn(number = 2, active = bob, priority = alice) else alice.battlefield(torrak)
            alice.lands()
            alice.hand(spell)
            bob.battlefield("Island", "Island")
            bob.hand(Plain.counterspell)
            alice.casts(spell)
            alice.passes()
            bob.casts(Plain.counterspell, target = spell)
            resolveAll()
            expect {
                spell.zone shouldBe if (spell == Plain.idol) Zone.Graveyard else Zone.Battlefield
                bob.graveyard.names shouldBe listOf(Plain.counterspell)
            }
        }
    }

    // CR 109.5: "you" is Torrak's controller, for the spells and for the creatures with trample
    @Test
    fun torrakHelpsOnlyItsController() = scenario {
        turn(number = 2, active = bob)
        alice.lands()
        alice.battlefield(torrak, Plain.elf)
        alice.hand(Plain.counterspell)
        bob.lands()
        bob.battlefield(Plain.ogre)
        bob.hand(Plain.bear)
        expect {
            Plain.elf hasKeyword Keyword.Trample.kind
            torrak lacksKeyword Keyword.Trample.kind
            Plain.ogre lacksKeyword Keyword.Trample.kind
        }
        bob.casts(Plain.bear)
        bob.passes()
        alice.casts(Plain.counterspell, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Graveyard }
    }

    // CR 115.6: with or without a creature for the counters
    @Test
    fun theSnareCountersAndGrowsUpToOneCreature() {
        for (grown in listOf(Plain.elf, Plain.ogre, null)) scenario {
            turn(number = 2, active = bob)
            alice.lands()
            alice.battlefield(Plain.elf)
            alice.hand(snare)
            bob.lands()
            bob.battlefield(Plain.ogre)
            bob.hand(Plain.bear)
            bob.casts(Plain.bear)
            bob.passes()
            alice.casts(snare, targets = listOfNotNull(Plain.bear, grown))
            playOut()
            expect {
                Plain.bear.zone shouldBe Zone.Graveyard
                snare.zone shouldBe Zone.Graveyard
                Plain.elf.counters(Plain.p1p1) shouldBe if (grown == Plain.elf) 2 else 0
                Plain.ogre.counters(Plain.p1p1) shouldBe if (grown == Plain.ogre) 2 else 0
            }
        }
    }

    // CR 115.1, 601.2c: a creature spell only
    @Test
    fun theSnareDoesNotTargetANoncreatureSpell() = scenario {
        turn(number = 2, active = bob)
        alice.lands()
        alice.hand(snare)
        bob.lands()
        bob.hand(Plain.idol)
        bob.casts(Plain.idol)
        bob.passes()
        assertFails { alice.casts(snare, targets = listOf(Plain.idol)) }
    }

    // CR 603.2, 118.12, 702.10b: only a payment makes a Goblin, which attacks at once; a creature spell triggers nothing
    @Test
    fun theRockfallMakesAGoblinForOneMana() {
        for (pays in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(rockfall)
            alice.hand(Plain.elf, Plain.heal)
            alice.casts(Plain.elf)
            assertEquals(1, state.stack.size)
            resolveAll()
            alice.casts(Plain.heal)
            assertEquals(2, state.stack.size)
            playOut(may = pays)
            assertEquals(if (pays) 1 else 0, tokens(goblinToken).size)
            expect { alice.life shouldBe 22 }
            if (pays) {
                attackBob(goblinToken)
                advanceTo(TurnStep.PostcombatMain)
                expect {
                    goblinToken.colors shouldBe listOf(Color.Red)
                    bob.life shouldBe 19
                }
            }
        }
    }

    // CR 608.2h: X counts your creatures only and is fixed as the token is made; the 4 of the 1/4, not the 3 of the 3/3
    @Test
    fun theSummonedSpiritIsAsToughAsYourToughest() = scenario {
        alice.lands()
        alice.battlefield(Plain.turtle, Plain.ogre)
        alice.hand(summons, Plain.doom)
        bob.battlefield(Plain.giant)
        alice.casts(summons)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.turtle)
        resolveAll()
        expect {
            val spirit = card("Spirit Warrior Token")
            spirit.power shouldBe 4
            spirit.toughness shouldBe 4
            spirit.colors.toSet() shouldBe setOf(Color.Black, Color.Green)
            spirit.subtypes.map { it.name }.toSet() shouldBe setOf("Spirit", "Warrior")
            Plain.turtle.zone shouldBe Zone.Graveyard
        }
    }

    // CR 107.1b, 704.5f: without a creature X is 0 and the token dies
    @Test
    fun theSummonedSpiritDiesWithoutCreatures() = scenario {
        alice.lands()
        alice.hand(summons)
        bob.battlefield(Plain.giant)
        alice.casts(summons)
        resolveAll()
        assertEquals(emptyList(), tokens("Spirit Warrior Token"))
        expect { summons.zone shouldBe Zone.Graveyard }
    }

    // CR 508.4: the Goblin may attack another player than the creature does, and as it wasn't declared as an attacker it makes no more Goblins
    @Test
    fun theSupremacysGoblinAttacksAnyOpponent() = scenario(players = 3) {
        alice.battlefield(supremacy, Plain.bear)
        attackBob(Plain.bear)
        resolveAll()
        assertEquals(setOf(target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        resolveAll()
        assertEquals(1, tokens(goblinToken).size)
        expect { goblinToken.tapped shouldBe true }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 19
        }
    }

    // CR 111.1, 603.2c: an attacking token makes no Goblin, each nontoken attacker one; CR 611.2c, 514.2: sacrificed, the creatures there get +0/+3
    @Test
    fun theSupremacyCountsNontokenAttackersAndCanBeSacrificed() = scenario {
        alice.lands()
        alice.battlefield(supremacy, rockfall, Plain.bear, Plain.elf)
        alice.hand(Plain.heal)
        alice.casts(Plain.heal)
        playOut()
        attackBob(goblinToken, Plain.bear, Plain.elf)
        resolveAll()
        assertEquals(3, tokens(goblinToken).size)
        alice.activates(supremacy)
        expect { supremacy.zone shouldBe Zone.Graveyard }
        resolveAll()
        expect {
            repeat(3) {
                card(goblinToken, it).power shouldBe 1
                card(goblinToken, it).toughness shouldBe 4
            }
            Plain.bear.power shouldBe 2
            Plain.bear.toughness shouldBe 5
        }
        advanceTo(TurnStep.PostcombatMain)
        // the three Goblins, the 2/2 and the 1/1
        expect { bob.life shouldBe 14 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.bear.toughness shouldBe 2 }
    }

    // CR 608.2c, h: judged as the spell resolves, so a counter put on in response counts; another kind of counter doesn't
    @Test
    fun theToppleIsFiveDamageWithAPlusCounter() {
        val minus = CounterKind.PowerToughness(-1, -1)
        for ((kind, response, dealt) in listOf(Triple(null, false, 3), Triple(Plain.p1p1, false, 5), Triple(minus, false, 3), Triple(null, true, 5))) scenario {
            alice.lands()
            alice.hand(topple, Plain.growth)
            bob.battlefield(Plain.giant, counters = listOfNotNull(kind?.let { it to 1 }))
            alice.casts(topple, target = Plain.giant)
            if (response) alice.casts(Plain.growth, target = Plain.giant)
            resolveAll()
            expect { Plain.giant.view.obj?.damage shouldBe dealt }
        }
    }

    // CR 101.4, 701.21a: each opponent sacrifices their own strongest creature, choosing among equals; the caster none, and a player without creatures none
    @Test
    fun theVerdictTakesEachOpponentsStrongest() = scenario(players = 4) {
        alice.lands()
        alice.battlefield(Plain.giant)
        alice.hand(verdict)
        bob.battlefield(Plain.dragon, Plain.bear)
        carol.battlefield(Plain.golem, Plain.ogre, Plain.elf)
        alice.casts(verdict)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        assertEquals(setOf(card(Plain.golem), card(Plain.ogre)), choice.options.toSet())
        carol.chooses(Plain.golem)
        resolveAll()
        expect {
            for (opponent in listOf(bob, carol, dave)) opponent.life shouldBe 18
            alice.life shouldBe 20
            alice.battlefield has Plain.giant
            bob.battlefield.names shouldBe listOf(Plain.bear)
            carol.battlefield.names.toSet() shouldBe setOf(Plain.ogre, Plain.elf)
            carol.graveyard.names shouldBe listOf(Plain.golem)
        }
    }

    // CR 700.2a
    @Test
    fun theWarbandCharmDealsFour() = scenario {
        alice.lands()
        alice.hand(warbandCharm)
        bob.battlefield(Plain.giant)
        alice.casts(warbandCharm, modes = listOf(0), target = Plain.giant)
        resolveAll()
        expect {
            Plain.giant.view.obj?.damage shouldBe 4
            bob.life shouldBe 20
        }
    }

    // CR 608.2c, 514.2: only the two tokens have first strike, until end of turn
    @Test
    fun theWarbandCharmsWarriorsStrikeFirst() = scenario {
        alice.lands()
        alice.battlefield(Plain.elf)
        alice.hand(warbandCharm)
        alice.casts(warbandCharm, modes = listOf(1))
        resolveAll()
        assertEquals(2, tokens("Warrior Token").size)
        expect {
            repeat(2) { card("Warrior Token", it) hasKeyword Keyword.FirstStrike.kind }
            Plain.elf lacksKeyword Keyword.FirstStrike.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { repeat(2) { card("Warrior Token", it) lacksKeyword Keyword.FirstStrike.kind } }
    }

    // CR 701.9b, 109.5: the caster chooses, neither a creature nor a land; an artifact creature is a creature card
    @Test
    fun theWarbandCharmTakesACardFromAnOpponentsHand() = scenario(players = 3) {
        alice.lands()
        alice.hand(warbandCharm)
        carol.hand(Plain.golem, "Island", Plain.idol, Plain.heal)
        alice.casts(warbandCharm, modes = listOf(2), target = "carol")
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, choice.player)
        assertEquals(setOf(card(Plain.idol), card(Plain.heal)), choice.options.toSet())
        alice.chooses(Plain.heal)
        resolveAll()
        expect {
            carol.graveyard.names shouldBe listOf(Plain.heal)
            carol.hand.size shouldBe 3
        }
    }

    // CR 107.3a, 120.1: each creature with flying, the caster's too, and no other
    @Test
    fun theGaleHitsEveryFlyer() = scenario {
        alice.lands()
        alice.battlefield(Plain.dragon)
        alice.hand(gale)
        bob.battlefield(Plain.flyer, Plain.bear)
        alice.casts(gale, x = 2)
        resolveAll()
        expect {
            Plain.flyer.zone shouldBe Zone.Graveyard
            Plain.dragon.view.obj?.damage shouldBe 2
            Plain.bear.view.obj?.damage shouldBe 0
            bob.life shouldBe 20
        }
    }

    // CR 105.2: one colour exactly: neither a colorless creature nor one of three colours
    @Test
    fun theMirebroodCharmDestroysAMonocoloredCreature() = scenario {
        alice.lands()
        alice.hand(mirebroodCharm)
        bob.battlefield(Plain.elf, Plain.bear, Plain.golem, torrak)
        alice.casts(mirebroodCharm, modes = listOf(0))
        assertEquals(setOf(target(Plain.elf), target(Plain.bear)), decision<Decision.Targets>().options.toSet())
        targets(Plain.bear)
        playOut()
        expect { bob.graveyard.names shouldBe listOf(Plain.bear) }
    }

    @Test
    fun theMirebroodCharmDestroysAnArtifactOrEnchantment() {
        for (hit in listOf(Plain.golem, Plain.charm)) scenario {
            alice.lands()
            alice.hand(mirebroodCharm)
            bob.battlefield(Plain.elf, Plain.golem, Plain.charm)
            alice.casts(mirebroodCharm, modes = listOf(1))
            assertEquals(setOf(target(Plain.golem), target(Plain.charm)), decision<Decision.Targets>().options.toSet())
            targets(hit)
            playOut()
            expect { bob.graveyard.names shouldBe listOf(hit) }
        }
    }

    // CR 608.2c: the discard comes after the draw, so a card just drawn may go
    @Test
    fun theMirebroodCharmLoots() = scenario {
        alice.lands()
        alice.hand(mirebroodCharm, Plain.bear)
        alice.library(Plain.heal, Plain.idol, Plain.elf)
        alice.casts(mirebroodCharm, modes = listOf(2))
        playOut(Plain.idol)
        expect {
            alice.hand.names.toSet() shouldBe setOf(Plain.bear, Plain.heal)
            alice.graveyard.names.toSet() shouldBe setOf(mirebroodCharm, Plain.idol)
        }
    }

    // CR 608.2c, h: the two cards left in hand and the one drawn
    @Test
    fun theCurrentCountsTheCardItDraws() {
        for (victim in listOf("bob", Plain.giant)) scenario {
            alice.lands()
            alice.hand(current, Plain.bear, Plain.heal)
            alice.library(Plain.idol, Plain.elf)
            bob.battlefield(Plain.giant)
            alice.casts(current, target = victim)
            resolveAll()
            expect {
                alice.hand.size shouldBe 3
                bob.life shouldBe if (victim == "bob") 17 else 20
                Plain.giant.view.obj?.damage shouldBe if (victim == "bob") 0 else 3
            }
        }
    }

    // CR 509.1b, 702.20b: one more creature for each of the enchantments; the giant blocks two attackers with one, three with two
    @Test
    fun theDunesLetACreatureBlockMore() {
        for (copies in 1..2) scenario {
            alice.battlefield(Plain.bear, Plain.ogre, Plain.elf)
            bob.battlefield(Plain.giant, *Array(copies) { dunes })
            attackBob(Plain.bear, Plain.ogre, Plain.elf)
            advanceTo(TurnStep.DeclareBlockers)
            val blocks = arrayOf(Plain.giant to Plain.bear, Plain.giant to Plain.ogre, Plain.giant to Plain.elf)
            if (copies == 1) assertFails { bob.blocks(*blocks) }
            bob.blocks(*blocks.take(copies + 1).toTypedArray())
            while (state.turn.step != TurnStep.PostcombatMain) if (pending is Decision.Divide) divideAsSuggested() else passPriority()
            expect {
                bob.life shouldBe if (copies == 1) 19 else 20
                Plain.giant.zone shouldBe Zone.Graveyard
            }
        }
    }

    // CR 702.20b: its controller's creatures attack without tapping, another player's don't
    @Test
    fun theDunesGiveVigilance() {
        for (yours in listOf(true, false)) scenario {
            (if (yours) alice else bob).battlefield(dunes)
            alice.battlefield(Plain.bear)
            attackBob(Plain.bear)
            expect { Plain.bear.tapped shouldBe !yours }
        }
    }

    // CR 702.10b, 603.6a, 608.2d: power 4 or greater, its controller's creatures only, and the draw is a choice
    @Test
    fun theFrontierHastensAndDraws() {
        for (draws in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(frontier)
            alice.hand(Plain.ogre, Plain.giant)
            alice.library("Island", "Forest")
            bob.battlefield(Plain.bear)
            alice.casts(Plain.ogre)
            playOut()
            expect { alice.library.size shouldBe 2 }
            alice.casts(Plain.giant)
            playOut(may = draws)
            expect {
                alice.hand.names shouldBe if (draws) listOf("Island") else emptyList()
                Plain.bear lacksKeyword Keyword.Haste.kind
            }
            attackBob(Plain.giant)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks()
            advanceTo(TurnStep.PostcombatMain)
            expect { bob.life shouldBe 15 }
        }
    }

    // CR 109.5: a creature entering under an opponent's control draws nothing
    @Test
    fun theFrontierIgnoresOpponentsCreatures() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(frontier)
        alice.library("Island")
        bob.lands()
        bob.hand(Plain.giant)
        bob.casts(Plain.giant)
        playOut()
        expect {
            Plain.giant.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 0
            Plain.giant lacksKeyword Keyword.Haste.kind
        }
    }
}
