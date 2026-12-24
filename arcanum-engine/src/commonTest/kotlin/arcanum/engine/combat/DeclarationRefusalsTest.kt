package arcanum.engine.combat

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.goadedBy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * What a refused declaration of attackers or blockers says (CR 508.1a–d, 509.1a–c): the rule broken in plain words; for a requirement, naming a
 * creature that can still obey it, with whom or what it must attack or block only when it already attacks or blocks something else.
 */
class DeclarationRefusalsTest {
    private val pw = "Ignia, Acolyte of Embers"

    init {
        Cards.invent("Reckless Hound", "{1}{R}", "Creature — Dog", "This creature attacks each combat if able.", "2/1")
        Cards.invent("Eager Sentry", "{1}{W}", "Creature — Human Soldier", "This creature attacks or blocks each combat if able.", "1/3")
        Cards.invent("Stout Bear", "{1}{G}", "Creature — Bear", "", "2/2")
        Cards.invent("Taunting Elk", "{2}{G}", "Creature — Elk", "All creatures able to block this creature do so.", "1/4")
        Cards.invent("Baited Boar", "{2}{G}", "Creature — Boar", "This creature must be blocked if able.", "3/3")
        Cards.invent("Narrow Gate", "{2}{W}", "Enchantment", "No more than two creatures can attack you each combat.")
        Cards.invent("Quiet Gate", "{2}{W}", "Enchantment", "No more than one creature can attack you each combat.")
        Cards.invent("Closed Gate", "{4}{W}", "Enchantment", "Creatures can't attack you.")
        Cards.invent("Moss Rampart", "{1}{G}", "Creature — Wall", "Defender", "0/4")
        Cards.invent("Dawn Heron", "{2}{U}", "Creature — Bird", "Flying", "2/2")
        Cards.invent("Web Weaver", "{2}{G}", "Creature — Spider", "Reach", "1/4")
        Cards.invent("Sly Dunewalker", "{2}{B}", "Creature — Rogue", "This creature can't be blocked by creatures with power 2 or less.", "2/2")
    }

    private fun Scenario.toAttackers() = advanceTo(TurnStep.DeclareAttackers)

