package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** GRN chunk 08, played: mentor (CR 702.134) compares power strictly, when the trigger is put on the Stack and again as it
 * resolves; a beginning-of-combat pump lets a mentor reach a bigger attacker, one attacking another player (3 players); a dies
 * trigger counting only its controller's white creatures; a prevention of noncombat damage to other creatures that lets damage to
 * itself and combat damage through; a creature dealt lethal damage still deals that much to a player it targets; a creature that
 * can't attack alone attacks with another and mentors it. The cards are invented, with the real cards' oracle text. */
class GrnChunk08MentorScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val mentor = "Mentor (Whenever this creature attacks, put a +1/+1 counter on target attacking creature with lesser power.)"

    private val seraphine = Cards.invent("Seraphine, Banner of Valor", "{2}{R}{W}", "Legendary Creature — Angel", """
        Flying
        $mentor
        At the beginning of combat on your turn, choose up to one target creature you control. Until end of turn, that creature gets +2/+0, gains trample if it's red, and gains vigilance if it's white.
    """, "2/5")
    private val drillmistress = Cards.invent("Blade Drillmistress", "{2}{W}", "Creature — Human Soldier", mentor, "3/1")
    private val pennantbearer = Cards.invent("Goblin Pennantbearer", "{R}", "Creature — Goblin Soldier", """
        $mentor
        {1}{R}: This creature gets +2/+0 until end of turn.
    """, "1/1")
    private val radiance = Cards.invent("Radiance of the Legion", "{4}{W}{W}", "Creature — Angel", """
        Flying
        $mentor
        When this creature dies, put a +1/+1 counter on each white creature you control.
    """, "5/5")
    private val kavric = Cards.invent("Kavric, Legion's Vanguard", "{1}{R}{W}", "Legendary Creature — Human Soldier", """
        Haste
        $mentor
        Prevent all noncombat damage that would be dealt to other creatures you control.
        {R}{W}: Kavric gains first strike until end of turn.
    """, "3/2")
    private val captain = Cards.invent("Blazebrand Captain", "{R}{R}{W}{W}", "Creature — Human Knight", """
        $mentor
        Whenever this creature is dealt damage, it deals that much damage to target player.
    """, "4/3")
    private val shieldguard = Cards.invent("Wojek Shieldguard", "{2}{R}", "Creature — Human Soldier", """
        $mentor
        This creature can't attack or block alone.
    """, "3/3")
    private val ox = Cards.invent("Moss Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val cadet = Cards.invent("Tenth District Cadet", "{1}{R}", "Creature — Human Soldier", "", "2/2")
    private val acolyte = Cards.invent("Pale Acolyte", "{1}{W}", "Creature — Human Cleric", "", "2/2")
    private val behemoth = Cards.invent("Greenhollow Behemoth", "{4}{G}", "Creature — Beast", "", "5/5")
    private val flick = Cards.invent("Cinderflick", "{R}", "Instant", "Cinderflick deals 2 damage to any target.")
    private val edict = Cards.invent("Gravecall Edict", "{1}{B}", "Instant", "Destroy target creature.")

    /** Puts the attack triggers on the Stack: their order as offered, [name] for a target asked. */
    private fun Scenario.triggersTargeting(name: String) {
        var guard = 10
        while (guard-- > 0) when (val d = pending) {
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(name))))
            else -> return
        }
    }

    /** A 3-power mentor can't target a 3-power attacker: the trigger has no legal target and does nothing. */
    // CR 702.134a: "lesser power" is strictly less; CR 603.3d: a trigger without a legal target is removed
    @Test
    fun mentorCantCounterAnAttackerOfEqualPower() = scenario {
        alice.battlefield(drillmistress, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drillmistress, ox)
        resolveAll()
        expect {
            stack.size shouldBe 0
            ox.counters(p1p1) shouldBe 0
            drillmistress.counters(p1p1) shouldBe 0
        }
    }

    /** The Pennantbearer is mentored, then pumps itself to 3 power in response: the target is illegal on resolution. */
    // CR 702.134a, 608.2b: the target's power is checked again as the ability resolves
    @Test
    fun aTargetPumpedToEqualPowerIsNoLongerMentored() = scenario {
        alice.battlefield("Mountain", "Mountain", drillmistress, pennantbearer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drillmistress, pennantbearer)
        triggersTargeting(pennantbearer)
        assertEquals(1, state.stack.size, "pending: $pending")
        alice.activates(pennantbearer)
        resolveAll()
        expect {
            pennantbearer.power shouldBe 3
            pennantbearer.counters(p1p1) shouldBe 0
        }
    }

    /** Seraphine pumps herself at the beginning of combat; at 4 power she mentors the 3-power Drillmistress attacking another player. */
    // CR 507.1, 702.134a; 3 players: "target attacking creature" is any attacking creature, whichever player it attacks (CR 506.2)
    @Test
    fun aPumpedMentorCountersAnAttackerOfAnotherCombatPair() = scenario(players = 3) {
        alice.battlefield(seraphine, drillmistress)
        advanceTo(TurnStep.BeginningOfCombat)
        targets(seraphine)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(seraphine), TargetRef.Player(bob.id)),
            Attack(card(drillmistress), TargetRef.Player(carol.id)),
        )))
        triggersTargeting(drillmistress)
        resolveAll()
        expect {
            drillmistress.counters(p1p1) shouldBe 1
            drillmistress.power shouldBe 4
            seraphine.counters(p1p1) shouldBe 0
            seraphine.tapped shouldBe false
        }
    }

    /** Its dies trigger counters only its controller's white creatures. */
    // CR 700.4, 603.10a, 122.1; "each white creature you control" is read as the trigger resolves (CR 608.2h)
    @Test
    fun deathCountersEachWhiteCreatureItsControllerControls() = scenario {
        alice.battlefield("Swamp", "Swamp", radiance, drillmistress, pennantbearer)
        bob.battlefield(acolyte)
        alice.hand(edict)
        alice.casts(edict, target = radiance)
        resolveAll()
        expect {
            alice.graveyard has radiance
            drillmistress.counters(p1p1) shouldBe 1
            pennantbearer.counters(p1p1) shouldBe 0
            acolyte.counters(p1p1) shouldBe 0
        }
    }

    /** Burn at the other creature is prevented; burn at Kavric itself is not. */
    // CR 615.1a: "other creatures you control" leaves the source out
    @Test
    fun noncombatDamageToTheProtectorItselfIsDealt() = scenario {
        alice.battlefield(kavric, ox)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(flick, flick)
        alice.passes()
        bob.casts(flick, target = ox)
        resolveAll()
        expect { card(ox).view.obj!!.damage shouldBe 0 }
        alice.passes()
        bob.casts(flick, target = kavric)
        resolveAll()
        expect { alice.graveyard has kavric }
    }

    /** Combat damage to the protected creature is dealt. */
    // CR 615.1a, 510.2: only noncombat damage is prevented
    @Test
    fun combatDamageToAnotherCreatureIsDealt() = scenario {
        alice.battlefield(kavric, ox)
        bob.battlefield(cadet)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(cadet to ox)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            card(ox).view.obj!!.damage shouldBe 2
            bob.graveyard has cadet
        }
    }

    /** Blocked by a 5/5, the Captain dies and still deals 5 damage to the player it targets, here not the defending player. */
    // CR 603.2, 113.7a: the trigger exists apart from its source; CR 608.2h: the source's last known information deals the damage
    @Test
    fun aCaptainDealtLethalDamageStillDealsThatMuch() = scenario(players = 3) {
        alice.battlefield(captain)
        bob.battlefield(behemoth)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain, defender = "bob")
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(behemoth to captain)
        advanceTo(TurnStep.CombatDamage)
        targets("carol")
        resolveAll()
        expect {
            alice.graveyard has captain
            carol.life shouldBe 15
            bob.life shouldBe 20
            card(behemoth).view.obj!!.damage shouldBe 4
        }
    }

    /** It can't attack alone; attacking with the Cadet, it mentors it. */
    // CR 506.5, 508.1c, 702.134a
    @Test
    fun aCreatureThatCantAttackAloneMentorsItsCompanion() = scenario {
        alice.battlefield(shieldguard, cadet)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(shieldguard) }
        alice.attacks(shieldguard, cadet)
        triggersTargeting(cadet)
        resolveAll()
        expect { cadet.counters(p1p1) shouldBe 1 }
    }
}
