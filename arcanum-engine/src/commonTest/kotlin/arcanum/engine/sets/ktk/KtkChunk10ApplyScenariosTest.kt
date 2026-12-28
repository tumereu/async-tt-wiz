package arcanum.engine.sets.ktk

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** KTK chunk 10: changes until end of turn, to one creature or to a group fixed as the change begins (CR 611.2c). */
class KtkChunk10ApplyScenariosTest {
    private val berserker = Cards.invent("Shinbite Berserker", "{2}{R}{W}{B}", "Creature — Goblin Berserker",
        "Haste\nWhenever this creature attacks, creatures you control gain first strike and deathtouch until end of turn.", "2/2")
    private val mammoth = Cards.invent("Snowslide Mammoth", "{2}{G}{U}{R}", "Creature — Elephant Warrior",
        "Whenever this creature attacks, target creature defending player controls blocks it this combat if able.", "6/4")
    private val ink = Cards.invent("Stinging Ink", "{4}{U}", "Instant", "Creatures your opponents control get -4/-0 until end of turn.\nDraw a card.")
    private val reaver = Cards.invent("Reaver of the Warband", "{1}{R}{W}{B}", "Creature — Demon",
        "Flying\nSacrifice another creature: This creature gains your choice of vigilance, lifelink, or haste until end of turn.", "5/4")
    private val throes = Cards.invent("Throes of Famine", "{3}{B}{G}", "Sorcery",
        "All creatures get -2/-2 until end of turn. Whenever a creature dies this turn, you gain 1 life.")
    private val blow = Cards.invent("Unbowed Blow", "{W}", "Instant", "Target creature gets +1/+0 until end of turn.\nDraw a card.")
    private val riders = Cards.invent("Cinderhoof Riders", "{W}", "Creature — Human Berserker",
        "{3}{R}: This creature gets +2/+0 and gains trample until end of turn.", "1/1")
    private val roughneck = Cards.invent("Warband Roughneck", "{2}{R}{W}{B}", "Creature — Orc Warrior",
        "Whenever this creature attacks, target creature can't block this turn.", "5/4")
    private val surge = Cards.invent("Surge of the Warband", "{3}{W}", "Sorcery",
        "Creatures you control get +2/+1 until end of turn. Warrior creatures you control gain lifelink until end of turn. " +
            "(Damage dealt by those Warriors also causes their controller to gain that much life.)")
    private val seer = Cards.invent("Seer of the Opened Eye", "{2}{U}{R}{W}", "Creature — Djinn Wizard",
        "Flying\nWhenever you cast a noncreature spell, creatures you control gain lifelink until end of turn.", "3/4")
    private val spearhand = Cards.invent("Ktk10 Spearhand", "{W}", "Creature — Human Warrior", "", "2/1")

    /** Three lands of each basic type. */
    private fun ScenarioPlayer.lands() = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEach { battlefield(it, it, it) }

    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    // CR 702.10b, 702.7b, 702.2b: it attacks the turn it came; the Elf kills the 5/5 blocking it before that deals damage;
    // CR 611.2c, 514.2: a creature that comes later gets nothing, and it ends with the turn
    @Test
    fun theBerserkerArmsTheCreaturesThereAsItsAbilityResolves() = scenario {
        alice.lands()
        alice.battlefield(berserker, sick = true)
        alice.battlefield(Plain.elf, Plain.turtle)
        alice.hand(Plain.bear)
        bob.battlefield(Plain.giant)
        attackBob(berserker, Plain.elf)
        expect { Plain.elf lacksKeyword Keyword.Deathtouch.kind }
        resolveAll()
        expect {
            for (name in listOf(berserker, Plain.elf, Plain.turtle)) {
                name hasKeyword Keyword.FirstStrike.kind
                name hasKeyword Keyword.Deathtouch.kind
            }
            Plain.giant lacksKeyword Keyword.Deathtouch.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to Plain.elf)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 18
            Plain.giant.zone shouldBe Zone.Graveyard
            Plain.elf.zone shouldBe Zone.Battlefield
        }
        alice.casts(Plain.bear)
        resolveAll()
        expect {
            Plain.bear lacksKeyword Keyword.FirstStrike.kind
            Plain.bear lacksKeyword Keyword.Deathtouch.kind
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { berserker lacksKeyword Keyword.FirstStrike.kind }
    }

