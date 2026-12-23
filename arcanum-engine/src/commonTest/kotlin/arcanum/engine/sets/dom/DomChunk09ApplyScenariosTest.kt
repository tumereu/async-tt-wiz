package arcanum.engine.sets.dom

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * The DOM cards of chunk 09 that give the engine something new, played: the invented names carry the oracle text of Blessing of Belzenlok,
 * Charge, Run Amok, Sanctum Spirit and Thallid Omnivore (the chunk's other pumps and grants play exactly as earlier sets' scenarios).
 */
class DomChunk09ApplyScenariosTest {
    private val favor = Cards.invent("Hollow Lord's Favor", "{B}", "Instant",
        "Target creature gets +2/+1 until end of turn. If it's legendary, it also gains lifelink until end of turn.")
    private val rally = Cards.invent("Rally Horn Blast", "{W}", "Instant", "Creatures you control get +1/+1 until end of turn.")
    private val fervor = Cards.invent("Stampede Fervor", "{1}{R}", "Instant", "Target attacking creature gets +3/+3 and gains trample until end of turn.")
    private val shade = Cards.invent("Vaultkeeper Shade", "{3}{W}", "Creature — Spirit", """
        Lifelink
        Discard a historic card: Vaultkeeper Shade gains indestructible until end of turn. (Artifacts, legendaries, and Sagas are historic.)
    """.trimIndent(), "3/2")
    private val thallid = Cards.invent("Rotgut Thallid", "{3}{B}", "Creature — Fungus",
        "{1}, Sacrifice another creature: Rotgut Thallid gets +2/+2 until end of turn. If a Saproling was sacrificed this way, you gain 2 life.", "3/3")
    private val sprout = Cards.invent("Wiltcap Sprout", "{G}", "Creature — Saproling", "", "1/1")
    private val mule = Cards.invent("Brindle Mule", "{1}{G}", "Creature — Beast", "", "3/3")
    private val sage = Cards.invent("Fenwick Sage", "{1}{U}", "Creature — Human Wizard", "", "2/2")
    private val crown = Cards.invent("Ysolde's Crown", "{1}", "Legendary Artifact", "")
    private val baron = Cards.invent("Ysolde, Baron of Kalvar", "{1}{W}", "Legendary Creature — Human Knight", "", "2/2")
    private val blast = Cards.invent("Kalvar Firebolt", "{R}", "Instant", "Kalvar Firebolt deals 3 damage to any target.")

    // CR 608.2h, 702.15a: the legendary target gets +2/+1 and lifelink, so its 4 combat damage gains its controller 4 life (CR 702.15b)
    @Test
    fun favorGivesALegendaryCreatureLifelink() = scenario {
        alice.battlefield("Swamp", baron)
        alice.hand(favor)
        alice.casts(favor, target = baron)
        resolveAll()
        expect {
            baron.power shouldBe 4
            baron.toughness shouldBe 3
            baron hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(baron)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 16
            alice.life shouldBe 24
        }
    }

    // CR 608.2h: a nonlegendary target gets only +2/+1
    @Test
    fun favorGivesANonlegendaryCreatureNoLifelink() = scenario {
        alice.battlefield("Swamp", mule)
        alice.hand(favor)
        alice.casts(favor, target = mule)
        resolveAll()
        expect {
            mule.power shouldBe 5
            mule.toughness shouldBe 4
            mule lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 611.2c, 109.4: only the creatures the caster controls get +1/+1, not those of either opponent (3 players)
    @Test
    fun rallyPumpsOnlyYourCreatures() = scenario(players = 3) {
        alice.battlefield("Plains", mule, sage)
        bob.battlefield(sprout)
        carol.battlefield(baron)
        alice.hand(rally)
        alice.casts(rally)
        resolveAll()
        expect {
            mule.power shouldBe 4
            sage.toughness shouldBe 3
            sprout.power shouldBe 1
            baron.power shouldBe 2
        }
    }

    // CR 115.1, 601.2c: with no attacking creature there is no legal target
    @Test
    fun fervorNeedsAnAttackingCreature() = scenario {
        alice.battlefield("Mountain", "Mountain", mule)
        alice.hand(fervor)
        assertFailsWith<IllegalArgumentException> { alice.casts(fervor, target = mule) }
    }

    // CR 613.4c, 702.19b: the blocked attacker becomes 6/6 with trample, so 4 of its damage goes past the 2/2 blocker to the player
    @Test
    fun fervorTramplesOverTheBlocker() = scenario {
        alice.battlefield("Mountain", "Mountain", mule)
        bob.battlefield(sage)
        alice.hand(fervor)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(mule)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sage to mule)
        alice.casts(fervor, target = mule)
        resolveAll()
        expect { mule.power shouldBe 6 }
        allPass()
        divideAsSuggested()
        allPass()
        expect {
            sage.zone shouldBe Zone.Graveyard
            bob.life shouldBe 16
        }
    }

    // CR 602.2, 700.6: discarding a legendary artifact card pays the cost; indestructible keeps it alive through lethal damage (CR 702.12b)
    @Test
    fun shadeDiscardsAHistoricCardToBecomeIndestructible() = scenario {
        alice.battlefield(shade)
        bob.battlefield("Mountain")
        alice.hand(crown)
        bob.hand(blast)
        alice.activates(shade)
        resolveAll()
        expect {
            alice.graveyard has crown
            shade hasKeyword Keyword.Indestructible.kind
        }
        alice.passes()
        bob.casts(blast, target = shade)
        resolveAll()
        expect { shade.zone shouldBe Zone.Battlefield }
    }

    // CR 700.6, 602.2b: a nonhistoric card can't pay the cost
    @Test
    fun shadeCantDiscardANonhistoricCard() = scenario {
        alice.battlefield(shade)
        alice.hand(mule)
        assertFailsWith<IllegalArgumentException> { alice.activates(shade) }
    }

    // CR 608.2h: the sacrificed creature was a Saproling, so +2/+2 and 2 life
    @Test
    fun thallidGainsLifeForASaproling() = scenario {
        alice.battlefield("Swamp", thallid, sprout, mule)
        alice.activates(thallid, choosing = listOf(sprout))
        resolveAll()
        expect {
            sprout.zone shouldBe Zone.Graveyard
            thallid.power shouldBe 5
            alice.life shouldBe 22
        }
    }

    // CR 608.2h: another creature sacrificed gives +2/+2 and no life
    @Test
    fun thallidGainsNoLifeForAnotherCreature() = scenario {
        alice.battlefield("Swamp", thallid, sprout, mule)
        alice.activates(thallid, choosing = listOf(mule))
        resolveAll()
        expect {
            mule.zone shouldBe Zone.Graveyard
            thallid.toughness shouldBe 5
            alice.life shouldBe 20
        }
    }
}
