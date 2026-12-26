package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals

/** AKH chunk 09, played: twice as many tokens, one -1/-1 counter fewer, and permanents that enter tapped. */
class AkhChunk09ReplacementScenariosTest {
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val pilgrimage = Cards.invent("Twinned Pilgrimage", "{3}{W}", "Enchantment",
        "If an effect would create one or more tokens under your control, it creates twice that many of those tokens instead.")
    private val balm = Cards.invent("Balm Vizier", "{1}{W}", "Creature — Human Cleric",
        "If one or more -1/-1 counters would be put on a creature you control, that many -1/-1 counters minus one are put on it instead.", "2/1")
    private val jackal = Cards.invent("Duskroad Jackal", "{B}", "Creature — Zombie Jackal", """
        This creature enters tapped.
        {2}{B}: Return this card from your graveyard to the battlefield. Activate only as a sorcery and only if you have one or fewer cards in hand.
    """, "2/1")
    private val fen = Cards.invent("Scorched Fen Road", null, "Land", """
        This land enters tapped.
        {T}: Add {B} or {R}.
    """)

    private val acolyte = Cards.invent("Akh09 Acolyte", "{1}{W}", "Creature — Human Cleric", "Embalm {W}", "2/2")
    private val levy = Cards.invent("Akh09 Levy", "{W}", "Sorcery", "Each player creates a 1/1 white Warrior creature token.")
    private val beastCall = Cards.invent("Akh09 Beast Call", "{G}", "Instant",
        "Destroy target creature. Its controller creates a 3/3 green Beast creature token.")
    private val ox = Cards.invent("Akh09 Ox", "{2}{W}", "Creature — Ox", "", "1/6")
    private val yak = Cards.invent("Akh09 Yak", "{2}{W}", "Creature — Ox", "", "1/6")
    private val auroch = Cards.invent("Akh09 Auroch", "{2}{W}", "Creature — Ox", "", "1/6")
    private val blight = Cards.invent("Akh09 Blight", "{B}", "Sorcery", "Put two -1/-1 counters on each creature.")
    private val dart = Cards.invent("Akh09 Dart", "{B}", "Instant", "Put a -1/-1 counter on target creature.")
    private val biter = Cards.invent("Akh09 Biter", "{B}", "Creature — Imp", """
        Wither
        {T}: This creature deals 3 damage to target creature.
    """, "1/1")
    private val husk = Cards.invent("Akh09 Husk", "{B}", "Creature — Zombie", "This creature enters with two -1/-1 counters on it.", "4/4")
    private val nest = Cards.invent("Akh09 Nest", "{G}", "Enchantment",
        "Whenever you put one or more -1/-1 counters on a creature, create a 1/1 green Snake creature token with deathtouch.")
    private val swell = Cards.invent("Akh09 Swell", "{G}", "Enchantment",
        "If an effect would put one or more counters on a permanent you control, it puts twice that many of those counters on that permanent instead.")

    /** Whether [player] may activate an ability of [name] now. */
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // CR 614.16, 702.128a: embalm's effect creates the token, so it creates two; the card is exiled once, as the cost
    @Test
    fun embalmCreatesTwoTokens() = scenario {
        alice.battlefield(pilgrimage, "Plains")
        alice.graveyard(acolyte)
        alice.activates(acolyte)
        resolveAll()
        expect {
            tokens(acolyte).size shouldBe 2
            alice.exile has acolyte
        }
    }

    // CR 614.1a, 614.5, 616.1f: each player's own Pilgrimages double only the tokens created under that player's control: Alice's two make
    // four, Bob has none and gets one, Carol's one makes two
    @Test
    fun onlyTokensUnderItsControllersControlAreDoubled() = scenario(players = 3) {
        alice.battlefield(pilgrimage, pilgrimage, "Plains")
        carol.battlefield(pilgrimage)
        alice.hand(levy)
        alice.casts(levy)
        resolveAll()
        val controllers = tokens("Warrior Token").map { state.obj(it)!!.controller }
        assertEquals(4, controllers.count { it == alice.id })
        assertEquals(1, controllers.count { it == bob.id })
        assertEquals(2, controllers.count { it == carol.id })
    }

    // CR 614.1a, 111.2: Bob's spell has Alice create the token, under her control: her Pilgrimage doubles it, whoever controls the effect
    @Test
    fun anOpponentsEffectCreatesTwiceAsManyForYou() = scenario {
        alice.battlefield(pilgrimage, ox)
        bob.battlefield("Forest")
        bob.hand(beastCall)
        turn(number = 2, active = bob)
        bob.casts(beastCall, target = ox)
        resolveAll()
        expect { tokens("Beast Token").size shouldBe 2 }
    }

    // CR 614.1a: one fewer on each creature its controller controls, itself included; the other players' creatures get them all
    @Test
    fun eachOfYourCreaturesGetsOneCounterFewer() = scenario(players = 3) {
        alice.battlefield(balm, ox)
        bob.battlefield(yak, "Swamp")
        carol.battlefield(auroch)
        bob.hand(blight)
        turn(number = 2, active = bob)
        bob.casts(blight)
        allPass()
        expect {
            ox.counters(m1m1) shouldBe 1
            yak.counters(m1m1) shouldBe 2
            auroch.counters(m1m1) shouldBe 2
            alice.graveyard has balm
        }
    }

