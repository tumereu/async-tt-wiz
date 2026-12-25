package arcanum.engine.sets.aer

import arcanum.api.Ability
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Objects
import arcanum.api.Value
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AER sweep: siblings of the faults the set's cards showed, played with invented cards before a card shows them. */
class AerSweepScenariosTest {
    private val cub = Cards.invent("Aer Sweep Cub", "{G}", "Creature — Bear", "", "3/3")
    private val ox = Cards.invent("Aer Sweep Ox", "{3}{G}", "Creature — Ox", "", "4/4")
    private val golem = Cards.invent("Aer Sweep Tin Golem", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val trinket = Cards.invent("Aer Sweep Trinket", "{1}", "Artifact", "")
    private val doom = Cards.invent("Aer Sweep Doom", "{B}", "Instant", "Destroy target creature.")
    private val banish = Cards.invent("Aer Sweep Banishing", "{W}", "Sorcery", "Exile target creature.")
    private val warden = Cards.invent("Aer Sweep Kennel Warden", "{G}", "Creature — Elf",
        "When this creature enters, put a +1/+1 counter on up to one target creature you control. You may sacrifice that creature. If you do, draw a card.", "1/1")
    private val blighter = Cards.invent("Aer Sweep Blighter", "{B}", "Creature — Zombie",
        "When this creature enters, target creature you control gets +1/+1 until end of turn. You may put a -1/-1 counter on it. If you do, draw a card.", "2/2")
    private val pairToll = Cards.invent("Aer Sweep Pair Toll", "{1}", "Artifact",
        "When this artifact enters, you may discard two cards with the same name. If you do, draw a card.")
    private val medleyToll = Cards.invent("Aer Sweep Medley Toll", "{1}", "Artifact",
        "When this artifact enters, you may exile any number of other cards from your graveyard with four or more card types among them. If you do, draw a card.")
    private val hungryToll = Cards.invent("Aer Sweep Hungry Toll", "{1}", "Artifact",
        "When this artifact enters, you may sacrifice one or more creatures. If you do, draw a card.")
    private val bothToll = Cards.invent("Aer Sweep Twofold Toll", "{1}", "Enchantment",
        "When this enchantment enters, you may sacrifice an artifact and a creature. If you do, draw a card.")
    private val bothAltar = Cards.invent("Aer Sweep Twofold Altar", "{1}", "Enchantment", "Sacrifice an artifact, Sacrifice a creature: Draw a card.")
    private val mourning = Cards.invent("Aer Sweep Mourning Veil", "{W}", "Enchantment — Aura",
        "Enchant creature\nWhen enchanted creature dies, you may return this card to its owner's hand. If you do, draw a card.")
    private val leaving = Cards.invent("Aer Sweep Parting Veil", "{W}", "Enchantment — Aura",
        "Enchant creature\nWhen enchanted creature leaves the battlefield, return this card to its owner's hand.")
    private val doubler = Cards.invent("Aer Sweep Twin Ledger", "{2}{G}", "Enchantment",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.")
    private val warded = Cards.invent("Aer Sweep Warded Ox", "{3}{G}", "Creature — Ox", "Ward—Put a -1/-1 counter on a creature you control.", "4/4")
    private val lifeline = Cards.invent("Aer Sweep Last Lifeline", "{2}{W}", "Enchantment",
        "If you would lose the game, instead exile this enchantment, draw three cards, and your life total becomes 10.")
    private val bastion = Cards.invent("Aer Sweep Bastion", "{2}{W}", "Artifact", "You can't lose the game and your opponents can't win the game.")
    private val triumph = Cards.invent("Aer Sweep Triumph", "{W}", "Sorcery", "You win the game.")
    private val mourner = Cards.invent("Aer Sweep Mourner", "{1}{W}", "Creature — Human", "Whenever another creature dies, you gain 1 life.", "1/1")
    private val shrineMourner = Cards.invent("Aer Sweep Shrine Mourner", "{1}{W}", "Enchantment Creature — Spirit", "Whenever another creature dies, you gain 1 life.", "1/1")
    private val sunder = Cards.invent("Aer Sweep Sundering", "{W}", "Sorcery", "Destroy target creature and target enchantment.")
    private val rally = Cards.invent("Aer Sweep Tapping Rally", "{1}", "Sorcery",
        "Convoke\nAs an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
    private val toll = Cards.invent("Aer Sweep Steep Verdict", "{0}", "Sorcery",
        "This spell costs {3} more to cast if it targets a Bear.\nAs an additional cost to cast this spell, remove a loyalty counter from a planeswalker you control or pay {2}.\nDestroy target creature.")

    private val plus = CounterKind.PowerToughness(1, 1)
    private val minus = CounterKind.PowerToughness(-1, -1)

    /** An Equipment with "[cost on the equipped creature]: Draw a card.", a wording the parser doesn't read: written in the model. */
    private fun leash(name: String, part: CostPart): String {
        val base = Cards.invent("$name Base", "{1}", "Artifact — Equipment", "Sacrifice a creature: Draw a card.\nEquip {1}")
        val card = Cards.definition(base)
        return Cards.define(name, card.copy(faces = card.faces.map { face -> face.copy(name = name, abilities = face.abilities.map { a ->
            if (a is Ability.Activated) a.copy(cost = Cost(listOf(part))) else a }) }))
    }
    private val equipped = CostObjects.These(Objects.AttachedTo(Objects.Self))
    private val leashes = listOf(
        leash("Aer Sweep Bloody Leash", CostPart.Sacrifice(equipped)),
        leash("Aer Sweep Draining Leash", CostPart.RemoveCounters(plus, Value.Fixed(1), equipped)),
        leash("Aer Sweep Withering Leash", CostPart.PutCounters(minus, Value.Fixed(1), equipped)),
        leash("Aer Sweep Recalling Leash", CostPart.ReturnToHand(equipped)),
    )

    private fun Scenario.offered(name: String): Boolean = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.castable(name: String): Boolean = Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(name) }

    // ---- "That creature" and "it" after a target

    /** "That creature" is the Cub that got the counter, not the Warden that entered. */
    // CR 608.2c
    @Test
    fun thatCreatureIsTheTargetNotTheCreatureThatEntered() = scenario {
        alice.battlefield(cub, "Forest")
        alice.hand(warden)
        alice.library("Island")
        alice.casts(warden)
        resolveAll()
        targets(cub)
        resolveAll()
        may(true)
        expect {
            alice.graveyard has cub
            alice.battlefield has warden
            alice.hand has "Island"
        }
    }

    /** With no target chosen there is no such creature: nothing can be sacrificed, the Warden stays and nothing is drawn. */
    // CR 608.2c, 118.3
    @Test
    fun withNoTargetThereIsNoSuchCreature() = scenario {
        alice.battlefield(cub, "Forest")
        alice.hand(warden)
        alice.library("Island")
        alice.casts(warden)
        resolveAll()
        targets()
        resolveAll()
        if (pending is Decision.May) may(true)
        expect {
            alice.battlefield has warden
            alice.battlefield has cub
            alice.hand.isEmpty()
        }
    }

    // CR 608.2c
    @Test
    fun itIsTheTargetNotTheCreatureThatEntered() = scenario {
        alice.battlefield(cub, "Swamp")
        alice.hand(blighter)
        alice.library("Island")
        alice.casts(blighter)
        resolveAll()
        targets(cub)
        resolveAll()
        may(true)
        expect {
            cub.counters(minus) shouldBe 1
            blighter.counters(minus) shouldBe 0
            alice.hand has "Island"
        }
    }

    // ---- A cost paid as something resolves, in part or not at all

    /** An Island and a Swamp have no name in common: nothing pays, nothing is asked. */
    // CR 118.3, 118.12, 201.2a
    @Test
    fun twoCardsOfDifferentNamesDontPayForTwoOfOneName() = scenario {
        alice.battlefield("Forest")
        alice.hand(pairToll, "Island", "Swamp")
        alice.library("Plains")
        alice.casts(pairToll)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard.isEmpty() }
    }

    /** Two Islands pay; the Swamp is no choice. */
    // CR 118.3, 201.2a
    @Test
    fun twoCardsOfOneNamePay() = scenario {
        alice.battlefield("Forest")
        alice.hand(pairToll, "Island", "Island", "Swamp")
        alice.library("Plains")
        alice.casts(pairToll)
        resolveAll()
        may(true)
        if (pending != null) alice.chooses("Island", "Island")
        assertEquals(listOf("Island", "Island"), alice.graveyard.names)
        assertEquals(setOf("Plains", "Swamp"), alice.hand.names.toSet())
    }

    /** Three card types in the graveyard aren't four. */
    // CR 118.3, 205.2a
    @Test
    fun threeCardTypesDontPayForFour() = scenario {
        alice.battlefield("Forest")
        alice.graveyard(cub, trinket, "Island")
        alice.hand(medleyToll)
        alice.library("Plains")
        alice.casts(medleyToll)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.isEmpty() }
    }

