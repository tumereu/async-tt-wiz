package arcanum.engine.sets.m12

import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Siblings of what Magic 2012's cards got wrong: who "that player" of a trigger is once control of the object it names has changed (CR 603.2, 608.2h), generic
 * mana that only some colors may pay in costs made larger, smaller or copied (107.4b, 118.7), and skipped combat phases beside additional ones (614.10a).
 */
class M12SweepScenariosTest {
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Marsh Path Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val mammoth = Cards.invent("Pale Steppe Mammoth", "{4}{W}", "Creature — Elephant", "", "4/5")
    private val lance = Cards.invent("Jolting Thrice Lance", "{2}{R}", "Instant", "Jolting Thrice Lance deals 3 damage to any target.")
    private val purloin = Cards.invent("Purloined Incantation", "{U}{U}", "Instant", "Gain control of target spell.")
    private val lure = Cards.invent("Beckoning Hand of Orl", "{2}{U}", "Instant", "Gain control of target creature.")
    private val veto = Cards.invent("Ember Veto of Orl", "{R}", "Instant", "Counter target spell.")
    private val severance = Cards.invent("Gloomhand Severance", "{1}{B}", "Instant", "Destroy target creature. You gain 2 life.")
    private val snag = Cards.invent("Sweep Snagroot of Orl", "{G}", "Instant", "Tap target creature.")
    private val rouse = Cards.invent("Sweep Rousing Horn", "{G}", "Instant", "Untap target creature.")
    private val newt = Cards.invent("Sweep Sudden Newt", "{G}", "Creature — Salamander", "Flash", "1/1")
    private val imp = Cards.invent("Sweep Cinderspit Imp", "{1}{R}", "Creature — Imp", "{T}: This creature deals 1 damage to any target.", "1/1")

    private fun Scenario.fullLibraries() = players.forEach { it.library(*Array(10) { "Plains" }) }
    private fun lands(count: Int, name: String) = Array(count) { name }
    private fun Scenario.lives() = players.map { it.life }

    /** Carol has what she needs to take a spell or a creature. */
    private fun Scenario.carolCanSteal() {
        fullLibraries()
        carol.battlefield(*lands(3, "Island"))
        carol.hand(purloin, lure)
    }

    /** With a trigger on the Stack, Carol gains control of [what] with [by] before it resolves; then everything resolves. */
    private fun Scenario.carolSteals(what: String, by: String = lure, may: Boolean = true) {
        assertTrue(state.stack.isNotEmpty())
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(by, target = what)
        playOut(may = may)
    }

    // ---- 1. The player a trigger names controlled the object as the event happened

    private val horn = Cards.invent("Sweep Bristlehorn Sentinel", "{3}{G}", "Creature — Beast",
        "Whenever this creature becomes the target of a spell or ability an opponent controls, this creature deals 3 damage to that player.", "4/4")
    private val warded = Cards.invent("Sweep Tidewarded Beast", "{3}{U}", "Creature — Beast", "Ward {2}", "4/4")

    // CR 603.2, 608.2h: Bob controlled the spell as it targeted; Carol, who controls it as the trigger resolves, isn't "that player"
    @Test
    fun theTargetingSpellsControllerIsTheOneAsItTargeted() = scenario(players = 3) {
        carolCanSteal()
        alice.battlefield(horn)
        bob.battlefield(*lands(3, "Mountain"))
        bob.hand(lance)
        turn(number = 2, active = bob)
        bob.casts(lance, target = horn)
        carolSteals(lance, by = purloin)
        assertEquals(listOf(20, 17, 20), lives())
    }

    // CR 702.21a: "unless that player pays": the opponent whose spell it was as it targeted, not whoever has gained control of it
    @Test
    fun wardAsksTheOpponentWhoTargeted() = scenario(players = 3) {
        carolCanSteal()
        alice.battlefield(warded)
        bob.battlefield(*lands(5, "Mountain"))
        bob.hand(lance)
        turn(number = 2, active = bob)
        bob.casts(lance, target = warded, paying = listOf("Mountain", "Mountain#1", "Mountain#2"))
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(purloin, target = lance)
        while (pending == null) allPass()
        assertEquals(bob.id, pending?.player)
    }

