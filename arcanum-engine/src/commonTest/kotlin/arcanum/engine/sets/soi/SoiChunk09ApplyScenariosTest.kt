package arcanum.engine.sets.soi

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Shadows over Innistrad chunk 09 in play: bonuses and keywords until end of turn on targets of one creature type, on a group untapped with them,
 * from the graveyard, and creatures that can't block.
 */
class SoiChunk09ApplyScenariosTest {
    private val quartermaster = Cards.invent("Caravan Quartermaster", "{3}{G}", "Creature — Human Scout", """
        Trample
        When this creature enters, another target Human you control gets +2/+2 until end of turn.
    """, "3/3")
    private val rift = Cards.invent("Lava Rift", "{1}{R}", "Sorcery", "Creatures without flying can't block this turn.")
    private val contrivance = Cards.invent("Orsa's Contrivance", "{1}{W}", "Enchantment", """
        At the beginning of combat on your turn, target creature you control gains indestructible until end of turn.
        {1}{R}: This enchantment deals 1 damage to target blocking creature.
    """)
    private val drakes = Cards.invent("Moonmire Drakes", "{5}{U}{U}", "Creature — Drake", """
        Flying
        When this creature enters, target creature gains flying until end of turn.
        {4}{U}{U}, Exile this card from your graveyard: Creatures you control gain flying until end of turn.
    """, "5/5")
    private val haunt = Cards.invent("Chainrattle Haunt", "{1}{U}", "Creature — Spirit", """
        Flash
        Flying
        When this creature enters, target Spirit gains hexproof until end of turn.
        You may cast Spirit spells as though they had flash.
    """, "2/1")
    private val wisp = Cards.invent("Sluice Wisp", "{U}", "Creature — Spirit", pt = "1/1")
    private val surge = Cards.invent("Surge of Fervor", "{R}", "Instant", "Target creature gets +2/+1 and gains trample until end of turn.")
    private val arms = Cards.invent("Might of Many Arms", "{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. If you control an Equipment, create a 1/1 white Human Soldier creature token.")
    private val spade = Cards.invent("Sexton's Spade", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Equip {1}
    """)
    private val vigil = Cards.invent("Unbowed Vigil", "{3}{W}", "Instant",
        "Creatures you control get +1/+1 and gain lifelink until end of turn. Untap those creatures. " +
            "(Damage dealt by those creatures also causes you to gain that much life.)")
    private val cathar = Cards.invent("Grizzled Cathar", "{1}{W}", "Creature — Human Soldier",
        "{3}{W}: Target Human gains double strike until end of turn.", "2/2")
    private val zealot = Cards.invent("Wayside Zealot", "{W}", "Creature — Human", pt = "1/1")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // CR 115.1: not the Quartermaster itself, a creature that is no Human, or an opponent's Human
    @Test
    fun theQuartermasterHelpsAnotherHumanOfYours() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 4), hauler, zealot, drudge)
        bob.battlefield(cathar)
        alice.hand(quartermaster)
        alice.casts(quartermaster)
        resolveAll()
        assertEquals(setOf(target(hauler), target(zealot)), decision<Decision.Targets>().options.toSet())
        playOut(zealot)
        expect {
            zealot.power shouldBe 3
            zealot.toughness shouldBe 3
            hauler.power shouldBe 2
            quartermaster.power shouldBe 3
        }
    }

    // CR 509.1b, 611.2c: a creature with flying may block, one without can't, whoever controls it; the next turn it may again
    @Test
    fun onlyFlyersBlockAfterTheRift() = scenario {
        alice.battlefield("Mountain", "Mountain", hauler, zealot)
        alice.hand(rift)
        bob.battlefield(drudge, fenHeron)
        alice.casts(rift)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hauler, zealot)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(drudge to zealot) }
        bob.blocks(fenHeron to zealot)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 18
            fenHeron.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.12b: the indestructible attacker survives lethal damage; CR 509.1g: only a blocking creature can be dealt the 1 damage
    @Test
    fun theContrivanceShieldsAnAttackerAndHurtsABlocker() = scenario {
        alice.battlefield(contrivance, "Mountain", "Mountain", zealot, hauler)
        bob.battlefield(drudge, fenHeron)
        advanceTo(TurnStep.BeginningOfCombat)
        targetsIfAsked(zealot)
        resolveAll()
        expect {
            zealot hasKeyword Keyword.Indestructible
            hauler lacksKeyword Keyword.Indestructible
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(zealot)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(drudge to zealot)
        alice.activates(contrivance)
        assertEquals(listOf(target(drudge)), decision<Decision.Targets>().options)
        playOut(drudge)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            zealot.zone shouldBe Zone.Battlefield
            drudge.zone shouldBe Zone.Graveyard
        }
    }

    // CR 113.6m, 602.2b: exiled from the graveyard as the ability is activated; CR 611.2c: only the creatures you control as it resolves
    @Test
    fun theDrakesGiveFlyingFromTheGraveyard() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 7), hauler)
        alice.hand(wisp)
        alice.graveyard(drakes)
        bob.battlefield(drudge)
        alice.activates(drakes)
        expect { drakes.zone shouldBe Zone.Exile }
        allPass()
        alice.casts(wisp)
        allPass()
        expect {
            hauler hasKeyword Keyword.Flying
            drudge lacksKeyword Keyword.Flying
            wisp.zone shouldBe Zone.Battlefield
            wisp lacksKeyword Keyword.Flying
        }
    }

    // CR 113.6m: on the battlefield the Drakes don't offer that ability
    @Test
    fun theDrakesOnTheBattlefieldCannotBeExiledForIt() = scenario {
        alice.battlefield(*lands("Island", 6), drakes)
        assertEquals(emptyList(), Engine.options(state, alice.id).filter { it is Input.Activate && it.source == card(drakes) })
    }

    // CR 702.8a, 601.3b: with the Haunt you cast Spirits on another player's turn, and no other creature
    @Test
    fun theHauntGivesSpiritSpellsFlash() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(*lands("Island", 2), haunt)
        alice.hand(wisp, fenHeron)
        assertEquals(listOf(card(wisp)), Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card })
        alice.casts(wisp)
        allPass()
        expect { wisp.zone shouldBe Zone.Battlefield }
    }

    // CR 109.2, 702.11b: "target Spirit" is any Spirit on the battlefield, an opponent's too; hexproof stops the opponents of its controller
    @Test
    fun theHauntProtectsASpirit() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(haunt)
        alice.battlefield(hauler)
        bob.battlefield(wisp, "Mountain")
        bob.hand(surge)
        alice.casts(haunt)
        resolveAll()
        assertEquals(setOf(target(haunt), target(wisp)), decision<Decision.Targets>().options.toSet())
        playOut(haunt)
        alice.passes()
        expect {
            haunt hasKeyword Keyword.Hexproof
            wisp lacksKeyword Keyword.Hexproof
        }
        assertFailsWith<IllegalArgumentException> { bob.casts(surge, target = haunt) }
    }

    // CR 702.19b: 4 power against 2 toughness, 2 tramples over
    @Test
    fun theSurgeTramplesOver() = scenario {
        alice.battlefield("Mountain", hauler)
        alice.hand(surge)
        bob.battlefield(drudge)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hauler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(drudge to hauler)
        alice.casts(surge, target = hauler)
        allPass()
        expect { hauler.toughness shouldBe 4 }
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            bob.life shouldBe 18
            drudge.zone shouldBe Zone.Graveyard
        }
    }

    // CR 608.2c: only an Equipment you control counts, attached or not
    @Test
    fun armsWithYourOwnEquipmentBringASoldier() = scenario(players = 3) {
        alice.battlefield("Plains", hauler, spade)
        alice.hand(arms)
        alice.casts(arms, target = hauler)
        allPass()
        val soldier = tokens("Human Soldier Token").single()
        assertEquals(alice.id, state.objOrThrow(soldier).controller)
        expect { hauler.power shouldBe 4 }
    }

    @Test
    fun armsWithAnOpponentsEquipmentBringNoSoldier() = scenario(players = 3) {
        alice.battlefield("Plains", hauler)
        alice.hand(arms)
        carol.battlefield(spade)
        alice.casts(arms, target = hauler)
        allPass()
        assertEquals(emptyList(), tokens("Human Soldier Token"))
        expect { hauler.power shouldBe 4 }
    }

    // CR 701.26b, 702.15b: your tapped attackers untap and stay in combat; each one's damage gains its own life
    @Test
    fun theVigilUntapsYourAttackers() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4), hauler, zealot)
        alice.hand(vigil)
        bob.battlefield(drudge, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hauler, zealot, defender = "carol")
        expect { hauler.tapped shouldBe true }
        alice.casts(vigil)
        allPass()
        expect {
            hauler.tapped shouldBe false
            zealot.tapped shouldBe false
            drudge.tapped shouldBe true
            drudge.power shouldBe 2
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 15
            alice.life shouldBe 25
        }
    }

    // CR 109.2, 702.4b: any Human on the battlefield is a legal target, no Zombie; the double striker deals its damage twice
    @Test
    fun theCatharGivesAHumanDoubleStrike() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4), cathar, hauler, drudge)
        bob.battlefield(zealot)
        alice.activates(cathar)
        assertEquals(setOf(target(cathar), target(hauler), target(zealot)), decision<Decision.Targets>().options.toSet())
        playOut(hauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hauler, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 16 }
    }
}