    /** Four types are there, and cards with fewer are refused as the choice is made. */
    // CR 118.3, 205.2a
    @Test
    fun fourCardTypesPay() = scenario {
        alice.battlefield("Forest")
        alice.graveyard(cub, trinket, "Island", doom)
        alice.hand(medleyToll)
        alice.library("Plains")
        alice.casts(medleyToll)
        resolveAll()
        may(true)
        assertFailsWith<IllegalArgumentException> { alice.chooses(cub, trinket) }
        alice.chooses(cub, trinket, "Island", doom)
        expect {
            alice.graveyard.isEmpty()
            alice.hand has "Plains"
        }
    }

    /** "One or more" isn't none: without a creature nothing is asked or drawn. */
    // CR 118.3, 118.12
    @Test
    fun noCreatureDoesntPayForOneOrMore() = scenario {
        alice.battlefield("Forest")
        alice.hand(hungryToll)
        alice.library("Plains")
        alice.casts(hungryToll)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.isEmpty() }
    }

    // CR 118.3, 608.2d
    @Test
    fun oneOrMoreCreaturesAreSacrificed() = scenario {
        alice.battlefield("Forest", cub, ox, golem)
        alice.hand(hungryToll)
        alice.library("Plains")
        alice.casts(hungryToll)
        resolveAll()
        may(true)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Objects(emptyList())) }
        alice.chooses(cub, ox)
        assertEquals(setOf(cub, ox), alice.graveyard.names.toSet())
        expect {
            alice.battlefield has golem
            alice.hand has "Plains"
        }
    }

    // ---- One object for two parts of a cost

    /** An artifact creature is an artifact and a creature, but it is sacrificed once. */
    // CR 601.2h, 118.3
    @Test
    fun oneArtifactCreatureDoesntPayTwoSacrifices() = scenario {
        alice.battlefield(bothAltar, golem)
        assertFalse(offered(bothAltar))
    }

    // CR 601.2h
    @Test
    fun anArtifactCreatureAndACreaturePayTwoSacrifices() = scenario {
        alice.battlefield(bothAltar, golem, cub)
        assertTrue(offered(bothAltar))
    }

    // CR 118.3, 118.12
    @Test
    fun oneArtifactCreatureDoesntPayTwoSacrificesAsSomethingResolves() = scenario {
        alice.battlefield("Forest", golem)
        alice.hand(bothToll)
        alice.library("Plains")
        alice.casts(bothToll)
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield has golem
            alice.hand.isEmpty()
        }
    }

    /** The one creature is tapped for the additional cost or for convoke, not for both. */
    // CR 601.2h, 702.51a
    @Test
    fun oneCreatureDoesntConvokeAndTapForTheAdditionalCost() = scenario {
        alice.battlefield(cub)
        alice.hand(rally)
        assertFalse(castable(rally))
    }

    // CR 601.2h, 702.51a
    @Test
    fun twoCreaturesConvokeAndTapForTheAdditionalCost() = scenario {
        alice.battlefield(cub, ox)
        alice.hand(rally)
        assertTrue(castable(rally))
    }

    // ---- An Aura that returns itself

    // CR 400.7f, 704.5m, 118.12
    @Test
    fun anAurasReturnPaysFromTheGraveyard() = scenario {
        alice.battlefield(cub, mourning, "Swamp")
        attach(mourning, cub)
        alice.hand(doom)
        alice.library("Island")
        alice.casts(doom, target = cub)
        resolveAll()
        may(true)
        expect {
            alice.hand has mourning
            alice.hand has "Island"
        }
    }

    /** The creature is exiled: the Aura has gone to the graveyard and returns from there. */
    // CR 400.7f, 603.10a, 704.5m
    @Test
    fun anAuraReturnsAfterItsCreatureWasExiled() = scenario {
        alice.battlefield(cub, leaving, "Plains")
        attach(leaving, cub)
        alice.hand(banish)
        alice.casts(banish, target = cub)
        resolveAll()
        expect {
            alice.hand has leaving
            alice.exile has cub
        }
    }

    // ---- A cost on an object that isn't there

    /** An Equipment attached to nothing has no equipped creature to pay with: sacrificed, returned, or with counters taken from or put on it. */
    // CR 118.3, 602.2b
    @Test
    fun noEquippedCreatureNoCost() = scenario {
        alice.battlefield(*leashes.toTypedArray())
        alice.battlefield(cub, counters = listOf(plus to 1))
        alice.library("Plains")
        leashes.forEach { leash ->
            assertFalse(offered(leash), leash)
            assertFailsWith<IllegalArgumentException>(leash) { alice.activates(leash) }
        }
    }

    // CR 118.3, 602.2b
    @Test
    fun theEquippedCreaturePays() = scenario {
        alice.battlefield(*leashes.toTypedArray())
        alice.battlefield(cub, counters = listOf(plus to 1))
        leashes.forEach { attach(it, cub) }
        leashes.forEach { assertTrue(offered(it), it) }
    }

    // ---- Who puts the counters of a cost

    /** Bob pays Alice's ward: he puts the counter, so his Ledger doubles it. */
    // CR 118.12, 614.1a, 702.21a
    @Test
    fun thePayerPutsAWardsCounters() = scenario {
        turn(active = bob)
        alice.battlefield(warded)
        bob.battlefield(ox, doubler, "Swamp")
        bob.hand(doom)
        bob.casts(doom, target = warded)
        resolveAll()
        if (pending is Decision.May) may(true)
        if (pending is Decision.ChooseObjects) bob.chooses(ox)
        expect { ox.counters(minus) shouldBe 2 }
    }

    /** Alice's own Ledger doesn't: the counter isn't put by her. */
    // CR 118.12, 614.1a, 702.21a
    @Test
    fun aWardsControllerDoesntPutItsCounters() = scenario {
        turn(active = bob)
        alice.battlefield(warded, doubler)
        bob.battlefield(ox, "Swamp")
        bob.hand(doom)
        bob.casts(doom, target = warded)
        resolveAll()
        if (pending is Decision.May) may(true)
        if (pending is Decision.ChooseObjects) bob.chooses(ox)
        expect { ox.counters(minus) shouldBe 1 }
    }

    // ---- Losing and winning

    /** Alice can't lose, so she wouldn't lose either: nothing is replaced and the Lifeline stays. */
    // CR 614.17a, 104.3b, 704.5a
    @Test
    fun aLossThatCantHappenIsntReplaced() = scenario {
        alice.battlefield(lifeline, bastion)
        alice.life = 0
        settle()
        expect {
            alice.battlefield has lifeline
            alice.life shouldBe 0
        }
    }

    /** With three players, Bob's win is stopped by Alice's Bastion, and it is stopped for everyone. */
    // CR 104.2b, 614.17a
    @Test
    fun aWinThatCantHappenEndsNothing() = scenario(players = 3) {
        turn(active = bob)
        alice.battlefield(bastion)
        bob.battlefield("Plains")
        bob.hand(triumph)
        bob.casts(triumph)
        resolveAll()
        assertTrue(state.players.none { it.lost })
    }

    // ---- One instruction, one event

    /** Both die together, so each sees the other die. */
    // CR 608.2f, 603.10a
    @Test
    fun twoThingsOneInstructionDestroysDieTogether() = scenario {
        alice.battlefield("Plains")
        bob.battlefield(mourner, shrineMourner)
        alice.hand(sunder)
        alice.casts(sunder, targets = listOf(mourner, shrineMourner))
        resolveAll()
        expect { bob.life shouldBe 22 }
    }

    // ---- What a target that costs too much is called

    /** The Bear costs {3} more whichever way is paid, and there is no planeswalker: it is a legal target that can't be paid for, not an illegal one. */
    // CR 601.2c, 601.2f
    @Test
    fun aTargetTooExpensiveInEveryWayIsntCalledIllegal() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(cub, ox)
        alice.hand(toll)
        alice.casts(toll)
        val selection = CastScreen.selection(state, emptyList())
        assertEquals(listOf<TargetRef>(TargetRef.Object(card(ox))), selection.candidates)
        assertEquals(listOf<TargetRef>(TargetRef.Object(card(cub))), selection.unpayable)
    }
}
