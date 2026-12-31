package arcanum.engine.sets.m13

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2013 chunk 04 in play: the invented names carry the oracle text of Nefarox, Overlord of Grixis and Sublime Archangel. Exalted of several
 * permanents is played in Review1CombatTest, protection in Review2ProtectionTest.
 */
class M13Chunk04ExaltedScenariosTest {
    private val vexoram = Cards.invent("Vexoram, Tyrant of Cinders", "{4}{B}{B}", "Legendary Creature — Demon", """
        Flying
        Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)
        Whenever Vexoram attacks alone, defending player sacrifices a creature of their choice.
    """, "5/5")
    private val archon = Cards.invent("Resplendent Archon of Valor", "{2}{W}{W}", "Creature — Angel", """
        Flying
        Exalted (Whenever a creature you control attacks alone, that creature gets +1/+1 until end of turn.)
        Other creatures you control have exalted. (If a creature has multiple instances of exalted, each triggers separately.)
    """, "4/3")

    private fun Scenario.attack(by: ScenarioPlayer, vararg attacks: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(by.id, attacks.map { (attacker, defender) -> Attack(card(attacker), TargetRef.Player(defender.id)) }))

    // ---- Vexoram (Nefarox)

    // CR 506.5, 508.5, 701.21a: the attacked player chooses among their own creatures; the other opponent loses nothing
    @Test
    fun theAttackedPlayerSacrifices() = scenario(players = 3) {
        alice.battlefield(vexoram, Plain.elf)
        bob.battlefield(Plain.ogre, Plain.giant)
        carol.battlefield(Plain.bear, Plain.turtle)
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, vexoram to carol)
        playOut()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, asked.player)
        assertEquals(setOf(card(Plain.bear), card(Plain.turtle)), asked.options.toSet())
        carol.chooses(Plain.bear)
        playOut()
        expect {
            carol.graveyard has Plain.bear
            carol.battlefield has Plain.turtle
            bob.battlefield has Plain.ogre
            bob.battlefield has Plain.giant
            vexoram.power shouldBe 6
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 14 }
    }

    // CR 506.5: with a second attacker, even one attacking another player, nobody attacks alone
    @Test
    fun twoAttackersAreNotAlone() = scenario(players = 3) {
        alice.battlefield(vexoram, Plain.elf)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, vexoram to carol, Plain.elf to bob)
        expect {
            stack.isEmpty()
            vexoram.power shouldBe 5
        }
    }

    // CR 702.83a: another creature attacking alone gets the bonus, but the sacrifice asks for Vexoram itself
    @Test
    fun anotherLoneAttackerOnlyGrows() = scenario(players = 3) {
        alice.battlefield(vexoram, Plain.elf)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        attack(alice, Plain.elf to carol)
        playOut()
        expect {
            Plain.elf.power shouldBe 2
            Plain.elf.toughness shouldBe 2
            carol.battlefield has Plain.bear
            bob.battlefield has Plain.ogre
        }
    }

    // ---- Resplendent Archon (Sublime Archangel)

    // CR 113.2c, 702.83a: two Archons give each other and the Bear exalted: six instances on three creatures, each triggers
    @Test
    fun everyInstanceOfExaltedCounts() = scenario {
        alice.battlefield(archon, archon, Plain.bear)
        bob.battlefield(Plain.elf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        playOut()
        expect {
            Plain.bear.power shouldBe 8
            Plain.bear.toughness shouldBe 8
            Plain.elf.power shouldBe 1
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 12 }
    }
}
