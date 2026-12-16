package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** IKO sweep: siblings of the rules fixes found while working the set, each played here: the permanent a reflexive trigger's "it" names
 * after a move to the battlefield, "it" after a token copy of an exiled card, lethal damage by power for excess damage triggers, what
 * "this way" counts, "blocking it" and "other" in triggers on an equipped creature. */
class IkoSweepScenariosTest {
    private val brute = Cards.invent("IkoSweep Rockhide Brute", "{4}{G}", "Creature — Beast", "", "4/4")
    private val lurker = Cards.invent("IkoSweep Pond Lurker", "{1}{U}", "Creature — Fish", "", "2/2")
    private val bear = Cards.invent("IkoSweep Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("IkoSweep Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("IkoSweep Ox", "{2}{G}", "Creature — Ox", "", "3/3")

    // ---- reflexive "it" after a move to the battlefield (iko chunk 04a: Back for More fought with the spell)

    private val gravecall = Cards.invent("IkoSweep Gravecall Volley", "{3}{B}{R}", "Sorcery",
        "Return target creature card from your graveyard to the battlefield. When you do, it deals damage equal to its power to any target.")
    private val blink = Cards.invent("IkoSweep Blinking Strike", "{2}{W}{R}", "Sorcery",
        "Exile target creature you control, then return that card to the battlefield under its owner's control. When you do, it deals damage equal to its power to up to one target creature you don't control.")
    private val blinkCounter = Cards.invent("IkoSweep Blinking Boon", "{1}{W}", "Sorcery",
        "Exile target creature you control, then return it to the battlefield under your control. When you do, put a +1/+1 counter on it.")
    private val urn = Cards.invent("IkoSweep Rebirth Urn", "{2}", "Artifact",
        "{2}, {T}, Sacrifice this artifact: Return target creature card from your graveyard to the battlefield. When you do, put a +1/+1 counter on it.")
    private val pouncer = Cards.invent("IkoSweep Grave Pouncer", "{4}{B}{G}", "Creature — Nightmare Beast",
        "When this creature enters, return up to one target creature card from your graveyard to the battlefield. When you do, it fights up to one target creature you don't control.", "3/3")

    // CR 603.12, 400.7: the creature returned from the graveyard (a new object) deals the damage, equal to its power (4), not the spell
    @Test
    fun reflexiveDamageEqualToItsPowerIsTheReturnedCreatures() = scenario {
        alice.battlefield("Swamp", "Swamp", "Mountain", "Mountain", "Mountain")
        alice.graveyard(brute)
        alice.hand(gravecall)
        alice.casts(gravecall, target = brute)
        resolveAll()
        answer(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect {
            alice.battlefield has brute
            bob.life shouldBe 16
        }
    }

    // CR 603.12, 400.7: the same after exiling and returning a creature: the returned permanent (power 4) deals the damage
    @Test
    fun reflexiveDamageAfterABlinkIsTheReturnedPermanents() = scenario {
        alice.battlefield(brute, "Plains", "Plains", "Mountain", "Mountain")
        bob.battlefield(ox)
        alice.hand(blink)
        alice.casts(blink, target = brute)
        resolveAll()
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        expect {
            alice.battlefield has brute
            bob.graveyard has ox
        }
    }

    // CR 603.12, 400.7: regression: "put a +1/+1 counter on it" after a blink: the returned permanent
    @Test
    fun reflexiveCounterAfterABlinkGoesOnTheReturnedPermanent() = scenario {
        alice.battlefield(brute, "Plains", "Plains")
        alice.hand(blinkCounter)
        alice.casts(blinkCounter, target = brute)
        resolveAll()
        expect {
            alice.battlefield has brute
            card(brute).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 603.12, 400.7: regression: the same in an activated ability
    @Test
    fun reflexiveCounterInAnActivatedAbility() = scenario {
        alice.battlefield(urn, "Plains", "Plains")
        alice.graveyard(brute)
        alice.activates(urn, target = brute)
        resolveAll()
        expect {
            alice.battlefield has brute
            card(brute).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 603.12, 400.7, 701.14a: regression: the same in a triggered ability, with three players: the returned creature fights Carol's
    @Test
    fun reflexiveFightInATriggeredAbility() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Forest", "Forest")
        alice.graveyard(brute)
        bob.battlefield(lurker)
        carol.battlefield(ox)
        alice.hand(pouncer)
        alice.casts(pouncer)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(brute))))
        resolveAll()
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        expect {
            alice.battlefield has brute
            carol.graveyard has ox
            bob.battlefield has lurker
            card(brute).view.obj?.damage shouldBe 3
        }
    }

    // ---- "it" after a token copy of an exiled card (iko chunk 13: Offspring's Revenge gave haste to the exiled card)

    private val necroMirror = Cards.invent("IkoSweep Necrotic Mirror", "{2}{B}", "Sorcery",
        "Exile target creature card from a graveyard. Create a token that's a copy of that card. It gains haste. Exile it at the beginning of the next end step.")

    private fun Scenario.theCopy(name: String): CardRef {
        val tokens = state.battlefield.filter { state.obj(it)?.let { o -> nameOf(o) } == name && state.obj(it)?.token == true }
        check(tokens.size == 1) { "one copy token of $name expected: $tokens" }
        return CardRef(tokens.single(), "the copy")
    }

    // CR 608.2c, 611.2a: "It gains haste" names the token just created, not the exiled card; the token is exiled at the next end step
    @Test
    fun itGainsHasteAfterACopyOfAnExiledCardIsTheToken() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.graveyard(brute)
        bob.library("Forest", "Forest")
        alice.library("Forest", "Forest")
        alice.hand(necroMirror)
        alice.casts(necroMirror, target = brute)
        resolveAll()
        val copy = theCopy(brute)
        expect { (Keyword.Haste in copy.view.characteristics?.keywords.orEmpty()) shouldBe true }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { state.battlefield.none { state.obj(it)?.token == true } shouldBe true }
    }

    // ---- copy exceptions and characteristic-defining abilities (iko fixes: a token copy of a graveyard card, CR 707.9d)

    private val handHorror = Cards.invent("IkoSweep Hoarding Horror", "{3}{B}", "Creature — Horror",
        "This creature's power and toughness are each equal to the number of cards in your hand.", "*/*")
    private val smallClone = Cards.invent("IkoSweep Shrunken Mimic", "{2}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield, except it's 1/1.", "0/0")

    // CR 707.9d: a clone entering as a copy of a permanent with a P/T-defining ability, "except it's 1/1", is 1/1 (the ability isn't copied),
    // while the original still counts its controller's hand
    @Test
    fun cloneOfAPermanentExceptOneOneDoesntCopyItsPowerToughnessDefiningAbility() = scenario {
        bob.battlefield(handHorror)
        bob.hand("Forest", "Forest", "Forest")
        alice.hand(smallClone, "Island", "Island", "Island", "Island")
        alice.castsWithoutCosts(smallClone)
        resolve()
        if (pending != null) alice.chooses(handHorror)
        settle()
        expect {
            card(smallClone).power shouldBe 1
            card(smallClone).toughness shouldBe 1
            card(handHorror).power shouldBe 3
        }
    }

    // ---- lethal damage by power (iko chunk 06a: Zilortha) for an excess damage trigger

    private val krovathLike = Cards.invent("IkoSweep Lethal Measurer", "{3}{R}{G}", "Enchantment",
        "Lethal damage dealt to creatures you control is determined by their power rather than their toughness.")
    private val wall = Cards.invent("IkoSweep Thin Wall", "{2}{W}", "Creature — Wall", "Defender", "1/5")
    private val galleon = Cards.invent("IkoSweep Smelting Galleon", "{3}{R}", "Enchantment",
        "Whenever one or more creatures your opponents control are dealt excess noncombat damage, create a Treasure token.")
    private val searing = Cards.invent("IkoSweep Searing Jab", "{R}", "Instant", "IkoSweep Searing Jab deals 3 damage to target creature.")

    // CR 120.4a, 704.5g: with lethal damage by power, 3 damage to a 1/5 is 2 excess (lethal is 1); a trigger on excess damage sees it (three
    // players: Carol's creature)
    @Test
    fun excessDamageTriggerMeasuresLethalByPower() = scenario(players = 3) {
        alice.battlefield(galleon, "Mountain")
        carol.battlefield(krovathLike, wall)
        alice.hand(searing)
        alice.casts(searing, target = wall)
        resolveAll()
        expect {
            carol.graveyard has wall
            alice.battlefield has "Treasure Token"
        }
    }

    // ---- what "this way" counts is what happened (iko chunk 04b: damage prevented this way)

    private val drainBolt = Cards.invent("IkoSweep Draining Bolt", "{1}{B}{R}", "Sorcery",
        "IkoSweep Draining Bolt deals 3 damage to target creature. You gain life equal to the damage dealt this way.")
    private val warded = Cards.invent("IkoSweep Warded Monk", "{1}{W}", "Creature — Human Monk", "Prevent all damage that would be dealt to this creature.", "1/1")
    private val reckoning = Cards.invent("IkoSweep Tallied Reckoning", "{2}{W}{W}", "Sorcery",
        "Destroy all creatures. You gain 1 life for each creature destroyed this way.")
    private val stalwart = Cards.invent("IkoSweep Stalwart Golem", "{3}", "Artifact Creature — Golem", "Indestructible", "2/2")
    private val tithe = Cards.invent("IkoSweep Mind Tithe", "{1}{B}", "Sorcery",
        "Target player discards two cards. You gain 1 life for each card discarded this way.")
    private val soaker = Cards.invent("IkoSweep Damage Soaker", "{1}{G}", "Creature — Spirit",
        "If damage would be dealt to this creature, prevent that damage. Put a +1/+1 counter on this creature for each 1 damage prevented this way.", "2/2")
    private val leyline = Cards.invent("IkoSweep Unshielded Leyline", "{2}{R}{R}", "Enchantment", "Damage can't be prevented.")

    // CR 615.1, 120.3: the damage was all prevented, none dealt: no life gained
    @Test
    fun damageDealtThisWayIsNoneWhenPrevented() = scenario {
        alice.battlefield("Swamp", "Mountain", "Mountain")
        bob.battlefield(warded)
        alice.hand(drainBolt)
        alice.casts(drainBolt, target = warded)
        resolveAll()
        expect {
            bob.battlefield has warded
            alice.life shouldBe 20
        }
    }

    // CR 701.8a, 702.12b: an indestructible creature isn't destroyed, so isn't counted (three creatures, two destroyed)
    @Test
    fun destroyedThisWayLeavesOutTheIndestructible() = scenario {
        alice.battlefield(bear, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(ox, stalwart)
        alice.hand(reckoning)
        alice.casts(reckoning)
        resolveAll()
        expect {
            bob.battlefield has stalwart
            alice.life shouldBe 22
        }
    }

    // CR 701.9b: a player with one card discards that one; one life
    @Test
    fun discardedThisWayCountsTheCardsActuallyDiscarded() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.hand(ox)
        alice.hand(tithe)
        alice.casts(tithe, target = "bob")
        resolveAll()
        expect {
            bob.graveyard has ox
            alice.life shouldBe 21
        }
    }

    // CR 615.12, 615.5: in combat, damage that can't be prevented isn't prevented, so no counters, and the 2/2 blocker dies of 3 damage (its 2 damage still dealt)
    @Test
    fun combatDamageThatCantBePreventedGivesNoCountersForDamagePrevented() = scenario {
        alice.battlefield(soaker)
        bob.battlefield(ox, leyline)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(soaker to ox)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has soaker
            card(ox).view.obj?.damage shouldBe 2
        }
    }