    // CR 508.5, 509.1c: only the attacked player's creatures; the target has to block it, unless it can't (a tapped creature, CR 509.1a), and then nobody has to
    @Test
    fun theMammothIsBlockedByItsTargetIfAble() {
        for (isTapped in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(mammoth, Plain.golem)
            bob.battlefield(Plain.bear, tapped = isTapped)
            bob.battlefield(Plain.elf)
            carol.battlefield(Plain.ogre)
            attackBob(mammoth, Plain.golem)
            assertEquals(setOf(target(Plain.bear), target(Plain.elf)), decision<Decision.Targets>().options.toSet())
            targets(Plain.bear)
            resolveAll()
            advanceTo(TurnStep.DeclareBlockers)
            if (!isTapped) {
                assertFails { bob.blocks() }
                assertFails { bob.blocks(Plain.elf to mammoth) }
                assertFails { bob.blocks(Plain.bear to Plain.golem) }
                bob.blocks(Plain.bear to mammoth)
            } else bob.blocks()
            advanceTo(TurnStep.PostcombatMain)
            expect {
                bob.life shouldBe if (isTapped) 11 else 17
                Plain.bear.zone shouldBe if (isTapped) Zone.Battlefield else Zone.Graveyard
            }
        }
    }

    // CR 611.2c, 613.4c: every opponent's creatures, below 0 too (CR 107.1b), not one that comes later; one card drawn
    @Test
    fun theInkWeakensEachOpponentsCreatures() = scenario(players = 3) {
        alice.lands()
        alice.battlefield(Plain.elf)
        alice.hand(ink)
        alice.library(Plain.heal, Plain.bolt)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.bear)
        alice.casts(ink)
        resolveAll()
        expect {
            Plain.giant.power shouldBe 1
            Plain.giant.toughness shouldBe 5
            Plain.bear.power shouldBe -2
            Plain.elf.power shouldBe 1
            alice.hand.names shouldBe listOf(Plain.heal)
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { Plain.giant.power shouldBe 5 }
    }

    // CR 602.2b, 608.2d: the keyword is chosen as the ability resolves; CR 702.10b, 702.15b, 702.20b
    @Test
    fun theReaverGainsTheKeywordChosen() {
        val keywords = mapOf("vigilance" to Keyword.Vigilance.kind, "lifelink" to Keyword.Lifelink.kind, "haste" to Keyword.Haste.kind)
        for (chosen in keywords.keys) scenario {
            alice.battlefield(reaver, sick = chosen == "haste")
            alice.battlefield(Plain.elf)
            bob.battlefield(Plain.bear)
            alice.activates(reaver)
            expect { Plain.elf.zone shouldBe Zone.Graveyard }
            resolveAll()
            assertEquals(keywords.keys.toList(), decision<Decision.ChooseOption>().options)
            option(chosen)
            resolveAll()
            expect { for ((name, kind) in keywords) if (name == chosen) reaver hasKeyword kind else reaver lacksKeyword kind }
            attackBob(reaver)
            advanceTo(TurnStep.PostcombatMain)
            expect {
                bob.life shouldBe 15
                alice.life shouldBe if (chosen == "lifelink") 25 else 20
                reaver.tapped shouldBe (chosen != "vigilance")
            }
        }
    }

    // CR 118.3, 701.21a: another creature its controller controls, never itself or an opponent's
    @Test
    fun theReaverNeedsAnotherCreatureOfItsController() {
        for (another in listOf(true, false)) scenario {
            alice.battlefield(reaver)
            if (another) alice.battlefield(Plain.elf)
            bob.battlefield(Plain.bear)
            assertEquals(another, reaver in activatable())
        }
    }

