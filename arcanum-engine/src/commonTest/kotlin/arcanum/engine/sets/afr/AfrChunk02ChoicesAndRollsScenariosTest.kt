package arcanum.engine.sets.afr

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * AFR chunk 02: die rolls with results tables (CR 706.3), "choose target …", half the creatures a player controls, playing the top card of
 * an opponent's library and X in a modal enters trigger. Invented cards with the real cards' oracle text.
 */
class AfrChunk02ChoicesAndRollsScenariosTest {
    private val ogre = Cards.invent("Tusked Lowland Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val ox = Cards.invent("Plodding Field Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val pup = Cards.invent("Bristle Pup", "{1}", "Creature — Dog", "", "1/1")
    private val scout = Cards.invent("Mossback Scout", "{G}", "Creature — Elf Scout", "", "1/1")
    private val zap = Cards.invent("Quick Ember Zap", "{R}", "Instant", "Quick Ember Zap deals 2 damage to any target.")
    private val viper = Cards.invent("Lurking Fen Viper", "{1}{G}", "Creature — Snake", "Flash", "2/1")
    private val stalker = Cards.invent("Withered Stalker", "{2}{B}", "Creature — Zombie", "", "3/2")

    private val gift = Cards.invent("Gift of Coercion", "{2}{U}", "Sorcery", """
        Choose target creature an opponent controls, then roll a d20.
        1—9 | Return it to its owner's hand.
        10—19 | Its owner puts it on their choice of the top or bottom of their library.
        20 | Gain control of it until the end of your next turn.
    """.trimIndent())
    private val spellweaver = Cards.invent("Psionic Spellweaver", "{4}{U}", "Creature — Human Elf Shaman Sorcerer", """
        Psionic Spells — When this creature enters, choose target instant or sorcery card in your graveyard, then roll a d20.
        1—9 | You may put that card on top of your library.
        10—20 | Return that card to your hand.
    """.trimIndent(), "3/4")
    private val probe = Cards.invent("Probe for Snares", "{1}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it. Exile that card. If an instant card or a card with flash is exiled this way, they lose 1 life. Otherwise, you lose 1 life.")
    private val scatter = Cards.invent("Scatter the Company", "{3}{U}{U}", "Sorcery",
        "Choose target player. Return half the creatures they control to their owner's hand, rounded up.")
    private val zanthrax = Cards.invent("Zanthrax, Guild Overlord", "{4}{U}{B}", "Legendary Creature — Beholder",
        "At the beginning of your upkeep, choose target opponent. Until end of turn, that player can't cast spells, you may look at the top card of their library any time, you may play the top card of their library, and you may spend mana as though it were mana of any color to cast spells this way.",
        "5/6")
    private val vorcath = Cards.invent("Vorcath, Lord of Undeath", "{X}{2}{B}{R}", "Legendary Creature — Demon", """
        Flying, trample
        When Vorcath enters, choose one —
        • Each other creature gets -X/-X until end of turn. You lose X life.
        • Return up to X target creature cards with total mana value X or less from your graveyard to the battlefield. They gain haste until end of turn.
    """.trimIndent(), "5/3")

    private fun scenarioWithGift(roll: Int, block: arcanum.engine.scenario.Scenario.() -> Unit) = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(gift)
        alice.library("Island", "Island")
        bob.battlefield(ogre)
        bob.library("Forest", "Forest")
        random(Answer.DieRolls(listOf(roll)))
        alice.casts(gift, target = ogre)
        resolve()
        block()
    }

    // CR 706.3a: 1—9 returns it to its owner's hand
    @Test
    fun giftReturnsTheCreatureOnALowRoll() = scenarioWithGift(9) {
        expect { bob.hand has ogre; alice.graveyard has gift }
    }

    // CR 706.3a: 10—19; CR 608.2d: its owner chooses the bottom of their library
    @Test
    fun giftLetsTheOwnerChooseTopOrBottomOnAMiddleRoll() = scenarioWithGift(10) {
        assertEquals(bob.id, decision<Decision.ChooseOption>().player)
        option("bottom")
        expect { bob.library.names.last() shouldBe ogre; bob.library.size shouldBe 3 }
    }

    // CR 706.3a: exactly 20; CR 611.2a: control lasts through Alice's next turn, so it is still hers in Bob's turn
    @Test
    fun giftTakesControlOnTwenty() = scenarioWithGift(20) {
        expect { ogre.controller shouldBe alice.id }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { ogre.controller shouldBe alice.id }
    }

