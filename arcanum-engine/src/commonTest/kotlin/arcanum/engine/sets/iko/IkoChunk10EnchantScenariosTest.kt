package arcanum.engine.sets.iko

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** IKO chunk 10: Auras, additional costs, pump spells, Human triggers, cycling triggers, mutate trigger. */
class IkoChunk10EnchantScenariosTest {
    private val footing = Cards.invent("Steady Stance", "{W}", "Enchantment — Aura", """
        Flash
        Enchant creature
        Enchanted creature gets +1/+1.
        As long as enchanted creature has vigilance, it assigns combat damage equal to its toughness rather than its power.
    """.trimIndent())
    private val guard = Cards.invent("Watchful Guard", "{1}{W}", "Creature — Soldier", "Vigilance", "1/4")
    private val wall = Cards.invent("Quiet Barrier", "{1}{W}", "Creature — Wall", "", "1/3")
    private val bear = Cards.invent("Iko Test Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Iko Test Ox", "{3}", "Creature — Ox", "", "4/4")
    private val soldier = Cards.invent("Border Recruit", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val force = Cards.invent("Forceful Channel", "{2}{U}{R}", "Instant", """
        As an additional cost to cast this spell, discard X cards.
        Target player draws X cards. Forceful Channel deals X damage to up to one target creature or planeswalker.
    """.trimIndent())
    private val together = Cards.invent("Twin Resolve", "{W}", "Instant", """
        Choose one or both —
        • Target Human creature you control gets +1/+1 and gains indestructible until end of turn.
        • Target non-Human creature you control gets +1/+1 and gains indestructible until end of turn.
    """.trimIndent())
    private val grown = Cards.invent("Grown Large", "{2}{G}", "Instant", "Target creature gets +3/+3 until end of turn. Put a trample counter on it.")
    private val webbing = Cards.invent("Swift Webbing", "{G}", "Instant", "Target creature gets +1/+3 until end of turn. Put a reach counter on it. Untap it.")
    private val sergeant = Cards.invent("Border Sergeant", "{2}{W}", "Creature — Human Soldier", "Whenever this creature attacks, other Humans you control get +1/+0 until end of turn.", "3/2")
    private val marmoset = Cards.invent("Spiny Monkey", "{2}{R}", "Creature — Monkey", "First strike\nWhenever you cycle a card, this creature gets +2/+0 until end of turn.", "2/3")
    private val mirage = Cards.invent("Saurian Mirage", "{2}{R}", "Enchantment",
        "Whenever you cycle a card, you may have this enchantment become a 5/4 Dinosaur creature with trample and haste in addition to its other types until end of turn.")
    private val cycler = Cards.invent("Iko Test Cycler", "{3}{G}", "Creature — Beast", "Cycling {2} ({2}, Discard this card: Draw a card.)", "3/3")
    private val reminder = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. " +
        "They mutate into the creature on top plus all abilities from under it.)"
    private val viper = Cards.invent("Fen Adder", "{B}", "Creature — Nightmare Snake", """
        Mutate {B} $reminder
        Whenever this creature mutates, target creature an opponent controls gets -2/-2 until end of turn.
    """.trimIndent(), "1/1")

    // CR 510.1c, 702.20: only a vigilant enchanted creature assigns its toughness (the Aura's condition is on the creature, not the Aura)
    @Test
    fun vigilantCreatureDealsDamageEqualToToughness() = scenario {
        alice.battlefield("Plains", guard)
        alice.hand(footing)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(guard)
        alice.casts(footing, target = guard)
        allPass()
        advanceTo(TurnStep.End)
        expect { bob.life shouldBe 15 }
    }

    // CR 510.1c: without vigilance the enchanted creature deals damage equal to its power (2), not its toughness (4)
    @Test
    fun creatureWithoutVigilanceDealsPowerDamage() = scenario {
        alice.battlefield("Plains", wall)
        alice.hand(footing)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall)
        alice.casts(footing, target = wall)
        allPass()
        advanceTo(TurnStep.End)
        expect { bob.life shouldBe 18 }
    }

