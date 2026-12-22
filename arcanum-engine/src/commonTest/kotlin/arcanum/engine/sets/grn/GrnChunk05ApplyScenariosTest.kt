package arcanum.engine.sets.grn

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** GRN chunk 05, played: one creature chosen for three target words, a cast trigger pumping by the spell's mana value, a once-each-turn
 * discard cost, creatures with defender that can't block (ones entering later too), a count taken as the spell resolves, an enters
 * trigger's pump, a cast trigger stopping another opponent's creature from blocking, life for each attacking creature, an attack trigger
 * shrinking another opponent's creature, a split card's right half. The cards are invented, with the real cards' oracle text. */
class GrnChunk05ApplyScenariosTest {
    private val bounty = Cards.invent("Thrice-Blessed Vigor", "{4}{G}{G}", "Instant", """
        Target creature gets +3/+3 until end of turn.
        Target creature gets +3/+3 until end of turn.
        Target creature gets +3/+3 until end of turn.
    """)
    private val cyclops = Cards.invent("Wild-Eyed Cyclops", "{3}{R}", "Creature — Cyclops Shaman", """
        Trample
        Whenever you cast an instant or sorcery spell, this creature gets +X/+0 until end of turn, where X is that spell's mana value.
    """, "0/8")
    private val insight = Cards.invent("Triple Insight", "{1}{U}{U}", "Instant", "Draw a card.")
    private val trooper = Cards.invent("Bygone Trooper", "{1}{B}{G}", "Creature — Zombie Soldier",
        "Discard a creature card: This creature gets +2/+2 and gains trample until end of turn. Activate only once each turn.", "2/2")
    private val locksmith = Cards.invent("Goblin Latchpicker", "{1}{R}", "Creature — Goblin Rogue",
        "Whenever this creature attacks, creatures with defender can't block this turn.", "2/1")
    private val wall = Cards.invent("Latchkeep Wall", "{1}{W}", "Creature — Wall", "Defender", "0/4")
    private val flashWall = Cards.invent("Sudden Latchkeep Wall", "{U}", "Creature — Wall", """
        Flash
        Defender
    """, "0/4")
    private val throngs = Cards.invent("Strength of Throngs", "{G}", "Instant",
        "Target creature gets +1/+1 until end of turn for each creature you control.")
    private val boar = Cards.invent("Rubblefield Boar", "{3}{R}", "Creature — Boar",
        "When this creature enters, target creature gets +2/+0 until end of turn.", "3/3")
    private val minotaur = Cards.invent("Forge-Ward Minotaur", "{2}{R}", "Creature — Minotaur Warrior",
        "Whenever you cast an instant or sorcery spell, target creature an opponent controls can't block this turn.", "2/3")
    private val heart = Cards.invent("Gather Heart", "{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. You gain 1 life for each attacking creature you control.")
    private val mesmerist = Cards.invent("Vedalken Beguiler", "{1}{U}", "Creature — Vedalken Wizard",
        "Whenever this creature attacks, target creature an opponent controls gets -2/-0 until end of turn.", "2/1")
    private val probity = Cards.inventFaces("Split",
        face("Probity", "{R/W}", "Instant", "Target creature gets +2/+2 until end of turn.", null, null, null),
        face("Interdiction", "{2}{R}{W}", "Instant", "Interdiction deals 3 damage to any target and you gain 3 life.", null, null, null))

    // CR 115.3: "target" three times, so the same creature may be chosen for each: +9/+9
    @Test
    fun bountyPumpsOneCreatureThreeTimes() = scenario {
        alice.battlefield(*Array(6) { "Forest" }, LtrPlain.bear)
        alice.hand(bounty)
        alice.casts(bounty, targets = listOf(LtrPlain.bear, LtrPlain.bear, LtrPlain.bear))
        playOut()
        expect {
            LtrPlain.bear.power shouldBe 11
            LtrPlain.bear.toughness shouldBe 11
        }
    }

    // CR 603.2, 202.3: X is the mana value of the spell cast, 3
    @Test
    fun cyclopsGetsTheSpellsManaValue() = scenario {
        alice.battlefield(cyclops, "Island", "Island", "Island")
        alice.hand(insight)
        alice.library("Island")
        alice.casts(insight)
        playOut()
        expect {
            cyclops.power shouldBe 3
            cyclops.toughness shouldBe 8
            alice.graveyard has insight
        }
    }

    // CR 602.5b: discarding a creature card pumps it; a second activation the same turn is refused
    @Test
    fun trooperDiscardsACreatureCardOnceEachTurn() = scenario {
        alice.battlefield(trooper)
        alice.hand(LtrPlain.bear, LtrPlain.ogre, "Forest")
        alice.activates(trooper, choosing = listOf(LtrPlain.bear))
        playOut()
        expect {
            trooper.power shouldBe 4
            trooper.toughness shouldBe 4
            trooper hasKeyword Keyword.Trample
            alice.graveyard has LtrPlain.bear
            alice.hand has "Forest"
        }
        assertFailsWith<Throwable> { alice.activates(trooper, choosing = listOf(LtrPlain.ogre)) }
    }

