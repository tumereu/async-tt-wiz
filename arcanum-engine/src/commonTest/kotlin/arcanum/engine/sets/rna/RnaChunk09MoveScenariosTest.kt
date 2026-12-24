package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** RNA chunk 09, played: a sacrifice of the target player's creature with the greatest power gaining life equal to its power as it last
 * existed (and the target player choosing among tied ones); a planeswalker's ultimate gaining the number of cards it was told to deal as damage
 * when the damage is prevented or doubled, and when it died paying the ability's cost; a flicker of a borrowed creature returning it to its
 * owner with first strike; a graveyard shuffled into its library before you draw; both modes of a one-or-both spell on the same creature.
 * Bring to Trial, Carrion Imp, Grotesque Demise, Junktroller, Regenesis, Scrabbling Claws and Warrant // Warden are mechanically the same as
 * tested cards (parser tests in RnaChunk09MoveTest; SPM, M20, SOS, TDM, FIN, ISD and RTR scenarios). */
class RnaChunk09MoveScenariosTest {
    private val loyalty = CounterKind.Loyalty
    private val consume = Cards.inventFaces("Split",
        face("Rna09 Grave Blessing", "{1}{W/B}", "Instant", "Exile target card from a graveyard.\nDraw a card.", null, null, null),
        face("Rna09 Engorge", "{2}{W}{B}", "Sorcery",
            "Target player sacrifices a creature with the greatest power among creatures they control. You gain life equal to its power.", null, null, null))
    private val vessa = Cards.invent("Vessa, Orzhov Claimant", "{1}{W}{B}", "Legendary Planeswalker — Kaya", """
        [+1]: Exile up to two target cards from a single graveyard. You gain 2 life if at least one creature card was exiled this way.
        [−1]: Exile target nonland permanent with mana value 1 or less.
        [−5]: Vessa deals damage to target player equal to the number of cards that player owns in exile and you gain that much life.
    """.trimIndent(), loyalty = "3")
    private val gateway = Cards.invent("Rna09 Arbiter's Gateway", "{1}{W}", "Instant",
        "Exile target creature you control, then return that card to the battlefield under its owner's control. It gains first strike until end of turn.")
    private val rinse = Cards.invent("Rna09 Memory Rinse", "{2}{U}", "Sorcery", "Target player shuffles their graveyard into their library.\nDraw a card.")
    private val undertow = Cards.invent("Rna09 Churning Undertow", "{5}{U}", "Sorcery", """
        Choose one or both —
        • Put target creature on top of its owner's library.
        • Return target creature to its owner's hand.
    """.trimIndent())
    private val surge = Cards.invent("Rna09 Surge of Sinew", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val seizure = Cards.invent("Rna09 Sudden Seizure", "{R}", "Sorcery", "Gain control of target creature until end of turn.")
    private val aegis = Cards.invent("Rna09 Warding Aegis", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")
    private val fury = Cards.invent("Rna09 Twinned Fury", "{2}{R}", "Enchantment",
        "If a source you control would deal damage to a permanent or player, it deals double that damage to that permanent or player instead.")
    private val bear = Cards.invent("Rna09 Ridge Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Rna09 Ridge Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val cliffOgre = Cards.invent("Rna09 Cliff Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val titan = Cards.invent("Rna09 Tusk Titan", "{5}{G}", "Creature — Boar", "", "6/6")

    // CR 701.21a, 608.2h: Carol sacrifices her creature with the greatest power, the pumped 5/5 (not Bob's 6/6: among creatures she controls),
    // and Alice gains 5, its power as it last existed on the battlefield (the card in the graveyard is a 2/2)
    @Test
    fun consumeGainsTheSacrificedCreaturesPowerAsItLastExisted() = scenario(players = 3) {
        alice.battlefield("Forest", "Plains", "Swamp", "Plains", "Swamp")
        alice.hand(surge, consume)
        bob.battlefield(titan)
        carol.battlefield(bear, ogre)
        alice.casts(surge, target = bear)
        resolveAll()
        alice.casts(consume, target = "carol", way = CastWay(face = 1))
        resolveAll()
        expect {
            carol.graveyard has bear
            ogre.zone shouldBe Zone.Battlefield
            titan.zone shouldBe Zone.Battlefield
            alice.life shouldBe 25
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 701.21a, 608.2d: with two creatures tied for the greatest power, the target player chooses which one they sacrifice
    @Test
    fun consumeLetsTheTargetPlayerChooseAmongTiedCreatures() = scenario(players = 3) {
        alice.battlefield("Plains", "Swamp", "Plains", "Swamp")
        alice.hand(consume)
        carol.battlefield(bear, ogre, cliffOgre)
        alice.casts(consume, target = "carol", way = CastWay(face = 1))
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        expect { choice.player shouldBe carol.id }
        carol.chooses(cliffOgre)
        resolveAll()
        expect {
            carol.graveyard has cliffOgre
            ogre.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
            alice.life shouldBe 23
        }
    }

    // CR 608.2h, 615.1a: Bob's damage is prevented, yet Alice gains 3, the number of cards Bob owns in exile (Carol's aren't counted)
    @Test
    fun vessasUltimateGainsTheNumberWhenTheDamageIsPrevented() = scenario(players = 3) {
        alice.battlefield(vessa, counters = listOf(loyalty to 6))
        bob.battlefield(aegis)
        bob.exile("Plains", "Island", "Swamp")
        carol.exile("Plains", "Plains")
        alice.activates(vessa, ability = 2, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.life shouldBe 23
            carol.life shouldBe 20
        }
    }

    // CR 608.2h, 614.1a: the damage is doubled to 6, and Alice gains 3, the number Vessa was told to deal
    @Test
    fun vessasUltimateGainsTheNumberWhenTheDamageIsDoubled() = scenario {
        alice.battlefield(vessa, counters = listOf(loyalty to 6))
        alice.battlefield(fury)
        bob.exile("Plains", "Island", "Swamp")
        alice.activates(vessa, ability = 2, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 14
            alice.life shouldBe 23
        }
    }

    // CR 113.7a, 704.5i: paying −5 leaves Vessa with no loyalty and she dies before the ability resolves; it still resolves, Vessa as she last
    // existed dealing the damage, and Alice gains that much
    @Test
    fun vessasUltimateResolvesAfterSheDiesPayingItsCost() = scenario {
        alice.battlefield(vessa, counters = listOf(loyalty to 5))
        bob.exile("Plains", "Island", "Swamp")
        alice.activates(vessa, ability = 2, target = "bob")
        resolveAll()
        expect {
            vessa.zone shouldBe Zone.Graveyard
            bob.life shouldBe 17
            alice.life shouldBe 23
        }
    }

    // CR 400.7, 110.2: Alice flickers the bear she borrowed from Bob: it returns as a new object under Bob's control, the control effect no
    // longer applying to it, and that new permanent gains first strike (CR 611.2c)
    @Test
    fun gatewayReturnsABorrowedCreatureToItsOwnerWithFirstStrike() = scenario {
        alice.battlefield("Mountain", "Plains", "Plains")
        alice.hand(seizure, gateway)
        bob.battlefield(bear)
        alice.casts(seizure, target = bear)
        resolveAll()
        expect { bear.controller shouldBe alice.id }
        alice.casts(gateway, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.controller shouldBe bob.id
            bear hasKeyword Keyword.FirstStrike.kind
        }
    }

    // CR 701.24a, 608.2c: Alice's graveyard is shuffled into her empty library before she draws, so she draws the Island; CR 608.2n: the
    // sorcery goes to her graveyard only as it finishes resolving, not into the library
    @Test
    fun rinseOnYourselfShufflesYourGraveyardInBeforeYouDraw() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(rinse)
        alice.graveyard("Island")
        alice.casts(rinse, target = "alice")
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.library.size shouldBe 0
            alice.graveyard has rinse
            alice.graveyard.size shouldBe 1
        }
    }

    // CR 701.24a: only the target player's graveyard goes into their own library; you draw from yours
    @Test
    fun rinseOnAnOpponentShufflesOnlyTheirGraveyard() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(rinse)
        alice.library("Plains")
        bob.graveyard("Swamp")
        carol.graveyard("Mountain", "Forest")
        carol.library("Island")
        alice.casts(rinse, target = "carol")
        resolveAll()
        expect {
            carol.graveyard.isEmpty()
            carol.library.size shouldBe 3
            bob.graveyard has "Swamp"
            alice.hand has "Plains"
        }
    }

    // CR 700.2d, 115.3: both modes may target the same creature; CR 400.7, 608.2b: once on top of its owner's library it is a new object, so
    // the second mode returns nothing to Bob's hand
    @Test
    fun undertowsBothModesOnOneCreaturePutItOnTopOnly() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(undertow)
        bob.battlefield(bear)
        bob.library("Forest")
        alice.casts(undertow, modes = listOf(0, 1), targets = listOf(bear, bear))
        resolveAll()
        expect {
            bob.library.size shouldBe 2
            bob.library.names.first() shouldBe bear
            bob.hand lacks bear
        }
    }
}
