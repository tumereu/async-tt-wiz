package arcanum.engine.sets.frf

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** FRF chunk 07: attackers with counters tapping a creature of the player they attack, and ferocious ("a creature with power 4 or greater"): a creature that
 * returns from the graveyard and must attack, one that enters with a counter, cards for each such creature, damage that can't be prevented, and combat damage
 * prevented from one side only. */
class FrfChunk07BolsterFerociousScenariosTest {
    private val scaleguard = Cards.invent("Veteran Scaleguard", "{4}{W}", "Creature — Human Soldier", """
        When this creature enters, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)
        Whenever a creature you control with a +1/+1 counter on it attacks, tap target creature defending player controls.
    """.trimIndent(), "2/3")
    private val phoenix = Cards.invent("Cinderwake Phoenix", "{1}{R}{R}", "Creature — Phoenix", """
        Flying, haste
        This creature attacks each combat if able.
        Ferocious — At the beginning of combat on your turn, if you control a creature with power 4 or greater, you may pay {R}. If you do, return this card from your graveyard to the battlefield.
    """.trimIndent(), "2/2")
    private val mastodon = Cards.invent("Borderland Mastodon", "{2}{G}", "Creature — Elephant",
        "Ferocious — This creature enters with a +1/+1 counter on it if you control a creature with power 4 or greater.", "3/2")
    private val shaman = Cards.invent("Shaman of the Long Hunt", "{3}{R}", "Creature — Orc Shaman", """
        Haste
        Whenever a creature you control deals combat damage to a player, put a +1/+1 counter on it.
        Ferocious — {2}{G/U}{G/U}: Draw a card for each creature you control with power 4 or greater.
    """.trimIndent(), "4/2")
    private val gash = Cards.invent("Feral Gash", "{R}", "Instant", """
        Ferocious — If you control a creature with power 4 or greater, damage can't be prevented this turn.
        Feral Gash deals 2 damage to any target.
    """.trimIndent())
    private val gales = Cards.invent("Gales of the High Peaks", "{1}{G}", "Instant", """
        Prevent all combat damage that would be dealt this turn.
        Ferocious — If you control a creature with power 4 or greater, instead prevent all combat damage that would be dealt this turn by creatures your opponents control.
    """.trimIndent())
    private val banner = Cards.invent("Frf07 Banner", "{2}", "Enchantment", "Creatures you control get +1/+1.")
    private val ward = Cards.invent("Frf07 Ward", "{0}", "Instant", "Prevent all damage that would be dealt to target creature this turn.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 508.3a, 508.5, 802.2a: only the attacker with a counter triggers, and its target is a creature of the player it attacks
    @Test
    fun scaleguardTapsACreatureOfThePlayerThatAttackerAttacks() = scenario(players = 3) {
        alice.battlefield(scaleguard, Plain.elf)
        alice.battlefield(Plain.bear, counters = listOf(p1p1 to 1))
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.ogre, Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(Plain.elf), TargetRef.Player(bob.id)), Attack(card(Plain.bear), TargetRef.Player(carol.id)))))
        assertEquals(setOf(target(Plain.ogre), target(Plain.turtle)), decision<Decision.Targets>().options.toSet())
        targets(Plain.ogre)
        assertEquals(1, state.stack.size)
        playOut()
        expect {
            Plain.ogre.tapped shouldBe true
            Plain.turtle.tapped shouldBe false
            Plain.giant.tapped shouldBe false
        }
    }

    // CR 113.6k, 118.12, 508.1d: returned at the beginning of combat for {R}, it has haste, so it must attack in that combat
    @Test
    fun phoenixReturnsAndMustAttack() = scenario {
        alice.battlefield(Plain.dragon, "Mountain")
        alice.graveyard(phoenix)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut()
        expect { phoenix.zone shouldBe Zone.Battlefield; "Mountain".tapped shouldBe true }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(Plain.dragon) }
        alice.attacks(phoenix)
        advanceTo(TurnStep.PostcombatMain)
        expect { bob.life shouldBe 18 }
    }

    // CR 603.4: no trigger without a creature of your own with power 4 or greater; CR 603.4 again: nothing is paid if it's gone as the ability resolves
    @Test
    fun phoenixStaysWithoutAFierceCreature() {
        scenario {
            alice.battlefield(Plain.ogre, "Mountain")
            bob.battlefield(Plain.giant)
            alice.graveyard(phoenix)
            advanceTo(TurnStep.BeginningOfCombat)
            expect { stack.isEmpty(); alice.graveyard has phoenix }
        }
        scenario {
            alice.battlefield(Plain.dragon, "Mountain")
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            alice.graveyard(phoenix)
            advanceTo(TurnStep.BeginningOfCombat)
            alice.passes()
            bob.casts(Plain.doom, target = Plain.dragon)
            allPass()
            allPass()
            assertEquals(null, pending)
            expect { stack.isEmpty(); alice.graveyard has phoenix; "Mountain".tapped shouldBe false }
        }
    }

    // CR 614.12: it asks before it enters, so its own power never counts, 4 with an anthem or not; an opponent's creature doesn't count either
    @Test
    fun mastodonNeedsAnotherFierceCreatureOfYours() {
        for ((mine, theirs, expected) in listOf(
            Triple(Plain.dragon, Plain.bear, 1), Triple(Plain.bear, Plain.giant, 0), Triple(banner, Plain.bear, 0),
        )) scenario {
            alice.battlefield("Forest", "Forest", "Forest", mine)
            bob.battlefield(theirs)
            alice.hand(mastodon)
            alice.casts(mastodon)
            playOut()
            expect {
                mastodon.counters(p1p1) shouldBe expected
                mastodon.power shouldBe if (mine == Plain.bear) 3 else 4
            }
        }
    }

    // CR 510.2, 603.2c: each creature that dealt the damage gets its own counter; 608.2h: the counters count for the cards drawn after
    @Test
    fun shamanGrowsEachAttackerAndDrawsForTheFierce() = scenario {
        alice.battlefield("Forest", "Island", "Forest", "Forest", shaman, Plain.ogre, Plain.bear, Plain.elf)
        bob.battlefield(Plain.giant, tapped = true)
        alice.library("Swamp", "Swamp", "Swamp", "Swamp")
        hits(shaman, Plain.ogre, Plain.elf)
        expect {
            shaman.counters(p1p1) shouldBe 1
            Plain.ogre.power shouldBe 4
            Plain.elf.power shouldBe 2
            Plain.bear.counters(p1p1) shouldBe 0
            bob.life shouldBe 12
        }
        alice.activates(shaman)
        playOut()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 615.12: with a fierce creature the damage gets through a prevention that was there first; without one it is prevented
    @Test
    fun gashIsntPreventedWithAFierceCreature() {
        for (fierce in listOf(true, false)) scenario {
            alice.battlefield("Mountain", if (fierce) Plain.dragon else Plain.ogre)
            bob.battlefield(Plain.bear)
            alice.hand(gash)
            bob.hand(ward)
            alice.passes()
            bob.casts(ward, target = Plain.bear)
            allPass()
            alice.casts(gash, target = Plain.bear)
            allPass()
            expect { Plain.bear.zone shouldBe if (fierce) Zone.Graveyard else Zone.Battlefield }
        }
    }

    // CR 608.2c, 615.1a: with a fierce creature your creatures still deal their combat damage and no opponent's does, not even to another opponent
    @Test
    fun galesSpareYourOwnCreaturesDamage() {
        for (fierce in listOf(true, false)) scenario(players = 3) {
            val blocker = if (fierce) Plain.dragon else Plain.golem
            turn(number = 2, active = bob)
            alice.battlefield("Forest", "Forest", blocker)
            bob.battlefield(Plain.bear, Plain.giant, Plain.elf)
            carol.battlefield(Plain.ogre)
            alice.hand(gales)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(Plain.bear), TargetRef.Player(alice.id)),
                Attack(card(Plain.elf), TargetRef.Player(alice.id)), Attack(card(Plain.giant), TargetRef.Player(carol.id)))))
            advanceTo(TurnStep.DeclareBlockers)
            carol.blocks(Plain.ogre to Plain.giant)
            alice.blocks(blocker to Plain.bear)
            aliceCasts(gales)
            advanceTo(TurnStep.EndOfCombat)
            expect {
                Plain.bear.zone shouldBe if (fierce) Zone.Graveyard else Zone.Battlefield
                Plain.ogre.zone shouldBe Zone.Battlefield
                Plain.giant.view.obj?.damage shouldBe 0
                blocker.view.obj?.damage shouldBe 0
                alice.life shouldBe 20
            }
        }
    }

    /** On another player's turn: passes until alice has priority, then she casts [spell] and it resolves. */
    private fun Scenario.aliceCasts(spell: String) {
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(spell)
        playOut()
    }
}