    private val grudge = Cards.invent("Sweep Grudge Ledger", "{2}", "Artifact", "Whenever a source an opponent controls deals damage to you, that player loses 1 life.")

    // CR 603.2, 608.2h: the source's controller as it dealt the damage
    @Test
    fun theDamageSourcesControllerIsTheOneAsItDealtDamage() = scenario(players = 3) {
        carolCanSteal()
        alice.battlefield(grudge)
        bob.battlefield(imp)
        turn(number = 2, active = bob)
        bob.activates(imp, target = "alice")
        allPass()
        carolSteals(imp)
        expect { imp.controller shouldBe carol.id }
        assertEquals(listOf(19, 19, 20), lives())
    }

    private val relic = Cards.invent("Sweep Spitebound Relic", "{3}", "Artifact", "When a spell or ability an opponent controls causes you to discard this card, that player loses 2 life.")
    private val doubt = Cards.invent("Sweep Wringing Doubt", "{1}{B}", "Sorcery", "Target player discards a card.")

    // CR 603.2: Carol took the spell before it made Alice discard, so she is that player
    @Test
    fun theDiscardingSpellsControllerIsTheOneAsItWasDiscarded() = scenario(players = 3) {
        carolCanSteal()
        alice.hand(relic)
        bob.battlefield(*lands(2, "Swamp"))
        bob.hand(doubt)
        turn(number = 2, active = bob)
        bob.casts(doubt, target = "alice")
        carolSteals(doubt, by = purloin)
        playOut(relic)
        assertEquals(listOf(20, 20, 18), lives())
    }

    private val archivist = Cards.invent("Sweep Toll Archivist", "{3}{W}", "Enchantment", "Whenever an opponent casts an instant or sorcery spell, they may pay {2}. If they don't, you draw a card.")
    private val gatehouse = Cards.invent("Sweep Toll Gatehouse", "{3}{W}", "Enchantment", "Whenever a creature an opponent controls enters, they may pay {1}. If they don't, you draw a card.")

    /** Who is asked to pay until the Stack is empty; all decline. */
    private fun Scenario.askedToPay(): List<PlayerId> = buildList {
        repeat(40) {
            val d = pending
            when {
                d is Decision.May -> { add(d.player); answer(Answer.YesNo(false)) }
                d is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                d != null || state.stack.isEmpty() -> return@buildList
                else -> allPass()
            }
        }
    }

    // CR 603.2: "they" is the opponent who cast the spell: Carol for her own, Bob for the one she took
    @Test
    fun theCasterMayPayThoughAnotherPlayerControlsTheSpell() = scenario(players = 3) {
        carolCanSteal()
        carol.battlefield(*lands(2, "Island"))
        alice.battlefield(archivist)
        bob.battlefield(*lands(5, "Mountain"))
        bob.hand(lance)
        turn(number = 2, active = bob)
        bob.casts(lance, target = "alice")
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(purloin, target = lance)
        assertEquals(listOf(carol.id, bob.id), askedToPay())
    }

    // CR 603.2, 603.6a: and the opponent a creature entered under
    @Test
    fun theOpponentACreatureEnteredUnderMayPay() = scenario(players = 3) {
        carolCanSteal()
        carol.battlefield("Island")
        alice.battlefield(gatehouse)
        bob.battlefield(*lands(3, "Forest"))
        bob.hand(boar)
        turn(number = 2, active = bob)
        bob.casts(boar)
        allPass()
        while (state.priority.holder != carol.id) passPriority()
        carol.casts(lure, target = boar)
        assertEquals(listOf(bob.id), askedToPay())
    }

    private val tapVigil = Cards.invent("Sweep Vigil of Tapping", "{2}", "Enchantment", "Whenever a creature an opponent controls becomes tapped, that player loses 1 life.")
    private val untapVigil = Cards.invent("Sweep Vigil of Untapping", "{2}", "Enchantment", "Whenever a creature an opponent controls becomes untapped, that player loses 1 life.")
    private val woundVigil = Cards.invent("Sweep Vigil of Wounds", "{2}", "Enchantment", "Whenever a creature an opponent controls is dealt damage, that player loses 1 life.")
    private val targetVigil = Cards.invent("Sweep Vigil of Notice", "{2}", "Enchantment", "Whenever a creature an opponent controls becomes the target of a spell you control, that player loses 1 life.")

