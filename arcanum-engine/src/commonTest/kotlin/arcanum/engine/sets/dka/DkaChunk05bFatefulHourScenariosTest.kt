package arcanum.engine.sets.dka

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DKA chunk 05b: fateful hour ("if/as long as you have 5 or less life", an ability word, CR 207.2c) on spells, where it is checked as the
 * spell resolves (CR 608.2c), and on static abilities, where it is checked at every moment (CR 611.3a). Invented names carry the real cards'
 * oracle text. */
class DkaChunk05bFatefulHourScenariosTest {
    private val reprieve = Cards.invent("Dawn Reprieve", "{1}{W}", "Instant", """
        Creatures you control get +1/+1 until end of turn.
        Fateful hour — If you have 5 or less life, those creatures gain indestructible until end of turn. (Damage and effects that say "destroy" don't destroy them.)
    """)
    private val mists = Cards.invent("Encircling Mists", "{2}{G}", "Instant", """
        Prevent all combat damage that would be dealt this turn.
        Fateful hour — If you have 5 or less life, tap all attacking creatures. Those creatures don't untap during their controller's next untap step.
    """)
    private val ward = Cards.invent("Pilgrim's Last Ward", "{W}", "Instant", """
        Target permanent you control gains protection from the color of your choice until end of turn.
        Fateful hour — If you have 5 or less life, instead you and each permanent you control gain protection from the color of your choice until end of turn.
    """)
    private val call = Cards.invent("Call the Hamlet", "{1}{W}", "Sorcery", """
        Create two 1/1 white Human creature tokens.
        Fateful hour — If you have 5 or less life, create five of those tokens instead.
    """)
    private val ironwright = Cards.invent("Hearthgate Ironwright", "{2}{W}", "Creature — Human Soldier",
        "Fateful hour — As long as you have 5 or less life, other creatures you control get +1/+4.", "1/4")
    private val doomsayer = Cards.invent("Wailing Doomsayer", "{1}{W}{W}", "Creature — Human Cleric", """
        {T}: Create a 1/1 white Human creature token.
        Fateful hour — As long as you have 5 or less life, other creatures you control get +2/+2.
    """, "2/2")
    private val survivors = Cards.invent("Hollow Survivors", "{4}{G}", "Creature — Human", """
        Vigilance
        Fateful hour — As long as you have 5 or less life, other creatures you control have vigilance.
    """, "4/5")

    private val bear = Cards.invent("Dka05b Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("Dka05b Cub", "{G}", "Creature — Bear", "", "1/2")
    private val latecomer = Cards.invent("Dka05b Latecomer", "{0}", "Creature — Scout", "", "1/2")
    private val ogre = Cards.invent("Dka05b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val sentry = Cards.invent("Dka05b Sentry", "{1}{W}", "Creature — Soldier", "Vigilance", "2/2")
    private val wall = Cards.invent("Dka05b Wall", "{1}{U}", "Creature — Wall", "", "1/4")
    private val idol = Cards.invent("Dka05b Idol", "{2}", "Artifact")
    private val slay = Cards.invent("Dka05b Slay", "{0}", "Instant", "Destroy target creature.")
    private val salve = Cards.invent("Dka05b Salve", "{0}", "Instant", "You gain 3 life.")
    private val redJolt = Cards.invent("Dka05b Red Jolt", "{R}", "Instant", "Dka05b Red Jolt deals 3 damage to any target.")
    private val greenJolt = Cards.invent("Dka05b Green Jolt", "{G}", "Instant", "Dka05b Green Jolt deals 1 damage to any target.")
    private val redWave = Cards.invent("Dka05b Red Wave", "{R}", "Instant", "Dka05b Red Wave deals 1 damage to each creature and each player.")
    private val redAura = Cards.invent("Dka05b Red Aura", "{R}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets -1/-1.")
    private val greenAura = Cards.invent("Dka05b Green Aura", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val redCurse = Cards.invent("Dka05b Red Curse", "{1}{R}", "Enchantment — Aura Curse",
        "Enchant player\nAt the beginning of enchanted player's upkeep, that player loses 1 life.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // ---- Dawn Reprieve

    // CR 608.2c, 702.12b, 611.2c: the creatures pumped are indestructible; one that enters later gets neither
    @Test
    fun theReprieveMakesThePumpedCreaturesIndestructibleAtFiveLife() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(reprieve, latecomer)
        alice.life = 5
        bob.battlefield(ogre)
        bob.hand(slay)
        alice.casts(reprieve)
        resolveAll()
        alice.casts(latecomer)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bear hasKeyword Keyword.Indestructible
            latecomer.power shouldBe 1
            latecomer lacksKeyword Keyword.Indestructible
            ogre.power shouldBe 3
            ogre lacksKeyword Keyword.Indestructible
        }
        alice.passes()
        bob.casts(slay, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Battlefield }
    }

    // CR 608.2c: at 6 life only the pump
    @Test
    fun theReprieveOnlyPumpsAtSixLife() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(reprieve)
        alice.life = 6
        bob.life = 3
        bob.hand(slay)
        alice.casts(reprieve)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear lacksKeyword Keyword.Indestructible
        }
        alice.passes()
        bob.casts(slay, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 608.2c: the life total counts as the spell resolves, not as it was cast
    @Test
    fun losingLifeInResponseBringsTheFatefulHour() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        alice.hand(reprieve)
        alice.life = 6
        bob.battlefield("Mountain")
        bob.hand(redJolt)
        alice.casts(reprieve)
        alice.passes()
        bob.casts(redJolt, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 3
            bear.power shouldBe 3
            bear hasKeyword Keyword.Indestructible
        }
    }

    // ---- Encircling Mists

    /** Bob attacks Alice, at [life], with an Ogre and a vigilant Sentry in turn 2; Alice casts the Mists. */
    private fun Scenario.mistsAgainstBobsAttack(life: Int) {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(mists)
        alice.library(*lands("Forest", 4))
        alice.life = life
        bob.battlefield(ogre, sentry)
        bob.library(*lands("Mountain", 4))
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, sentry, defender = "alice")
        bob.passes()
        alice.casts(mists)
        resolveAll()
    }

