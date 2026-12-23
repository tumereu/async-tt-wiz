package arcanum.engine.sets.grn

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** GRN chunk 10, played: a sacrifice paid as a spell's additional cost giving its toughness as life; defender lifted only by an
 * instant or sorcery cast this turn; an uncounterable spell still resolving through a counterspell; a creature that stops its
 * controller casting noncreature spells until an opponent pays to strip all its abilities; a free cast of a sorcery from hand on
 * an opponent's turn; a sacrificed creature still dealing its damage and a colorless-only destroy; attack triggers hitting only
 * the defending player's creatures (3 players); a trigger on the first surveil each turn only (3 players). The cards are
 * invented, with the real cards' oracle text. */
class GrnChunk10CostsTokensDamageScenariosTest {
    private val cleavedTethers = Cards.invent("Cleaved Tethers", "{1}{B}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        You gain life equal to the sacrificed creature's toughness. Destroy target creature an opponent controls.
    """)
    private val rivetFistCyclops = Cards.invent("Rivet-Fist Cyclops", "{1}{U/R}{U/R}", "Creature — Cyclops", """
        Defender
        As long as you've cast an instant or sorcery spell this turn, this creature can attack as though it didn't have defender.
    """, "4/3")
    private val unquenchablePyre = Cards.invent("Unquenchable Pyre", "{4}{R}{R}", "Instant", """
        This spell can't be countered.
        Unquenchable Pyre deals 6 damage to any target.
    """)
    private val nullscaleBrute = Cards.invent("Nullscale Brute", "{2}{G}{G}", "Creature — Beast", """
        Hexproof
        You can't cast noncreature spells.
        {2}: This creature loses all abilities until end of turn. Any player may activate this ability.
        If a spell or ability an opponent controls causes you to discard this card, put it onto the battlefield instead of putting it into your graveyard.
    """, "6/6")
    private val allspellSavant = Cards.invent("Allspell Savant", "{4}{U}", "Creature — Human Wizard",
        "{2}{U}, {T}: You may cast an instant or sorcery spell from your hand without paying its mana cost.", "3/4")
    private val goblinPitdigger = Cards.invent("Goblin Pitdigger", "{1}{R}", "Creature — Goblin Warrior", """
        {1}, Sacrifice this creature: Choose one —
        • This creature deals 2 damage to target creature.
        • Destroy target colorless nonland permanent.
    """, "2/2")
    private val hellkiteFledgling = Cards.invent("Hellkite Fledgling", "{4}{R}", "Creature — Dragon", """
        Flying
        Whenever this creature attacks, it deals 1 damage to target creature defending player controls.
    """, "3/3")
    private val swathreaperGiant = Cards.invent("Swathreaper Giant", "{4}{R}{W}", "Creature — Giant Soldier", """
        Vigilance
        Whenever this creature attacks, it deals 1 damage to each creature defending player controls.
    """, "5/5")
    private val murmuringInformant = Cards.invent("Murmuring Informant", "{1}{B}", "Creature — Vampire Rogue",
        "Whenever you surveil for the first time each turn, this creature deals 1 damage to each opponent and you gain 1 life.", "1/3")

    private val bear = Cards.invent("Grn Ten Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Grn Ten Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val squire = Cards.invent("Grn Ten Squire", "{W}", "Creature — Human", "", "1/1")
    private val musing = Cards.invent("Grn Ten Musing", "{U}", "Instant", "Draw a card.")
    private val treatise = Cards.invent("Grn Ten Treatise", "{3}{U}{U}", "Sorcery", "Draw two cards.")
    private val veto = Cards.invent("Grn Ten Veto", "{U}", "Instant", "Counter target spell.")
    private val cogIdol = Cards.invent("Grn Ten Cog Idol", "{2}", "Artifact", "")
    private val glimpse = Cards.invent("Grn Ten Glimpse", "{U}", "Instant", "Surveil 1. (Look at the top card of your library. You may put it into your graveyard.)")

    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // CR 601.2b, 601.2h: the creature is sacrificed as the spell is cast; CR 608.2h: its toughness as it last existed (4, +2 from
    // an effect), while the opponent's creature is destroyed
    @Test
    fun cleavedTethersGainsTheSacrificedCreaturesToughnessAndDestroys() = scenario {
        alice.battlefield("Swamp", "Swamp", ox)
        alice.hand(cleavedTethers)
        bob.battlefield(bear)
        effect(alice, Mechanic.ModifyPowerToughness(Value.Fixed(0), Value.Fixed(2)), on = listOf(ox))
        alice.casts(cleavedTethers, target = bear)
        expect { alice.graveyard has ox }
        resolveAll()
        expect {
            alice.life shouldBe 26
            bob.graveyard has bear
        }
    }

    // CR 702.3b, 508.1c: an instant cast this turn lets it attack
    @Test
    fun rivetFistCyclopsAttacksAfterAnInstant() = scenario {
        alice.battlefield(rivetFistCyclops, "Island")
        alice.hand(musing)
        alice.library("Plains", "Plains")
        alice.casts(musing)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(rivetFistCyclops)
        expect { rivetFistCyclops.tapped shouldBe true }
    }

    // CR 702.3b: a creature spell is not an instant or sorcery spell, so defender still stops the attack
    @Test
    fun rivetFistCyclopsCantAttackAfterOnlyACreatureSpell() = scenario {
        alice.battlefield(rivetFistCyclops, "Forest", "Forest")
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(rivetFistCyclops) }
    }

    // CR 101.2, 701.6a: the counterspell may target it but can't counter it; it resolves and deals its 6 damage
    @Test
    fun unquenchablePyreResolvesThroughACounterspell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(unquenchablePyre)
        bob.battlefield("Island")
        bob.hand(veto)
        alice.casts(unquenchablePyre, target = "bob")
        alice.passes()
        bob.casts(veto, target = unquenchablePyre)
        resolveAll()
        expect {
            bob.life shouldBe 14
            bob.graveyard has veto
            alice.graveyard has unquenchablePyre
        }
    }

    // CR 101.2: its controller can't cast noncreature spells, creature spells still; CR 602.2, 613.1f: an opponent pays {2} and
    // it loses every ability until end of turn, hexproof and the restriction included (CR 702.11)
    @Test
    fun nullscaleBruteStopsNoncreatureSpellsUntilAnOpponentStripsIt() = scenario {
        alice.battlefield(nullscaleBrute, "Island", "Forest", "Forest")
        alice.hand(musing, bear)
        alice.library("Plains", "Plains")
        bob.battlefield("Mountain", "Mountain")
        assertFalse(canCast(alice, musing), "a noncreature spell was castable")
        assertTrue(canCast(alice, bear), "a creature spell wasn't castable")
        alice.passes()
        bob.activates(nullscaleBrute)
        resolveAll()
        expect {
            nullscaleBrute lacksKeyword Keyword.Hexproof
            alice.hand has musing
        }
        assertTrue(canCast(alice, musing), "the stripped creature still stopped a noncreature spell")
        alice.casts(musing)
        resolveAll()
        expect { alice.graveyard has musing }
    }

    // CR 608.2g, 601.2a: cast while the ability resolves, on an opponent's turn (sorcery timing ignored), without paying its
    // mana cost (CR 118.9)
    @Test
    fun allspellSavantCastsASorceryFreeOnTheOpponentsTurn() = scenario {
        alice.battlefield(allspellSavant, "Island", "Island", "Island")
        alice.hand(treatise)
        alice.library("Plains", "Plains", "Plains")
        turn(number = 2, active = bob, priority = alice)
        alice.activates(allspellSavant)
        playOut(treatise)
        expect {
            alice.graveyard has treatise
            alice.hand.size shouldBe 2
        }
    }

    // CR 602.2c (sacrificed as a cost), 113.7a: the ability still deals damage from the creature as it last existed
    @Test
    fun goblinPitdiggerDealsDamageAfterBeingSacrificed() = scenario {
        alice.battlefield(goblinPitdigger, "Mountain")
        bob.battlefield(bear)
        alice.activates(goblinPitdigger, modes = listOf(0), target = bear)
        expect { alice.graveyard has goblinPitdigger }
        resolveAll()
        expect { bob.graveyard has bear }
    }

    // CR 105.2c: a colorless artifact is a legal target for the second mode
    @Test
    fun goblinPitdiggerDestroysAColorlessArtifact() = scenario {
        alice.battlefield(goblinPitdigger, "Mountain")
        bob.battlefield(cogIdol)
        alice.activates(goblinPitdigger, modes = listOf(1), target = cogIdol)
        resolveAll()
        expect { bob.graveyard has cogIdol }
    }

    // CR 105.2c, 115.1: a green creature is not colorless, so the second mode can't target it
    @Test
    fun goblinPitdiggerCantDestroyAColoredCreature() = scenario {
        alice.battlefield(goblinPitdigger, "Mountain")
        bob.battlefield(bear)
        assertFails { alice.activates(goblinPitdigger, modes = listOf(1), target = bear) }
    }

    // CR 506.2, 508.5: the defending player is the one it attacks, so only Bob's creature can be the target (3 players)
    @Test
    fun hellkiteFledglingPingsACreatureOfThePlayerItAttacks() = scenario(players = 3) {
        alice.battlefield(hellkiteFledgling)
        bob.battlefield(squire)
        carol.battlefield(squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hellkiteFledgling, defender = "bob")
        // the lone legal target is chosen without asking: Carol's creature would make it a choice
        assertFalse(pending is Decision.Targets, "Carol's creature was offered as a target")
        resolveAll()
        expect {
            bob.graveyard has squire
            carol.battlefield has squire
        }
    }

    // CR 506.2, 508.5: each creature Bob controls is dealt 1 damage; Carol's and Alice's own are not (3 players)
    @Test
    fun swathreaperGiantHitsOnlyTheDefendingPlayersCreatures() = scenario(players = 3) {
        alice.battlefield(swathreaperGiant, squire)
        bob.battlefield(squire, squire)
        carol.battlefield(squire)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(swathreaperGiant, defender = "bob")
        resolveAll()
        expect {
            bob.battlefield lacks squire
            bob.graveyard.size shouldBe 2
            carol.battlefield has squire
            alice.battlefield has squire
        }
    }

    // CR 701.25a, 603.2: only the first surveil of the turn triggers it; each opponent is dealt 1 damage and Alice gains 1 once
    // (3 players)
    @Test
    fun murmuringInformantTriggersOnTheFirstSurveilOnly() = scenario(players = 3) {
        alice.battlefield(murmuringInformant, "Island", "Island")
        alice.hand(glimpse, glimpse)
        alice.library("Plains", "Plains", "Plains")
        alice.casts(glimpse)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
        alice.casts(glimpse)
        playOut()
        expect {
            alice.graveyard.size shouldBe 2
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 21
        }
    }
}
