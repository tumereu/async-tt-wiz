package arcanum.engine.sets.soi

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Shadows over Innistrad chunk 10 in play: lands that enter tapped, always or unless a card of one of two land types is revealed, a creature
 * that enters tapped, and one that enters with a counter for each Zombie card in the graveyard.
 */
class SoiChunk10ReplacementScenariosTest {
    private val inlet = Cards.invent("Drowned Inlet", null, "Land", """
        As this land enters, you may reveal an Island or Swamp card from your hand. If you don't, this land enters tapped.
        {T}: Add {U} or {B}.
    """)
    private val shallows = Cards.invent("Sedge Shallows", null, "Land — Swamp Forest")
    private val chapel = Cards.invent("Gloomvault Chapel", null, "Land", """
        This land enters tapped.
        {T}: Add {W} or {B}.
    """)
    private val behemoth = Cards.invent("Gravetide Behemoth", "{2}{B}", "Creature — Zombie Giant", """
        This creature enters with a +1/+1 counter on it for each Zombie card in your graveyard.
        Whenever you cast a Zombie spell, create a tapped 2/2 black Zombie creature token.
    """, "2/2")
    private val moan = Cards.invent("Chorus of Moans", "{B}", "Kindred Instant — Zombie", "You gain 1 life.")
    private val call = Cards.invent("Call Up from the Peat", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val mangler = Cards.invent("Sewn Mangler", "{2}{U}", "Creature — Zombie Horror", """
        This creature enters tapped.
        When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
    """, "2/3")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.zombies() = tokens("Zombie Token")

    // CR 614.12a, 701.20b: only the player's own Island and Swamp cards can be revealed, basic or not; the revealed card stays in the hand
    @Test
    fun revealingASwampCardKeepsTheInletUntapped() = scenario {
        alice.hand(inlet, "Island", shallows, "Forest", drudge)
        bob.hand("Swamp")
        alice.plays(inlet)
        assertEquals(setOf(card("Island"), card(shallows)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(shallows)
        expect {
            inlet.tapped shouldBe false
            alice.hand has shallows
            alice.hand.size shouldBe 4
        }
    }

    // CR 614.12a: revealing is optional
    @Test
    fun theInletEntersTappedWhenNothingIsRevealed() = scenario {
        alice.hand(inlet, "Island", "Swamp")
        alice.plays(inlet)
        assertEquals(0, decision<Decision.ChooseObjects>().min)
        chooseNone()
        expect { inlet.tapped shouldBe true }
    }

    @Test
    fun theInletEntersTappedWithNoSuchCardInHand() = scenario {
        alice.hand(inlet, "Forest", drudge)
        alice.battlefield("Island", "Swamp")
        alice.plays(inlet)
        chooseNone()
        expect { inlet.tapped shouldBe true }
    }

    // CR 614.1c, 502.3: it can't pay for anything the turn it is played, and untaps in its controller's next untap step
    @Test
    fun theChapelPaysFromTheNextTurnOn() = scenario {
        alice.hand(chapel, moan)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        alice.plays(chapel)
        expect { chapel.tapped shouldBe true }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { chapel.tapped shouldBe false }
        alice.casts(moan)
        allPass()
        expect {
            chapel.tapped shouldBe true
            alice.life shouldBe 21
        }
    }

    // CR 109.2a: every Zombie card in your graveyard counts, a noncreature one too, and none in another player's; CR 109.2b: cast from the
    // hand, it doesn't see itself being cast, but a later Zombie spell of any type
    @Test
    fun theBehemothCountsZombieCardsAndAnswersZombieSpells() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Swamp" })
        alice.hand(behemoth, moan, call)
        alice.graveyard(drudge, moan, hauler)
        bob.graveyard(drudge)
        alice.casts(behemoth)
        resolveAll()
        expect {
            behemoth.counters(p1p1) shouldBe 2
            behemoth.power shouldBe 4
            behemoth.toughness shouldBe 4
        }
        assertEquals(0, zombies().size)
        alice.casts(moan)
        // the trigger resolves first (CR 603.3b)
        allPass()
        val token = zombies().single()
        assertEquals(true, state.objOrThrow(token).tapped)
        expect { alice.life shouldBe 20 }
        resolveAll()
        // no Zombie spell
        alice.casts(call, target = hauler)
        resolveAll()
        assertEquals(1, zombies().size)
    }

    // CR 614.12, 614.1c: the count is made before it enters, while it is still a Zombie card in the graveyard: it counts itself
    @Test
    fun returnedFromTheGraveyardTheBehemothCountsItself() = scenario {
        alice.battlefield("Swamp")
        alice.hand(call)
        alice.graveyard(behemoth, drudge)
        alice.casts(call, target = behemoth)
        resolveAll()
        expect { behemoth.counters(p1p1) shouldBe 2 }
    }

    // CR 614.1c, 502.3: the Mangler enters tapped and untaps in Alice's next untap step; Carol's creature stays tapped through her next untap
    // step only, whoever's come before
    @Test
    fun theManglerEntersTappedAndHoldsACreatureDown() = scenario(players = 3) {
        alice.battlefield(*Array(3) { "Island" }, hauler)
        alice.hand(mangler)
        bob.battlefield(drudge)
        carol.battlefield(fenHeron)
        listOf(alice, bob, carol).forEach { it.library(*Array(4) { "Plains" }) }
        alice.casts(mangler)
        resolveAll()
        expect { mangler.tapped shouldBe true }
        assertEquals(setOf(target(drudge), target(fenHeron)), decision<Decision.Targets>().options.toSet())
        playOut(fenHeron)
        expect {
            fenHeron.tapped shouldBe true
            drudge.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect {
            fenHeron.tapped shouldBe true
            mangler.tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { mangler.tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 6)
        expect {
            fenHeron.tapped shouldBe false
            fenHeron.zone shouldBe Zone.Battlefield
        }
    }
}