    private fun Scenario.toBlockers() {
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    private fun Scenario.refused(what: Input): String? = assertFailsWith<IllegalArgumentException> { perform(what) }.message

    private fun Scenario.attack(vararg attacks: Pair<String, TargetRef>) =
        Input.DeclareAttackers(alice.id, attacks.map { (name, target) -> Attack(card(name), target) })

    private fun Scenario.goad(name: String, by: PlayerId) {
        val o = state.objOrThrow(card(name))
        change(Change.ObjectUpdated(o, o.copy(statuses = o.statuses + ObjectStatus.Goaded(o.goadedBy + by))))
    }

    // CR 508.1a, 302.6, 702.3b, 508.1c: why a creature can't attack at all: tapped, new this turn, defender; else that it can't attack that
    // player now (three players: Bob, whom nothing can attack, may be named beside Carol, whom it may attack)
    @Test fun aCreatureThatCantAttack() = scenario(players = 3) {
        alice.battlefield("Reckless Hound", tapped = true)
        alice.battlefield("Eager Sentry", sick = true)
        alice.battlefield("Moss Rampart", "Stout Bear")
        bob.battlefield("Closed Gate")
        toAttackers()
        fun why(name: String, target: TargetRef = TargetRef.Player(carol.id)) = refused(attack(name to target))
        assertEquals("Illegal attack: ${card("Reckless Hound")} is tapped", why("Reckless Hound"))
        assertEquals("Illegal attack: ${card("Eager Sentry")} came under your control this turn", why("Eager Sentry"))
        assertEquals("Illegal attack: ${card("Moss Rampart")} has defender", why("Moss Rampart"))
        assertEquals("Illegal attack: ${card("Stout Bear")} can't attack ${TargetRef.Player(bob.id)} now", why("Stout Bear", TargetRef.Player(bob.id)))
        perform(attack("Stout Bear" to TargetRef.Player(carol.id)))
        assertEquals(1, state.combat!!.attackers.size)
    }

    // CR 509.1a, 509.1b, 702.9b, 702.17b: why a creature can't block: tapped, the attacker has flying (reach blocks it); else that it can't block
    // that attacker
    @Test fun aCreatureThatCantBlock() = scenario {
        alice.battlefield("Dawn Heron", "Sly Dunewalker", "Baited Boar")
        bob.battlefield("Stout Bear", "Web Weaver")
        bob.battlefield("Eager Sentry", tapped = true)
        toAttackers()
        alice.attacks("Dawn Heron", "Sly Dunewalker", "Baited Boar")
        toBlockers()
        fun why(blocker: String, attacker: String) = refused(Input.DeclareBlockers(bob.id, listOf(Block(card(blocker), card(attacker)))))
        assertEquals("Illegal block: ${card("Eager Sentry")} is tapped", why("Eager Sentry", "Baited Boar"))
        assertEquals("Illegal block: ${card("Dawn Heron")} has flying", why("Stout Bear", "Dawn Heron"))
        assertEquals("Illegal block: ${card("Stout Bear")} can't block ${card("Sly Dunewalker")}", why("Stout Bear", "Sly Dunewalker"))
        bob.blocks("Web Weaver" to "Dawn Heron", "Stout Bear" to "Baited Boar")
        assertEquals(2, state.combat!!.blockers.size)
    }

    // CR 508.1d: a creature that attacks each combat if able stays at home
    @Test fun aCreatureThatMustAttack() = scenario {
        alice.battlefield("Reckless Hound", "Stout Bear")
        toAttackers()
        assertEquals("Illegal attack: ${card("Reckless Hound")} must attack if able", refused(attack()))
        assertEquals("Illegal attack: ${card("Reckless Hound")} must attack if able", refused(attack("Stout Bear" to TargetRef.Player(bob.id))))
    }

    // CR 508.1d, 701.15b, three players: two creatures goaded by Bob: the one attacking nobody must attack, the one attacking Bob must attack
    // Carol; the creature named is one the best declaration still makes obey
    @Test fun aGoadedCreatureMustAttackAnotherPlayer() = scenario(players = 3) {
        alice.battlefield("Stout Bear", "Reckless Hound")
        goad("Stout Bear", bob.id)
        toAttackers()
        assertEquals("Illegal attack: ${card("Reckless Hound")} must attack if able", refused(attack("Stout Bear" to TargetRef.Player(carol.id))))
        assertEquals("Illegal attack: ${card("Stout Bear")} must attack ${TargetRef.Player(carol.id)} if able",
            refused(attack("Stout Bear" to TargetRef.Player(bob.id), "Reckless Hound" to TargetRef.Player(bob.id))))
        perform(attack("Stout Bear" to TargetRef.Player(carol.id), "Reckless Hound" to TargetRef.Player(bob.id)))
        assertEquals(2, state.combat!!.attackers.size)
    }

    // CR 508.1d, 701.15b, two players: the only other player goaded it, so attacking a planeswalker of theirs breaks nothing that can be obeyed;
    // it is told only to attack
    @Test fun aRequirementNobodyCanObeyIsntNamed() = scenario {
        alice.battlefield("Stout Bear")
        bob.battlefield(pw, counters = listOf(CounterKind.Loyalty to 4))
        goad("Stout Bear", bob.id)
        toAttackers()
        assertEquals("Illegal attack: ${card("Stout Bear")} must attack if able", refused(attack()))
        perform(attack("Stout Bear" to TargetRef.Object(card(pw))))
        assertEquals(1, state.combat!!.attackers.size)
    }

    // CR 508.1c: no more than two, or one, may attack Bob; three players: the third may attack Carol
    @Test fun onlySoManyCreaturesCanAttack() = scenario(players = 3) {
        alice.battlefield("Stout Bear", "Reckless Hound", "Baited Boar")
        bob.battlefield("Narrow Gate")
        carol.battlefield("Quiet Gate")
        toAttackers()
        assertEquals("Illegal attack: Only 2 creatures can attack ${TargetRef.Player(bob.id)}", refused(attack("Stout Bear" to TargetRef.Player(bob.id),
            "Reckless Hound" to TargetRef.Player(bob.id), "Baited Boar" to TargetRef.Player(bob.id))))
        assertEquals("Illegal attack: Only one creature can attack ${TargetRef.Player(carol.id)}", refused(attack("Stout Bear" to TargetRef.Player(bob.id),
            "Reckless Hound" to TargetRef.Player(carol.id), "Baited Boar" to TargetRef.Player(carol.id))))
        perform(attack("Stout Bear" to TargetRef.Player(bob.id), "Reckless Hound" to TargetRef.Player(bob.id), "Baited Boar" to TargetRef.Player(carol.id)))
        assertEquals(3, state.combat!!.attackers.size)
    }

    // CR 509.1c: a creature that blocks each combat if able blocks nothing
    @Test fun aCreatureThatMustBlock() = scenario {
        alice.battlefield("Stout Bear")
        bob.battlefield("Eager Sentry")
        toAttackers()
        alice.attacks("Stout Bear")
        toBlockers()
        assertEquals("Illegal block: ${card("Eager Sentry")} must block if able", refused(Input.DeclareBlockers(bob.id, emptyList())))
        bob.blocks("Eager Sentry" to "Stout Bear")
        assertEquals(1, state.combat!!.blockers.size)
    }

    // CR 509.1c: a creature that must block a certain attacker blocks another
    @Test fun aCreatureThatMustBlockACertainAttacker() = scenario {
        alice.battlefield("Stout Bear", "Taunting Elk")
        bob.battlefield("Eager Sentry")
        toAttackers()
        alice.attacks("Stout Bear", "Taunting Elk")
        toBlockers()
        assertEquals("Illegal block: ${card("Eager Sentry")} must block ${card("Taunting Elk")} if able",
            refused(Input.DeclareBlockers(bob.id, listOf(Block(card("Eager Sentry"), card("Stout Bear"))))))
    }

    // CR 509.1c: an attacker that must be blocked by a creature of one kind: another creature blocks it, that one blocks something else
    @Test fun anAttackerThatMustBeBlockedByAKindOfCreature() = scenario {
        alice.battlefield("Stout Bear", "Reckless Hound")
        effect(alice, Mechanic.MustBeBlockedBy(ObjectFilter.Sub(Subtype("Spider"))), on = listOf("Stout Bear"))
        bob.battlefield("Web Weaver", "Moss Rampart")
        toAttackers()
        alice.attacks("Stout Bear", "Reckless Hound")
        toBlockers()
        assertEquals("Illegal block: ${card("Stout Bear")} must be blocked by a Spider if able", refused(Input.DeclareBlockers(bob.id,
            listOf(Block(card("Moss Rampart"), card("Stout Bear")), Block(card("Web Weaver"), card("Reckless Hound"))))))
        bob.blocks("Moss Rampart" to "Reckless Hound", "Web Weaver" to "Stout Bear")
        assertEquals(2, state.combat!!.blockers.size)
    }

    // CR 509.1c: an attacker that must be blocked; CR 509.1a: a creature blocks one attacker
    @Test fun anAttackerThatMustBeBlocked() = scenario {
        alice.battlefield("Baited Boar", "Stout Bear")
        bob.battlefield("Eager Sentry")
        toAttackers()
        alice.attacks("Baited Boar", "Stout Bear")
        toBlockers()
        assertEquals("Illegal block: ${card("Baited Boar")} must be blocked if able",
            refused(Input.DeclareBlockers(bob.id, listOf(Block(card("Eager Sentry"), card("Stout Bear"))))))
        assertEquals("Illegal block: ${card("Eager Sentry")} can block only one creature",
            refused(Input.DeclareBlockers(bob.id, listOf(Block(card("Eager Sentry"), card("Stout Bear")), Block(card("Eager Sentry"), card("Baited Boar"))))))
    }
}
