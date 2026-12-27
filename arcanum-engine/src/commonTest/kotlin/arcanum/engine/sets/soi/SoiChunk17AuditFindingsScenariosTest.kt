package arcanum.engine.sets.soi

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.choosePlayer
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 17 in play: the cards whose models the audit questioned, each played right: cards that return themselves only from
 * the graveyard, a flicker that asks what came back, a creature tapped with another for mana. And five cards in two piles.
 */
class SoiChunk17AuditFindingsScenariosTest {
    private val sanctum = Cards.invent("Drownpool Sanctum", null, "Land", """
        {T}: Add {C}.
        {3}: Return this card from your graveyard to the battlefield tapped.
    """)
    private val charger = Cards.invent("Ghoulish Charger", "{4}{B}", "Creature — Zombie Horse",
        "{2}{B}, Discard two cards: Return this card from your graveyard to the battlefield tapped.", "4/4")
    private val seamwing = Cards.invent("Seamwing Skaab", "{3}{U}", "Creature — Zombie Horror", """
        Flying
        {1}{U}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
    """, "3/1")
    private val fluctuation = Cards.invent("Spectral Fluctuation", "{U}", "Instant",
        "Exile target creature you control, then return that card to the battlefield under its owner's control. If it's a Spirit, put a +1/+1 counter on it.")
    private val haze = Cards.invent("Marsh Haze", "{1}{U}", "Creature — Spirit", pt = "1/1")
    private val humus = Cards.invent("Humus Dryad", "{G}", "Creature — Dryad Horror",
        "{T}, Tap an untapped creature you control: Add one mana of any color.", "1/2")
    private val omens = Cards.invent("Vapor Omens", "{2}{U}{R}", "Instant",
        "Reveal the top five cards of your library and separate them into two piles. An opponent chooses one of those piles. Put that pile into your hand " +
            "and the other into your graveyard.")

    private val plusOne = CounterKind.PowerToughness(1, 1)

    /** The zones of the cards named [name] with an ability [player], who has priority, may activate now. */
    private fun Scenario.activatableIn(player: ScenarioPlayer, name: String): List<Zone> =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().mapNotNull { state.obj(it.source) }
            .filter { nameOf(it) == name }.map { it.zone }.distinct()

    // ---- Returned from the graveyard (false alarms: the ability needn't say where it functions)

    // CR 113.6m: the return functions only in the graveyard, not in a hand, in exile or on the battlefield; CR 602.2: only its owner's
    @Test
    fun theReturnsFunctionOnlyInYourGraveyard() = scenario(players = 3) {
        val returning = arrayOf(sanctum, charger, seamwing)
        alice.battlefield("Swamp", "Swamp", "Island", "Island")
        alice.battlefield(charger, seamwing)
        alice.battlefield(sanctum, tapped = true)
        alice.hand(*returning, drudge, hauler)
        alice.exile(*returning)
        alice.graveyard(*returning)
        bob.graveyard(*returning)
        returning.forEach { assertEquals(listOf(Zone.Graveyard), activatableIn(alice, it), it) }
        val sources = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().map { it.source }
        returning.forEach { assertTrue(card(it, owner = bob, zone = Zone.Graveyard) !in sources, it) }
    }

    // CR 110.5b: it enters tapped, so it makes no mana this turn
    @Test
    fun theSanctumReturnsTapped() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(sanctum)
        alice.activates(sanctum, ability = 1)
        expect { alice.graveyard has sanctum }
        allPass()
        expect {
            sanctum.zone shouldBe Zone.Battlefield
            sanctum.tapped shouldBe true
            sanctum.controller shouldBe alice.id
        }
        assertEquals(emptyList<Zone>(), activatableIn(alice, sanctum))
    }

    // CR 118.3: one card in hand doesn't pay "discard two cards"
    @Test
    fun oneCardBringsBackNeitherZombie() = scenario {
        alice.battlefield("Swamp", "Swamp", "Island")
        alice.hand(drudge)
        alice.graveyard(charger, seamwing)
        assertEquals(emptyList<Zone>(), activatableIn(alice, charger) + activatableIn(alice, seamwing))
    }

    // ---- What came back (false alarm: the bound card is followed from exile onto the battlefield, CR 400.7j)

    // CR 110.2a, 400.7: Carol's Spirit goes back to her, and the counter is put on it there
    @Test
    fun aBorrowedSpiritGetsItsCounterUnderItsOwnersControl() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(fluctuation)
        carol.battlefield(haze)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(haze), duration = Duration.Indefinitely)
        alice.casts(fluctuation, target = haze)
        resolveAll()
        expect {
            haze.zone shouldBe Zone.Battlefield
            haze.controller shouldBe carol.id
            haze.counters(plusOne) shouldBe 1
        }
    }

    // CR 400.7: a creature an effect made a Spirit comes back as a new object that isn't one: "it" is what returned, not what left
    @Test
    fun aCreatureThatWasASpiritOnlyBeforeGetsNoCounter() = scenario {
        alice.battlefield("Island", drudge)
        alice.hand(fluctuation)
        effect(alice, Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Spirit")))), on = listOf(drudge), duration = Duration.Indefinitely)
        expect { drudge.view.characteristics!!.hasSubtype(Subtype("Spirit")) shouldBe true }
        alice.casts(fluctuation, target = drudge)
        resolveAll()
        expect {
            drudge.zone shouldBe Zone.Battlefield
            drudge.view.characteristics!!.hasSubtype(Subtype("Spirit")) shouldBe false
            drudge.counters(plusOne) shouldBe 0
        }
    }

    // ---- Tapped together (false alarm: a tap cost is paid only with your own untapped permanents, CR 118.3)

    // CR 302.6: a creature that came this turn may be tapped, as the cost has no {T} for it; not a tapped one, an opponent's or the Dryad itself
    @Test
    fun theDryadTapsOnlyAnotherUntappedCreatureOfYours() = scenario(players = 3) {
        alice.battlefield(humus)
        alice.battlefield(fenHeron, sick = true)
        alice.battlefield(hauler, tapped = true)
        bob.battlefield(drudge)
        alice.activates(humus, color = Color.Red)
        expect {
            fenHeron.tapped shouldBe true
            humus.tapped shouldBe true
            drudge.tapped shouldBe false
        }
        assertEquals(1, alice.pool.size)
    }

    // CR 118.3, 602.2b: with only a tapped creature beside it and an opponent's untapped one, there is nothing to tap
    @Test
    fun theDryadAloneMakesNoMana() = scenario(players = 3) {
        alice.battlefield(humus)
        alice.battlefield(hauler, tapped = true)
        bob.battlefield(drudge)
        assertEquals(emptyList<Zone>(), activatableIn(alice, humus))
    }

    // ---- Two piles

    // CR 700.3d: a pile may be empty; the opponent Alice chooses gives her that one, and all five go to her graveyard
    @Test
    fun theOmensGiveAnEmptyPile() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Mountain", "Mountain")
        alice.hand(omens)
        alice.library(drudge, hauler, dirge, damp, lantern, "Plains")
        alice.casts(omens)
        resolveAll()
        choosePlayer(carol)
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        alice.chooses()
        assertEquals(carol.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("first"))
        resolveAll()
        expect {
            alice.hand.isEmpty()
            alice.graveyard.names.toSet() shouldBe setOf<String?>(drudge, hauler, dirge, damp, lantern, omens)
            alice.library.names shouldBe listOf<String?>("Plains")
        }
    }
}
