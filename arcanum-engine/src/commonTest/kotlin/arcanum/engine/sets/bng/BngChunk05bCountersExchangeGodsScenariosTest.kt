package arcanum.engine.sets.bng

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Born of the Gods chunk 05b in play: mana for each counter, a cost reduced in colored mana only, a God's "unless", a creature exchanged for a spell
 * (CR 701.12) and what entered last turn (CR 603.4). */
class BngChunk05bCountersExchangeGodsScenariosTest {
    private val charge = CounterKind.Named("charge")
    private val ox = Cards.invent("Agora Ox", "{3}{W}", "Creature — Ox", "", "2/4")
    private val colossus = Cards.invent("Agora Colossus", "{5}{G}", "Creature — Giant", "", "6/6")
    private val doom = Cards.invent("Agora Doom", "{1}{B}", "Instant", "Destroy target creature.")

    private fun Scenario.libraries() = listOf(alice, bob, carol).forEach { it.library(*Array(8) { "Plains" }) }

    // ---- Horn of the Seasons (Astral Cornucopia)

    private val horn = Cards.invent("Horn of the Seasons", "{X}{X}{X}", "Artifact", "This artifact enters with X charge counters on it.\n" +
        "{T}: Choose a color. Add one mana of that color for each charge counter on this artifact.")
    private val salvage = Cards.invent("Quarry Salvage", "{1}{W}", "Sorcery", "Return target artifact card from your graveyard to the battlefield.")
    private val twinHued = Cards.invent("Twin-Hued Acolyte", "{W}{G}", "Creature — Elf Cleric", "", "2/2")
    private val verdancer = Cards.invent("Plain Verdancer", "{1}{G}", "Creature — Elf", "", "2/2")

    // CR 107.3a (X is one number, paid three times), 107.3m, 605.3b: two mana of the one color chosen
    @Test
    fun hornPaidForTwoMakesTwoManaOfOneColor() = scenario {
        repeat(7) { alice.battlefield("Island") }
        alice.hand(horn)
        alice.casts(horn, x = 2)
        playOut()
        expect {
            horn.counters(charge) shouldBe 2
            (0..6).count { card("Island", it).tapped } shouldBe 6
        }
        alice.activates(horn, color = Color.Red)
        assertTrue(state.stack.isEmpty())
        assertEquals(listOf<Color?>(Color.Red, Color.Red), alice.pool.map { it.color })
    }

    // CR 605.1a, 601.2g: what it makes pays for a spell of one color, not for one of two
    @Test
    fun hornsManaIsOfOneColor() = scenario {
        alice.battlefield(horn, counters = listOf(charge to 2))
        alice.hand(verdancer, twinHued)
        assertEquals(listOf<String?>(verdancer), castable())
    }