    // CR 615.1a, 701.26a, 502.3, 611.2a: both stay tapped through Bob's next untap step; the Ogre was tapped already and is one of them too
    @Test
    fun theMistsHoldEveryAttackerThroughTheNextUntapStep() = scenario {
        mistsAgainstBobsAttack(life = 5)
        expect {
            ogre.tapped shouldBe true
            sentry.tapped shouldBe true
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 5 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect {
            ogre.tapped shouldBe true
            sentry.tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect {
            ogre.tapped shouldBe false
            sentry.tapped shouldBe false
        }
    }

    // CR 608.2c: at 6 life only the damage is prevented
    @Test
    fun theMistsOnlyPreventDamageAtSixLife() = scenario {
        mistsAgainstBobsAttack(life = 6)
        expect {
            ogre.tapped shouldBe true
            sentry.tapped shouldBe false
        }
        advanceTo(TurnStep.PostcombatMain)
        expect { alice.life shouldBe 6 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { ogre.tapped shouldBe false }
    }

    // CR 506.4b, 608.2c: attackers of another player too, but not the blocker nor a creature that stayed home; no damage to either side
    @Test
    fun theMistsHoldAttackersOfAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(mists)
        alice.library(*lands("Forest", 4))
        alice.life = 5
        bob.battlefield(ogre, sentry)
        bob.battlefield(bear, tapped = true)
        bob.library(*lands("Mountain", 4))
        carol.battlefield(wall)
        carol.library(*lands("Island", 4))
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, sentry, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(wall to ogre)
        bob.passes()
        carol.passes()
        alice.casts(mists)
        resolveAll()
        expect {
            sentry.tapped shouldBe true
            wall.tapped shouldBe false
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            carol.life shouldBe 20
            ogre.view.obj?.damage shouldBe 0
            wall.view.obj?.damage shouldBe 0
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        expect {
            ogre.tapped shouldBe true
            sentry.tapped shouldBe true
            bear.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 8)
        expect {
            ogre.tapped shouldBe false
            sentry.tapped shouldBe false
        }
    }

    // CR 608.2c, 611.2c: before combat nothing is attacking, so nothing is tapped; a later attacker isn't held, but its damage is prevented
    @Test
    fun theMistsBeforeCombatHoldNothing() = scenario {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(mists)
        alice.library(*lands("Forest", 4))
        alice.life = 5
        bob.battlefield(ogre, sentry)
        bob.library(*lands("Mountain", 4))
        turn(number = 2, active = bob)
        bob.passes()
        alice.casts(mists)
        resolveAll()
        expect { ogre.tapped shouldBe false }
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, sentry, defender = "alice")
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.life shouldBe 5
            sentry.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { ogre.tapped shouldBe false }
    }

    // ---- Pilgrim's Last Ward

    // CR 608.2d, 702.16b, 702.16e, 611.2c: one colour for Alice and every permanent she controls then, not one that enters later; other colours
    // and other players as usual
    @Test
    fun theWardProtectsAliceAndAllHerPermanentsAtFiveLife() = scenario(players = 3) {
        alice.battlefield("Plains", bear, idol)
        alice.hand(ward, latecomer)
        alice.life = 5
        bob.battlefield("Mountain", "Mountain", "Forest", ogre)
        bob.hand(redJolt, redWave, greenJolt)
        alice.casts(ward, target = idol)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        assertNull(pending, "one choice of a colour")
        alice.casts(latecomer)
        resolveAll()
        expect {
            idol hasKeyword Keyword.Protection
            bear hasKeyword Keyword.Protection
            latecomer lacksKeyword Keyword.Protection
            ogre lacksKeyword Keyword.Protection
        }
        alice.passes()
        bob.casts(redJolt)
        val options = decision<Decision.Targets>().options
        assertTrue(target("alice") !in options, "Alice has protection from red")
        assertTrue(target(bear) !in options, "her creature has protection from red")
        assertTrue(target(latecomer) in options, "it entered later")
        assertTrue(target("carol") in options)
        bob.answers(Answer.Targets(listOf(target("bob"))))
        paySuggested()
        resolveAll()
        alice.passes()
        bob.casts(redWave)
        resolveAll()
        expect {
            alice.life shouldBe 5
            bob.life shouldBe 16
            carol.life shouldBe 19
            bear.view.obj?.damage shouldBe 0
            latecomer.view.obj?.damage shouldBe 1
        }
        alice.passes()
        bob.casts(greenJolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 4 }
    }

    // CR 608.2c: at 6 life only the target
    @Test
    fun theWardProtectsOnlyItsTargetAtSixLife() = scenario {
        alice.battlefield("Plains", bear, cub)
        alice.hand(ward)
        alice.life = 6
        bob.battlefield("Mountain")
        bob.hand(redJolt)
        alice.casts(ward, target = bear)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        alice.passes()
        bob.casts(redJolt)
        val options = decision<Decision.Targets>().options
        assertTrue(target(bear) !in options)
        assertTrue(target(cub) in options)
        assertTrue(target("alice") in options)
    }

    // CR 702.16c, 704.5m: Auras of that colour leave her creature and her, the other Aura stays
    @Test
    fun theWardSendsRedAurasAndCursesAway() = scenario {
        alice.battlefield("Plains", ogre, greenAura)
        alice.hand(ward)
        alice.life = 5
        bob.battlefield(redAura, redCurse)
        attach(greenAura, ogre)
        attach(redAura, ogre)
        attach(redCurse, "alice")
        alice.casts(ward, target = ogre)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        expect {
            redAura.zone shouldBe Zone.Graveyard
            redCurse.zone shouldBe Zone.Graveyard
            greenAura.zone shouldBe Zone.Battlefield
            ogre.power shouldBe 4
        }
    }

    // CR 608.2b: with its only target gone the spell does nothing, fateful hour or not: no colour is chosen, nobody is protected
    @Test
    fun theWardWithoutItsTargetProtectsNobody() = scenario {
        alice.battlefield("Plains", bear, cub)
        alice.hand(ward)
        alice.life = 5
        bob.battlefield("Mountain")
        bob.hand(slay, redJolt)
        alice.casts(ward, target = bear)
        alice.passes()
        bob.casts(slay, target = bear)
        resolveAll()
        assertNull(pending, "no colour to choose")
        expect {
            ward.zone shouldBe Zone.Graveyard
            cub lacksKeyword Keyword.Protection
        }
        alice.passes()
        bob.casts(redJolt, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 2 }
    }

    // ---- Call the Hamlet

    // CR 608.2c, 111.1: five at 5 life, two at 6, whatever Bob's life total is
    @Test
    fun theHamletSendsFiveAtFiveLifeAndTwoAtSix() {
        listOf(5 to 5, 6 to 2).forEach { (life, humans) ->
            scenario {
                alice.battlefield("Plains", "Plains")
                alice.hand(call)
                alice.life = life
                bob.life = 3
                alice.casts(call)
                resolveAll()
                assertEquals(humans, tokens("Human Token").size, "at $life life")
            }
        }
    }

    // ---- Static abilities

    // CR 611.3a, 704.5g: it starts as Alice falls to 5 or less and ends as she is above it again, when the damage on her creature kills it; not
    // for itself nor for Bob's creature
    @Test
    fun theIronwrightsBonusComesAndGoesWithAlicesLife() = scenario {
        alice.battlefield(ironwright, bear)
        alice.hand(salve)
        alice.life = 6
        bob.battlefield("Mountain", "Mountain", ogre)
        bob.hand(redJolt, redJolt)
        expect { bear.power shouldBe 2 }
        alice.passes()
        bob.casts(redJolt, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 3
            bear.power shouldBe 3
            bear.toughness shouldBe 6
            ironwright.power shouldBe 1
            ironwright.toughness shouldBe 4
            ogre.power shouldBe 3
        }
        alice.passes()
        bob.casts(redJolt, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Battlefield }
        alice.casts(salve)
        resolveAll()
        expect {
            alice.life shouldBe 6
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 611.3a: a token that enters later gets it at once
    @Test
    fun theDoomsayersTokenIsAThreeThreeAtFiveLife() = scenario {
        alice.battlefield(doomsayer)
        alice.life = 5
        alice.activates(doomsayer)
        resolveAll()
        expect {
            "Human Token".power shouldBe 3
            "Human Token".toughness shouldBe 3
            doomsayer.power shouldBe 2
        }
    }

    // CR 702.20b, 508.1f: at 5 life the others attack without tapping, at 6 only the Survivors do
    @Test
    fun theSurvivorsGiveVigilanceAtFiveLife() {
        listOf(5 to false, 6 to true).forEach { (life, taps) ->
            scenario {
                alice.battlefield(survivors, bear)
                alice.life = life
                advanceTo(TurnStep.DeclareAttackers)
                alice.attacks(survivors, bear)
                expect {
                    survivors.tapped shouldBe false
                    bear.tapped shouldBe taps
                }
            }
        }
    }
}