    // CR 615.5: regression: without that, the soaker prevents all 3 and gets three counters
    @Test
    fun combatDamagePreventedGivesCounters() = scenario {
        alice.battlefield(soaker)
        bob.battlefield(ox)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(soaker to ox)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has soaker
            card(soaker).counters(CounterKind.PowerToughness(1, 1)) shouldBe 3
        }
    }

    // ---- triggers on an equipped creature: "blocking it", "each other creature" (the Equipment isn't the creature "it" names)

    private val torch = Cards.invent("IkoSweep Flaring Brand", "{1}", "Artifact — Equipment", """
        Whenever equipped creature becomes blocked, it deals 2 damage to each creature blocking it.
        Equip {1}
    """.trimIndent())
    private val sigil = Cards.invent("IkoSweep Lone Banner", "{2}", "Artifact — Equipment", """
        Whenever equipped creature attacks alone, it gets +1/+1 until end of turn for each other creature you control.
        Equip {1}
    """.trimIndent())

    // CR 509.1h, 603.2: each creature blocking the equipped creature is dealt 2 damage by it (both 2/2 blockers die before combat damage)
    @Test
    fun equippedCreatureDamagesEachCreatureBlockingIt() = scenario {
        alice.battlefield(torch, ox)
        attach(torch, ox)
        bob.battlefield(bear, cub)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to ox, cub to ox)
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.graveyard has cub
        }
    }

    // CR 608.2c, 506.5: the creature attacking alone gets +1/+1 for each other creature you control (two others: 5/5, not 6/6)
    @Test
    fun equippedCreatureAttackingAloneCountsOnlyOtherCreatures() = scenario {
        alice.battlefield(sigil, ox, bear, cub)
        attach(sigil, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        resolveAll()
        expect {
            card(ox).power shouldBe 5
            card(ox).toughness shouldBe 5
        }
    }
}
