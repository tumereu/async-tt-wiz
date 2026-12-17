package arcanum.engine.sets.mh1

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** MH1 chunk 09, played: buyback paid and unpaid, "Sliver spells you cast have cascade" (only your own Sliver spells, three players),
 * cascade with retrace, and flashback with a non-mana cost (tapping three white creatures, sacrificing a Mountain). Convoke, delve and
 * "can't spend mana" are played by earlier tests (RVR chunk 09, SpecialActionsTest). */
class Mh1Chunk09BuybackCascadeFlashbackScenariosTest {
    private val fury = Cards.invent("Verdant Surge", "{G}", "Instant", """
        Buyback {4} (You may pay an additional {4} as you cast this spell. If you do, put this card into your hand as it resolves.)
        Target creature gets +2/+2 until end of turn.
    """.trimIndent())
    private val bear = Cards.invent("Mh1c9 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val slither = Cards.invent("The First Slither", "{W}{U}{B}{R}{G}", "Legendary Creature — Sliver", """
        Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
        Sliver spells you cast have cascade.
    """.trimIndent(), "7/7")
    private val pup = Cards.invent("Mh1c9 Sliver Pup", "{1}{R}", "Creature — Sliver", "", "2/2")
    private val nonSliver = Cards.invent("Mh1c9 Hound", "{1}{R}", "Creature — Hound", "", "2/2")
    private val hit = Cards.invent("Mh1c9 Spark Imp", "{R}", "Creature — Imp", "", "1/1")
    private val tooDear = Cards.invent("Mh1c9 Dragon", "{4}{R}", "Creature — Dragon", "", "4/4")
    private val throes = Cards.invent("Chaos Throes", "{3}{R}", "Sorcery", """
        Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
        Retrace (You may cast this card from your graveyard by discarding a land card in addition to paying its other costs.)
    """.trimIndent())
    private val screech = Cards.invent("Flock Screech", "{2}{W}{W}", "Sorcery", """
        Create two 1/1 white Bird creature tokens with flying.
        Flashback—Tap three untapped white creatures you control. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """.trimIndent())
    private val dart = Cards.invent("Tinder Dart", "{R}", "Instant", """
        Tinder Dart deals 1 damage to any target.
        Flashback—Sacrifice a Mountain. (You may cast this card from your graveyard for its flashback cost. Then exile it.)
    """.trimIndent())
    private val knight = Cards.invent("Mh1c9 Knight", "{W}", "Creature — Human Knight", "", "1/1")
    private val orange = Cards.invent("Mh1c9 Squire", "{G}", "Creature — Human", "", "1/1")

    // CR 702.27a: paying the buyback cost returns the spell to hand as it resolves
    @Test
    fun buybackPaidReturnsToHand() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(fury)
        alice.casts(fury, target = bear, kicked = 1)
        resolveAll()
        expect {
            bear.power shouldBe 4
            fury.zone shouldBe Zone.Hand
            alice.pool.size shouldBe 0
        }
    }

    // CR 702.27a: without it, the instant goes to the graveyard
    @Test
    fun buybackUnpaidGoesToGraveyard() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", bear)
        alice.hand(fury)
        alice.casts(fury, target = bear, kicked = 0, paying = listOf("Forest"))
        resolveAll()
        expect {
            bear.power shouldBe 4
            fury.zone shouldBe Zone.Graveyard
        }
    }

    // CR 702.85a, 613.1f: a Sliver spell you cast has cascade while the first Sliver is out: the Mountain and the too expensive
    // Dragon are exiled past, the one-mana creature is cast free and the exiled cards go to the bottom
    @Test
    fun yourSliverSpellCascades() = scenario(players = 3) {
        alice.battlefield(slither, "Mountain", "Mountain")
        alice.hand(pup)
        alice.library("Mountain", tooDear, hit, "Forest")
        alice.casts(pup)
        resolveAll()
        playOut()
        expect {
            hit.zone shouldBe Zone.Battlefield
            tooDear.zone shouldBe Zone.Library
            pup.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.85a, 613.1f: only "Sliver spells you cast": a Sliver spell of an opponent (three players) has no cascade
    @Test
    fun anOpponentsSliverSpellDoesNotCascade() = scenario(players = 3) {
        alice.battlefield(slither)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(Cards.invent("Mh1c9 Bob Pup", "{1}{R}", "Creature — Sliver", "", "2/2"))
        turn(active = bob)
        bob.casts("Mh1c9 Bob Pup")
        expect { stack.names shouldBe listOf("Mh1c9 Bob Pup") }
    }

    // CR 702.85a, 613.1f: a spell of yours that isn't a Sliver has no cascade
    @Test
    fun aNonSliverSpellDoesNotCascade() = scenario {
        alice.battlefield(slither, "Mountain", "Mountain")
        alice.hand(nonSliver)
        alice.library(hit)
        alice.casts(nonSliver)
        expect { stack.names shouldBe listOf("Mh1c9 Hound") }
    }

    // CR 702.81a, 702.85a: a retraced spell still cascades (cast from the graveyard, it is cast)
    @Test
    fun retracedSpellCascades() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand("Mountain")
        alice.graveyard(throes)
        alice.library(hit, "Forest")
        alice.casts(throes, choosing = listOf("Mountain"))
        resolveAll()
        playOut()
        expect {
            hit.zone shouldBe Zone.Battlefield
            throes.zone shouldBe Zone.Graveyard
            alice.graveyard has "Mountain"
        }
    }

    // CR 702.34a, 118.3: tapping three untapped white creatures pays flashback; a green one doesn't count
    @Test
    fun flashbackByTappingThreeWhiteCreatures() = scenario {
        alice.battlefield(knight, "Mh1c9 Knight", "Mh1c9 Knight", orange)
        alice.graveyard(screech)
        alice.casts(screech)
        resolveAll()
        expect {
            "Bird Token".zone shouldBe Zone.Battlefield
            screech.zone shouldBe Zone.Exile
            orange.tapped shouldBe false
        }
    }

    @Test
    fun flashbackByTappingNeedsThreeWhiteCreatures() = scenario {
        alice.battlefield(knight, "Mh1c9 Knight", orange)
        alice.graveyard(screech)
        assertFailsWith<IllegalArgumentException> { alice.casts(screech) }
    }

    // CR 702.34a, 118.3: sacrificing a Mountain pays for flashback; a Forest can't
    @Test
    fun flashbackBySacrificingAMountain() = scenario {
        alice.battlefield("Mountain", "Forest")
        alice.graveyard(dart)
        alice.casts(dart, target = "bob", choosing = listOf("Mountain"))
        resolveAll()
        expect {
            bob.life shouldBe 19
            dart.zone shouldBe Zone.Exile
            "Mountain".zone shouldBe Zone.Graveyard
        }
    }

    @Test
    fun flashbackBySacrificeNeedsAMountain() = scenario {
        alice.battlefield("Forest")
        alice.graveyard(dart)
        assertFailsWith<IllegalArgumentException> { alice.casts(dart, target = "bob") }
    }
}