    // CR 603.2: as it became tapped, became untapped, was dealt damage or was targeted
    @Test
    fun whatHappensToAnOpponentsCreatureNamesItsControllerThen() {
        listOf(tapVigil to snag, untapVigil to rouse, woundVigil to lance, targetVigil to snag).forEach { (vigil, spell) ->
            scenario(players = 3) {
                carolCanSteal()
                alice.battlefield(vigil, "Forest", "Mountain", "Mountain")
                alice.hand(spell)
                bob.battlefield(mammoth, tapped = spell == rouse)
                alice.casts(spell, target = mammoth)
                if (vigil != targetVigil) allPass()
                carolSteals(mammoth)
                assertEquals(19, bob.life, vigil)
                assertEquals(20, carol.life, vigil)
            }
        }
    }

    private val attackVigil = Cards.invent("Sweep Vigil of Attack", "{2}", "Enchantment", "Whenever a creature an opponent controls attacks, that player loses 1 life.")
    private val blockVigil = Cards.invent("Sweep Vigil of Blocking", "{2}", "Enchantment", "Whenever a creature an opponent controls blocks, that player loses 1 life.")
    private val blockedVigil = Cards.invent("Sweep Vigil of the Blocked", "{2}", "Enchantment", "Whenever a creature an opponent controls becomes blocked, that player loses 1 life.")

    // CR 603.2, 508.1, 509.1: the attacker's controller, not the defending player; the blocker's controller, not the attacking player
    @Test
    fun anOpponentsCreatureInCombatNamesItsControllerThen() {
        scenario(players = 3) {
            carolCanSteal()
            alice.battlefield(attackVigil)
            bob.battlefield(ox)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(ox, defender = "carol")
            carolSteals(ox)
            assertEquals(listOf(20, 19, 20), lives())
        }
        scenario(players = 3) {
            carolCanSteal()
            alice.battlefield(blockVigil, boar)
            bob.battlefield(ox)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(boar, defender = "bob")
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(ox to boar)
            carolSteals(ox)
            assertEquals(listOf(20, 19, 20), lives())
        }
        scenario(players = 3) {
            carolCanSteal()
            alice.battlefield(blockedVigil, boar)
            bob.battlefield(ox)
            turn(number = 2, active = bob)
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(ox, defender = "alice")
            advanceTo(TurnStep.DeclareBlockers)
            alice.blocks(boar to ox)
            carolSteals(ox)
            assertEquals(listOf(20, 19, 20), lives())
        }
    }

    private val deathVigil = Cards.invent("Sweep Vigil of Death", "{2}", "Enchantment", "Whenever a creature an opponent controls dies, that player loses 1 life.")
    private val leaveVigil = Cards.invent("Sweep Vigil of Leaving", "{2}", "Enchantment", "Whenever a creature an opponent controls leaves the battlefield, that player loses 1 life.")

    // CR 603.10a: who controlled it as it left, not its owner
    @Test
    fun aCreatureThatLeftNamesItsLastController() {
        listOf(deathVigil, leaveVigil).forEach { vigil ->
            scenario(players = 3) {
                carolCanSteal()
                alice.battlefield(vigil, *lands(2, "Swamp"))
                alice.hand(severance)
                bob.battlefield(boar)
                turn(number = 3, active = carol)
                carol.casts(lure, target = boar)
                playOut()
                carol.passes()
                alice.casts(severance, target = boar)
                playOut()
                assertEquals(20, bob.life, vigil)
                assertEquals(19, carol.life, vigil)
            }
        }
    }

    private val refusalVigil = Cards.invent("Sweep Vigil of Refusal", "{2}", "Enchantment", "Whenever a spell or ability an opponent controls counters a spell you control, that player loses 1 life.")

    // CR 603.2, 701.6a: the controller of what countered it, not the countered spell's controller
    @Test
    fun theCounteringSpellsControllerIsThatPlayer() = scenario(players = 3) {
        alice.battlefield(refusalVigil, *lands(2, "Forest"))
        alice.hand(boar)
        bob.battlefield("Mountain")
        bob.hand(veto)
        alice.casts(boar)
        alice.passes()
        bob.casts(veto, target = boar)
        playOut()
        assertEquals(listOf(20, 19, 20), lives())
    }

