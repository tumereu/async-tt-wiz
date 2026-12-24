package arcanum.engine.combat

import arcanum.api.Affected
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The declarations of attackers and blockers [Engine.options] lists: the least one that obeys the requirements first, then ones that together hold
 * the attacks and blocks a player may declare (CR 508.1c–d, 509.1a–c), which a host offers one by one.
 */
class ListedDeclarationsTest {
    init {
        Cards.invent("Listed Bear", "{1}{G}", "Creature — Bear", "", "2/2")
        Cards.invent("Listed Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
        Cards.invent("Listed Sentry", "{1}{W}", "Creature — Human Soldier", "This creature attacks or blocks each combat if able.", "1/3")
        Cards.invent("Listed Boar", "{2}{G}", "Creature — Boar", "This creature must be blocked if able.", "3/3")
        Cards.invent("Listed Packmate", "{1}{R}", "Creature — Wolf", "This creature can't attack or block alone.", "3/2")
        Cards.invent("Listed Twin", "{1}{R}", "Creature — Wolf", "This creature can't attack or block alone.", "2/3")
        Cards.invent("Listed Gate", "{4}{W}", "Enchantment", "Creatures can't attack you.")
        Cards.invent("Listed Toll", "{1}{W}", "Enchantment", "Creatures can't block unless their controller pays {1} for each blocking creature they control.")
        Cards.invent("Listed Colossus", "{5}{R}", "Creature — Giant", "This creature can't be blocked except by three or more creatures.", "6/6")
    }

    private fun Scenario.toAttackers() = advanceTo(TurnStep.DeclareAttackers)

    private fun Scenario.toBlockers() {
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    /** What is listed for [player], each accepted. */
    private fun Scenario.listed(player: ScenarioPlayer): List<Input> = Engine.options(state, player.id).onEach { Engine.perform(state, it) }

    private fun Scenario.blocks(player: ScenarioPlayer): Set<Pair<ObjectId, ObjectId>> =
        listed(player).filterIsInstance<Input.DeclareBlockers>().flatMap { d -> d.blocks.map { it.blocker to it.attacker } }.toSet()

    private fun Scenario.attacks(player: ScenarioPlayer): Set<Attack> =
        listed(player).filterIsInstance<Input.DeclareAttackers>().flatMap { it.attacks }.toSet()

    // CR 509.1c: a creature that blocks each combat if able may block any of the attackers, not only the one the least declaration gives it
    @Test fun aCreatureThatMustBlockMayBlockAnyAttacker() = scenario {
        alice.battlefield("Listed Bear", "Listed Ogre")
        bob.battlefield("Listed Sentry")
        toAttackers()
        alice.attacks("Listed Bear", "Listed Ogre")
        toBlockers()
        val sentry = card("Listed Sentry")
        assertEquals(setOf(sentry to card("Listed Bear"), sentry to card("Listed Ogre")), blocks(bob))
    }

    // CR 509.1c: an attacker that must be blocked, blocked by either creature, leaves the other attacker to the other one; one block is enough
    // for it, so the first listed holds no more
    @Test fun anAttackerThatMustBeBlockedLeavesTheOtherBlocks() = scenario {
        alice.battlefield("Listed Boar", "Listed Bear")
        bob.battlefield("Listed Ogre", "Listed Sentry")
        toAttackers()
        alice.attacks("Listed Boar", "Listed Bear")
        toBlockers()
        val (boar, bear) = card("Listed Boar") to card("Listed Bear")
        val (ogre, sentry) = card("Listed Ogre") to card("Listed Sentry")
        assertEquals(setOf(ogre to boar, ogre to bear, sentry to boar, sentry to bear), blocks(bob))
    }

    // CR 509.1c: two creatures that could block the attacker that must be blocked: the least declaration has one of them do it
    @Test fun oneBlockIsEnoughForAnAttackerThatMustBeBlocked() = scenario {
        alice.battlefield("Listed Boar")
        bob.battlefield("Listed Ogre", "Listed Bear")
        toAttackers()
        alice.attacks("Listed Boar")
        toBlockers()
        assertEquals(1, listed(bob).filterIsInstance<Input.DeclareBlockers>().first().blocks.size)
    }

    // CR 508.1c: a creature that can't attack alone may attack beside another, even one that can't either; three players: each may be attacked
    @Test fun creaturesThatCantAttackAloneAttackTogether() = scenario(players = 3) {
        alice.battlefield("Listed Packmate", "Listed Twin")
        toAttackers()
        val players = listOf(TargetRef.Player(bob.id), TargetRef.Player(carol.id))
        assertEquals(listOf("Listed Packmate", "Listed Twin").flatMap { name -> players.map { Attack(card(name), it) } }.toSet(), attacks(alice))
        assertTrue(listed(alice).filterIsInstance<Input.DeclareAttackers>().first().attacks.isEmpty(), "nothing has to attack")
    }

    // CR 508.1c: with no other creature that can attack it stays at home
    @Test fun aCreatureThatCantAttackAloneStaysAtHomeWithoutCompany() = scenario {
        alice.battlefield("Listed Packmate")
        alice.battlefield("Listed Bear", tapped = true)
        toAttackers()
        assertEquals(emptySet(), attacks(alice))
    }

    // CR 509.1b: a creature that can't block alone may block beside another, any of the attackers
    @Test fun aCreatureThatCantBlockAloneBlocksBesideAnother() = scenario {
        alice.battlefield("Listed Bear", "Listed Ogre")
        bob.battlefield("Listed Packmate", "Listed Twin")
        toAttackers()
        alice.attacks("Listed Bear", "Listed Ogre")
        toBlockers()
        val attackers = listOf(card("Listed Bear"), card("Listed Ogre"))
        assertEquals(listOf("Listed Packmate", "Listed Twin").flatMap { name -> attackers.map { card(name) to it } }.toSet(), blocks(bob))
    }

    // CR 509.1b, 702.111b: an attacker that takes three blockers takes the two that can't block alone and one more
    @Test fun creaturesThatCantBlockAloneJoinTheOthersAnAttackerTakes() = scenario {
        alice.battlefield("Listed Colossus")
        bob.battlefield("Listed Packmate", "Listed Twin", "Listed Bear")
        toAttackers()
        alice.attacks("Listed Colossus")
        toBlockers()
        assertEquals(listOf("Listed Packmate", "Listed Twin", "Listed Bear").map { card(it) to card("Listed Colossus") }.toSet(), blocks(bob))
    }

    // CR 509.1b, 509.1d: where each blocker costs {1}, a creature that can't block alone blocks beside another when its controller can pay for both
    @Test fun aCreatureThatCantBlockAloneBlocksBesideOneThatCostsToo() = scenario {
        alice.battlefield("Listed Ogre", "Listed Toll")
        bob.battlefield("Listed Packmate", "Listed Bear", "Plains", "Plains")
        toAttackers()
        alice.attacks("Listed Ogre")
        toBlockers()
        assertEquals(listOf("Listed Packmate", "Listed Bear").map { card(it) to card("Listed Ogre") }.toSet(), blocks(bob))
    }

    // CR 509.1b, 509.1d: with {1} only the creature that can block alone does
    @Test fun aCreatureThatCantBlockAloneStaysOutOfWhatItsControllerCantPay() = scenario {
        alice.battlefield("Listed Ogre", "Listed Toll")
        bob.battlefield("Listed Packmate", "Listed Bear", "Plains")
        toAttackers()
        alice.attacks("Listed Ogre")
        toBlockers()
        assertEquals(setOf(card("Listed Bear") to card("Listed Ogre")), blocks(bob))
    }

    // CR 508.1d, three players: a creature that must attack Bob, whom nothing can attack, needn't attack Carol instead: declaring no attackers is
    // listed first
    @Test fun aRequirementNothingCanObeyRequiresNothing() = scenario(players = 3) {
        alice.battlefield("Listed Bear")
        bob.battlefield("Listed Ogre", "Listed Gate")
        effect(bob, Mechanic.MustAttack(Recipients(players = Players.You)), affects = Affected.Objects(Objects.Bound("it")),
            names = mapOf("it" to "Listed Bear"), duration = Duration.Indefinitely)
        toAttackers()
        val declarations = listed(alice).filterIsInstance<Input.DeclareAttackers>()
        assertEquals(emptyList(), declarations.first().attacks)
        assertEquals(setOf(Attack(card("Listed Bear"), TargetRef.Player(carol.id))), attacks(alice))
    }
}
