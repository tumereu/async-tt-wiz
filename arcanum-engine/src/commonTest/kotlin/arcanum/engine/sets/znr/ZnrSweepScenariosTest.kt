package arcanum.engine.sets.znr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * ZNR sweep: siblings of the engine and parser bugs ZNR's chunks found, probed before a card finds them. Invented cards with real oracle
 * templates. A mana ability's self-sacrifice ignored "can't be sacrificed" (znr chunk 07b): the other sacrifice paths (an edict, a "you may
 * sacrifice … If you do", an "unless you sacrifice", devour, a spell's additional cost, kicker, a mana ability sacrificing another
 * permanent, a mana ability's or a spell's life) and the cast-or-activate bar's limits (ward). Found and fixed: a cost paid as an ability
 * resolves ("unless you sacrifice", "you may sacrifice … If you do") could be paid with a permanent that can't be sacrificed, which then
 * stayed while the cost counted as paid. "Each opponent mills half their library" left the player unbound (znr chunk 08):
 * the other "half their" wordings over each player. "At the beginning of that combat" fired at the next combat (znr fixes): a copy of the
 * trigger adding its own combat. "You and that player each gain" was two actions (znr fixes, CR 608.2f): "each player sacrifices", seen by
 * a creature that dies at the same time. "Spells and abilities your opponents control can't cause you to sacrifice permanents" bars an
 * opponent's "unless you sacrifice" and "you may sacrifice … If you do" as well as a mandatory sacrifice: a cost is what the spell or ability containing it
 * instructs (CR 118.1), and one that includes an event that can't happen can't be chosen (CR 614.17b; emn fixes, the znr fixes had it the other way round).
 */
class ZnrSweepScenariosTest {
    private val sentinel = Cards.invent("Znrsw Bound Sentinel", "{2}{W}", "Creature — Golem", "This creature can't be sacrificed.", "2/2")
    private val bear = Cards.invent("Znrsw Tazeem Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("Znrsw Tazeem Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val pup = Cards.invent("Znrsw Tazeem Pup", "{G}", "Creature — Wolf", "", "1/1")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    // ---- znr chunk 07b: "can't be sacrificed" and "can't sacrifice … to cast spells or activate abilities" on every sacrifice path

    private val decree = Cards.invent("Znrsw Grim Decree", "{1}{B}", "Sorcery", "Each opponent sacrifices a creature.")
    private val bargain = Cards.invent("Znrsw Bargain Rite", "{1}{B}", "Sorcery", "You may sacrifice a creature. If you do, draw two cards.")
    private val idol = Cards.invent("Znrsw Hungry Idol", "{1}{B}", "Creature — Horror",
        "At the beginning of your upkeep, sacrifice this creature unless you sacrifice another creature.", "3/3")
    private val offering = Cards.invent("Znrsw Blood Offering", "{B}", "Sorcery",
        "As an additional cost to cast this spell, sacrifice a creature.\nDraw two cards.")
    private val maw = Cards.invent("Znrsw Maw Drake", "{3}{R}", "Creature — Dragon",
        "Devour 1 (As this enters, you may sacrifice any number of creatures. This creature enters with that many +1/+1 counters on it.)", "3/3")
    private val warden = Cards.invent("Znrsw Rooted Warden", "{2}{G}{W}", "Creature — Elemental",
        "Players can't pay life or sacrifice nonland permanents to cast spells or activate abilities.", "4/4")
    private val graveBargain = Cards.invent("Znrsw Grave Bargain", "{1}{B}", "Sorcery",
        "Kicker—Sacrifice a creature.\nDraw a card. If this spell was kicked, you gain 5 life.")
    private val furnace = Cards.invent("Znrsw Bone Furnace", "{3}", "Artifact", "Sacrifice a creature: Add {C}{C}.")
    private val stag = Cards.invent("Znrsw Veiled Stag", "{1}{G}", "Creature — Elk", "Ward—Pay 2 life.", "2/2")
    private val shrink = Cards.invent("Znrsw Withering Hex", "{B}", "Instant", "Target creature gets -1/-1 until end of turn.")

    // CR 701.21a, 101.3: in three players, Bob can't sacrifice his Sentinel, so his Bear goes; Carol has only a Sentinel: nothing
    @Test
    fun anEdictSkipsAPermanentThatCantBeSacrificed() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(decree)
        bob.battlefield(sentinel, bear)
        carol.battlefield(sentinel)
        alice.casts(decree)
        resolveAll()
        expect {
            bob.battlefield has sentinel
            bob.graveyard has bear
            carol.battlefield has sentinel
        }
    }