    // CR 107.3b, 107.3m: with X = 0, and put onto the battlefield without being cast, it has no counters and its ability adds nothing
    @Test
    fun hornWithNoCountersMakesNothing() {
        for (returned in listOf(false, true)) scenario {
            if (returned) alice.graveyard(horn) else alice.hand(horn)
            alice.hand(salvage)
            if (returned) alice.castsWithoutCosts(salvage, target = horn) else alice.casts(horn, x = 0)
            playOut()
            expect {
                horn.zone shouldBe Zone.Battlefield
                horn.counters(charge) shouldBe 0
            }
            alice.activates(horn)
            if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Red))
            assertEquals(0, alice.pool.size)
        }
    }

    // ---- Fumehorn Goader (Ragemonger)

    private val goader = Cards.invent("Fumehorn Goader", "{1}{B}{R}", "Creature — Minotaur Shaman",
        "Minotaur spells you cast cost {B}{R} less to cast. This effect reduces only the amount of colored mana you pay. " +
            "(For example, if you cast a Minotaur spell with mana cost {2}{R}, it costs {2} to cast.)", "2/3")
    private val bruiser = Cards.invent("Fumehorn Bruiser", "{2}{R}", "Creature — Minotaur", "", "3/2")
    private val charger = Cards.invent("Fumehorn Charger", "{1}{B}{R}", "Creature — Minotaur", "", "3/3")
    private val zealot = Cards.invent("Fumehorn Zealot", "{B}{B}{R}{R}", "Creature — Minotaur", "", "4/4")
    private val elder = Cards.invent("Fumehorn Elder", "{2}{B}{R}", "Creature — Minotaur", "", "4/3")
    private val pactmaker = Cards.invent("Cinder Pactmaker", "{B}{R}", "Creature — Human", "", "2/2")

    // CR 601.2f: the {R} of {2}{R} comes off, and nothing for the {B} it doesn't have; not for other spells, nor another player's
    @Test
    fun goaderTakesOffColoredManaOnly() {
        for ((lands, offered) in mapOf(0 to emptyList(), 1 to listOf(charger), 2 to listOf(bruiser, charger, elder))) scenario {
            alice.battlefield(goader)
            repeat(lands) { alice.battlefield("Plains") }
            alice.hand(bruiser, charger, elder, zealot, pactmaker)
            assertEquals<Set<String?>>(offered.toSet(), castable().toSet())
        }
        scenario {
            alice.battlefield(goader)
            bob.battlefield("Plains", "Plains")
            bob.hand(bruiser, charger)
            turn(number = 2, active = bob)
            assertEquals(emptyList(), castable(bob))
        }
    }

    // CR 601.2f, 118.7: two of them take off {B}{B}{R}{R} together, but still no generic mana
    @Test
    fun twoGoadersTakeOffTwoOfEachColor() = scenario {
        alice.battlefield(goader, goader, "Plains")
        alice.hand(bruiser, charger, elder, zealot)
        assertEquals(setOf<String?>(charger, zealot), castable().toSet())
        alice.casts(zealot)
        playOut()
        expect {
            zealot.zone shouldBe Zone.Battlefield
            "Plains".tapped shouldBe false
        }
    }

    // ---- Varkas, God of Carnage (Mogis, God of Slaughter)

    private val varkas = Cards.invent("Varkas, God of Carnage", "{2}{B}{R}", "Legendary Enchantment Creature — God", "Indestructible\n" +
        "As long as your devotion to black and red is less than seven, Varkas isn't a creature.\n" +
        "At the beginning of each opponent's upkeep, Varkas deals 2 damage to that player unless they sacrifice a creature of their choice.", "7/5")

    /** On Bob's upkeep he is asked whether to sacrifice one of his creatures, and does if [sacrifices]. */
    private fun Scenario.bobsUpkeep(sacrifices: Boolean) {
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        may(sacrifices)
    }

    // CR 503.1a, 118.12a, 701.21a: the player whose upkeep it is chooses; CR 118.3: one without a creature can't, and isn't asked; not in its controller's
    @Test
    fun varkasIsPaidWithACreatureOrDealsDamage() = scenario(players = 3) {
        alice.battlefield(varkas, colossus)
        bob.battlefield(ox, verdancer)
        libraries()
        bobsUpkeep(sacrifices = true)
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(ox)
        resolveAll()
        expect {
            (CardType.Creature in varkas.types) shouldBe false
            bob.life shouldBe 20
            bob.graveyard has ox
            bob.battlefield has verdancer
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertNull(pending)
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            log mentions "$varkas dealt 2 damage"
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertTrue(state.stack.isEmpty())
        expect { alice.life shouldBe 20 }
    }

    // CR 118.12a: he keeps his creatures and is dealt the damage
    @Test
    fun varkasDamagesThePlayerWhoDeclines() = scenario(players = 3) {
        alice.battlefield(varkas)
        bob.battlefield(ox, verdancer)
        libraries()
        bobsUpkeep(sacrifices = false)
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 18, 20)
            bob.battlefield has ox
        }
    }

    // ---- Baffling Chimera (Perplexing Chimera)

    private val chimera = Cards.invent("Baffling Chimera", "{4}{U}", "Enchantment Creature — Chimera",
        "Whenever an opponent casts a spell, you may exchange control of this creature and that spell. If you do, you may choose new targets for the spell. " +
            "(If the spell becomes a permanent, you control that permanent.)", "3/3")
    private val grazer = Cards.invent("Quarry Grazer", "{2}{G}", "Creature — Beast", "When this creature enters, you gain 3 life.", "3/3")
    private val refusal = Cards.invent("Grand Refusal", "{1}{U}", "Instant", "Counter target spell.")
    private val usurper = Cards.invent("Swift Usurper", "{2}{R}", "Instant", "Gain control of target creature.")

    /** Alice has the Chimera, and on Bob's turn he casts [spell]. */
    private fun Scenario.bobCasts(spell: String, target: String? = null) {
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(spell, target = target)
        assertEquals(2, state.stack.size)
    }

    // CR 701.12a, b, 112.2, 115.7d: Alice controls Bob's spell and aims it at Carol's creature; Bob controls the Chimera from then on
    @Test
    fun chimeraIsExchangedForASpellAimedElsewhere() = scenario(players = 3) {
        alice.battlefield(chimera, ox)
        carol.battlefield(colossus)
        bob.hand(doom)
        bobCasts(doom, target = ox)
        resolve()
        val asked = decision<Decision.May>()
        assertEquals(alice.id, asked.player)
        assertTrue("exchange control of this creature and that spell" in asked.text, asked.text)
        may(true)
        expect { chimera.controller shouldBe bob.id }
        assertEquals(alice.id, view()[card(doom)]?.controller)
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        assertEquals(alice.id, decision<Decision.Targets>().player)
        targets(colossus)
        resolveAll()
        assertNull(pending)
        expect {
            carol.graveyard has colossus
            alice.battlefield has ox
            bob.graveyard has doom
            chimera.controller shouldBe bob.id
        }
    }

    // CR 608.3a, 400.7a, 110.2b: a creature spell enters under Alice's control for good, its trigger hers; without targets nothing more is asked
    @Test
    fun chimeraIsExchangedForACreatureSpell() = scenario(players = 3) {
        alice.battlefield(chimera)
        libraries()
        bob.hand(grazer)
        bobCasts(grazer)
        resolve()
        may(true)
        assertNull(pending)
        resolveAll()
        expect {
            listOf(alice.life, bob.life) shouldBe listOf(23, 20)
            grazer.controller shouldBe alice.id
            chimera.controller shouldBe bob.id
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            grazer.controller shouldBe alice.id
            chimera.controller shouldBe bob.id
        }
    }

    // CR 608.2d: declined, nothing changes and no new targets are asked for
    @Test
    fun chimeraIsKept() = scenario(players = 3) {
        alice.battlefield(chimera, ox)
        bob.hand(doom)
        bobCasts(doom, target = ox)
        resolve()
        may(false)
        assertNull(pending)
        resolveAll()
        expect {
            alice.graveyard has ox
            chimera.controller shouldBe alice.id
        }
    }

    // CR 701.12b, 608.2d: once Bob controls the Chimera and the first spell, there is nothing to exchange and nothing is asked
    @Test
    fun theSecondSpellIsTakenFirstAndTheFirstCantBe() = scenario(players = 3) {
        alice.battlefield(chimera, ox)
        bob.hand(grazer, doom)
        bobCasts(grazer)
        bob.castsWithoutCosts(doom, target = ox)
        resolve()
        may(true)
        may(false)
        resolve()
        expect { alice.graveyard has ox }
        resolve()
        assertNull(pending)
        resolveAll()
        expect {
            listOf(alice.life, bob.life) shouldBe listOf(20, 23)
            grazer.controller shouldBe bob.id
            chimera.controller shouldBe bob.id
        }
    }

    // CR 701.12a, 400.7: with the Chimera or the spell gone as the ability resolves, no part of the exchange happens, and it isn't offered (CR 608.2d)
    @Test
    fun nothingIsExchangedWhenOneOfTheTwoIsGone() {
        for (answer in listOf(doom to chimera, refusal to grazer)) scenario(players = 3) {
            alice.battlefield(chimera)
            bob.hand(grazer, answer.first)
            bobCasts(grazer)
            bob.castsWithoutCosts(answer.first, target = answer.second)
            resolve()
            may(false)
            resolve()
            assertEquals(if (answer.first == doom) 2 else 1, state.stack.size)
            resolve()
            assertNull(pending)
            resolveAll()
            expect { listOf(alice.life, bob.life) shouldBe listOf(20, if (answer.first == doom) 23 else 20) }
        }
    }

    // CR 701.12b, 608.2c: Carol took the Chimera in response: Alice still decides, and it is Carol's Chimera that is exchanged for Bob's spell
    @Test
    fun theOneWhoControlsTheChimeraGetsTheSpell() = scenario(players = 3) {
        alice.battlefield(chimera)
        carol.hand(usurper)
        bob.hand(grazer)
        bobCasts(grazer)
        while (state.priority.holder != carol.id) passPriority()
        carol.castsWithoutCosts(usurper, target = chimera)
        resolve()
        may(false)
        resolve()
        expect { chimera.controller shouldBe carol.id }
        resolve()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 23)
            grazer.controller shouldBe carol.id
            chimera.controller shouldBe bob.id
        }
    }

    // ---- Thessara, God of the Agora (Ephara, God of the Polis)

    private val thessara = Cards.invent("Thessara, God of the Agora", "{2}{W}{U}", "Legendary Enchantment Creature — God", "Indestructible\n" +
        "As long as your devotion to white and blue is less than seven, Thessara isn't a creature.\n" +
        "At the beginning of each upkeep, if you had another creature enter the battlefield under your control last turn, draw a card.", "6/5")
    private val sprite = Cards.invent("Sudden Sprite", "{1}{U}", "Creature — Faerie", "Flash", "1/1")
    private val pillars = Cards.invent("Hall of Seven Pillars", "{W}{W}{W}{U}{U}", "Enchantment", "")
    private val orrin = Cards.invent("Orrin, God of the Quarry", "{3}{G}", "Legendary Enchantment Creature — God",
        "Indestructible\nAs long as your devotion to white is less than three, Orrin isn't a creature.", "5/5")
    private val wreath = Cards.invent("Wreath Spirit", "{1}{W}", "Enchantment Creature — Spirit", "Bestow {3}{W} (If you cast this card for its bestow cost, " +
        "it's an Aura spell with enchant creature. It becomes a creature again if it's not attached to a creature.)\nEnchanted creature gets +1/+1.", "1/1")

    /** The cards in Alice's hand at the upkeep of [turn], once the triggers have resolved. */
    private fun Scenario.handAtUpkeep(turn: Int): Int {
        advanceTo(TurnStep.Upkeep, turn = turn)
        resolveAll()
        return alice.hand.names.size
    }

    private fun Scenario.aliceCasts(vararg names: String) = names.forEach {
        alice.castsWithoutCosts(it)
        playOut()
    }

    // CR 603.4, 503.1a: at every player's upkeep, for the turn just before it; one card however many entered, and also when one has died since
    @Test
    fun thessaraDrawsForACreatureOfTheTurnBefore() = scenario(players = 3) {
        alice.battlefield(thessara)
        libraries()
        alice.hand(ox, colossus, doom)
        aliceCasts(ox, colossus)
        alice.castsWithoutCosts(doom, target = ox)
        playOut()
        assertEquals(1, handAtUpkeep(2))
        assertEquals(1, handAtUpkeep(3))
    }

    // CR 603.4: "last turn" is the previous turn, Bob's here, not Alice's own last turn
    @Test
    fun thessaraDrawsForACreatureThatEnteredOnAnOpponentsTurn() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(thessara)
        libraries()
        alice.hand(sprite)
        aliceCasts(sprite)
        assertEquals(1, handAtUpkeep(3))
        assertEquals(1, handAtUpkeep(4))
    }

    // CR 603.4: neither Thessara herself, a creature as she entered, nor an opponent's creature; she need not have been there for one of yours
    @Test
    fun thessaraDoesntCountHerselfOrOthersCreatures() {
        for (own in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(pillars)
            libraries()
            alice.hand(thessara)
            if (own) alice.hand(ox)
            bob.hand(sprite)
            if (own) aliceCasts(ox)
            aliceCasts(thessara)
            expect { (CardType.Creature in thessara.types) shouldBe true }
            while (state.priority.holder != bob.id) passPriority()
            bob.castsWithoutCosts(sprite)
            playOut()
            assertEquals(if (own) 1 else 0, handAtUpkeep(2))
        }
    }

    // CR 603.4, 603.6b, 700.5: judged by what each was as it entered: a God that became a creature later the same turn didn't enter as one, and one that no
    // longer is did
    @Test
    fun aGodIsJudgedAsItEntered() {
        for (creature in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(thessara)
            if (creature) alice.battlefield(pillars)
            libraries()
            alice.hand(orrin)
            if (!creature) alice.hand(pillars)
            aliceCasts(orrin)
            expect { (CardType.Creature in orrin.types) shouldBe creature }
            if (creature) move(pillars, Zone.Graveyard) else aliceCasts(pillars)
            expect { (CardType.Creature in orrin.types) shouldBe !creature }
            assertEquals(if (creature) 1 else 0, handAtUpkeep(2))
        }
    }

    // CR 702.103b, f, 603.6b: a bestowed Aura entered as no creature, though it is one by the upkeep
    @Test
    fun aBestowedAuraEnteredAsNoCreature() = scenario(players = 3) {
        alice.battlefield(thessara, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(ox)
        libraries()
        alice.hand(wreath, doom)
        alice.casts(wreath, target = ox, way = alternativeOf(wreath, Keyword.Bestow.Kind))
        playOut()
        expect { (CardType.Creature in wreath.types) shouldBe false }
        alice.castsWithoutCosts(doom, target = ox)
        playOut()
        expect { (CardType.Creature in wreath.types) shouldBe true }
        assertEquals(0, handAtUpkeep(2))
    }
}