    // CR 509.1b: a creature with defender can't block once the trigger has resolved
    @Test
    fun locksmithStopsDefenders() = scenario {
        alice.battlefield(locksmith)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(locksmith)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { bob.blocks(wall to locksmith) }
    }

    // CR 611.2c: not a change of characteristics, so a creature with defender that enters after the trigger resolved can't block either
    @Test
    fun locksmithStopsADefenderEnteringLater() = scenario {
        alice.battlefield(locksmith)
        bob.battlefield("Island")
        bob.hand(flashWall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(locksmith)
        playOut()
        alice.passes()
        bob.casts(flashWall)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        expect { bob.battlefield has flashWall }
        assertFailsWith<Throwable> { bob.blocks(flashWall to locksmith) }
    }

    // CR 509.1b: a creature without defender still blocks
    @Test
    fun locksmithLetsOthersBlock() = scenario {
        alice.battlefield(locksmith)
        bob.battlefield(wall, LtrPlain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(locksmith)
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(LtrPlain.bear to locksmith)
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect { alice.graveyard has locksmith }
    }

    // CR 608.2h: the creatures Alice controls are counted as it resolves (three), and a creature entering afterwards changes nothing
    @Test
    fun throngsCountsCreaturesAsItResolves() = scenario {
        alice.battlefield("Forest", LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf)
        bob.battlefield(LtrPlain.giant)
        alice.hand(throngs)
        alice.library(LtrPlain.squirrel)
        alice.casts(throngs, target = LtrPlain.bear)
        playOut()
        expect {
            LtrPlain.bear.power shouldBe 5
            LtrPlain.bear.toughness shouldBe 5
        }
        move(LtrPlain.squirrel, Zone.Battlefield)
        expect { LtrPlain.bear.power shouldBe 5 }
    }

    // CR 603.6a: its enters trigger gives another creature +2/+0
    @Test
    fun boarPumpsATargetAsItEnters() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", LtrPlain.bear)
        alice.hand(boar)
        alice.casts(boar)
        playOut(LtrPlain.bear)
        expect {
            LtrPlain.bear.power shouldBe 4
            LtrPlain.bear.toughness shouldBe 2
            boar.power shouldBe 3
        }
    }

    // CR 603.2, 509.1b; three players: the target may be any opponent's creature, Carol's here, and it can't block when Alice attacks Carol
    @Test
    fun minotaurStopsAnyOpponentsCreatureFromBlocking() = scenario(players = 3) {
        alice.battlefield(minotaur, LtrPlain.ogre, "Island")
        alice.hand(LtrPlain.notes)
        alice.library("Island", "Island")
        bob.battlefield(LtrPlain.giant)
        carol.battlefield(LtrPlain.bear)
        alice.casts(LtrPlain.notes)
        playOut(LtrPlain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(LtrPlain.ogre, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<Throwable> { carol.blocks(LtrPlain.bear to LtrPlain.ogre) }
    }

    // CR 608.2h: Alice's two attacking creatures counted, not her creature at home
    @Test
    fun takeHeartGainsLifeForEachAttacker() = scenario {
        alice.battlefield("Plains", LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf)
        alice.hand(heart)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(LtrPlain.bear, LtrPlain.ogre)
        alice.casts(heart, target = LtrPlain.bear)
        playOut()
        expect {
            alice.life shouldBe 22
            LtrPlain.bear.power shouldBe 4
            LtrPlain.bear.toughness shouldBe 4
        }
    }

    // CR 508.1m; three players: attacking Bob, it shrinks Carol's creature
    @Test
    fun mesmeristShrinksAnotherOpponentsCreature() = scenario(players = 3) {
        alice.battlefield(mesmerist)
        bob.battlefield(LtrPlain.ogre)
        carol.battlefield(LtrPlain.giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mesmerist, defender = "bob")
        playOut(LtrPlain.giant)
        expect {
            LtrPlain.giant.power shouldBe 3
            LtrPlain.giant.toughness shouldBe 5
            LtrPlain.ogre.power shouldBe 3
        }
    }

    // CR 709.3: the right half cast on its own: 3 damage to Bob and 3 life for Alice
    @Test
    fun interdictionDamagesAndGainsLife() = scenario {
        alice.battlefield("Mountain", "Plains", "Mountain", "Plains")
        alice.hand(probity)
        alice.casts(probity, target = "bob", way = CastWay(face = 1))
        playOut()
        expect {
            bob.life shouldBe 17
            alice.life shouldBe 23
            alice.graveyard has probity
        }
    }
}
