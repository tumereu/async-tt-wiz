package arcanum.engine.sets.mid

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** MID chunk 03: Coven (CR 207.2c): three or more creatures you control with different powers, as a cost condition, an intervening if,
 * a "while" static, a "Then if" and an "instead". Invented names carry the oracle text of the real cards. */
class MidChunk03CovenScenariosTest {
    private val trap = Cards.invent("Candlesnuffer", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has defender.
        Prevent all combat damage that would be dealt by enchanted creature.
        Coven — {2}{W}, Sacrifice this Aura: Exile enchanted creature. Activate only if you control three or more creatures with different powers.
    """)
    private val lookout = Cards.invent("Sungold Lookout", "{1}{W}", "Creature — Human Soldier", """
        Whenever this creature enters or attacks, exile up to one target card from a graveyard.
        Coven — {1}{W}: Choose a color. This creature gains hexproof from that color until end of turn and can't be blocked by creatures of that color this turn. Activate only if you control three or more creatures with different powers.
    """, "3/2")
    private val tiller = Cards.inventFaces("Transform",
        face("Eager Tiller", "{1}{W}", "Creature — Human Peasant", """
            When this creature enters, you may search your library for a basic Plains card, reveal it, put it into your hand, then shuffle.
            Coven — {1}{W}{W}: Transform this creature. Activate only if you control three or more creatures with different powers.
        """.trimIndent(), "1/1", null, null),
        face("Veteran Tiller", null, "Creature — Human Knight", "Lifelink", "3/3", null, "W"))
    private val seer = Cards.invent("Seer of Dusk", "{1}{G}{G}", "Creature — Human Druid", """
        You may look at the top card of your library any time.
        You may play lands from the top of your library.
        Coven — As long as you control three or more creatures with different powers, you may cast creature spells from the top of your library.
    """, "2/3")
    private val witch = Cards.invent("Candleward Witch", "{1}{W}", "Creature — Human Warlock",
        "Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, this creature gains flying until end of turn.", "2/2")
    private val wardens = Cards.invent("Dawnfield Wardens", "{1}{G}{W}", "Creature — Human Warlock", """
        Vigilance
        Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, creatures you control get +1/+0 until end of turn.
    """, "3/3")
    private val troupe = Cards.invent("Writhing Troupe", "{X}{G}", "Creature — Human", """
        This creature enters with X +1/+1 counters on it.
        Coven — At the beginning of your end step, if you control three or more creatures with different powers, put a +1/+1 counter on target creature you control.
    """, "0/0")
    private val mentor = Cards.invent("Dawnfield Mentor", "{2}{G}", "Creature — Human Warlock", """
        When this creature enters, create a 1/1 white Human creature token.
        Coven — {5}{G}: Target creature you control gets +3/+3 and gains trample until end of turn. Activate only if you control three or more creatures with different powers.
    """, "0/4")
    private val might = Cards.invent("Strength of Old Roads", "{1}{G}", "Instant", """
        Target creature gets +2/+2 until end of turn.
        Coven — Then if you control three or more creatures with different powers, draw a card.
    """)
    private val rite = Cards.invent("Rite of Hope", "{1}{W}", "Instant", """
        Creatures you control get +1/+1 until end of turn.
        Coven — If you control three or more creatures with different powers, creatures you control get +2/+1 until end of turn instead.
    """)
    private val seraphine = Cards.invent("Seraphine, Dawn Champion", "{1}{G}{W}{W}", "Legendary Creature — Angel", """
        Flying, trample
        Humans you control get +1/+1.
        Coven — Whenever Seraphine attacks, if you control three or more creatures with different powers, look at the top five cards of your library. You may reveal a Human creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """, "4/4")
    private val one = Cards.invent("Coven Pup", "{W}", "Creature — Dog", "", "1/1")
    private val two = Cards.invent("Coven Hound", "{1}{W}", "Creature — Dog", "", "2/2")
    private val twoToo = Cards.invent("Coven Cur", "{1}{W}", "Creature — Dog", "", "2/2")
    private val three = Cards.invent("Coven Mastiff", "{2}{W}", "Creature — Dog", "", "3/3")
    private val greenFoe = Cards.invent("Verdant Brute", "{2}{G}", "Creature — Beast", "", "2/2")
    private val redFoe = Cards.invent("Cinder Brute", "{2}{R}", "Creature — Ogre", "", "2/2")
    private val bigFoe = Cards.invent("Hulking Coven Foe", "{4}{R}", "Creature — Giant", "", "5/5")
    private val human = Cards.invent("Coven Villager", "{W}", "Creature — Human Peasant", "", "1/1")

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    // CR 207.2c, 602.5b: three different powers: the Aura is sacrificed and the creature exiled
    @Test
    fun candlesnufferExilesTheEnchantedCreatureWithCoven() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", one, two, three, trap)
        bob.battlefield(bigFoe)
        attach(trap, bigFoe)
        alice.activates(trap)
        resolveAll()
        expect {
            bigFoe.zone shouldBe Zone.Exile
            trap.zone shouldBe Zone.Graveyard
        }
    }

    // CR 207.2c, 602.5b: two creatures with the same power are not three different powers, so it can't be activated
    @Test
    fun candlesnufferNeedsThreeDifferentPowers() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", one, two, twoToo, trap)
        bob.battlefield(bigFoe)
        attach(trap, bigFoe)
        assertFails("coven is not met") { alice.activates(trap) }
    }

    // CR 615.1, 702.3b: damage dealt BY the enchanted creature is prevented, damage dealt to it is not; a defender can still block
    @Test
    fun candlesnufferPreventsOnlyDamageDealtByTheCreature() = scenario {
        alice.battlefield(three)
        bob.battlefield(bigFoe, trap)
        attach(trap, bigFoe)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(three)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bigFoe to three)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            three.zone shouldBe Zone.Battlefield
            three.view.obj?.damage shouldBe 0
            bigFoe.view.obj?.damage shouldBe 3
        }
    }

    // CR 702.3b: the enchanted creature has defender
    @Test
    fun candlesnufferGivesDefender() = scenario {
        alice.battlefield(three)
        bob.battlefield(bigFoe, trap)
        attach(trap, bigFoe)
        expect { bigFoe hasKeyword Keyword.Defender.kind }
    }

    // CR 702.11d, 509.1b: the colour chosen as the ability resolves: no green blocker, a red one may block
    @Test
    fun sungoldLookoutCantBeBlockedByTheChosenColor() = scenario {
        alice.battlefield("Plains", "Plains", lookout, one, two)
        bob.battlefield(greenFoe, redFoe)
        alice.activates(lookout)
        resolveAll()
        answer(Answer.ColorChoice(Color.Green))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lookout)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFails("a green creature can't block it") { bob.blocks(greenFoe to lookout) }
        bob.blocks(redFoe to lookout)
    }

    @Test
    fun sungoldLookoutNeedsCoven() = scenario {
        alice.battlefield("Plains", "Plains", lookout, one, one)
        assertFails("coven is not met") { alice.activates(lookout, color = Color.Green) }
    }

    // CR 207.2c, 701.27, 712.14: the back face is a 3/3 lifelinker
    @Test
    fun eagerTillerTransformsWithCoven() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", tiller, two, three)
        alice.activates(tiller, ability = 0)
        resolveAll()
        assertEquals(1, face("Eager Tiller"))
        expect {
            tiller.power shouldBe 3
            tiller hasKeyword Keyword.Lifelink.kind
        }
    }

    // CR 601.3, 305.2: a land may be played from the top of the library without coven; a creature spell only with coven
    @Test
    fun seerCastsCreaturesFromTheTopOnlyWithCoven() = scenario {
        alice.battlefield("Forest", "Forest", seer, one)
        alice.library(two, "Forest")
        assertFails("coven is not met") { alice.casts(two) }
    }

    @Test
    fun seerCastsCreaturesFromTheTopWithCoven() = scenario {
        alice.battlefield("Plains", "Plains", seer, one, three)
        alice.library(two, "Forest")
        alice.casts(two)
        resolveAll()
        expect { two.zone shouldBe Zone.Battlefield }
    }

    // CR 603.4, 506.1, 702.9: with three different powers the Witch has flying after the beginning of combat trigger
    @Test
    fun witchFliesWithCoven() = scenario {
        alice.battlefield(witch, one, three)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect { witch hasKeyword Keyword.Flying.kind }
    }

    @Test
    fun witchDoesNotFlyWithoutCoven() = scenario {
        alice.battlefield(witch, one, two)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect { witch lacksKeyword Keyword.Flying.kind }
    }

    // CR 613.4c, 603.4: all creatures you control get +1/+0 until end of turn
    @Test
    fun wardensPumpTheTeamWithCoven() = scenario {
        alice.battlefield(wardens, one, two)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        expect {
            wardens.power shouldBe 4
            one.power shouldBe 2
            two.power shouldBe 3
        }
    }

    // CR 107.3, 122.1, 603.4: enters with X counters; at the end step the Troupe's own power is a different power, three in all
    @Test
    fun troupeEntersWithXAndGrowsAtTheEndStep() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", two, three)
        alice.hand(troupe)
        alice.casts(troupe, x = 1)
        resolveAll()
        expect { card(troupe).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
        advanceTo(TurnStep.End)
        resolveAll()
        answer(Answer.Targets(listOf(target(troupe))))
        resolveAll()
        expect { card(troupe).counters(CounterKind.PowerToughness(1, 1)) shouldBe 2 }
    }

    // CR 111.1, 207.2c: the entered Human token is a 1/1, with the Mentor's 0 that is three different powers once a 2 is there
    @Test
    fun mentorMakesATokenAndPumpsWithCoven() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", mentor, two)
        alice.hand(mentor)
        alice.casts(mentor)
        resolveAll()
        alice.activates(mentor, targets = listOf("Coven Hound"))
        resolveAll()
        expect {
            two.power shouldBe 5
            two hasKeyword Keyword.Trample.kind
        }
    }

    // CR 608.2c: "Then if" is checked after the pump: a 2/2 pumped to 4/4 leaves the powers 1, 4 and 3, three different ones
    @Test
    fun mightDrawsWithCoven() = scenario {
        alice.battlefield("Forest", "Forest", one, two, three)
        alice.hand(might)
        alice.library("Forest")
        alice.casts(might, target = two)
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }

    @Test
    fun mightDoesNotDrawWithoutCoven() = scenario {
        alice.battlefield("Forest", "Forest", one, two, twoToo)
        alice.hand(might)
        alice.library("Forest")
        alice.casts(might, target = one)
        resolveAll()
        expect {
            one.power shouldBe 3
            alice.hand.size shouldBe 0
        }
    }

    // CR 608.2c: with coven the +2/+1 is given instead of the +1/+1, not in addition to it
    @Test
    fun riteGivesPlusTwoPlusOneInsteadWithCoven() = scenario {
        alice.battlefield("Plains", "Plains", one, two, three)
        alice.hand(rite)
        alice.casts(rite)
        resolveAll()
        expect {
            one.power shouldBe 3
            one.toughness shouldBe 2
            three.power shouldBe 5
        }
    }

    @Test
    fun riteGivesPlusOnePlusOneWithoutCoven() = scenario {
        alice.battlefield("Plains", "Plains", one, two, twoToo)
        alice.hand(rite)
        alice.casts(rite)
        resolveAll()
        expect {
            one.power shouldBe 2
            one.toughness shouldBe 2
        }
    }

    // CR 613.4c: the Humans get +1/+1 (Seraphine herself is an Angel); Coven's attack trigger puts a Human from the top five into the hand
    @Test
    fun seraphineBoostsHumansAndFindsOneOnAttack() = scenario {
        alice.battlefield(seraphine, human, one, two)
        alice.library(one, human, two, three, one, "Plains")
        expect {
            human.power shouldBe 2
            seraphine.power shouldBe 4
            one.power shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(seraphine)
        resolveAll()
        alice.chooses(human)
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }
}