    // CR 701.21a, 608.2c: the only creature can't be sacrificed, so the sacrifice isn't done and "if you do" draws nothing
    @Test
    fun aMaySacrificeCantChooseAPermanentThatCantBeSacrificed() = scenario {
        libraries()
        alice.battlefield("Swamp", "Swamp", sentinel)
        alice.hand(bargain)
        alice.casts(bargain)
        resolveAll()
        if (pending is Decision.May) { may(true); resolveAll() }
        expect {
            alice.battlefield has sentinel
            alice.hand.size shouldBe 0
        }
    }

    // CR 118.12, 701.21a: the "unless" cost can't be paid with a creature that can't be sacrificed, so the Idol is sacrificed
    @Test
    fun anUnlessSacrificeCantBePaidWithAPermanentThatCantBeSacrificed() = scenario {
        libraries()
        alice.battlefield(idol, sentinel)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        if (pending is Decision.May) { may(true); resolveAll() }
        expect {
            alice.graveyard has idol
            alice.battlefield has sentinel
        }
    }

    // CR 601.2h, 701.21a: a spell whose additional cost is a sacrifice can't be cast with only a creature that can't be sacrificed
    @Test
    fun anAdditionalSacrificeCostCantBePaidWithAPermanentThatCantBeSacrificed() = scenario {
        libraries()
        alice.battlefield("Swamp", sentinel)
        alice.hand(offering)
        assertFails { alice.casts(offering) }
        expect { alice.battlefield has sentinel }
    }

    // CR 702.82a, 701.21a: devour can't sacrifice a creature that can't be sacrificed; the Bear is devoured
    @Test
    fun devourSkipsAPermanentThatCantBeSacrificed() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", sentinel, bear)
        alice.hand(maw)
        alice.casts(maw)
        resolveAll()
        val offered = (pending as? Decision.ChooseObjects)?.options.orEmpty()
        assertEquals(listOf(card(bear)), offered, "only the Bear may be devoured")
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.battlefield has sentinel
            alice.graveyard has bear
            maw.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    // CR 601.2b, 601.2h, 702.33a: kicker's sacrifice is a cost to cast the spell: barred while the Warden is out (the spell is cast unkicked)
    @Test
    fun aKickerSacrificeIsBarredFromCasting() = scenario(players = 3) {
        libraries()
        bob.battlefield(warden)
        alice.battlefield("Swamp", "Swamp", bear)
        alice.hand(graveBargain)
        // the kicker's yes is refused ("Can't pay"); the cast goes on unkicked
        assertFails { alice.casts(graveBargain, kicked = 1) }
        may(false)
        (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.battlefield has bear
            alice.life shouldBe 20
            alice.hand.size shouldBe 1
        }
    }

    // CR 601.2h: a spell's additional sacrifice cost is barred too
    @Test
    fun anAdditionalSacrificeCostIsBarredFromCasting() = scenario {
        libraries()
        bob.battlefield(warden)
        alice.battlefield("Swamp", bear)
        alice.hand(offering)
        assertFails { alice.casts(offering) }
        expect { alice.battlefield has bear }
    }

    // CR 605.1a, 602.2b: a mana ability that sacrifices another permanent (a nonland creature) is barred too
    @Test
    fun aManaAbilitySacrificingAnotherCreatureIsBarred() = scenario {
        bob.battlefield(warden)
        alice.battlefield(furnace, bear)
        assertFails { alice.activates(furnace, choosing = listOf(bear)) }
        expect { alice.battlefield has bear }
    }

    private val bloodWell = Cards.invent("Znrsw Blood Well", null, "Land", "{T}, Pay 3 life: Add {B}{B}.")
    private val pact = Cards.invent("Znrsw Blood Pact", "{B}", "Sorcery", "As an additional cost to cast this spell, pay 3 life.\nDraw two cards.")

    // CR 119.4, 605.3a: a mana ability's life is paid only from a life total at least that high
    @Test
    fun aManaAbilitysLifeNeedsThatMuchLife() = scenario {
        alice.battlefield(bloodWell)
        alice.life = 2
        assertFails { alice.activates(bloodWell) }
        expect { alice.life shouldBe 2 }
        assertEquals(0, alice.pool.size)
    }

    // CR 601.2h, 119.4: a spell's additional life cost is barred while the Warden is out
    @Test
    fun anAdditionalLifeCostIsBarredFromCasting() = scenario {
        libraries()
        bob.battlefield(warden)
        alice.battlefield("Swamp")
        alice.hand(pact)
        assertFails { alice.casts(pact) }
        expect { alice.life shouldBe 20 }
    }

