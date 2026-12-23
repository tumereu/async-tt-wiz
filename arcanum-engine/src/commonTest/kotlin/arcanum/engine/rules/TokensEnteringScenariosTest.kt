package arcanum.engine.rules

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.fin.resolveAll
import arcanum.engine.sets.fin.targets
import arcanum.engine.state.protector
import arcanum.engine.state.withStatus
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Problem report ZR9X6H: a token enters the battlefield as a card does (CR 111.6). A Saga token gets its lore counter, or with read ahead
 * the number its controller chooses (CR 715.3a, b), so its chapter abilities trigger; a battle token gets the protector its controller
 * chooses as it enters (CR 310.9a, 310.12a). The invented names carry the oracle text of Ardyn, the Usurper and Summon: Shiva.
 */
class TokensEnteringScenariosTest {
    private val usurper = Cards.invent("Starwrought Usurper", "{5}{B}{B}{B}", "Legendary Creature — Elder Human Noble", """
        Demons you control have menace, lifelink, and haste.
        Starscourge — At the beginning of combat on your turn, exile up to one target creature card from a graveyard. If you exiled a card this way, create a token that's a copy of that card, except it's a 5/5 black Demon.
    """, "4/4")
    private val wyrm = Cards.invent("Conjure: Frostveil Wyrm", "{3}{U}{U}", "Enchantment Creature — Saga Elemental", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I, II — Heavenly Strike — Tap target creature an opponent controls. Put a stun counter on it. (If a permanent with a stun counter would become untapped, remove one from it instead.)
        III — Diamond Dust — Draw a card for each tapped creature your opponents control.
    """, "4/5")
    private val chronicle = Cards.invent("The Tidewright Chronicle", "{2}{U}", "Enchantment — Saga", """
        Read ahead (Choose a chapter and start with that many lore counters. Add one after your draw step. Skipped chapters don't trigger. Sacrifice after III.)
        I — You gain 1 life.
        II — You gain 2 life.
        III — Each opponent loses 2 life.
    """)
    private val writ = Cards.invent("Echoing Writ", "{2}{U}", "Sorcery", "Create a token that's a copy of target permanent.")
    private val siege = Cards.inventFaces("Transform",
        OracleCard("Siege of the Glass Spire", "{2}{R}", "Battle — Siege", "", defense = "4"),
        OracleCard("Glass Spire Warden", null, "Creature — Elemental", "", power = "3", toughness = "3", colorIndicator = "R"),
    )
    private val lynx = Cards.invent("Rimefang Lynx", "{1}{G}", "Creature — Cat", "", "2/2")
    private val ravager = Cards.invent("Ashwick Ravager", "{1}{R}", "Creature — Goblin", "", "2/1")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island") }

    private fun Scenario.token(name: String) = cards(name, zone = Zone.Battlefield).single { it.isToken }.id

    // CR 111.6, 715.3a, 614.1c: the token copy of the Saga creature card is a Saga still (only its creature types became Demon, CR 205.1a,
    // 707.9b), so it enters with a lore counter and its chapter I triggers (CR 715.2b, 122.6); with two opponents, Alice taps Carol's
    // creature and leaves Bob's alone
    @Test
    fun sagaCreatureTokenCopyEntersWithALoreCounter() = scenario(players = 3) {
        libraries()
        alice.battlefield(usurper)
        bob.graveyard(wyrm)
        bob.battlefield(lynx)
        carol.battlefield(ravager)
        advanceTo(TurnStep.BeginningOfCombat)
        resolveAll()
        targets(wyrm)
        val token = CardRef(token(wyrm), "the token copy")
        expect {
            token.counters(CounterKind.Lore) shouldBe 1
            token.types shouldBe listOf(CardType.Enchantment, CardType.Creature)
            token.subtypes shouldBe listOf(Subtype("Saga"), Subtype("Demon"))
            token.power shouldBe 5
        }
        assertEquals(setOf(card(lynx), card(ravager)), decision<Decision.Targets>().options.map { (it as arcanum.engine.state.TargetRef.Object).id }.toSet())
        targets(ravager)
        expect {
            ravager.tapped shouldBe true
            ravager.counters(CounterKind.Stun) shouldBe 1
            lynx.tapped shouldBe false
            token.zone shouldBe Zone.Battlefield
        }
    }

    // CR 111.6, 715.3b, 702.155a, b: a token copy of a read-ahead Saga asks its controller (not the copied Saga's) for the number of lore
    // counters it enters with: three, so only chapter III triggers and each of Alice's two opponents loses 2 life; the copied Saga keeps
    // its own counter (CR 707.2)
    @Test
    fun readAheadSagaTokenEntersWithTheChosenNumber() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island", "Island")
        alice.hand(writ)
        carol.battlefield(chronicle, counters = listOf(CounterKind.Lore to 1))
        alice.casts(writ, target = chronicle)
        resolveAll()
        val number = decision<Decision.ChooseNumber>()
        assertEquals(alice.id, number.player)
        assertEquals(1 to 3, number.min to number.max)
        answer(Answer.Number(3))
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
            CardRef(card(chronicle, owner = carol, zone = Zone.Battlefield), "Carol's Saga").counters(CounterKind.Lore) shouldBe 1
        }
        // CR 715.4: its final chapter resolved, the token is sacrificed (and ceases to exist, CR 111.7)
        assertTrue(cards(chronicle, zone = Zone.Battlefield).none { it.isToken })
    }

    // CR 111.6, 310.9a, 310.12a: a token copy of a Siege gets its protector as it enters, chosen by its controller among their opponents,
    // not afterwards by the state-based action of CR 310.11; it enters with its printed defense (CR 310.4b)
    @Test
    fun battleTokenGetsItsProtectorAsItEnters() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island", "Island")
        alice.hand(writ)
        bob.battlefield(siege, counters = listOf(CounterKind.Defense to 4))
        state._objects[card(siege)] = arcanum.engine.state.ObjectStatus.Protector(carol.id).let { p -> state.objOrThrow(card(siege)).withStatus(p.key, p) }
        alice.casts(writ, target = siege)
        resolveAll()
        val protector = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, protector.player)
        assertEquals(setOf(bob.id, carol.id), protector.options.toSet())
        assertTrue(cards(siege, zone = Zone.Battlefield).none { it.isToken }, "the protector is chosen as the token enters, before it is there")
        answer(Answer.Player(carol.id))
        resolveAll()
        val token = token(siege)
        assertEquals(carol.id, state.objOrThrow(token).protector)
        assertTrue(applied.none { it is Change.ObjectUpdated && it.after.id == token }, "no protector chosen afterwards: $applied")
        expect { CardRef(token, "the battle token").counters(CounterKind.Defense) shouldBe 4 }
    }
}