    // CR 601.2b, 107.3a, 118.8: X cards are discarded as a cost; the target player draws that many and the creature takes that much
    @Test
    fun discardXDrawXAndDamageX() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain")
        alice.hand(force, "Forest", "Forest")
        alice.library("Island", "Island", "Island")
        bob.battlefield(bear, ox)
        alice.casts(force, targets = listOf("alice", bear), x = 2)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard.size shouldBe 3
            bob.graveyard has bear
        }
    }

    // CR 601.2b, 107.3a: X of 0 discards nothing; the "up to one" creature target may be left empty, and the player may be an opponent
    @Test
    fun xZeroAndAnOpponentDraws() = scenario {
        alice.battlefield("Island", "Island", "Mountain", "Mountain")
        alice.hand(force)
        bob.library("Island", "Island")
        alice.casts(force, targets = listOf("bob"), x = 0)
        resolveAll()
        expect { bob.hand.size shouldBe 0 }
    }

    // CR 700.2d: both modes, each with its own target; the Human mode accepts only a Human
    @Test
    fun bothModesPumpHumanAndNonHuman() = scenario {
        alice.battlefield("Plains", soldier, bear)
        alice.hand(together)
        alice.casts(together, modes = listOf(0, 1), targets = listOf(soldier, bear))
        resolveAll()
        expect {
            card(soldier).power shouldBe 3
            card(bear).power shouldBe 3
            card(soldier) hasKeyword Keyword.Indestructible.kind
            card(bear) hasKeyword Keyword.Indestructible.kind
        }
    }

    // CR 700.2d, 601.2c: a mode's target restriction is enforced (a non-Human isn't a Human target)
    @Test
    fun humanModeRefusesANonHuman() = scenario {
        alice.battlefield("Plains", soldier, bear)
        alice.hand(together)
        assertFailsWith<Throwable> { alice.casts(together, modes = listOf(0), targets = listOf(bear)) }
    }

    // CR 122.1b, 611.2a: the pump ends at end of turn; the trample counter stays
    @Test
    fun trampleCounterStaysAfterThePumpEnds() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", bear)
        alice.hand(grown)
        alice.casts(grown, target = bear)
        resolveAll()
        expect {
            card(bear).power shouldBe 5
            card(bear).counters(CounterKind.Keyword(Keyword.Trample)) shouldBe 1
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            card(bear).power shouldBe 2
            card(bear) hasKeyword Keyword.Trample.kind
        }
    }

    // CR 122.1b, 701.26 (untap): the creature untaps and keeps a reach counter
    @Test
    fun webbingUntapsAndGivesReach() = scenario {
        alice.battlefield("Forest", bear)
        bob.battlefield(ox)
        alice.hand(webbing)
        alice.casts(webbing, target = bear)
        resolveAll()
        expect {
            card(bear).power shouldBe 3
            card(bear).toughness shouldBe 5
            card(bear) hasKeyword Keyword.Reach.kind
        }
    }

    // CR 603.2, 611.2a: only the other Humans you control get +1/+0
    @Test
    fun sergeantPumpsOtherHumansOnly() = scenario {
        alice.battlefield(sergeant, soldier, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sergeant)
        resolveAll()
        expect {
            card(sergeant).power shouldBe 3
            card(soldier).power shouldBe 3
            card(bear).power shouldBe 2
        }
    }

    // CR 702.29a, 603.2: cycling any card pumps the monkey; the enchantment becomes a 5/4 creature when you say so
    @Test
    fun cyclingPumpsAndAnimates() = scenario {
        alice.battlefield("Forest", "Forest", marmoset, mirage)
        alice.hand(cycler)
        alice.library("Island", "Island")
        alice.activates(cycler)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        resolveAll()
        expect {
            card(marmoset).power shouldBe 4
            card(mirage).power shouldBe 5
            card(mirage).toughness shouldBe 4
            card(mirage).types.contains(CardType.Creature) shouldBe true
            card(mirage) hasKeyword Keyword.Trample.kind
            card(mirage) hasKeyword Keyword.Haste.kind
        }
    }

    // CR 603.2: declining the "may" leaves the enchantment an enchantment
    @Test
    fun decliningLeavesTheEnchantment() = scenario {
        alice.battlefield("Forest", "Forest", mirage)
        alice.hand(cycler)
        alice.library("Island", "Island")
        alice.activates(cycler)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        resolveAll()
        expect { card(mirage).types.contains(CardType.Creature) shouldBe false }
    }

    // CR 702.140d, 603.2, 115.1: the merged creature's trigger targets an opponent's creature (either of two opponents) and shrinks it
    @Test
    fun mutateTriggerShrinksAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield("Swamp", bear)
        alice.hand(viper)
        carol.battlefield(ox)
        bob.battlefield(wall)
        alice.casts(viper, way = alternativeOf(viper, Keyword.Mutate.Kind), target = bear)
        allPass()
        answer(Answer.Option(Mutate.ON_TOP))
        targets(ox)
        resolveAll()
        expect {
            card(ox).power shouldBe 2
            card(ox).toughness shouldBe 2
            card(wall).power shouldBe 1
        }
    }
}