    // CR 702.21a, 118.12: ward's life is paid as its triggered ability resolves, not to cast a spell or activate an ability: the Warden
    // doesn't bar it
    @Test
    fun wardLifeIsStillPaidUnderTheCastOrActivateBar() = scenario {
        alice.battlefield(stag, warden)
        bob.battlefield("Swamp")
        bob.hand(shrink)
        alice.passes()
        bob.casts(shrink, target = stag)
        allPass()
        bob.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            bob.life shouldBe 18
            stag.toughness shouldBe 1
        }
    }

    // ---- znr chunk 08: "half their …" under "each <player>" is each player's own

    private val halving = Cards.invent("Znrsw Halving Curse", "{2}{B}{B}", "Sorcery", "Each opponent loses half their life, rounded up.")
    private val culling = Cards.invent("Znrsw Culling Tide", "{2}{B}{B}", "Sorcery",
        "Each player sacrifices half the creatures they control of their choice, rounded down.")

    // CR 107.1a, 608.2c: Bob (20) loses 10, Carol (15) loses 8: each their own life
    @Test
    fun eachOpponentLosesHalfTheirOwnLife() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(halving)
        carol.life = 15
        alice.casts(halving)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 10
            carol.life shouldBe 7
        }
    }

    // CR 107.1a, 101.4: each player sacrifices half the creatures they control, rounded down: Alice 1 of 2, Bob 1 of 3, Carol none of 1
    @Test
    fun eachPlayerSacrificesHalfTheirOwnCreatures() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", bear, elk)
        bob.battlefield(bear, elk, pup)
        carol.battlefield(pup)
        alice.hand(culling)
        alice.casts(culling)
        resolveAll()
        var guard = 0
        while (pending is Decision.ChooseObjects && guard++ < 6) {
            val d = pending as Decision.ChooseObjects
            answer(Answer.Objects(d.options.take(d.min)))
        }
        resolveAll()
        expect {
            alice.graveyard.size shouldBe 2 // the Culling Tide and one creature
            bob.graveyard.size shouldBe 1
            carol.graveyard.size shouldBe 0
            carol.battlefield has pup
        }
    }

    // ---- znr fixes: "you and that player each …" is one action (CR 608.2f): "each player sacrifices" is one event too

    private val grief = Cards.invent("Znrsw Shared Grief", "{1}{B}", "Sorcery", "Each player sacrifices a creature.")
    private val herald = Cards.invent("Znrsw Mourning Herald", "{1}{B}", "Creature — Spirit",
        "Whenever this creature or another creature dies, each opponent loses 1 life.", "1/1")

    // CR 608.2f, 603.10a: the three creatures are sacrificed at once, so the Herald (Bob's only creature) sees all three die
    @Test
    fun eachPlayerSacrificesAtOnceSoALeavingCreatureSeesTheOthers() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", bear)
        bob.battlefield(herald)
        carol.battlefield(pup)
        alice.hand(grief)
        alice.casts(grief)
        resolveAll()
        expect {
            bob.graveyard has herald
            alice.life shouldBe 17
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // ---- znr fixes: "at the beginning of that combat" is the combat this ability added; a copy of the ability adds and untaps its own

    private val warlord = Cards.invent("Znrsw Akoum Warlord", "{4}{R}{R}", "Creature — Minotaur Warrior", """
        Landfall — Whenever a land you control enters, if it's your main phase, there's an additional combat phase after this phase. At the beginning of that combat, untap all creatures you control.
    """, "6/6")
    private val lattice = Cards.invent("Znrsw Echo Lattice", "{3}", "Artifact",
        "{2}, {T}: Copy target triggered ability you control. You may choose new targets for the copy.")
    private val farmland = Cards.invent("Znrsw Akoum Farmland", null, "Land", "{T}: Add {G}.")

    // CR 707.10, 500.8, 603.7: the copy adds a combat of its own and untaps at its beginning: the Pup attacks in both added combats
    @Test
    fun aCopiedLandfallTriggerUntapsAtItsOwnAddedCombat() = scenario {
        libraries()
        alice.battlefield(warlord, lattice, pup, "Forest", "Forest")
        alice.hand(farmland)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pup)
        advanceTo(TurnStep.PostcombatMain)
        alice.plays(farmland)
        alice.activates(lattice)
        if (pending is Decision.Targets) alice.answers(Answer.Targets(listOf(TargetRef.Object(state.stack.first()))))
        (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        expect { pup.tapped shouldBe false }
        alice.attacks(pup)
        advanceTo(TurnStep.EndOfCombat)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        expect { pup.tapped shouldBe false }
        alice.attacks(pup)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // ---- znr fixes: "spells and abilities your opponents control can't cause you to sacrifice permanents" and costs paid on resolution

    private val heronAngel = Cards.invent("Znrsw Heron Warden", "{2}{G}{W}{W}", "Creature — Angel", """
        Flying, hexproof
        Spells and abilities your opponents control can't cause you to sacrifice permanents.
    """.trimIndent(), "5/5")
    private val toll = Cards.invent("Znrsw Grim Toll", "{2}{B}", "Sorcery", "Each opponent loses 3 life unless they sacrifice a creature.")
    private val torment = Cards.invent("Znrsw Endless Torment", "{2}{B}", "Sorcery",
        "Each opponent loses 3 life unless that player sacrifices a nonland permanent of their choice or discards a card.")
    private val tithe = Cards.invent("Znrsw Grave Tithe", "{1}{B}", "Sorcery", "Each opponent may sacrifice a creature. If they do, they draw a card.")
    private val raid = Cards.invent("Znrsw Ruin Raid", "{2}{B}", "Sorcery",
        "Each opponent sacrifices a creature of their choice. Each opponent who can't discards a card.")

    /** Answers every open decision of the resolving spell: [payers] pay ("yes", a permanent other than the Heron Warden, the sacrifice),
     * anyone else declines. */
    private fun Scenario.payAs(vararg payers: arcanum.engine.scenario.ScenarioPlayer) {
        var guard = 0
        while (guard++ < 12) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(d.payable && payers.any { it.id == d.player }))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.sortedBy { it == card(heronAngel) }.take(maxOf(d.min, 1))))
                is Decision.ChooseOption -> answer(Answer.Option(d.options.firstOrNull { it.contains("acrifice") } ?: d.options.first()))
                else -> return
            }
            resolveAll()
        }
    }

    // CR 118.1, 118.12a, 614.17b: "unless they sacrifice" is a cost Bob's spell contains, so its sacrifice is one the spell causes: under her Warden Alice can't
    // choose to pay it, keeps her Bear and loses 3; Carol, without one, pays with her Pup
    @Test
    fun anOpponentsUnlessSacrificeCantBePaidUnderCantCauseYouToSacrifice() = scenario(players = 3) {
        alice.battlefield(heronAngel, bear)
        carol.battlefield(pup)
        bob.battlefield("Swamp", "Swamp", "Swamp")
        bob.hand(toll)
        turn(number = 2, active = bob)
        bob.casts(toll)
        resolveAll()
        payAs(alice, carol)
        expect {
            alice.battlefield has bear
            alice.battlefield has heronAngel
            alice.life shouldBe 17
            carol.graveyard has pup
            carol.life shouldBe 20
        }
    }

    // CR 118.12a, 608.2d, 614.17b: of a choice of costs (sacrifice a nonland permanent or discard) only the one the Warden doesn't bar is left: the discard
    @Test
    fun anOpponentsUnlessSacrificeOrDiscardCanBePaidOnlyByDiscarding() = scenario(players = 3) {
        alice.battlefield(heronAngel, bear)
        alice.hand(elk)
        bob.battlefield("Swamp", "Swamp", "Swamp")
        bob.hand(torment)
        turn(number = 2, active = bob)
        bob.casts(torment)
        resolveAll()
        payAs(alice)
        expect {
            alice.battlefield has bear
            alice.graveyard has elk
            alice.graveyard.size shouldBe 1
            alice.life shouldBe 20
            carol.life shouldBe 17
        }
    }

    // CR 118.1, 118.12, 614.17b: "may sacrifice … If they do" of an opponent's spell is such a cost too: Alice can't, so she draws nothing; Carol may
    @Test
    fun anOpponentsMaySacrificeCantBeDoneUnderCantCauseYouToSacrifice() = scenario(players = 3) {
        libraries()
        alice.battlefield(heronAngel, bear)
        carol.battlefield(pup)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(tithe)
        turn(number = 2, active = bob)
        bob.casts(tithe)
        resolveAll()
        payAs(alice, carol)
        expect {
            alice.battlefield has bear
            alice.hand.size shouldBe 0
            carol.graveyard has pup
            carol.hand.size shouldBe 1
        }
    }

    // CR 101.2, 701.21a: a mandatory sacrifice ("sacrifices … Each opponent who can't") is caused by the spell: Alice can't, so she
    // discards and keeps her Bear; Carol sacrifices hers
    @Test
    fun anOpponentsMandatorySacrificeIsStillBarred() = scenario(players = 3) {
        alice.battlefield(heronAngel, bear)
        alice.hand(elk)
        carol.battlefield(pup)
        bob.battlefield("Swamp", "Swamp", "Swamp")
        bob.hand(raid)
        turn(number = 2, active = bob)
        bob.casts(raid)
        resolveAll()
        payAs()
        expect {
            alice.battlefield has bear
            alice.graveyard has elk
            carol.graveyard has pup
        }
    }
}
