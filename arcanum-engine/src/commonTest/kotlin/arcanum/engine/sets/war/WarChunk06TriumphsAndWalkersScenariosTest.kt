package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail

/** War of the Spark chunk 06 in play: non-Gideon attackers given counters as one batch, a creature found one mana value higher entering with a
 * counter, exiled artifacts put onto the battlefield, counters removed from an opponent or a permanent, a card that wasn't put into the
 * graveyard this combat returned, opponents' attackers and blockers sacrificed (two with a Gideon), each player left with one creature or
 * planeswalker and no such spells until the end of your next turn (three players), an attack on your planeswalkers punished (three players),
 * and loyalty counters removed dealt back as damage. */
class WarChunk06TriumphsAndWalkersScenariosTest {
    private val gideon = Cards.invent("Gideon, the Oathkeeper", "{4}{W}{W}", "Legendary Planeswalker — Gideon", """
        Whenever you attack with two or more non-Gideon creatures, put a +1/+1 counter on each of those creatures.
        [+2]: Until end of turn, Gideon becomes a 5/5 white Soldier creature that's still a planeswalker. Prevent all damage that would be dealt to him this turn. (He can't attack if he was cast this turn.)
        [−9]: Exile Gideon and each creature your opponents control.
    """.trimIndent(), loyalty = "4")
    private val rite = Cards.invent("Neogenesis Rite", "{G}{U}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a creature.
        Search your library for a creature card with mana value equal to 1 plus the sacrificed creature's mana value, put that card onto the battlefield with an additional +1/+1 counter on it, then shuffle.
    """.trimIndent())
    private val tezzeret = Cards.invent("Tezzeret, Keeper of the Span", "{4}{U}{B}", "Legendary Planeswalker — Tezzeret", """
        Creature and planeswalker spells you cast have affinity for artifacts. (They cost {1} less to cast for each artifact you control.)
        [+2]: Tezzeret deals X damage to each opponent, where X is the number of artifacts you control. You gain X life.
        [−3]: Return target artifact card from your graveyard to your hand.
        [−8]: Exile the top ten cards of your library. Put all artifact cards from among them onto the battlefield.
    """.trimIndent(), loyalty = "5")
    private val treachery = Cards.invent("Cost of Treachery", "{B}", "Sorcery",
        "Remove up to five counters from target artifact, creature, planeswalker, or opponent.")
    private val storrev = Cards.invent("Storrev, Rotfarm Lich", "{1}{B}{B}{G}", "Legendary Creature — Zombie Elf Wizard", """
        Trample
        Whenever Storrev deals combat damage to a player or planeswalker, return to your hand target creature or planeswalker card in your graveyard that wasn't put there this combat.
    """.trimIndent(), "5/4")
    private val verdict = Cards.invent("Gideon's Verdict", "{1}{W}", "Instant",
        "Target opponent sacrifices a creature of their choice that attacked or blocked this turn. If you control a Gideon planeswalker, that player sacrifices two of those creatures of their choice instead.")
    private val duel = Cards.invent("Lone Duel", "{3}{W}{W}", "Sorcery",
        "Each player chooses a creature or planeswalker they control, then sacrifices the rest. Players can't cast creature or planeswalker spells until the end of your next turn.")
    private val vow = Cards.invent("Vow of Kaya", "{1}{W}{B}", "Legendary Enchantment", """
        When Vow of Kaya enters, it deals 3 damage to any target and you gain 3 life.
        Whenever an opponent attacks a planeswalker you control with one or more creatures, Vow of Kaya deals 2 damage to that player and you gain 2 life.
    """.trimIndent())
    private val chandra = Cards.invent("Chandra, Kiln Artisan", "{2}{R}{R}", "Legendary Planeswalker — Chandra", """
        Whenever one or more loyalty counters are removed from Chandra, she deals that much damage to target opponent or planeswalker.
        [+1]: Exile the top card of your library. You may play it this turn.
        [−7]: Exile the top seven cards of your library. You may play them this turn.
    """.trimIndent(), loyalty = "4")

    private val bear = Cards.invent("War06 Moss Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("War06 Ridge Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val whelp = Cards.invent("War06 Cinder Whelp", "{1}{R}", "Creature — Dragon", "", "1/1")
    private val ox = Cards.invent("War06 Plow Ox", "{3}{W}", "Creature — Ox", "", "2/4")
    private val goat = Cards.invent("War06 Crag Goat", "{W}", "Creature — Goat", "", "1/1")
    private val sentinel = Cards.invent("War06 Oath Sentinel", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
    private val seer = Cards.invent("War06 Tide Seer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val mystic = Cards.invent("War06 Dusk Mystic", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "4")
    private val relic = Cards.invent("War06 Bronze Relic", "{2}", "Artifact", "")
    private val idol = Cards.invent("War06 Iron Idol", "{3}", "Artifact", "")
    private val charm = Cards.invent("War06 Tin Charm", "{1}", "Artifact", "")
    private val strike = Cards.invent("War06 Final Strike", "{1}{B}", "Instant", "Destroy target creature.")
    private val spark = Cards.invent("War06 Quick Spark", "{R}", "Instant", "War06 Quick Spark deals 1 damage to any target.")
    private val loyalty = CounterKind.Loyalty
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Resolves the Stack, answering what opens on the way: [targets] by name in turn (players by name), [number] for a number, yes to a may,
     * the options named in [keep] for a choice of objects (else the first options it needs). */
    private fun Scenario.resolveWith(vararg targets: String, number: Int? = null, keep: List<String> = emptyList()) {
        val queue = ArrayDeque(targets.toList())
        var guard = 0
        while (guard++ < 40) {
            when (val d = pending) {
                is Decision.Targets -> answer(Answer.Targets(listOf(target(queue.removeFirstOrNull() ?: fail("No target given for ${d.slot}")))))
                is Decision.ChooseNumber -> answer(Answer.Number(number ?: d.min))
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ChooseObjects -> {
                    val wanted = d.options.filter { nameOf(state.objOrThrow(it)) in keep }
                    answer(Answer.Objects(if (wanted.isNotEmpty()) wanted.take(d.max ?: wanted.size) else d.options.take(maxOf(d.min, 1))))
                }
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                null -> if (state.stack.isEmpty()) return else allPass()
                else -> fail("Unexpected decision $d")
            }
        }
    }

    // CR 508.1, 603.2c: Gideon (a creature until end of turn, CR 205.1b) attacks with two other creatures: one trigger, a +1/+1 counter on each
    // of the two, none on Gideon (CR 122.1)
    @Test
    fun gideonCountersEachNonGideonAttacker() = scenario {
        alice.battlefield(gideon, counters = listOf(loyalty to 4))
        alice.battlefield(bear, elk)
        alice.activates(gideon)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gideon, bear, elk)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 1
            elk.counters(p1p1) shouldBe 1
            gideon.counters(p1p1) shouldBe 0
            gideon.counters(loyalty) shouldBe 6
            gideon.power shouldBe 5
        }
    }

    // CR 603.2c: Gideon and one other creature are one non-Gideon attacker, not two: no trigger
    @Test
    fun gideonAttackingDoesNotCountForItsTrigger() = scenario {
        alice.battlefield(gideon, counters = listOf(loyalty to 4))
        alice.battlefield(bear)
        alice.activates(gideon)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gideon, bear)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 0 }
    }

    // CR 601.2h (the sacrifice paid as the spell is cast), 608.2h (its mana value as it last existed: 2), 701.23a: the mana value 3 creature
    // card found enters with a +1/+1 counter (CR 122.6)
    @Test
    fun neogenesisRiteFindsACreatureOneManaValueHigher() = scenario {
        alice.battlefield("Forest", "Island")
        alice.battlefield(bear)
        alice.hand(rite)
        alice.library(whelp, elk, "Forest")
        alice.casts(rite, choosing = listOf(bear))
        resolveWith(keep = listOf(elk))
        expect {
            alice.graveyard has bear
            alice.battlefield has elk
            elk.counters(p1p1) shouldBe 1
            alice.library has whelp
        }
    }

    // CR 406.1, 608.2c: the artifact cards among the ten exiled enter; the eleventh card stays in the library; Tezzeret, at no loyalty, dies
    // (CR 704.5i)
    @Test
    fun tezzeretPutsTheExiledArtifactsOntoTheBattlefield() = scenario {
        alice.battlefield(tezzeret, counters = listOf(loyalty to 8))
        alice.library(relic, "Island", "Island", idol, "Island", "Island", "Island", "Island", "Island", "Island", charm)
        alice.activates(tezzeret, ability = 2)
        resolveAll()
        expect {
            alice.battlefield has relic
            alice.battlefield has idol
            alice.exile.size shouldBe 8
            alice.library has charm
            alice.graveyard has tezzeret
        }
    }

    // CR 115.1, 122.1, 608.2d: alice removes three of carol's four poison counters (three players: carol, not bob)
    @Test
    fun costOfTreacheryRemovesAnOpponentsCounters() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(treachery)
        bob.counters(CounterKind.Poison, 4)
        carol.counters(CounterKind.Poison, 4)
        alice.casts(treachery, target = "carol")
        resolveWith(number = 3)
        expect {
            carol.counters(CounterKind.Poison) shouldBe 1
            bob.counters(CounterKind.Poison) shouldBe 4
        }
    }

    // CR 122.1, 608.2d: five of a planeswalker's six loyalty counters
    @Test
    fun costOfTreacheryRemovesUpToFiveFromAPermanent() = scenario {
        alice.battlefield("Swamp")
        alice.hand(treachery)
        bob.battlefield(mystic, counters = listOf(loyalty to 6))
        alice.casts(treachery, target = mystic)
        resolveWith(number = 5)
        expect { mystic.counters(loyalty) shouldBe 1 }
    }

    // CR 506.1, 400.7: the creature card put into the graveyard before combat may be returned, the one that died in this combat's damage step
    // may not
    @Test
    fun storrevReturnsOnlyACardNotPutThereThisCombat() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.battlefield(storrev, bear, whelp)
        alice.hand(strike)
        bob.battlefield(elk)
        alice.casts(strike, target = whelp)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(storrev, bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(elk to bear)
        advanceTo(TurnStep.CombatDamage)
        // CR 603.3d: the one legal target, chosen as the trigger is put on the Stack, is the card put there before combat
        val chosen = (pending as? Decision.Targets)?.options ?: state.stack.mapNotNull { state.stackItems[it] }.flatMap { it.targets.values.flatten() }
        assertEquals(listOf<TargetRef>(TargetRef.Object(card(whelp))), chosen)
        resolveWith(whelp)
        expect {
            alice.hand has whelp
            alice.graveyard has bear
            bob.life shouldBe 15
        }
    }

    // CR 508.1, 701.21a, 608.2c: with a Gideon planeswalker, bob sacrifices both creatures that attacked this turn, not the one that didn't
    @Test
    fun gideonsVerdictTakesTwoAttackersWithAGideon() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.battlefield(sentinel, counters = listOf(loyalty to 3))
        alice.hand(verdict)
        bob.battlefield(bear, elk, whelp)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear, elk)
        bob.passes()
        alice.casts(verdict, target = "bob")
        resolveWith()
        expect {
            bob.graveyard has bear
            bob.graveyard has elk
            bob.battlefield has whelp
        }
    }

    // CR 509.1, 701.21a: without a Gideon, one creature: the one that blocked this turn, not the one that didn't
    @Test
    fun gideonsVerdictTakesABlocker() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.battlefield(elk)
        alice.hand(verdict)
        bob.battlefield(whelp, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(elk)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(whelp to elk)
        alice.casts(verdict, target = "bob")
        resolveWith()
        expect {
            bob.graveyard has whelp
            bob.battlefield has bear
        }
    }

    // CR 101.4, 701.21a: each player keeps the creature or planeswalker they chose and sacrifices the rest (not other permanents); CR 101.2,
    // 611.2a: no player casts a creature spell until the end of alice's next turn (turn 4), an instant still; bob may again on turn 5
    @Test
    fun loneDuelLeavesEachPlayerOneAndStopsCreatureSpells() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.battlefield(bear, elk)
        alice.hand(duel, goat)
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield("Mountain", "Mountain")
        bob.battlefield(whelp, relic)
        bob.battlefield(seer, counters = listOf(loyalty to 3))
        bob.hand(whelp, spark)
        bob.library("Mountain", "Mountain", "Mountain")
        carol.battlefield(ox, goat)
        carol.library("Plains", "Plains", "Plains")
        alice.casts(duel)
        resolveWith(keep = listOf(elk, seer, ox))
        expect {
            alice.battlefield has elk
            alice.graveyard has bear
            bob.battlefield has seer
            bob.graveyard has whelp
            bob.battlefield has relic
            carol.battlefield has ox
            carol.graveyard has goat
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertFailsWith<IllegalArgumentException> { bob.casts(whelp) }
        bob.casts(spark, target = "carol")
        resolveAll()
        expect { carol.life shouldBe 19 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        assertFailsWith<IllegalArgumentException> { alice.casts(goat) }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        bob.casts(whelp)
        resolveAll()
        expect { bob.battlefield has whelp }
    }

    // CR 508.3e, 603.2c (cr 43): bob attacks both of alice's planeswalkers and carol: a trigger for each planeswalker, each 2 damage to bob (the
    // attacking player, CR 506.2) and 2 life for alice
    @Test
    fun vowOfKayaPunishesAnAttackOnYourPlaneswalkers() = scenario(players = 3) {
        alice.battlefield(vow)
        alice.battlefield(seer, counters = listOf(loyalty to 3))
        alice.battlefield(mystic, counters = listOf(loyalty to 4))
        bob.battlefield(bear, elk, whelp)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Object(card(seer))),
            Attack(card(elk), TargetRef.Object(card(mystic))), Attack(card(whelp), TargetRef.Player(carol.id)))))
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
            carol.life shouldBe 20
        }
    }

    // CR 508.1: an attack on alice herself isn't an attack on a planeswalker she controls
    @Test
    fun vowOfKayaIgnoresAnAttackOnYou() = scenario {
        alice.battlefield(vow)
        alice.battlefield(seer, counters = listOf(loyalty to 3))
        bob.battlefield(bear)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear)
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 606.4 (the loyalty cost), 122.1, 603.2c: the −7 removes seven loyalty counters at once: one trigger, 7 damage to bob
    @Test
    fun chandraDealsTheLoyaltyHerCostRemoved() = scenario {
        alice.battlefield(chandra, counters = listOf(loyalty to 8))
        alice.library("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.activates(chandra, ability = 1)
        resolveWith("bob")
        expect {
            bob.life shouldBe 13
            chandra.counters(loyalty) shouldBe 1
            alice.exile.size shouldBe 7
        }
    }

    // CR 120.3c, 510.2, 603.2c: two attackers' combat damage removes five loyalty counters at once: one trigger, 5 damage
    @Test
    fun chandraAnswersCombatDamageOnceForAllOfIt() = scenario {
        alice.battlefield(chandra, counters = listOf(loyalty to 6))
        bob.battlefield(bear, elk)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Object(card(chandra))),
            Attack(card(elk), TargetRef.Object(card(chandra))))))
        advanceTo(TurnStep.CombatDamage)
        resolveWith("bob")
        expect {
            chandra.counters(loyalty) shouldBe 1
            bob.life shouldBe 15
        }
    }

    // CR 120.3c, 704.5i, 113.7a: 5 damage removes the four counters she has ("that much": four), she dies, and her trigger still deals the 4
    // damage, she its source as she last existed
    @Test
    fun chandraStillDealsTheDamageAfterDying() = scenario {
        alice.battlefield(chandra, counters = listOf(loyalty to 4))
        bob.battlefield(bear, elk)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Object(card(chandra))),
            Attack(card(elk), TargetRef.Object(card(chandra))))))
        advanceTo(TurnStep.CombatDamage)
        resolveWith("bob")
        expect {
            alice.graveyard has chandra
            bob.life shouldBe 16
        }
    }
}