    private val omen = Cards.invent("Sweep Omen of Arrivals", "{2}", "Enchantment", "Whenever a creature an opponent controls enters, at the beginning of the next end step, that player loses 1 life.")
    private val tally = Cards.invent("Sweep Tally of Arrivals", "{2}", "Enchantment", "Whenever a creature an opponent controls enters, you may pay {1}. When you do, destroy target artifact that player controls.")
    private val lantern = Cards.invent("Tin Lantern of Orl", "{1}", "Artifact", "")

    // CR 603.7c: the delayed trigger still names the player the first trigger did, not the one whose end step it is
    @Test
    fun aDelayedTriggerKeepsThatPlayer() = scenario(players = 3) {
        carolCanSteal()
        alice.battlefield(omen)
        bob.battlefield("Forest")
        bob.hand(newt)
        alice.passes()
        bob.casts(newt)
        allPass()
        carolSteals(newt)
        assertEquals(listOf(20, 20, 20), lives())
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(listOf(20, 19, 20), lives())
    }

    // CR 603.12: and so does a reflexive one
    @Test
    fun aReflexiveTriggerKeepsThatPlayer() = scenario(players = 3) {
        carolCanSteal()
        alice.battlefield(tally, "Plains")
        bob.battlefield("Forest", lantern)
        carol.battlefield(grudge)
        bob.hand(newt)
        alice.passes()
        bob.casts(newt)
        allPass()
        carolSteals(newt)
        playOut(grudge, lantern)
        expect { bob.graveyard has lantern; carol.battlefield has grudge }
    }

    private val court = Cards.invent("Sweep Hollow Court", "{4}{U}{B}", "Sorcery", "Gain control of target creature an opponent controls. Destroy all other creatures that player controls.")

    // CR 608.2c, 608.2h: that player is the opponent who controlled the target, not you who control it by then
    @Test
    fun theTargetsFormerControllerIsThatPlayer() = scenario(players = 3) {
        alice.battlefield(imp)
        alice.hand(court)
        bob.battlefield(ox, boar)
        carol.battlefield(horn)
        alice.castsWithoutCosts(court, target = ox)
        playOut()
        expect {
            ox.controller shouldBe alice.id
            alice.battlefield has imp
            bob.graveyard has boar
            carol.battlefield has horn
        }
    }

    // ---- 2 and 4. X that only some colors of mana may pay