    // CR 706.3a, 603.3d: the target chosen as it triggers; 1—9: Alice may put it on top of her library
    @Test
    fun spellweaverPutsTheCardOnTopOnALowRoll() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(spellweaver)
        alice.graveyard(zap, ox)
        random(Answer.DieRolls(listOf(4)))
        alice.casts(spellweaver)
        resolve()
        targetsIfAsked(zap)
        resolveAll()
        answer(Answer.YesNo(true))
        expect { alice.library.names.first() shouldBe zap; alice.graveyard has ox }
    }

    // CR 706.3a: 10—20 returns it to Alice's hand
    @Test
    fun spellweaverReturnsTheCardOnAHighRoll() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(spellweaver)
        alice.graveyard(zap)
        random(Answer.DieRolls(listOf(17)))
        alice.casts(spellweaver)
        resolve()
        targetsIfAsked(zap)
        resolveAll()
        expect { alice.hand has zap }
    }

    private fun probing(chosen: String, block: arcanum.engine.scenario.Scenario.() -> Unit) = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(probe)
        bob.hand(zap, viper, ox, "Forest")
        alice.casts(probe, target = "bob")
        resolve()
        alice.chooses(chosen)
        block()
    }

    // CR 400.7, 608.2c: an instant exiled this way: the opponent loses 1 life
    @Test
    fun probeExilingAnInstantCostsTheOpponentLife() = probing(zap) {
        expect { bob.exile has zap; bob.life shouldBe 19; alice.life shouldBe 20 }
    }

    // CR 702.8a: a card with flash counts too, judged in exile
    @Test
    fun probeExilingACardWithFlashCostsTheOpponentLife() = probing(viper) {
        expect { bob.exile has viper; bob.life shouldBe 19; alice.life shouldBe 20 }
    }

    // CR 608.2c: "Otherwise": any other card, Alice loses 1 life
    @Test
    fun probeExilingAnythingElseCostsAliceLife() = probing(ox) {
        expect { bob.exile has ox; bob.life shouldBe 20; alice.life shouldBe 19 }
    }

    // CR 107.1a: half of three, rounded up, is two; CR 608.2d: Alice, the spell's controller, chooses which of Carol's creatures
    @Test
    fun scatterReturnsHalfTheTargetPlayersCreaturesRoundedUp() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(scatter)
        bob.battlefield(stalker)
        carol.battlefield(ogre, ox, pup)
        alice.casts(scatter, target = "carol")
        resolve()
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses(ogre, pup)
        expect {
            carol.hand has ogre
            carol.hand has pup
            carol.battlefield has ox
            bob.battlefield has stalker
        }
    }

    // CR 305.1, 601.2a: Alice casts the top card of Carol's library, the opponent she chose (of two), paying for {R} with an Island
    // (CR 609.4b); the spell goes to its owner's graveyard (CR 404.1)
    @Test
    fun zanthraxCastsFromTheChosenOpponentsLibraryWithAnyColor() = scenario(players = 3) {
        alice.battlefield(zanthrax, "Island")
        alice.library("Island", "Island")
        bob.library("Forest", "Forest")
        carol.library("Forest", zap, "Forest")
        bob.hand(zap)
        carol.hand(scout)
        carol.battlefield("Forest")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
        assertTrue(ways.isNotEmpty(), "Alice may cast the top card of Carol's library")
        alice.casts(zap, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            carol.graveyard has zap
        }
    }

    // CR 107.3m: X of the enters trigger's mode is the X Vorcath was cast with (2): the other creatures get -2/-2 and Alice loses 2 life
    @Test
    fun vorcathShrinksOtherCreaturesByTheXItWasCastWith() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain", "Mountain", "Mountain")
        alice.hand(vorcath)
        bob.battlefield(ox, ogre)
        alice.casts(vorcath, x = 2)
        resolve()
        modes(0)
        resolveAll()
        expect {
            bob.graveyard has ox
            ogre.toughness shouldBe 1
            vorcath.power shouldBe 5
            alice.life shouldBe 18
        }
    }

    // CR 107.3m, 601.2c: up to X (2) targets with total mana value 2 or less; CR 400.7: the returned creatures gain haste
    @Test
    fun vorcathReturnsUpToXCreatureCardsWithTotalManaValueX() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Mountain", "Mountain", "Mountain")
        alice.hand(vorcath)
        alice.graveyard(pup, scout, stalker)
        alice.casts(vorcath, x = 2)
        resolve()
        modes(1)
        val slot = decision<Decision.Targets>()
        assertEquals(2, slot.max)
        answer(Answer.Targets(listOf(target(pup), target(scout))))
        resolveAll()
        expect {
            alice.battlefield has pup
            alice.battlefield has scout
            alice.graveyard has stalker
            pup hasKeyword Keyword.Haste.kind
        }
    }
}
