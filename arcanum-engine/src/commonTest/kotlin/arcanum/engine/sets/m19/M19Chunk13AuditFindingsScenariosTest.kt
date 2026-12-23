package arcanum.engine.sets.m19

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Core Set 2019 chunk 13 in play, the audit's doubts on cards read before: a "when you next cast" delayed trigger copying only its
 * caster's next instant (3 players) and ending unused with the turn, a return from the graveyard refused on the battlefield, and
 * all combat damage prevented to an attacked planeswalker and the creatures in a block. The cards are invented, with the real
 * cards' exact oracle text.
 */
class M19Chunk13AuditFindingsScenariosTest {
    private val doublecast = Cards.invent("Reflected Casting", "{R}{R}", "Sorcery",
        "When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.")
    private val skeleton = Cards.invent("Rattlebone Revenant", "{1}{B}", "Creature — Skeleton Warrior",
        "{1}{B}: Return this card from your graveyard to the battlefield tapped.", "1/1")
    private val snare = Cards.invent("Tangleroot Hush", "{1}{G}", "Instant", "Prevent all combat damage that would be dealt this turn.")
    private val flick = Cards.invent("Ember Flick M19c13", "{R}", "Instant", "Ember Flick M19c13 deals 1 damage to any target.")
    private val ox = Cards.invent("Furrow Ox M19c13", "{1}{G}", "Creature — Ox", "", "2/2")
    private val ram = Cards.invent("Bristle Ram M19c13", "{2}{G}", "Creature — Sheep", "", "3/3")
    private val brawler = Cards.invent("Hedge Brawler M19c13", "{1}{G}", "Creature — Human Warrior", "", "2/2")
    private val keeper = Cards.invent("Yorna, Glade Keeper M19c13", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.",
        loyalty = "4")

    // CR 603.7b: "When you next cast ... this turn" triggers for Alice's next instant only, so her second one isn't copied (the audit's
    // doubt); CR 603.7d: "you" is the sorcery's controller, so Bob's instant neither triggers it nor uses it up; CR 707.10c: the copy's
    // new target is Carol
    @Test
    fun doublecastCopiesOnlyItsCastersNextInstant() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(doublecast, flick, flick)
        bob.battlefield("Mountain")
        bob.hand(flick)
        alice.casts(doublecast)
        resolveAll()
        alice.passes()
        bob.casts(flick, target = "carol")
        playOut()
        expect { carol.life shouldBe 19 }
        alice.casts(flick, target = "bob")
        playOut("carol")
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 18
        }
        alice.casts(flick, target = "bob")
        playOut("carol")
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 603.7b, 514.2: the stated "this turn" ends the delayed trigger unused: an instant Alice casts on Bob's turn isn't copied
    @Test
    fun doublecastEndsUnusedWithTheTurn() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(doublecast, flick)
        alice.library("Mountain", "Mountain")
        bob.library("Forest", "Forest")
        alice.casts(doublecast)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.casts(flick, target = "bob")
        playOut(may = false)
        expect { bob.life shouldBe 19 }
    }

    // CR 113.6m: "Return this card from your graveyard" works only in the graveyard: on the battlefield it has nothing to activate (the
    // audit's "incorrect"); dead, it is activated from the graveyard and returns tapped (CR 400.7: a new object)
    @Test
    fun skeletonReturnsOnlyFromTheGraveyard() = scenario {
        alice.battlefield(skeleton, "Swamp", "Swamp", "Mountain")
        alice.hand(flick)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(skeleton) })
        alice.casts(flick, target = skeleton)
        resolveAll()
        expect { alice.graveyard has skeleton }
        alice.activates(skeleton)
        resolveAll()
        expect {
            alice.battlefield has skeleton
            skeleton.tapped shouldBe true
        }
    }

    // CR 615.1a, 510.2: all combat damage is prevented, to the attacked planeswalker (CR 120.3c: no loyalty lost) and to both creatures
    // of the block (the audit's doubt: the empty recipient filter is any recipient; a player is played in GrnChunk07ConvokeScenariosTest)
    @Test
    fun snarePreventsCombatDamageToAPlaneswalkerAndCreatures() = scenario {
        alice.battlefield(ox, ram)
        bob.battlefield("Forest", "Forest", brawler)
        bob.battlefield(keeper, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand(snare)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, ram, defender = keeper)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brawler to ox)
        alice.passes()
        bob.casts(snare)
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            keeper.counters(CounterKind.Loyalty) shouldBe 4
            brawler.zone shouldBe Zone.Battlefield
            brawler.view.obj?.damage shouldBe 0
            ox.view.obj?.damage shouldBe 0
            bob.life shouldBe 20
        }
    }
}