    private val drink = Cards.invent("Drink the Ember Soul", "{X}{1}{B}", "Sorcery", """
        Spend only black mana on X.
        Drink the Ember Soul deals X damage to any target and you gain X life.
    """)
    private val double = Cards.invent("Sweep Twofold Draught", "{X}{X}{B}", "Sorcery", """
        Spend only black mana on X.
        Sweep Twofold Draught deals X damage to any target and you gain X life.
    """)
    private val either = Cards.invent("Sweep Ember-Ash Draught", "{X}{1}{B}", "Sorcery", """
        Spend only black and/or red mana on X.
        Sweep Ember-Ash Draught deals X damage to any target and you gain X life.
    """)
    private val rats = Cards.invent("Barrow Vermin", "{2}{B}", "Creature — Rat",
        "{X}: This creature deals X damage to each creature and each player. Spend only black mana on X.", "1/1")
    private val tithe = Cards.invent("Onyx Tithe Idol", "{3}", "Artifact", "Black spells you cast cost {2} less to cast.")
    private val sigil = Cards.invent("Sweep Twin Onyx Sigil", "{3}", "Artifact", "Black spells you cast cost {B}{B} less to cast.")
    private val tax = Cards.invent("Sweep Warden of Tolls", "{2}{W}", "Creature — Human Soldier", "Spells your opponents cast cost {2} more to cast.", "2/2")
    private val damper = Cards.invent("Sweep Damping Totem", "{3}", "Artifact", "Activated abilities of creatures cost {2} more to activate.")
    private val prism = Cards.invent("Sweep Prism of Plenty", "{3}", "Artifact", "You may spend mana as though it were mana of any color.")
    private val echo = Cards.invent("Sweep Echoing Draught", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    /** Alice, with [others] out, can pay for [spell] with X = [x] from [sources] exactly when [payable], and then it does what it says. */
    private fun pays(spell: String, x: Int, sources: List<String>, payable: Boolean, others: List<String> = emptyList(), taxed: Boolean = false) = scenario(players = 3) {
        alice.battlefield(*others.toTypedArray(), *sources.toTypedArray())
        alice.hand(spell)
        if (taxed) carol.battlefield(tax)
        alice.casts(spell, target = "bob", x = x)
        val what = "$spell for $x from $sources with $others"
        if (!payable) assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), what)
        else {
            playOut()
            assertEquals(listOf(20 + x, 20 - x, 20), lives(), what)
        }
    }

    // CR 107.3a, 118.7a: {X}{X} is twice X of it, and a reduction takes off as much as it says, no more
    @Test
    fun aTwofoldRestrictedXIsReducedOnce() {
        pays(double, 2, listOf("Swamp", "Swamp", "Swamp"), payable = true, others = listOf(tithe))
        pays(double, 2, listOf("Swamp", "Swamp", "Mountain"), payable = false, others = listOf(tithe))
        pays(double, 2, listOf("Swamp", "Swamp"), payable = false, others = listOf(tithe))
        pays(double, 1, listOf("Swamp"), payable = true, others = listOf(tithe))
    }

    // CR 118.7c: of {B}{B} less, one takes off {B}, the other a generic mana, which X may be
    @Test
    fun aColoredReductionBeyondTheColoredManaReducesTheRestrictedX() {
        pays(drink, 2, listOf("Swamp", "Mountain"), payable = true, others = listOf(sigil))
        pays(drink, 2, listOf("Mountain", "Mountain"), payable = false, others = listOf(sigil))
        pays(drink, 2, listOf("Swamp"), payable = false, others = listOf(sigil))
    }

    // CR 601.2f: an increase is generic mana any mana pays, whatever X needs; with a reduction too, the increase first
    @Test
    fun anIncreaseBesideARestrictedXIsPaidWithAnyMana() {
        pays(drink, 1, listOf("Swamp", "Swamp", "Mountain", "Mountain", "Mountain"), payable = true, taxed = true)
        pays(drink, 1, listOf("Swamp", "Mountain", "Mountain", "Mountain", "Mountain"), payable = false, taxed = true)
        pays(drink, 1, listOf("Swamp", "Mountain", "Mountain"), payable = true, others = listOf(tithe), taxed = true)
        pays(drink, 1, listOf("Swamp", "Mountain"), payable = false, others = listOf(tithe), taxed = true)
    }

    // CR 107.4b: either of the two colors
    @Test
    fun twoColorsMayPayForTheRestrictedX() {
        pays(either, 2, listOf("Swamp", "Swamp", "Mountain", "Plains"), payable = true)
        pays(either, 2, listOf("Swamp", "Mountain", "Plains", "Plains"), payable = false)
    }

    // CR 609.4b: mana spent as though it were black pays for it
    @Test
    fun manaSpentAsAnyColorPaysForTheRestrictedX() {
        pays(drink, 2, lands(4, "Mountain").toList(), payable = true, others = listOf(prism))
        pays(drink, 2, lands(3, "Mountain").toList(), payable = false, others = listOf(prism))
    }

    // CR 602.2b, 601.2f: an ability's increase likewise
    @Test
    fun anAbilitysIncreaseIsPaidWithAnyManaToo() {
        scenario(players = 3) {
            alice.battlefield(rats, damper, "Swamp", "Mountain", "Mountain")
            alice.activates(rats, x = 1)
            playOut()
            assertEquals(listOf(19, 19, 19), lives())
        }
        scenario(players = 3) {
            alice.battlefield(rats, damper, "Mountain", "Mountain", "Mountain")
            alice.activates(rats, x = 1)
            assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
        }
    }

    // CR 707.10: a copy has the X chosen for the spell, and nothing is paid for it
    @Test
    fun aCopyHasTheRestrictedXWithoutPaying() = scenario(players = 3) {
        alice.battlefield(*lands(4, "Swamp"), "Island", "Island")
        alice.hand(drink, echo)
        alice.casts(drink, target = "bob", x = 2, paying = listOf("Swamp", "Swamp#1", "Swamp#2", "Swamp#3"))
        alice.casts(echo, target = drink)
        playOut(may = false)
        playOut("bob")
        assertEquals(listOf(24, 16, 20), lives())
    }

    // ---- 3. Skipped combat phases

    private val envoy = Cards.invent("Basaltgate Envoy", "{3}{W}", "Creature — Rhino Soldier",
        "When this creature enters, target opponent skips their next combat phase.", "1/4")
    private val flicker = Cards.invent("Flicker of Basaltgate", "{W}", "Instant",
        "Exile target creature you control, then return it to the battlefield under your control.")
    private val surge = Cards.invent("Surge of the Second Charge", "{2}{R}{R}", "Sorcery",
        "Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase.")
    private val becalm = Cards.invent("Sweep Becalming Decree", "{1}{W}", "Sorcery", "Each opponent skips their next combat phase.")
    private val taunt = Cards.invent("SncFix Taunting Heckle", "{R}", "Instant", "Target creature attacks during its controller's next combat phase if able.")

    private fun Scenario.skipsLeft() = state.effects.values.count { e -> Mechanic.SkipCombatPhase in e.mechanics }

    /** The step that follows the precombat main phase of turn [turn]. */
    private fun Scenario.afterMain(turn: Int): TurnStep {
        advanceTo(TurnStep.PrecombatMain, turn = turn)
        allPass()
        return state.turn.step
    }

    // CR 614.10a: made during the additional combat phase, it skips the turn's own, which is the next
    @Test
    fun aSkipMadeInAnAdditionalCombatPhaseTakesTheTurnsOwn() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(envoy, "Plains")
        alice.hand(flicker)
        bob.battlefield(ox, *lands(4, "Mountain"))
        bob.hand(surge)
        turn(number = 2, active = bob)
        bob.casts(surge)
        playOut()
        allPass()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        bob.passes()
        carol.passes()
        alice.casts(flicker, target = envoy)
        playOut("bob")
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(1, skipsLeft())
        allPass()
        assertEquals(TurnStep.PostcombatMain to 0, state.turn.step to skipsLeft())
        allPass()
        assertEquals(TurnStep.End, state.turn.step)
    }

    // CR 614.10a, 500.11: a skipped phase isn't "its next combat phase": the requirement waits for the one that happens
    @Test
    fun aRequirementForTheNextCombatPhaseWaitsForOneThatIsntSkipped() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(4, "Plains"), "Mountain")
        alice.hand(envoy, taunt)
        bob.battlefield(ox)
        alice.casts(taunt, target = ox)
        playOut()
        alice.casts(envoy)
        playOut("bob")
        assertEquals(TurnStep.PostcombatMain, afterMain(2))
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        assertFails { bob.attacks() }
    }

    // CR 614.10a: each opponent skips their own next one, the others' turns are as usual
    @Test
    fun eachOpponentSkipsTheirOwnNextCombatPhase() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(*lands(2, "Plains"))
        alice.hand(becalm)
        alice.casts(becalm)
        playOut()
        assertEquals(TurnStep.BeginningOfCombat, run { allPass(); state.turn.step })
        assertEquals(TurnStep.PostcombatMain, afterMain(2))
        assertEquals(TurnStep.PostcombatMain, afterMain(3))
        assertEquals(TurnStep.BeginningOfCombat, afterMain(4))
        assertEquals(TurnStep.BeginningOfCombat, afterMain(5))
        assertEquals(TurnStep.BeginningOfCombat, afterMain(6))
    }

    // CR 800.4a: a skip of a player who has left falls on nobody else; one made by a player who has left still stands
    @Test
    fun aSkipConcernsItsPlayerOnlyWhoeverLeaves() {
        scenario(players = 3) {
            fullLibraries()
            alice.battlefield(*lands(4, "Plains"))
            alice.hand(envoy)
            alice.casts(envoy)
            playOut("bob")
            perform(Input.Concede(bob.id))
            assertEquals(TurnStep.BeginningOfCombat, afterMain(2))
            assertEquals(carol.id, state.turn.active)
            assertEquals(TurnStep.BeginningOfCombat, afterMain(3))
        }
        scenario(players = 3) {
            fullLibraries()
            alice.battlefield(*lands(4, "Plains"))
            alice.hand(envoy)
            alice.casts(envoy)
            playOut("bob")
            perform(Input.Concede(alice.id))
            assertEquals(TurnStep.PostcombatMain, afterMain(2))
            assertEquals(bob.id, state.turn.active)
        }
    }
}
