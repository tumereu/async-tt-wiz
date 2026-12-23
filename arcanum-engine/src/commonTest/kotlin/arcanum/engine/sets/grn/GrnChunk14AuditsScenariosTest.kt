package arcanum.engine.sets.grn

import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** GRN chunk 14, played: three cards a separate read doubted. "Creatures your opponents control can't block this turn" stops a creature
 * that comes under an opponent's control after it resolved (3 players); each player sacrifices a creature or planeswalker, and the one
 * whose only creature can't be sacrificed discards instead (3 players); a copy for each other instant and sorcery spell you've cast
 * before it this turn, not counting an earlier turn's, an opponent's or a creature spell. The cards are invented, with the real cards'
 * oracle text. */
class GrnChunk14AuditsScenariosTest {
    private val ripple = Cards.invent("Ionflare Ripple", "{3}{R}", "Sorcery",
        "Ionflare Ripple deals 1 damage to each creature your opponents control. Creatures your opponents control can't block this turn.")
    private val adept = Cards.invent("Blightwright Adept", "{2}{B}", "Creature — Human Shaman",
        "When this creature enters, each player sacrifices a creature or planeswalker of their choice. Each player who can't discards a card.",
        "3/2")
    private val tempest = Cards.invent("Aeonfold Tempest", "{4}{U}{R}", "Enchantment",
        "Whenever you cast an instant or sorcery spell, copy it for each other instant and sorcery spell you've cast before it this turn. " +
            "You may choose new targets for the copies.")
    private val bear = Cards.invent("Grn Fourteen Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val lynx = Cards.invent("Grn Fourteen Lynx", "{1}{G}", "Creature — Cat", "", "2/2")
    private val ogre = Cards.invent("Grn Fourteen Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val rat = Cards.invent("Grn Fourteen Rat", "{B}", "Creature — Rat", "", "1/1")
    private val snatch = Cards.invent("Grn Fourteen Snatch", "{1}{R}", "Instant", "Gain control of target creature until end of turn.")
    private val golem = Cards.invent("Grn Fourteen Golem", "{3}", "Artifact Creature — Golem", "This creature can't be sacrificed.", "2/2")
    private val seer = Cards.invent("Grn Fourteen Seer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val draught = Cards.invent("Grn Fourteen Draught", "{U}", "Instant", "You gain 1 life.")
    private val musing = Cards.invent("Grn Fourteen Musing", "{U}", "Instant", "You gain 1 life.")
    private val lesson = Cards.invent("Grn Fourteen Lesson", "{U}", "Sorcery", "You gain 1 life.")
    private val jolt = Cards.invent("Grn Fourteen Jolt", "{U}", "Instant", "You gain 1 life.")

    // CR 611.2c, 509.1a: "can't block" changes no characteristics or control, so the creatures it stops aren't locked in as it resolves:
    // Alice's Lynx, which Bob takes afterwards, can't block either. CR 120.3: the 1 damage killed Carol's Rat, Bob's Ogre took 1, Alice's
    // creatures none
    @Test
    fun rippleStopsACreatureThatComesUnderAnOpponentsControlLater() = scenario(players = 3) {
        alice.battlefield(bear, lynx, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(ripple)
        bob.battlefield(ogre, "Mountain", "Mountain")
        bob.hand(snatch)
        carol.battlefield(rat)
        alice.casts(ripple)
        playOut()
        expect {
            ogre.view.obj?.damage shouldBe 1
            rat.zone shouldBe Zone.Graveyard
            lynx.view.obj?.damage shouldBe 0
            lynx lacksMechanic { it is Mechanic.CantBlock }
        }
        alice.passes()
        bob.casts(snatch, target = lynx)
        playOut()
        expect {
            lynx.controller shouldBe bob.id
            lynx hasMechanic { it is Mechanic.CantBlock }
            ogre hasMechanic { it is Mechanic.CantBlock }
            bear lacksMechanic { it is Mechanic.CantBlock }
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(lynx to bear) }
    }

    // CR 101.4, 701.21a: each player sacrifices a creature or planeswalker of their choice: Alice her Adept (her only one), Carol her
    // planeswalker. CR 101.2, 101.3: Bob's only creature can't be sacrificed, so he can't sacrifice and discards a card; Alice and Carol
    // sacrificed, so they keep their cards
    @Test
    fun adeptMakesAPlayerWhoseOnlyCreatureCantBeSacrificedDiscard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.hand(adept, draught)
        bob.battlefield(golem)
        bob.hand(musing)
        carol.battlefield(seer, counters = listOf(CounterKind.Loyalty to 3))
        carol.hand(lesson)
        alice.casts(adept)
        playOut()
        expect {
            alice.graveyard has adept
            alice.hand has draught
            bob.battlefield has golem
            bob.graveyard has musing
            carol.graveyard has seer
            carol.hand has lesson
        }
    }

    // CR 702.40a, 707.10: only Alice's own instants and sorceries cast before it this turn count. Her instant of turn 1, her creature spell
    // and Bob's instant of turn 3 don't, so her first instant of turn 3 isn't copied and her sorcery after it is copied once
    @Test
    fun tempestCountsOnlyYourInstantsAndSorceriesCastThisTurn() = scenario {
        alice.battlefield(tempest, "Island", "Island", "Island", "Island", "Forest", "Forest")
        alice.hand(draught, bear, musing, lesson)
        alice.library("Plains", "Plains")
        bob.battlefield("Island")
        bob.hand(jolt)
        bob.library("Plains", "Plains")
        alice.casts(draught)
        playOut(may = false)
        expect { alice.life shouldBe 21 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(bear)
        playOut()
        alice.passes()
        bob.casts(jolt)
        playOut()
        expect {
            bob.life shouldBe 21
            alice.battlefield has bear
        }
        alice.casts(musing)
        playOut(may = false)
        expect { alice.life shouldBe 22 }
        alice.casts(lesson)
        playOut(may = false)
        expect {
            alice.life shouldBe 24
            alice.graveyard has lesson
        }
    }
}
