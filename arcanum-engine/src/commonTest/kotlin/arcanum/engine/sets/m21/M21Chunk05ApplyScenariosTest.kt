package arcanum.engine.sets.m21

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** Chunk 5 of M21: until-end-of-turn gifts, a sacrifice-or-not pump, loyalty abilities counting creatures, a hand-discarding delayed trigger,
 * gain control with mana of one colour. */
class M21Chunk05ApplyScenariosTest {
    private val gift = Cards.invent("Witch's Boon", "{B}", "Instant",
        "Target creature gets +1/+1 and gains your choice of deathtouch or lifelink until end of turn.")
    private val warlord = Cards.invent("Corsair Warlord", "{1}{B}{R}", "Creature — Orc Pirate",
        "At the beginning of combat on your turn, you may sacrifice another creature. If you do, this creature gets +2/+2 and gains trample until end of turn.", "3/3")
    private val garruk = Cards.invent("Garruk, Wild Warden", "{2}{G}{G}", "Legendary Planeswalker — Garruk", """
        [+1]: Up to one target creature gets +3/+3 and gains trample until end of turn.
        [−2]: Create a 3/3 green Beast creature token. Then if an opponent controls more creatures than you, put a loyalty counter on Garruk.
        [−7]: You get an emblem with "At the beginning of your end step, you may search your library for a creature card, put it onto the battlefield, then shuffle."
    """.trimIndent(), loyalty = "4")
    private val sentinel = Cards.invent("Nomad Sentinel", "{2}{R}", "Legendary Creature — Human Shaman", """
        Haste
        {1}: Another target creature with power 2 or less can't be blocked this turn.
        {1}{R}, {T}, Discard your hand: Until end of turn, whenever a creature you control with power 2 or less deals combat damage to a player, draw a card.
    """.trimIndent(), "2/3")
    private val bargain = Cards.invent("Hostile Bargain", "{3}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Add two mana of any one color.")
    private val savior = Cards.invent("Devoted Hound", "{W}", "Creature — Dog",
        "Sacrifice this creature: Another target creature you control gains indestructible until end of turn.", "1/1")

    // CR 608.2d: the choice is made as the spell resolves; only the chosen keyword is gained, the +1/+1 applies either way
    @Test
    fun boonGivesTheChosenKeywordOnly() = scenario {
        alice.battlefield("Swamp", Plain.bear)
        alice.hand(gift)
        alice.casts(gift, target = Plain.bear)
        playOut(options = listOf("lifelink"))
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear hasKeyword Keyword.Lifelink.kind
            Plain.bear lacksKeyword Keyword.Deathtouch.kind
        }
    }

    // CR 701.21a (sacrifice), 608.2c: sacrificing another creature you control pumps; opponents' creatures are never offered, so the only choice is made for you
    @Test
    fun warlordSacrificesOneOfItsControllersCreatures() = scenario(players = 3) {
        alice.battlefield(warlord, Plain.elf)
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        advanceTo(TurnStep.BeginningOfCombat)
        allPass()
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            warlord.power shouldBe 5
            warlord.toughness shouldBe 5
            warlord hasKeyword Keyword.Trample.kind
            Plain.bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2c: nothing else of its controller's to sacrifice, so no pump
    @Test
    fun warlordAloneGetsNoPumpEvenWithOpposingCreatures() = scenario {
        alice.battlefield(warlord)
        bob.battlefield(Plain.bear)
        advanceTo(TurnStep.BeginningOfCombat)
        playOut(Plain.bear)
        expect {
            warlord.power shouldBe 3
            Plain.bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 606.4, 608.2c: an opponent controlling more creatures than you (counting the new token) refunds the loyalty; any one of three players
    @Test
    fun garrukRefundsLoyaltyWhenAnyOpponentHasMoreCreatures() = scenario(players = 3) {
        alice.battlefield(garruk, counters = listOf(CounterKind.Loyalty to 4))
        carol.battlefield(Plain.bear, Plain.ogre)
        alice.activates(garruk, ability = 1)
        resolveAll()
        expect {
            alice.battlefield has "Beast Token"
            garruk.counters(CounterKind.Loyalty) shouldBe 3
        }
    }

    // CR 608.2c: an opponent with as many creatures as you (the token counts) doesn't refund
    @Test
    fun garrukKeepsTheCostWhenNoOpponentHasMore() = scenario(players = 3) {
        alice.battlefield(garruk, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        alice.activates(garruk, ability = 1)
        resolveAll()
        expect { garruk.counters(CounterKind.Loyalty) shouldBe 2 }
    }

    // CR 606.4: the +1 gives the target +3/+3 and trample; "up to one" target
    @Test
    fun garrukPlusOnePumpsATarget() = scenario {
        alice.battlefield(garruk, Plain.bear, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(garruk, ability = 0, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear hasKeyword Keyword.Trample.kind
            garruk.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 114.1, 114.4, 701.23: the emblem searches at each of its controller's end steps
    @Test
    fun garrukEmblemPutsACreatureOntoTheBattlefieldAtTheEndStep() = scenario {
        alice.battlefield(garruk, counters = listOf(CounterKind.Loyalty to 7))
        alice.library(Plain.giant, "Island", "Island")
        alice.activates(garruk, ability = 2)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut(Plain.giant)
        expect { Plain.giant.zone shouldBe Zone.Battlefield }
    }

    // CR 603.7c, 120.2: the delayed trigger fires for a small creature dealing combat damage to a player, not a bigger one; the hand is discarded
    @Test
    fun sentinelDrawsOnlyForSmallCreaturesDealingCombatDamage() = scenario {
        alice.battlefield("Mountain", "Mountain", sentinel, Plain.bear, Plain.ogre)
        alice.hand(Plain.study, Plain.heal)
        libraries()
        alice.activates(sentinel, ability = 1)
        resolveAll()
        expect { alice.hand.size shouldBe 0 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, Plain.ogre)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 611.2b, 110.2, 106.1b, 702.10: gain control, untap, haste, then two mana of one colour as it resolves
    @Test
    fun bargainTakesTheCreatureAndAddsTwoManaOfOneColor() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.ogre, tapped = true)
        alice.hand(bargain)
        alice.casts(bargain, target = Plain.ogre)
        resolveAll()
        answer(Answer.ColorChoice(Color.Red))
        resolveAll()
        expect {
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste.kind
            alice.pool.size shouldBe 2
            alice.pool.all { it.color == Color.Red } shouldBe true
        }
    }

    // CR 702.12b, 602.2: the sacrificed Hound's ability gives another creature indestructible; destroy then leaves it
    @Test
    fun houndKeepsAnotherCreatureFromBeingDestroyed() = scenario {
        alice.battlefield("Swamp", savior, Plain.bear)
        alice.hand(Plain.doom)
        alice.activates(savior, target = Plain.bear)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            savior.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Battlefield
        }
    }
}
