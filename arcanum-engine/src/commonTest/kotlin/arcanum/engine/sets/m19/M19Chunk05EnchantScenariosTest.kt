package arcanum.engine.sets.m19

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import kotlin.test.Test

/**
 * M19 chunk 05, played: an Aura that destroys the enchanted creature as it blocks while the attacker stays blocked, and an Aura that
 * makes the enchanted creature a copy of a creature chosen as it enters. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk05EnchantScenariosTest {
    private val mote = Cards.invent("Mote of Diminution", "{2}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets -6/-0.
        When enchanted creature blocks, destroy it. (The attacking creature remains blocked.)
    """)
    private val reshaping = Cards.invent("Mimetic Reshaping", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        As this Aura enters, choose a creature.
        Enchanted creature is a copy of the chosen creature.
    """)
    private val trooper = Cards.invent("Lumbering Trooper", "{1}{W}", "Creature — Soldier", "", "2/2")
    private val recluse = Cards.invent("Snapping Recluse", "{2}{G}", "Creature — Turtle", "", "3/3")
    private val strider = Cards.invent("Gale Strider", "{3}{U}", "Creature — Bird", "Flying", "4/4")
    private val prod = Cards.invent("Scalding Jab", "{R}", "Instant", "Scalding Jab deals 3 damage to target creature.")

    /** The enchanted blocker is destroyed by the trigger; the attacker stays blocked, so it deals no damage to the player. */
    // CR 613.4c (-6/-0), 509.3a (the block trigger), 509.1h, 506.4 (removed from combat, the attacker stays blocked), 510.1c
    @Test
    fun enchantedBlockerIsDestroyedAndTheAttackerStaysBlocked() = scenario {
        alice.battlefield(trooper, "Island", "Island", "Island")
        alice.hand(mote)
        bob.battlefield(recluse)
        alice.casts(mote, target = recluse)
        allPass()
        expect {
            recluse.power shouldBe -3
            recluse.toughness shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(trooper)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(recluse to trooper)
        allPass()
        expect {
            recluse.zone shouldBe Zone.Graveyard
            mote.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            trooper.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
        }
    }

    /** The enchanted creature takes the chosen creature's copiable values: its power, toughness and flying. */
    // CR 614.12, 607.2d (chosen as it enters), 707.2, 613.2a
    @Test
    fun enchantedCreatureBecomesACopyOfTheChosen() = scenario {
        alice.battlefield(strider, "Island", "Island")
        alice.hand(reshaping)
        bob.battlefield(trooper)
        alice.casts(reshaping, target = trooper)
        allPass()
        alice.chooses(strider)
        expect {
            reshaping.zone shouldBe Zone.Battlefield
            trooper.power shouldBe 4
            trooper.toughness shouldBe 4
            trooper hasKeyword Keyword.Flying.kind
        }
    }

    /** The chosen creature leaving doesn't end the copy: it uses the chosen creature as it last existed. */
    // CR 707.2, 611.3a (the M19 ruling: it stays a copy of the chosen creature after that creature leaves)
    @Test
    fun copyStaysAfterTheChosenCreatureLeaves() = scenario {
        alice.battlefield(strider, "Island", "Island", "Mountain")
        alice.hand(reshaping, prod)
        bob.battlefield(trooper, recluse)
        alice.casts(reshaping, target = recluse, paying = listOf("Island", "Island"))
        allPass()
        alice.chooses(trooper)
        alice.casts(prod, target = trooper)
        allPass()
        expect {
            trooper.zone shouldBe Zone.Graveyard
            recluse.power shouldBe 2
            recluse.toughness shouldBe 2
        }
    }
}