    // CR 614.5, 616.1f, 702.80a: wither's three counters less one for each of two Viziers
    @Test
    fun twoViziersTakeTwoFromWithersCounters() = scenario {
        alice.battlefield(balm, balm, ox)
        bob.battlefield(biter)
        turn(number = 2, active = bob)
        bob.activates(biter, target = ox)
        resolveAll()
        expect {
            ox.counters(m1m1) shouldBe 1
            ox.toughness shouldBe 5
        }
    }

    // CR 614.6: one counter less one is none: nothing is put, so Bob's "whenever you put one or more -1/-1 counters" doesn't trigger;
    // on his own creature it does
    @Test
    fun noCounterIsPutAndNothingTriggers() = scenario {
        alice.battlefield(balm, ox)
        bob.battlefield(nest, yak, "Swamp", "Swamp")
        bob.hand(dart, dart)
        turn(number = 2, active = bob)
        bob.casts(dart, target = ox)
        resolveAll()
        expect {
            ox.counters(m1m1) shouldBe 0
            tokens("Snake Token").size shouldBe 0
        }
        bob.casts(dart, target = yak)
        resolveAll()
        expect {
            yak.counters(m1m1) shouldBe 1
            tokens("Snake Token").size shouldBe 1
        }
    }

    // CR 122.6, 614.1c: counters a creature enters with are put on it too
    @Test
    fun aCreatureEntersWithOneCounterFewer() = scenario {
        alice.battlefield(balm, "Swamp")
        alice.hand(husk)
        alice.casts(husk)
        resolveAll()
        expect {
            husk.counters(m1m1) shouldBe 1
            husk.power shouldBe 3
        }
    }

    /** Bob's Blight puts two counters on Alice's Ox while she controls a Vizier and "twice that many"; [first] is the one she applies first. */
    private fun countersWhenAppliedFirst(first: String, expected: Int) = scenario {
        alice.battlefield(balm, swell, ox)
        bob.battlefield("Swamp")
        bob.hand(blight)
        turn(number = 2, active = bob)
        bob.casts(blight)
        allPass()
        var asked = 0
        while (pending is Decision.ChooseReplacement) {
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            answer(Answer.Replacement(choice.options.first { it.source == card(first) }.index))
            asked++
        }
        assertEquals(2, asked, "asked for the Vizier and for the Ox")
        expect { ox.counters(m1m1) shouldBe expected }
    }

    // CR 616.1e: the affected creature's controller chooses the order: (2 - 1) x 2
    @Test
    fun oneFewerThenTwice() = countersWhenAppliedFirst(balm, expected = 2)

    // CR 616.1e: 2 x 2 - 1
    @Test
    fun twiceThenOneFewer() = countersWhenAppliedFirst(swell, expected = 3)

    // CR 614.1d, 110.5b: it enters tapped when cast; CR 113.6m: its ability doesn't function on the battlefield
    @Test
    fun jackalEntersTappedAndCantBeReturnedFromTheBattlefield() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(jackal)
        alice.casts(jackal)
        resolveAll()
        expect { jackal.tapped shouldBe true }
        assertEquals(false, canActivate(alice, jackal))
    }

    // CR 113.6m, 602.5d, 614.1d: activated from the graveyard with one card in hand, it returns tapped
    @Test
    fun jackalReturnsTappedWithOneCardInHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(jackal)
        alice.hand(ox)
        assertEquals(true, canActivate(alice, jackal))
        alice.activates(jackal)
        resolveAll()
        expect {
            alice.battlefield has jackal
            jackal.tapped shouldBe true
        }
    }

    // CR 602.5b: not with two cards in hand
    @Test
    fun jackalStaysWithTwoCardsInHand() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(jackal)
        alice.hand(ox, yak)
        assertEquals(false, canActivate(alice, jackal))
    }

    // CR 602.5d, 307.1: only in its owner's main phase with an empty Stack
    @Test
    fun jackalReturnsOnlyAsASorcery() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", ox)
        alice.graveyard(jackal)
        alice.hand(dart)
        assertEquals(true, canActivate(alice, jackal))
        alice.casts(dart, target = ox)
        assertEquals(false, canActivate(alice, jackal))
        resolveAll()
        assertEquals(true, canActivate(alice, jackal))
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(false, canActivate(alice, jackal))
    }

    // CR 614.1d, 605.3b: played, it enters tapped and gives no mana this turn; untapped in its controller's next untap step it adds the
    // chosen one of its two colors
    @Test
    fun landEntersTappedAndGivesManaFromTheNextTurn() = scenario {
        libraries()
        alice.hand(fen)
        alice.plays(fen)
        expect { fen.tapped shouldBe true }
        assertEquals(false, canActivate(alice, fen))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { fen.tapped shouldBe false }
        alice.activates(fen, color = Color.Red)
        expect { fen.tapped shouldBe true }
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
    }
}