    // CR 603.7b, 704.3: each creature that dies this turn, whoever's and whatever killed it, gives 1 life to the caster; the next turn none does
    @Test
    fun theThroesFeedOnEachDeathThisTurn() = scenario(players = 3) {
        alice.lands()
        alice.battlefield(Plain.bear)
        alice.hand(throes, Plain.doom)
        bob.battlefield("Swamp", Plain.elf, Plain.ogre, Plain.giant)
        bob.hand(Plain.doom)
        bob.library("Island")
        carol.battlefield(Plain.flyer)
        alice.casts(throes)
        resolveAll()
        expect {
            for (name in listOf(Plain.bear, Plain.elf, Plain.flyer)) name.zone shouldBe Zone.Graveyard
            Plain.ogre.toughness shouldBe 1
            Plain.giant.toughness shouldBe 3
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.life shouldBe 24 }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(Plain.doom, target = Plain.giant)
        resolveAll()
        expect {
            Plain.giant.zone shouldBe Zone.Graveyard
            alice.life shouldBe 24
        }
    }

    // CR 608.2b: with its only target gone the spell doesn't resolve, so no card is drawn either
    @Test
    fun theBlowDrawsOnlyIfItsTargetIsLegal() {
        for (answered in listOf(false, true)) scenario {
            alice.battlefield("Plains", Plain.elf)
            alice.hand(blow)
            alice.library("Island", "Forest")
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            alice.casts(blow, target = Plain.elf)
            if (answered) {
                alice.passes()
                bob.casts(Plain.doom, target = Plain.elf)
            }
            resolveAll()
            expect {
                alice.hand.names shouldBe if (answered) emptyList() else listOf("Island")
                if (!answered) {
                    Plain.elf.power shouldBe 2
                    Plain.elf.toughness shouldBe 1
                }
            }
        }
    }

    // CR 613.4c, 702.19b: activated twice after blocks, 5 power: 1 to the 1/1 blocker, 4 to Bob
    @Test
    fun theRidersTrampleAfterBlocks() = scenario {
        alice.lands()
        alice.battlefield(riders)
        bob.battlefield(Plain.elf)
        attackBob(riders)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.elf to riders)
        repeat(2) {
            alice.activates(riders)
            resolveAll()
        }
        expect {
            riders.power shouldBe 5
            riders.toughness shouldBe 1
            riders hasKeyword Keyword.Trample.kind
        }
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            bob.life shouldBe 16
            Plain.elf.zone shouldBe Zone.Graveyard
        }
    }

    // CR 115.1, 509.1b: any creature is a legal target; the one chosen blocks nothing, not only not the Roughneck
    @Test
    fun theRoughnecksTargetBlocksNothing() = scenario {
        alice.battlefield(roughneck, Plain.elf)
        bob.battlefield(Plain.bear, Plain.turtle)
        attackBob(roughneck, Plain.elf)
        assertTrue(target(Plain.elf) in decision<Decision.Targets>().options)
        targets(Plain.bear)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(Plain.bear to Plain.elf) }
        assertFails { bob.blocks(Plain.bear to roughneck) }
        bob.blocks(Plain.turtle to roughneck)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 19
            Plain.turtle.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.15b: 4 of the Warrior's damage is gained, the Elf's 3 not
    @Test
    fun theSurgeGivesLifelinkToWarriorsOnly() = scenario {
        alice.lands()
        alice.battlefield(spearhand, Plain.elf)
        alice.hand(surge)
        alice.casts(surge)
        resolveAll()
        expect {
            spearhand.power shouldBe 4
            spearhand.toughness shouldBe 2
            Plain.elf.power shouldBe 3
            Plain.elf.toughness shouldBe 2
        }
        attackBob(spearhand, Plain.elf)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 13
            alice.life shouldBe 24
        }
    }

    // CR 603.2, 702.15b: a noncreature spell (its 2 life apart) makes all of its controller's damage gain life, a creature spell doesn't
    @Test
    fun theSeersCreaturesGainLifelinkWithANoncreatureSpell() {
        for ((spell, life) in listOf(Plain.heal to 27, Plain.elf to 20)) scenario {
            alice.lands()
            alice.battlefield(seer, Plain.bear)
            alice.hand(spell)
            alice.casts(spell)
            playOut()
            attackBob(seer, Plain.bear)
            advanceTo(TurnStep.PostcombatMain)
            expect {
                bob.life shouldBe 15
                alice.life shouldBe life
            }
        }
    }
}
