package arcanum.engine.sets.reaudit

import arcanum.api.CardType
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.ObjectMark
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.phasedOutAs
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 67 (from an independent review), played: linked additional costs (CR 701.59c, 607.2i), a creature that can't be suspected
 * (CR 701.60d, 608.2d), an earthbent land that was a land for a while (CR 701.66a), every opponent blighting at once (CR 701.68a, 608.2e), numbers fixed
 * as an action starts (CR 701.71a, 608.2h), assimilated Auras and Sieges (CR 701.72b, 205.1b), damage by a phased-out source (CR 702.2e, 702.26b), a flash
 * cost that isn't needed (CR 702.8a, 601.3b, c) and protection from a chosen card type (CR 702.16a). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr67ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C67", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Marsh Ogre C67", "{3}{B}", "Creature — Ogre", "", "4/4")
    private val titan = Cards.invent("Fallen Titan C67", "{6}", "Creature — Giant", "", "6/6")
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.tapped(name: String): Int = state.battlefield.count { id -> state.objOrThrow(id).let { it.tapped && it.definition.faces.first().name == name } }
    private fun Scenario.typesOf(name: String) = view()[card(name)]!!.characteristics!!.types.toSet()

    // ---- 1. "If evidence was collected" asks about the cost its own text lists (CR 701.59c, 607.2i)

    private val tidecaller = Cards.invent("Tidecaller of Vows C67", "{3}{U}{U}", "Creature — Phyrexian Kraken", "As an additional cost to cast blue permanent spells, " +
        "you may pay 2 life. Those spells cost {U} less to cast if you paid life this way. This effect reduces only the amount of blue mana you pay.", "4/4")
    private val sprite = Cards.invent("Records Sprite C67", "{2}{U}", "Creature — Faerie", """
        As an additional cost to cast this spell, you may collect evidence 6. (Exile cards with total mana value 6 or greater from your graveyard.)
        When this creature enters, tap target creature an opponent controls. If evidence was collected, put a stun counter on it.
    """, "2/1")
    private val golem = Cards.invent("Records Golem C67", "{2}{U}", "Creature — Golem", "As an additional cost to cast this spell, you may collect evidence 6. " +
        "This spell costs {2} less to cast if evidence was collected.", "3/3")

    /** Alice casts [name] with the Tidecaller, paying the life as [life] and collecting evidence as [evidence]. */
    private fun Scenario.castsWithTidecaller(name: String, life: Boolean, evidence: Boolean) {
        libraries()
        alice.battlefield(tidecaller)
        lands(alice, "Island", 5)
        alice.graveyard(titan)
        alice.hand(name)
        bob.battlefield(ogre)
        alice.casts(name)
        while (pending is Decision.May) {
            val paysLife = decision<Decision.May>().cost!!.parts.any { it is CostPart.PayLife }
            answer(Answer.YesNo(if (paysLife) life else evidence))
        }
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        playOut(ogre, titan)
    }

    @Test
    fun lifePaidForAnotherAbilitysCostIsNoEvidence() = scenario(players = 3) {
        castsWithTidecaller(sprite, life = true, evidence = false)
        assertEquals(18, state.player(alice.id).life)
        assertTrue(state.objOrThrow(card(ogre)).tapped)
        assertEquals(0, state.objOrThrow(card(ogre)).counters(CounterKind.Stun))
    }

    @Test
    fun evidenceCollectedCountsWithoutTheLife() = scenario(players = 3) {
        castsWithTidecaller(sprite, life = false, evidence = true)
        assertEquals(20, state.player(alice.id).life)
        assertEquals(1, state.objOrThrow(card(ogre)).counters(CounterKind.Stun))
    }

    // CR 601.2f: the reduction too, as the spell is being cast: {2}{U} less {U} for the life
    @Test
    fun lifePaidDoesNotReduceForEvidence() = scenario(players = 3) {
        castsWithTidecaller(golem, life = true, evidence = false)
        expect { alice.battlefield has golem }
        assertEquals(2, tapped("Island"))
    }

    // ---- 2. What can't become suspected can't be chosen to be suspected (CR 701.60d, 608.2d)

    private val patsyText = """
        Haste
        When this creature enters, suspect it. (It has menace and can't block.)
        Whenever one or more other creatures you control enter, if this creature is suspected, you may suspect one of the other creatures. If you do, this creature is no longer suspected.
    """
    private val patsy = Cards.invent("Nervous Patsy C67", "{R}", "Creature — Goat", patsyText, "1/1")
    private val stooge = Cards.invent("Nervous Stooge C67", "{R}", "Creature — Goat", patsyText, "1/1")

    private fun Scenario.suspected(name: String): Boolean = ObjectMark.Suspected in state.objOrThrow(card(name)).marks

    @Test
    fun aSuspectedCreatureIsNotSuspectedAgain() = scenario(players = 3) {
        libraries()
        alice.hand(patsy, stooge)
        alice.castsWithoutCosts(patsy)
        playOut()
        assertTrue(suspected(patsy))
        alice.castsWithoutCosts(stooge)
        resolve()
        // the Stooge's own trigger last onto the Stack, so it resolves first
        val order = decision<Decision.OrderTriggers>().triggers.sortedBy { if (it.source == card(stooge)) 1 else 0 }
        answer(Answer.Order(order.map { it.index }))
        playOut(stooge)
        assertTrue(suspected(stooge))
        assertTrue(suspected(patsy))
    }

    @Test
    fun oneThatIsNotSuspectedYetIsSuspected() = scenario(players = 3) {
        libraries()
        alice.hand(patsy, bear)
        alice.castsWithoutCosts(patsy)
        playOut()
        alice.castsWithoutCosts(bear)
        playOut(bear)
        assertEquals(listOf(true, false), listOf(bear, patsy).map { suspected(it) })
    }

    // ---- 3. An earthbent permanent stays a land (CR 701.66a)

    private val tidewretch = Cards.invent("Tidewretch C67", "{2}{U}", "Legendary Creature — Elemental", "At the beginning of your end step, untap Tidewretch. " +
        "Until your next turn, he becomes a land and gains \"{T}: Add {U}.\" (He's not a creature during that time.)", "3/3")
    private val surge = Cards.invent("Stonecall Surge C67", "{1}{G}", "Instant", "Earthbend 2. (Target land you control becomes a 0/0 creature with haste " +
        "that's still a land. Put two +1/+1 counters on it. When it dies or is exiled, return it to the battlefield tapped.)")

    @Test
    fun anEarthbentLandStaysALand() = scenario(players = 3) {
        libraries()
        turn(number = 1, active = alice, step = TurnStep.PostcombatMain)
        alice.battlefield(tidewretch)
        alice.hand(surge)
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(setOf(CardType.Land), typesOf(tidewretch))
        advanceTo(TurnStep.Upkeep, turn = 2)
        alice.castsWithoutCosts(surge, target = tidewretch)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(setOf(CardType.Land, CardType.Creature), typesOf(tidewretch))
        expect { tidewretch.power shouldBe 2 }
    }

    // CR 608.2h: how much to earthbend is fixed before the land is a creature
    private val muster = Cards.invent("Quarry Muster C67", "{1}{G}", "Sorcery", "Earthbend X, where X is the number of creatures you control.")

    @Test
    fun theEarthbentLandIsNotCountedForItsOwnCounters() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear, "Forest")
        alice.hand(muster)
        alice.castsWithoutCosts(muster, target = "Forest")
        playOut()
        expect { "Forest".power shouldBe 1 }
    }

    // ---- 4. Every opponent blights at once (CR 701.68a, 101.4, 608.2e)

    private val procession = Cards.invent("Rot Procession C67", "{2}{B}", "Sorcery", "Each opponent blights 1. (They each put a -1/-1 counter on a creature they control.)")
    private val warden = Cards.invent("Warden of Clean Boughs C67", "{2}{G}", "Creature — Dryad",
        "As long as this creature's power is 3 or greater, other creatures can't have -1/-1 counters put on them.", "3/3")

    @Test
    fun oneOpponentsCountersDoNotChangeWhatTheNextCanGet() = scenario(players = 3) {
        libraries()
        bob.battlefield(warden)
        carol.battlefield(bear)
        alice.hand(procession)
        alice.castsWithoutCosts(procession)
        playOut(warden, bear)
        assertEquals(listOf(1, 0), listOf(warden, bear).map { state.objOrThrow(card(it)).counters(m1m1) })
    }

    // CR 608.2f: counters put on several creatures by one instruction as well
    private val drizzle = Cards.invent("Withering Drizzle C67", "{2}{B}", "Sorcery", "Put a -1/-1 counter on each creature.")

    @Test
    fun countersOnEachCreatureArePutAtOnce() = scenario(players = 3) {
        libraries()
        bob.battlefield(warden)
        carol.battlefield(bear)
        alice.hand(drizzle)
        alice.castsWithoutCosts(drizzle)
        playOut()
        assertEquals(listOf(1, 0), listOf(warden, bear).map { state.objOrThrow(card(it)).counters(m1m1) })
    }

    // ---- 5. How much to empower Jace is fixed before the token is created (CR 701.71a, 608.2h)

    private val census = Cards.invent("Planar Census C67", "{2}{U}", "Sorcery", "Empower Jace X, where X is the number of planeswalkers you control.")
    private val sage = Cards.invent("Orrin of the Reeds C67", "{2}{G}", "Legendary Planeswalker — Orrin", "[+1]: You gain 1 life.", loyalty = "3")

    private fun Scenario.jaces() = state.battlefield.filter { state.objOrThrow(it).isToken }

    @Test
    fun theNewJaceIsNotCounted() = scenario(players = 3) {
        libraries()
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(census)
        alice.castsWithoutCosts(census)
        playOut()
        assertEquals(listOf(1), jaces().map { state.objOrThrow(it).counters(CounterKind.Loyalty) })
    }

    // CR 704.5i: with no planeswalker, no counters: the token is put into the graveyard
    @Test
    fun aJaceEmpoweredByNothingDies() = scenario(players = 3) {
        libraries()
        alice.hand(census)
        alice.castsWithoutCosts(census)
        playOut()
        assertEquals(emptyList(), jaces())
    }

    // ---- 6. An assimilated card keeps its other subtypes as it enters (CR 701.72b, 205.1b)

    private val alcove = Cards.invent("Drone Alcove C67", "{3}{B}", "Sorcery", "Assimilate target enchantment card from a graveyard.")
    private val sigil = Cards.invent("Sigil of Vigor C67", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")

    // CR 303.4d, g: an Aura that would be a creature can enchant nothing, so it stays where it is
    @Test
    fun anAssimilatedAuraStaysInTheGraveyard() = scenario(players = 3) {
        libraries()
        bob.battlefield(bear)
        bob.graveyard(sigil)
        alice.hand(alcove)
        val before = card(sigil)
        alice.castsWithoutCosts(alcove, target = sigil)
        playOut()
        assertEquals(before, card(sigil))
        expect { bob.graveyard has sigil }
    }

    private val beacon = Cards.invent("Drone Beacon C67", "{4}{B}", "Sorcery", "Assimilate target permanent card from a graveyard.")
    private val gate = Cards.inventFaces("Transform",
        OracleCard("Siege of the Drowned Gate C67", "{2}{W}", "Battle — Siege", "", defense = "4"),
        OracleCard("Drowned Gatewarden C67", null, "Creature — Spirit", "", power = "3", toughness = "3", colorIndicator = "W"))

    // CR 310.12a: a Siege's protector is one of its controller's opponents, chosen as it enters
    @Test
    fun anAssimilatedSiegeGetsAnOpponentAsItsProtector() = scenario(players = 3) {
        libraries()
        bob.graveyard(gate)
        alice.hand(beacon)
        alice.castsWithoutCosts(beacon, target = gate)
        resolve()
        assertEquals(setOf(bob.id, carol.id), decision<Decision.ChoosePlayer>().options.toSet())
        assertEquals(emptyList(), state.battlefield.toList())
        answer(Answer.Player(carol.id))
        expect { alice.battlefield has gate }
    }

    // ---- 7. A source that has phased out deals damage as it last existed (CR 702.2e, 702.26b, 113.7a)

    private val slinger = Cards.invent("Ember Slinger C67", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to target creature.", "1/1")
    private val fang = Cards.invent("Viper Fang C67", "{1}", "Artifact — Equipment", "Equipped creature has deathtouch.\nEquip {1}")
    private val rune = Cards.invent("Wellspring Rune C67", "{1}{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +2/+0 and has lifelink.")
    private val hurler = Cards.invent("Slag Hurler C67", "{2}{R}", "Creature — Goblin",
        "{T}: This creature deals damage equal to its power to target creature.", "1/3")
    private val fade = Cards.invent("Fade Step C67", "{U}", "Instant", "Target creature phases out.")

    @Test
    fun aPhasedOutSourceKeepsTheDeathtouchItHad() = scenario(players = 3) {
        libraries()
        alice.battlefield(slinger, fang)
        attach(fang, slinger)
        bob.battlefield(ogre)
        bob.hand(fade)
        alice.activates(slinger, target = ogre)
        bob.castsWithoutCosts(fade, target = slinger)
        playOut()
        expect { bob.graveyard has ogre }
        assertNotNull(state.objOrThrow(card(slinger)).phasedOutAs)
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertNull(state.objOrThrow(card(slinger)).phasedOutAs)
        assertTrue(state.objOrThrow(card(slinger)).statuses.none { it is arcanum.engine.state.ObjectStatus.PhasedOutAs })
        assertTrue(state.objOrThrow(card(fang)).statuses.none { it is arcanum.engine.state.ObjectStatus.PhasedOutAs })
    }

    // CR 608.2h, 702.15b: its power and lifelink too
    @Test
    fun aPhasedOutSourceKeepsItsPowerAndLifelink() = scenario(players = 3) {
        libraries()
        alice.battlefield(hurler, rune)
        attach(rune, hurler)
        bob.battlefield(ogre)
        bob.hand(fade)
        alice.activates(hurler, target = ogre)
        bob.castsWithoutCosts(fade, target = hurler)
        playOut()
        assertEquals(3, state.objOrThrow(card(ogre)).damage)
        assertEquals(23, state.player(alice.id).life)
    }

    // ---- 8. "As though it had flash if you pay {2} more" when something else allows it (CR 702.8a, 601.2b, 601.3b, c)

    private val hourglass = Cards.invent("Hourglass of Hours C67", "{3}", "Artifact", "You may cast spells as though they had flash.")
    private val herald = Cards.invent("Herald of the Tides C67", "{U}{U}", "Creature — Merfolk Wizard",
        "You may cast this spell as though it had flash if you pay {2} more to cast it.", "2/2")

    @Test
    fun theFlashCostMayBeDeclinedWhenAnEffectGivesFlash() = scenario(players = 3) {
        libraries()
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        alice.battlefield(hourglass)
        lands(alice, "Island", 2)
        alice.hand(herald)
        alice.casts(herald, kicked = 0)
        playOut()
        expect { alice.battlefield has herald }
        assertEquals(2, tapped("Island"))
    }

    @Test
    fun theFlashCostIsNeededWhenNothingElseGivesFlash() = scenario(players = 3) {
        libraries()
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        lands(alice, "Island", 4)
        alice.hand(herald)
        assertFailsWith<IllegalArgumentException> { alice.casts(herald, kicked = 0) }
    }

    // CR 601.2e, 601.3b: declined for an effect that asks what the spell is, which the X announced must then fit
    private val guide = Cards.invent("Quickbrush Guide C67", "{2}{G}", "Creature — Elf Scout", "You may cast creature spells with mana value 3 or less as though they had flash.", "2/2")
    private val swell = Cards.invent("Swell of the Tides C67", "{X}{U}", "Creature — Elemental",
        "You may cast this spell as though it had flash if you pay {2} more to cast it.\nThis creature enters with X +1/+1 counters on it.", "1/1")

    private fun Scenario.swellInBobsEndStep(x: Int) {
        libraries()
        turn(number = 2, active = bob, step = TurnStep.End, priority = alice)
        alice.battlefield(guide)
        lands(alice, "Island", 8)
        alice.hand(swell)
        alice.casts(swell, x = x, kicked = 0)
        playOut()
    }

    @Test
    fun declinedWithAnXTheEffectAllows() = scenario(players = 3) {
        swellInBobsEndStep(2)
        expect { alice.battlefield has swell }
        assertEquals(3, tapped("Island"))
    }

    @Test
    fun notDeclinedWithAnXTheEffectDoesNotAllow() = scenario(players = 3) {
        assertFailsWith<IllegalArgumentException> { swellInBobsEndStep(4) }
    }

    // ---- 9. An effect on the card lets it be cast as though it had flash whatever its own condition (CR 702.8a, 601.3)

    private val princess = Cards.invent("Vexa, Ashen Princess C67", "{2}{U}{B}{B}", "Legendary Creature — Human Noble", """
        When Vexa enters, target opponent exiles a nontoken creature they control, then they exile a nonland card from their graveyard.
        During your turn, you may cast cards exiled with Vexa and you may cast them as though they had flash. Mana of any type can be spent to cast those spells.
    """, "4/4")
    private val rebuke = Cards.invent("Tidal Rebuke C67", "{2}{U}", "Sorcery",
        "You may cast this spell as though it had flash if you control a Wizard.\nReturn target creature to its owner's hand.")

    @Test
    fun aFailedConditionOfItsOwnDoesNotStopAnEffect() = scenario(players = 3) {
        libraries()
        lands(alice, "Island", 3)
        alice.hand(princess)
        bob.battlefield(bear)
        bob.graveyard(rebuke)
        carol.battlefield(ogre)
        alice.castsWithoutCosts(princess)
        playOut("bob", bear, rebuke)
        expect { bob.exile has rebuke }
        advanceTo(TurnStep.BeginningOfCombat)
        alice.casts(rebuke, target = ogre)
        playOut()
        expect { carol.hand has ogre }
    }

    // ---- 10. Protection from the card type chosen as the ability resolves (CR 702.16a, b, e, f)

    private val bridge = Cards.invent("Bridge Warden C67", "{W}{U}", "Legendary Creature — Soldier",
        "{T}: Another target creature you control gains protection from the card type of your choice until end of turn.", "1/4")
    private val jab = Cards.invent("Spark Jab C67", "{R}", "Instant", "Spark Jab C67 deals 2 damage to target creature.")

    private fun Scenario.protect(type: CardType) {
        libraries()
        alice.battlefield(bridge, bear)
        bob.battlefield(ogre, "Mountain")
        bob.hand(jab)
        alice.activates(bridge, target = bear)
        while (pending == null) allPass()
        answer(Answer.CardTypeChoice(type))
        playOut()
    }

    @Test
    fun protectionFromInstantsStopsAnInstant() = scenario(players = 3) {
        protect(CardType.Instant)
        alice.passes()
        assertFailsWith<IllegalArgumentException> { bob.casts(jab, target = bear) }
    }

    @Test
    fun protectionFromCreaturesStopsABlock() = scenario(players = 3) {
        protect(CardType.Creature)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to bear) }
    }

    @Test
    fun protectionFromCreaturesDoesNotStopAnInstant() = scenario(players = 3) {
        protect(CardType.Creature)
        alice.passes()
        bob.casts(jab, target = bear)
        playOut()
        assertEquals(Zone.Graveyard, state.objOrThrow(card(bear)).zone)
    }
}
