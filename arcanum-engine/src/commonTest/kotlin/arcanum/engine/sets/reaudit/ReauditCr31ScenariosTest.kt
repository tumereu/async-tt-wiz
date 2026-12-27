package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.KeywordAction
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 31, played: exchanges of life (CR 701.12c, g), doubling the power and toughness of several creatures (CR 701.10b),
 * two proliferations as two events (CR 701.34a), monstrosity of a phased-out creature (CR 701.37a) and cards manifested from hands together
 * (CR 701.40e). The cards are invented, with real cards' oracle wording.
 */
class ReauditCr31ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val cub = Cards.invent("Den Cub C31", "{1}{G}", "Creature — Bear", "", "2/2")

    private fun Scenario.libraries(count: Int = 25) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. The life lost in an exchange of life totals (CR 701.12c)

    private val inverter = Cards.invent("Mirrorturn Rogue C31", "{5}{W}{B}", "Creature — Human Villain",
        "When this creature enters, you may exchange life totals with target opponent. If you lost life this way, draw that many cards.", "5/5")
    private val monk = Cards.invent("Lifeward Monk C31", "{3}{W}", "Creature — Human Monk", "If you would gain life, you gain twice that much life instead.", "2/2")
    /** "If an opponent would gain life, that player loses that much life instead." (by hand: the parser doesn't read it) */
    private val blight = Cards.define("Soured Remedy C31", CardDefinition(Layout.Normal, listOf(FaceDefinition("Soured Remedy C31",
        types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(EventPattern.GainLife(PlayerFilter.Opponent),
            instead = Instructions(steps = listOf(Step.Do(Effect.LoseLife(Players.EventPlayer, Value.EventAmount)))))),
            affects = Affected.Objects(Objects.Self)))))))

    private fun Scenario.exchangeWithBob() {
        libraries()
        alice.hand(inverter)
        alice.castsWithoutCosts(inverter)
        playOut("bob")
    }

    // CR 701.12c: Alice loses 10 and draws 10, though Bob's gain is doubled
    @Test
    fun theLifeLostIsCountedNotTheDifference() = scenario(players = 3) {
        bob.battlefield(monk)
        bob.life = 10
        exchangeWithBob()
        assertEquals(10, alice.life)
        assertEquals(30, bob.life)
        assertEquals(10, alice.hand.size)
    }

    // CR 701.12c, 614.1a: Bob's gain is a loss instead: Alice still lost 10
    @Test
    fun theLifeLostIsCountedWhenTheOtherLosesToo() = scenario(players = 3) {
        alice.battlefield(blight)
        bob.life = 11
        exchangeWithBob()
        assertEquals(11, alice.life)
        assertEquals(2, bob.life)
        assertEquals(9, alice.hand.size)
    }

    // CR 701.12c, 614.1a: the life Alice would gain is lost instead: she lost life this way
    @Test
    fun aGainThatBecomesALossIsLifeLost() = scenario(players = 3) {
        bob.battlefield(blight)
        alice.life = 15
        exchangeWithBob()
        assertEquals(10, alice.life)
        assertEquals(15, bob.life)
        assertEquals(5, alice.hand.size)
    }

    // ---- 2. A life total exchanged with the toughness of what is no longer a creature (CR 701.12a, g, 208.3)

    private val sapling = Cards.invent("Sapling of Atonement C31", "{2}{G}", "Creature — Plant", """
        Defender
        {T}: Exchange your life total with this creature's toughness.
    """, "0/13")
    private val gallows = Cards.invent("Gallows Willow C31", "{3}{B}", "Creature — Plant", """
        Defender
        {T}: Exchange target opponent's life total with this creature's toughness.
    """, "0/13")
    private val moonbind = Cards.invent("Sudden Moonbind C31", "{2}{U}", "Enchantment — Aura", """
        Flash
        Enchant creature, land, or planeswalker
        Enchanted permanent is a colorless land with "{T}: Add {C}" and loses all other card types and abilities.
    """)

    // CR 208.3, 701.12a: no toughness, no exchange
    @Test
    fun noExchangeWithALandsToughness() = scenario {
        libraries()
        alice.battlefield(sapling)
        alice.life = 5
        bob.hand(moonbind)
        alice.activates(sapling)
        bob.castsWithoutCosts(moonbind, target = sapling)
        playOut()
        assertEquals(5, alice.life)
        assertEquals(emptyList(), state.effects.values.filter { card(sapling) in it.locked.orEmpty() })
    }

    // CR 208.3, 701.12a: nor does it take an opponent's life
    @Test
    fun anOpponentKeepsTheirLife() = scenario(players = 3) {
        libraries()
        alice.battlefield(gallows)
        alice.hand(moonbind)
        alice.activates(gallows, target = "carol")
        alice.castsWithoutCosts(moonbind, target = gallows)
        playOut()
        assertEquals(20, carol.life)
    }

    // ---- 3. Doubling several creatures (CR 701.10b, 608.2f)

    private val bellow = Cards.invent("Bellow of the Clans C31", "{3}{G}", "Sorcery", "Double the power and toughness of each creature you control until end of turn.")
    private val alpha = Cards.invent("Packmate Alpha C31", "{1}{G}", "Creature — Wolf",
        "This creature gets +2/+2 as long as you control another creature with power 4 or greater.", "1/1")

    // CR 701.10b: X and Y are read as the spell resolves: the Alpha, a 1/1 then, gets +1/+1, and +2/+2 from its own ability
    @Test
    fun everyCreaturesPowerIsReadBeforeAnyIsDoubled() = scenario {
        alice.battlefield(cub, alpha)
        alice.hand(bellow)
        alice.castsWithoutCosts(bellow)
        playOut()
        expect {
            cub.power shouldBe 4
            cub.toughness shouldBe 4
            alpha.power shouldBe 4
            alpha.toughness shouldBe 4
        }
    }

    // ---- 4. Proliferating twice: two events (CR 701.34a, 603.2c)

    private val twin = Cards.invent("Quorvath, Twin Echo C31", "{2}{U}{U}", "Legendary Creature — Phyrexian", "If you would proliferate, proliferate twice instead.", "3/5")
    private val oak = Cards.invent("Burrowmoss Oak C31", "{3}{G}", "Creature — Treefolk",
        "Whenever one or more +1/+1 counters are put on this creature, create a 1/1 green Squirrel creature token.", "1/2")
    private val seep = Cards.invent("Seep Through C31", "{1}{U}", "Sorcery", "Proliferate.")

    private fun Scenario.squirrels() = alice.battlefield.names.count { it == "Squirrel Token" }

    // CR 603.2c: each proliferation's counters trigger it
    @Test
    fun eachProliferationIsAnEvent() = scenario(players = 3) {
        alice.battlefield(twin)
        alice.battlefield(oak, cub, counters = listOf(p1p1 to 1))
        alice.hand(seep)
        alice.castsWithoutCosts(seep)
        playOut(oak, cub)
        expect {
            oak.counters(p1p1) shouldBe 3
            cub.counters(p1p1) shouldBe 3
        }
        assertEquals(2, squirrels())
    }

    // CR 603.2c: one proliferation is one event
    @Test
    fun oneProliferationIsOneEvent() = scenario {
        alice.battlefield(oak, cub, counters = listOf(p1p1 to 1))
        alice.hand(seep)
        alice.castsWithoutCosts(seep)
        playOut(oak, cub)
        assertEquals(1, squirrels())
    }

    // ---- Found along the way: creatures conniving one after another (CR 701.50c)

    private val scheme = Cards.define("Shared Scheme C31", CardDefinition(Layout.Normal, listOf(FaceDefinition("Shared Scheme C31",
        types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.Action(KeywordAction.Connive(
            Objects.Each(ObjectFilter.Type(CardType.Creature)), Value.Fixed(1))))))))))))

    // CR 701.50c, 603.2c: each connives by itself, so its counter is an event of its own
    @Test
    fun eachConniverGetsItsCounterInItsOwnEvent() = scenario {
        val watcher = Cards.invent("Ledger of Growth C31", "{1}{G}", "Enchantment",
            "Whenever you put one or more +1/+1 counters on one or more creatures you control, you gain 1 life.")
        val otter = Cards.invent("Sly Otter C31", "{1}{U}", "Creature — Otter", "", "1/1")
        alice.battlefield(watcher, cub, otter)
        alice.hand(scheme)
        alice.library(cub, cub, "Island")
        alice.castsWithoutCosts(scheme)
        playOut(cub, cub, otter)
        expect {
            cub.counters(p1p1) shouldBe 1
            otter.counters(p1p1) shouldBe 1
            alice.life shouldBe 22
        }
    }

    // ---- 7. Monstrosity of a phased-out creature (CR 701.37a, 702.26b); not a fix: done by an earlier batch

    private val hydra = Cards.invent("Broodcrest Hydra C31", "{3}{G}", "Creature — Hydra", """
        {G}: Monstrosity 3.
        When this creature becomes monstrous, you gain 5 life.
    """, "2/2")
    private val vanish = Cards.invent("Fold Away C31", "{U}", "Instant", "Target creature phases out.")

    @Test
    fun aPhasedOutCreatureDoesntBecomeMonstrous() = scenario {
        libraries()
        alice.battlefield(hydra, "Forest")
        alice.hand(vanish)
        alice.activates(hydra)
        alice.castsWithoutCosts(vanish, target = hydra)
        playOut()
        val there = state.objOrThrow(card(hydra))
        assertTrue(there.phasedOut)
        assertFalse(ObjectMark.Monstrous in there.marks)
        assertEquals(0, there.counters(p1p1))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(hydra)
        playOut()
        expect {
            hydra.counters(p1p1) shouldBe 3
            alice.life shouldBe 25
        }
    }

    // ---- 11. Cards manifested from hands (CR 701.40e, 608.2e, f)

    private val shatterer = Cards.invent("Shattered Truth C31", "{9}", "Creature — Eldrazi",
        "When you cast this spell, up to two target players each manifest two cards from their hands. For each card manifested this way, you draw a card.", "9/9")
    private val pennant = Cards.invent("Rallying Pennant C31", "{2}{W}", "Enchantment",
        "Whenever one or more creatures you control enter, put a +1/+1 counter on each creature you control.")
    private val tally = Cards.invent("Arrivals Tally C31", "{W}", "Enchantment", "Whenever one or more creatures enter, you gain 1 life.")

    // CR 701.40e, 608.2e: only a library's cards go one at a time: Bob's and Carol's four cards enter as one event
    @Test
    fun cardsFromHandsAreManifestedTogether() = scenario(players = 3) {
        libraries()
        alice.battlefield(tally)
        alice.hand(shatterer)
        bob.battlefield(pennant)
        bob.hand(cub, "Forest")
        carol.hand("Swamp", "Forest")
        alice.castsWithoutCosts(shatterer)
        var guard = 30
        while (state.stack.size != 1 || pending != null) {
            check(guard-- > 0) { "still $pending" }
            when (val d = pending) {
                is Decision.Targets -> answer(Answer.Targets(listOf(target("bob"), target("carol"))))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(d.min)))
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                else -> allPass()
            }
        }
        val faceDown = state.battlefield.map { state.objOrThrow(it) }.filter { it.faceDown }
        assertEquals(4, faceDown.size)
        assertTrue(faceDown.all { ObjectMark.Manifested in it.marks })
        assertEquals(listOf(1, 1), faceDown.filter { it.owner == bob.id }.map { it.counters(p1p1) })
        assertEquals(21, alice.life)
        assertEquals(4, alice.hand.size)
        assertNull(pending)
    }
}
