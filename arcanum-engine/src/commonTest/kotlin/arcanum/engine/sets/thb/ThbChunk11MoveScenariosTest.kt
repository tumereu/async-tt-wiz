package arcanum.engine.sets.thb

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.spm.drive
import arcanum.engine.sets.spm.resolveAll
import arcanum.engine.sets.spm.targets
import arcanum.engine.sets.spm.yes
import kotlin.test.Test

/** Chunk 11 of THB: returns from the graveyard (an optional one on dying, one or both modes by card type) and an exile of an artifact or
 * enchantment. */
class ThbChunk11MoveScenariosTest {
    private val archon = Cards.invent("Thb Starfall Sentinel", "{4}{W}{W}", "Creature — Archon", """
        Flying
        When this creature dies, you may return target enchantment card from your graveyard to the battlefield.
    """.trimIndent(), "4/4")
    private val glory = Cards.invent("Thb Glory Restored", "{3}{W}{B}", "Sorcery", """
        Choose one or both —
        • Return target creature card from your graveyard to the battlefield.
        • Return target Aura card from your graveyard to the battlefield.
    """.trimIndent())
    private val banish = Cards.invent("Thb Quiet Dismissal", "{1}{W}", "Sorcery", "Exile target artifact or enchantment.")
    private val altar = Cards.invent("Thb Chunk11 Altar", "{1}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    private val bear = Cards.invent("Thb Chunk11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val omen = Cards.invent("Thb Chunk11 Omen", "{1}{W}", "Enchantment", "")
    private val might = Cards.invent("Thb Chunk11 Might", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """.trimIndent())
    private val relic = Cards.invent("Thb Chunk11 Relic", "{2}", "Artifact", "")

    // CR 700.4, 603.10a: dying, the Archon returns an enchantment card (not another card type) from its owner's graveyard
    @Test
    fun archonDyingReturnsAnEnchantmentCard() = scenario {
        alice.battlefield(archon, altar)
        alice.graveyard(omen, bear)
        alice.activates(altar, choosing = listOf(archon))
        resolveAll()
        drive(
            { d: Decision -> d is Decision.Targets } to { targets(omen) },
            { d: Decision -> d is Decision.May } to { yes() },
        )
        expect {
            omen.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Graveyard
            archon.zone shouldBe Zone.Graveyard
        }
    }

    // CR 700.2d: choosing both modes returns a creature card and an Aura card; CR 303.4g: the Aura card enters attached to a creature
    @Test
    fun gloryReturnsACreatureAndAnAuraWithBothModes() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Swamp", "Swamp")
        alice.battlefield(relic)
        alice.hand(glory)
        alice.graveyard(bear, might)
        alice.casts(glory, targets = listOf("Thb Chunk11 Bear", "Thb Chunk11 Might"), modes = listOf(0, 1))
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            might.zone shouldBe Zone.Battlefield
        }
    }

    // CR 700.2d: one mode alone is enough; the other card stays in the graveyard
    @Test
    fun gloryWithOnlyTheCreatureMode() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Swamp", "Swamp")
        alice.hand(glory)
        alice.graveyard(bear, might)
        alice.casts(glory, target = "Thb Chunk11 Bear", modes = listOf(0))
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            might.zone shouldBe Zone.Graveyard
        }
    }

    // CR 406.1, 400.7: an opponent's artifact or enchantment is exiled; in a three-player game the third player's permanents stay
    @Test
    fun dismissalExilesAnArtifactOrAnEnchantment() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(banish, banish)
        bob.battlefield(relic)
        carol.battlefield(omen)
        alice.casts(banish, target = "Thb Chunk11 Relic")
        resolveAll()
        expect {
            relic.zone shouldBe Zone.Exile
            omen.zone shouldBe Zone.Battlefield
        }
    }
}
