package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.api.isManaAbility
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 63 (from an independent review), played: resolutions counted once the source has left (CR 113.7a), permanents phasing in together
 * (CR 502.1, 603.10), "becomes attached" judged just after the event (CR 603.10c), what isn't a mana ability (CR 605.1a), the combined loyalty cost (CR 606.5),
 * a copy of each exiled card (CR 607.3), a control Aura whose own controller changes (CR 613.8a), an amount determined once (CR 608.2h), "create one of each"
 * beside other tokens (CR 614.1a) and a card exiled instead of entering as a copy (CR 614.6). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr63ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C63", "{1}{G}", "Creature — Bear", "", "2/2")
    private val whelp = Cards.invent("Cave Whelp C63", "{R}", "Creature — Dragon", "", "1/1")
    private val sting = Cards.invent("Sharp Retort C63", "{R}", "Instant", "Sharp Retort C63 deals 3 damage to any target.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.controllerOf(name: String): PlayerId? = view()[card(name)]!!.controller
    /** How many permanents of each name there are, tokens only. */
    private fun Scenario.tokens(): Map<String?, Int> = state.battlefield.filter { state.objOrThrow(it).token }.groupingBy { view()[it]!!.characteristics!!.name }.eachCount()

    // ---- 1. "The Nth time this ability has resolved this turn" counts once the source has left (CR 113.7a, 603.7h)

    private val seer = Cards.invent("Lantern Seer C63", "{1}{U}", "Creature — Human Wizard",
        "Whenever an enchantment you control enters, surveil 2 if this is the first time this ability has resolved this turn. If it's the second time, draw a card.", "1/2")
    private val lamp = Cards.invent("Quiet Lamp C63", "{W}", "Enchantment", "You have no maximum hand size.")

    @Test
    fun resolutionsCountOnceTheSourceHasLeft() = scenario(players = 3) {
        libraries()
        alice.battlefield(seer)
        alice.hand(lamp, lamp)
        bob.hand(sting)
        repeat(2) { alice.castsWithoutCosts(lamp); resolve() }
        assertEquals(2, state.stack.size)
        bob.castsWithoutCosts(sting, target = seer)
        resolve()
        assertEquals(Zone.Graveyard, state.objOrThrow(card(seer)).zone)
        resolve()
        assertTrue(pending != null, "The first resolution surveils")
        expect { alice.hand.size shouldBe 0 }
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // One it resolved before it left counts too
    @Test
    fun resolutionsBeforeTheSourceLeftCountToo() = scenario(players = 3) {
        libraries()
        alice.battlefield(seer)
        alice.hand(lamp, lamp)
        bob.hand(sting)
        alice.castsWithoutCosts(lamp)
        playOut()
        expect { alice.hand.size shouldBe 1 }
        alice.castsWithoutCosts(lamp)
        resolve()
        bob.castsWithoutCosts(sting, target = seer)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 2. Permanents that phase in together see each other do it (CR 502.1, 702.26a, 603.10)

    private val king = Cards.invent("Shroud King C63", "{2}{W}{B}", "Creature — Spirit",
        "Whenever Shroud King C63 or another Spirit you control phases in, create a tapped 1/1 white Spirit creature token with flying.", "3/3")
    private val drift = Cards.invent("Drift Spirit C63", "{1}{U}", "Creature — Spirit", "", "2/1")
    private val vanishing = Cards.invent("Shared Vanishing C63", "{1}{W}", "Instant", "All permanents you control phase out.")

    @Test
    fun permanentsPhasingInTogetherSeeEachOther() {
        for (order in listOf(listOf(drift, king), listOf(king, drift))) scenario(players = 3) {
            libraries()
            alice.battlefield(*order.toTypedArray())
            alice.hand(vanishing)
            turn(1)
            alice.castsWithoutCosts(vanishing)
            resolve()
            assertTrue(order.all { state.objOrThrow(card(it)).phasedOut })
            advanceTo(TurnStep.Upkeep, turn = 4)
            playOut()
            assertEquals(2, tokens().values.sum(), "$order")
        }
    }

    // ---- 3. "Becomes attached" is judged just after the event, also from another creature (CR 603.10, 603.10c)

    private val harness = Cards.invent("Titan Harness C63", "{2}", "Artifact — Equipment",
        "Equipped creature gets +2/+2.\nWhenever this Equipment becomes attached to a creature with power 4 or greater, draw a card.\nEquip {1}")

    @Test
    fun becomingAttachedIsJudgedJustAfter() {
        for (from in listOf(null, whelp)) scenario(players = 3) {
            libraries()
            alice.battlefield(bear, whelp, harness)
            if (from != null) attach(harness, from)
            alice.activatesWithoutCosts(harness, target = bear)
            playOut()
            assertEquals(4, view()[card(bear)]!!.power)
            expect { alice.hand.size shouldBe 1 }
            // the whelp with it is a 3/3
            alice.activatesWithoutCosts(harness, target = whelp)
            playOut()
            expect { alice.hand.size shouldBe 1 }
        }
    }

    // ---- 4. What moves a card to or from a library isn't a mana ability (CR 605.1a)

    private val lantern = Cards.invent("Burrowed Lantern C63", "{2}", "Artifact", "{T}, Put this artifact on the bottom of its owner's library: Add {C}{C}{C}.")
    private val censer = Cards.invent("Dread Censer C63", "{2}", "Artifact", "{2}, {T}, Sacrifice this artifact: Add {B}{B}{B}. Manifest dread.")
    private val primer = Cards.invent("Worn Primer C63", "{2}", "Artifact", "{T}, Sacrifice this artifact: Add {U}. Learn.")
    private val geode = Cards.invent("Dull Geode C63", "{2}", "Artifact", "{T}, Sacrifice this artifact: Add {C}{C}.")

    @Test
    fun anAbilityMovingALibraryCardUsesTheStack() = scenario(players = 3) {
        alice.battlefield(lantern, censer, primer, geode)
        fun manaAbility(name: String) = view()[card(name)]!!.characteristics!!.abilities.single().ability.isManaAbility()
        assertEquals(listOf(false, false, false, true), listOf(lantern, censer, primer, geode).map { manaAbility(it) })
        alice.activates(lantern)
        assertEquals(1, state.stack.size)
        assertTrue(alice.pool.isEmpty())
        allPass()
        assertEquals(3, alice.pool.size)
    }

    // ---- 5. The loyalty counters removed are those of the combined cost (CR 606.5)

    private val banner = Cards.invent("Pilgrim's Banner C63", "{2}", "Artifact", "Planeswalkers' loyalty abilities you activate cost an additional [+1] to activate.")
    private val tome = Cards.invent("Oathkeeper's Tome C63", "{2}{U}", "Enchantment",
        "Whenever you activate a loyalty ability, if you removed two or more loyalty counters to activate it, draw a card.")
    private val sage = Cards.invent("Tovan, Quiet Sage C63", "{2}{U}", "Planeswalker — Tovan", "[−2]: You gain 1 life.\n[−3]: You gain 2 life.", loyalty = "5")

    @Test
    fun theLoyaltyCostIsTheCombinedOne() {
        for ((ability, withBanner, draws) in listOf(Triple(0, false, 1), Triple(0, true, 0), Triple(1, true, 1))) scenario(players = 3) {
            libraries()
            alice.battlefield(tome)
            if (withBanner) alice.battlefield(banner)
            alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 5))
            alice.activates(sage, ability)
            playOut()
            assertEquals(5 - (2 + ability) + (if (withBanner) 1 else 0), state.objOrThrow(card(sage)).counters(CounterKind.Loyalty))
            expect { alice.hand.size shouldBe draws }
        }
    }

    // ---- 6. A copy of "the exiled card" is made of each exiled card (CR 607.3)

    private val threshold = Cards.invent("Twin Threshold C63", "{3}{W}", "Enchantment",
        "If a creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.")
    private val warlord = Cards.invent("Mirage Warlord C63", "{3}{R}", "Creature — Human Warrior",
        "When this creature enters, exile up to one other target creature you control until this creature leaves the battlefield.\n" +
            "Whenever this creature attacks, for each opponent, create a tapped token that's a copy of the exiled card attacking that opponent. " +
            "At the beginning of your next end step, sacrifice those tokens.", "3/3")

    @Test
    fun aTokenIsMadeOfEachExiledCard() = scenario(players = 3) {
        libraries()
        alice.battlefield(threshold, bear, whelp)
        alice.hand(warlord)
        turn(1)
        alice.castsWithoutCosts(warlord)
        val picks = ArrayDeque(listOf(bear, whelp))
        while (picks.isNotEmpty()) when (val d = pending) {
            is Decision.Targets -> answer(Answer.Targets(listOf(target(picks.removeFirst()))))
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            else -> allPass()
        }
        playOut()
        assertEquals(setOf(Zone.Exile), setOf(state.objOrThrow(card(bear)).zone, state.objOrThrow(card(whelp)).zone))
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(warlord, defender = bob.id.value)
        playOut()
        assertEquals(mapOf<String?, Int>(bear to 2, whelp to 2), tokens())
        // one of each at each opponent, beside the Warlord at Bob
        assertEquals(mapOf<PlayerId?, Int>(bob.id to 3, carol.id to 2), state.combat!!.attackers.groupingBy { (it.target as? TargetRef.Player)?.id }.eachCount())
        advanceTo(TurnStep.End, turn = 4)
        playOut()
        assertEquals(emptyMap(), tokens())
    }

    // ---- 7. "You control enchanted creature" follows the Aura's own controller (CR 613.8a, 109.5)

    private val chains = Cards.invent("Chains of Fealty C63", "{2}{U}{U}", "Enchantment — Aura", "Enchant creature\nYou control enchanted creature.")
    private val theft = Cards.invent("Quiet Theft C63", "{2}{U}", "Sorcery", "Gain control of target permanent.")
    private val loan = Cards.invent("Brief Loan C63", "{U}", "Sorcery", "Gain control of target permanent until end of turn.")

    @Test
    fun aControlAuraFollowsItsController() = scenario(players = 3) {
        bob.battlefield(bear)
        alice.battlefield(chains)
        attach(chains, bear)
        assertEquals(alice.id, controllerOf(bear))
        carol.hand(theft)
        bob.hand(theft)
        carol.castsWithoutCosts(theft, target = chains)
        resolve()
        assertEquals(carol.id, controllerOf(chains))
        assertEquals(carol.id, controllerOf(bear))
        // a second one takes both again
        bob.castsWithoutCosts(theft, target = chains)
        resolve()
        assertEquals(listOf<PlayerId?>(bob.id, bob.id), listOf(controllerOf(chains), controllerOf(bear)))
    }

    // The Bear's own thief later than the Aura keeps it; once the loan of the Aura ends, both go back
    @Test
    fun aLaterControlEffectStillWins() = scenario(players = 3) {
        libraries()
        bob.battlefield(bear)
        alice.battlefield(chains)
        attach(chains, bear)
        carol.hand(loan)
        bob.hand(theft)
        turn(3, active = carol)
        carol.castsWithoutCosts(loan, target = chains)
        resolve()
        assertEquals(carol.id, controllerOf(bear))
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(listOf<PlayerId?>(alice.id, alice.id), listOf(controllerOf(chains), controllerOf(bear)))
        bob.castsWithoutCosts(theft, target = bear)
        resolve()
        assertEquals(listOf<PlayerId?>(alice.id, bob.id), listOf(controllerOf(chains), controllerOf(bear)))
    }

    // ---- 8. The number is determined once for every player (CR 608.2h)

    private val archive = Cards.invent("Shared Archive C63", "{3}{U}{U}", "Sorcery", "Each player draws X cards, where X is the number of cards in your hand.")
    private val feast = Cards.invent("Shared Feast C63", "{3}{W}", "Sorcery", "Each player gains X life, where X is your life total.")

    @Test
    fun everyoneDrawsTheSameNumber() = scenario(players = 3) {
        libraries(20)
        alice.hand(archive, bear, bear, bear)
        alice.castsWithoutCosts(archive)
        resolve()
        assertEquals(listOf(6, 3, 3), players.map { p -> state.cardsIn(Zone.Hand, p.id).size })
    }

    @Test
    fun everyoneGainsTheSameAmount() = scenario(players = 3) {
        alice.hand(feast)
        alice.castsWithoutCosts(feast)
        resolve()
        assertEquals(listOf(40, 40, 40), players.map { state.player(it.id).life })
    }

    // ---- 9. "Create one of each" counts only the tokens it replaces (CR 614.1a, 614.5)

    private val workshop = Cards.invent("Pantry Workshop C63", "{3}", "Artifact", "If you would create a Clue, Food, or Treasure token, instead create one of each.")
    private val pond = Cards.invent("Pond Herald C63", "{2}{G}", "Creature — Frog",
        "If one or more tokens would be created under your control, those tokens plus a 1/1 green Frog creature token are created instead.", "2/2")
    private val trove = Cards.invent("Small Trove C63", "{R}", "Sorcery", "Create a Treasure token.")

    @Test
    fun oneOfEachDoesntCountOtherTokens() {
        for (first in listOf(pond, workshop)) scenario(players = 3) {
            alice.battlefield(workshop, pond)
            alice.hand(trove)
            alice.castsWithoutCosts(trove)
            resolve()
            val d = decision<Decision.ChooseReplacement>()
            answer(Answer.Replacement(d.options.first { it.source == card(first) }.index))
            assertEquals(mapOf<String?, Int>("Clue Token" to 1, "Food Token" to 1, "Treasure Token" to 1, "Frog Token" to 1), tokens(), first)
        }
    }

    // ---- 10. A card that goes elsewhere instead of entering is itself there (CR 614.6, 400.7)

    private val warden = Cards.invent("Threshold Warden C63", "{1}{W}", "Creature — Human", "If a nontoken creature would enter and it wasn't cast, exile it instead.", "2/2")
    private val borrowed = Cards.invent("Borrowed Face C63", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val tending = Cards.invent("Grave Tending C63", "{2}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield with a +1/+1 counter on it.")
    private val sigil = Cards.invent("Mimic Sigil C63", "{2}{U}", "Enchantment", "You may have this enchantment enter as a copy of an enchantment on the battlefield.")
    private val mantle = Cards.invent("Hearthbound Mantle C63", "{1}{G}", "Enchantment — Aura", "Enchant creature you control\nEnchanted creature gets +2/+2.")

    @Test
    fun aCardExiledInsteadOfEnteringIsNoCopy() = scenario(players = 3) {
        bob.battlefield(warden)
        alice.graveyard(borrowed)
        alice.hand(tending)
        alice.castsWithoutCosts(tending, target = borrowed)
        playOut(warden)
        val o = state.objOrThrow(card(borrowed))
        assertEquals(Zone.Exile, o.zone)
        assertTrue(o.counters.isEmpty())
        assertEquals(borrowed, view()[o.id]!!.characteristics!!.name)
        assertFalse(state.effects.values.any { it.locked?.contains(o.id) == true })
    }

    // CR 303.4g: with nothing it can enchant, the copy of an Aura goes to the graveyard, as the card it is
    @Test
    fun anAuraCopyWithNoHostIsItselfInTheGraveyard() = scenario(players = 3) {
        bob.battlefield(bear, mantle)
        attach(mantle, bear)
        alice.hand(sigil)
        alice.castsWithoutCosts(sigil)
        playOut(mantle)
        val o = state.objOrThrow(card(sigil))
        assertEquals(Zone.Graveyard, o.zone)
        assertEquals(sigil, view()[o.id]!!.characteristics!!.name)
        assertTrue(view()[o.id]!!.characteristics!!.subtypes.isEmpty())
    }
}
