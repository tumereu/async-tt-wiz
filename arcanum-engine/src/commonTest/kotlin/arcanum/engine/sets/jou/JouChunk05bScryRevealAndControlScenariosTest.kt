package arcanum.engine.sets.jou

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JOU chunk 05b: Orvakos's reveal of the first card drawn on each of its controller's turns (no choice), control of a player's next turn, damage prevented from one creature, a
 * token as big as an exiled card, cards revealed by every player with one choice for all, scry with a reveal after it, and a trigger on anyone's cheap spell. */
class JouChunk05bScryRevealAndControlScenariosTest {
    private val halvard = Cards.invent("Halvard, the Coin-Cursed", "{2}{B}{B}", "Legendary Creature — Human Noble",
        "Inspired — Whenever Halvard becomes untapped, you may exile target creature. If you do, create a Gold token. (It's an artifact with \"Sacrifice this token: Add one mana of any color.\")", "2/3")
    private val entrails = Cards.invent("Read the Entrails", "{5}{U}", "Sorcery",
        "Scry 3, then reveal the top card of your library. Draw cards equal to that card's mana value. (To scry 3, look at the top three cards of your library, then put any number of them on the bottom and the rest on top in any order.)")
    private val malice = Cards.invent("Malice of Karth", "{R}", "Sorcery",
        "Malice of Karth deals damage to target creature equal to the number of instant and sorcery cards in your graveyard. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val chimera = Cards.invent("Riftpeal Chimera", "{2}{U}{R}", "Creature — Chimera", """
        Flying
        {2}{U}{R}: Scry 1, then reveal the top card of your library. This creature gets +X/+0 until end of turn, where X is that card's mana value. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)
    """, "2/3")
    private val rites = Cards.invent("Rites of the Borrowed", "{3}{B}", "Instant",
        "Exile target creature card from your graveyard. Create a black Zombie creature token. Its power is equal to that card's power and its toughness is equal to that card's toughness.")
    private val shambler = Cards.invent("Mirefen Shambler", "{2}{B}", "Creature — Plant", "Mirefen Shambler's power and toughness are each equal to the number of lands you control.", "*/*")
    private val nightmares = Cards.invent("Direst Nightmares", "{7}{B}", "Sorcery",
        "You control target player during that player's next turn. Exile Direst Nightmares. (You see all cards that player could see and make all decisions for them.)")
    private val runeguard = Cards.invent("Steadfast Runeguard", "{1}{W}", "Creature — Human Wizard",
        "{4}{W}: Prevent all damage that would be dealt to this creature by target creature this turn.", "2/2")
    private val wisdom = Cards.invent("Selvarun's Wisdom", "{2}{G}", "Sorcery",
        "Reveal the top six cards of your library. Put up to three enchantment cards from among them into your hand and the rest of the revealed cards into your graveyard.")
    private val seer = Cards.invent("Mistcurrent Seer", "{U}", "Creature — Merfolk Wizard",
        "{U}, {T}: Each player reveals the top card of their library. You may put the revealed cards into their owners' graveyards. If you don't, each player draws a card.", "1/1")
    private val orvakos = Cards.invent("Orvakos, God of Thunderheads", "{3}{U}{R}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to blue and red is less than seven, Orvakos isn't a creature.
        Reveal the first card you draw on each of your turns. Whenever you reveal a land card this way, draw a card. Whenever you reveal a nonland card this way, Orvakos deals 3 damage to any target.
    """, "6/5")
    private val specter = Cards.invent("Specter of the Wild Feast", "{R}{R}", "Enchantment Creature — Spirit",
        "Whenever a player casts a spell with mana value 3 or less, this creature deals 2 damage to that player.", "2/2")
    private val adept = Cards.invent("Whisperpool Adept", "{1}{U}", "Creature — Human Wizard",
        "You may reveal the first card you draw each turn as you draw it. Whenever you reveal a creature card this way, you gain 2 life.", "1/1")
    private val ledger = Cards.invent("Twinned Ledger", "{0}", "Artifact", "{0}: Draw two cards.")
    private val surge = Cards.invent("Embertide Surge", "{X}{R}", "Sorcery", "You gain X life.")

    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage
    /** How many cards were revealed so far. */
    private fun Scenario.reveals(): Int = applied.sumOf { ((it as? Change.Happened)?.event as? GameEvent.Revealed)?.ids?.size ?: 0 }

    // ---- Orvakos

    // CR 701.20a, 121.1, 603.11: revealed without a question, seen by all until its trigger has resolved; the card that trigger draws is the second one and isn't revealed
    @Test
    fun aLandDrawnFirstIsRevealedAndDrawsACard() = scenario(players = 3) {
        players.forEach { it.library("Island", Plain.bear, "Swamp") }
        alice.battlefield(orvakos)
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Draw, turn = 4)
        assertEquals(alice.id, state.turn.active)
        assertNull(pending)
        assertEquals(1, state.stack.size)
        val drawn = state.player(alice.id).hand.single()
        for (p in listOf(bob, carol)) assertTrue(drawn in Host.visible(state, p.id))
        resolveAll()
        assertNull(pending)
        assertFalse(drawn in Host.visible(state, bob.id))
        assertEquals(1, reveals())
        expect {
            alice.hand.names shouldBe listOf("Island", Plain.bear)
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 20)
            (CardType.Creature in orvakos.types) shouldBe false
        }
    }

    // CR 603.3d, 115.4: a nonland card: 3 damage to any target, chosen as the ability is put on the Stack
    @Test
    fun aNonlandCardDrawnFirstDealsThreeDamage() = scenario(players = 3) {
        players.forEach { it.library(Plain.bear, "Swamp") }
        alice.battlefield(orvakos)
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Draw, turn = 4)
        targets("carol")
        resolveAll()
        expect {
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 17)
            alice.hand.names shouldBe listOf(Plain.bear)
        }
    }

    // CR 102.1: nothing on another player's turn, neither its controller's first draw there nor the active player's
    @Test
    fun nothingIsRevealedOnOtherPlayersTurns() = scenario(players = 3) {
        players.forEach { it.library(Plain.bear, Plain.ogre, "Swamp") }
        alice.battlefield(orvakos, ledger)
        turn(number = 2, active = bob, step = TurnStep.Upkeep)
        advanceTo(TurnStep.Draw)
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(ledger)
        resolveAll()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(0, reveals())
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 121.2: cards are drawn one at a time: of two drawn at once only the first is the first, and once a card was drawn this turn no later one is
    @Test
    fun onlyTheFirstCardOfTheTurn() = scenario {
        alice.library("Island", Plain.bear, Plain.ogre, Plain.giant, Plain.elf)
        alice.battlefield(orvakos, ledger)
        alice.activates(ledger)
        allPass()
        assertEquals(1, state.stack.size)
        resolveAll()
        alice.activates(ledger)
        resolveAll()
        assertNull(pending)
        assertEquals(1, reveals())
        expect {
            alice.hand.size shouldBe 5
            bob.life shouldBe 20
        }
    }

    // CR 121.1: the first card drawn in the turn, not the first since it is on the battlefield
    @Test
    fun aCardDrawnBeforeItCameCounts() = scenario {
        alice.library(Plain.bear, "Island", Plain.ogre, Plain.giant)
        alice.battlefield(ledger, *Array(3) { "Island" }, "Mountain", "Mountain")
        alice.hand(orvakos)
        alice.activates(ledger)
        resolveAll()
        alice.casts(orvakos)
        resolveAll()
        alice.activates(ledger)
        resolveAll()
        assertNull(pending)
        assertEquals(0, reveals())
        expect { alice.hand.size shouldBe 4 }
    }

    // CR 701.20c, 607.2h: beside a reveal that is a choice: only that one is asked, and each trigger sees its own ability's reveal alone
    @Test
    fun besideAnOptionalRevealOnlyThatOneIsAsked() {
        for (yes in listOf(true, false)) for (first in listOf(orvakos, adept)) scenario {
            alice.library(Plain.bear, "Island", "Swamp")
            alice.battlefield(first)
            alice.battlefield(if (first == orvakos) adept else orvakos, ledger)
            alice.activates(ledger)
            allPass()
            assertEquals(card(adept), decision<Decision.May>().source)
            may(yes)
            resolveAll()
            targets("bob")
            resolveAll()
            assertNull(pending)
            expect {
                alice.life shouldBe if (yes) 22 else 20
                bob.life shouldBe 17
            }
        }
    }

    // ---- Direst Nightmares

    // CR 724.1, 724.4, 724.5: carol's next turn, not bob's between; alice sees carol's hand then, bob never; over as the next turn begins
    @Test
    fun theTargetsNextTurnIsYours() = scenario(players = 3) {
        players.forEach { it.library(*Array(5) { "Island" }) }
        alice.battlefield(*Array(8) { "Swamp" })
        alice.hand(nightmares)
        carol.hand(Plain.bear)
        val held = card(Plain.bear)
        alice.casts(nightmares, target = "carol")
        allPass()
        expect { alice.exile has nightmares }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(listOf(bob.id, carol.id), listOf(bob, carol).map { Host.decider(state, it.id) })
        assertFalse(held in Host.visible(state, alice.id))
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(carol.id, state.turn.active)
        assertEquals(listOf(alice.id, bob.id, alice.id), players.map { Host.decider(state, it.id) })
        assertEquals(listOf(true, false, true), players.map { held in Host.visible(state, it.id) })
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(players.map { it.id }, players.map { Host.decider(state, it.id) })
        assertFalse(held in Host.visible(state, alice.id))
    }

    // CR 724.9: control of yourself changes nothing
    @Test
    fun youMayTargetYourself() = scenario {
        players.forEach { it.library(*Array(5) { "Island" }) }
        alice.battlefield(*Array(8) { "Swamp" })
        alice.hand(nightmares)
        alice.casts(nightmares, target = "alice")
        allPass()
        expect { alice.exile has nightmares }
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(players.map { it.id }, players.map { Host.decider(state, it.id) })
    }

    // CR 608.2b, 800.4a: its target gone, it doesn't resolve, so it isn't exiled
    @Test
    fun withItsTargetGoneItIsNotExiled() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Swamp" })
        alice.hand(nightmares)
        alice.casts(nightmares, target = "carol")
        perform(Input.Concede(carol.id))
        resolveAll()
        expect {
            alice.graveyard has nightmares
            alice.exile.size shouldBe 0
        }
    }

    // ---- Steadfast Runeguard

    // CR 615.1, 615.6, 510.2: of its two blockers only the target's damage is prevented, and it deals its own as usual
    @Test
    fun onlyTheTargetsCombatDamageIsPrevented() = scenario {
        alice.battlefield(runeguard, *Array(5) { "Plains" })
        bob.battlefield(Plain.giant, Plain.elf)
        alice.activates(runeguard, target = Plain.giant)
        allPass()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runeguard)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.giant to runeguard, Plain.elf to runeguard)
        while (pending == null && state.turn.step != TurnStep.PostcombatMain) passPriority()
        val d = decision<Decision.Divide>()
        answer(Answer.Division(listOf(arcanum.engine.decision.Share(target(Plain.giant), d.amount))))
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(1, damageOn(runeguard))
        assertEquals(2, damageOn(Plain.giant))
    }

    // CR 615.1, 120.1: the target's ability too, not another creature's of the same name; CR 514.2: this turn
    @Test
    fun theTargetsAbilityDealsItNoDamageThisTurn() = scenario {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield(runeguard, *Array(5) { "Plains" })
        bob.battlefield(Plain.pinger, Plain.pinger)
        alice.activates(runeguard, target = Plain.pinger)
        allPass()
        val aimed = applied.filterIsInstance<Change.StackItemAdded>().last().item.targets.values.flatten().filterIsInstance<arcanum.engine.state.TargetRef.Object>().single().id
        val pingers = state.battlefield.filter { state.obj(it)?.controller == bob.id }
        val other = pingers.single { it != aimed }
        fun ping(source: arcanum.engine.state.ObjectId, at: String) {
            while (state.priority.holder != bob.id) passPriority()
            val option = arcanum.engine.Engine.options(state, bob.id, prefs).filterIsInstance<Input.Activate>().first { it.source == source }
            perform(option)
            targets(at)
            resolveAll()
        }
        ping(aimed, runeguard)
        assertEquals(0, damageOn(runeguard))
        ping(other, runeguard)
        assertEquals(1, damageOn(runeguard))
        advanceTo(TurnStep.Upkeep, turn = 2)
        ping(aimed, runeguard)
        assertEquals(1, damageOn(runeguard))
    }

    // ---- Rites of the Borrowed

    // CR 111.3, 608.2h: the exiled card's power and toughness as the token is created, fixed from then on; CR 208.2a: a */* card's ability works in exile
    @Test
    fun theZombieIsAsBigAsTheExiledCard() {
        for ((name, power, toughness) in listOf(Triple(Plain.turtle, 1, 4), Triple(shambler, 4, 4))) scenario {
            alice.battlefield(*Array(4) { "Swamp" })
            alice.graveyard(name)
            alice.hand(rites, "Swamp")
            alice.casts(rites, target = name)
            resolveAll()
            alice.plays("Swamp")
            expect {
                alice.exile has name
                "Zombie Token".power shouldBe power
                "Zombie Token".toughness shouldBe toughness
                "Zombie Token".colors shouldBe listOf(Color.Black)
                "Zombie Token".types shouldBe listOf(CardType.Creature)
            }
        }
    }

    // CR 608.2b: the card gone from the graveyard: no token
    @Test
    fun withTheCardGoneThereIsNoZombie() = scenario {
        alice.battlefield(*Array(4) { "Swamp" })
        alice.graveyard(Plain.turtle)
        alice.hand(rites)
        alice.casts(rites, target = Plain.turtle)
        move(Plain.turtle, Zone.Hand)
        resolveAll()
        expect {
            alice.battlefield lacks "Zombie Token"
            alice.graveyard has rites
        }
    }

    // ---- Mistcurrent Seer

    // CR 608.2d, 400.3, 121.2c, 704.5b: alice alone chooses, once for all; bob's library is empty: nothing of his is revealed, and drawing from it loses him the game
    @Test
    fun theSeersChoiceIsForEveryRevealedCard() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(seer, "Island")
            alice.library(Plain.bear, "Swamp")
            carol.library(Plain.ogre, "Swamp")
            alice.activates(seer)
            allPass()
            assertEquals(alice.id, decision<Decision.May>().player)
            may(yes)
            resolveAll()
            assertNull(pending)
            assertEquals(!yes, state.player(bob.id).lost)
            expect {
                (if (yes) alice.graveyard else alice.hand).names shouldBe listOf(Plain.bear)
                (if (yes) carol.graveyard else carol.hand).names shouldBe listOf(Plain.ogre)
                (if (yes) alice.hand else alice.graveyard).size shouldBe 0
                alice.library.names shouldBe listOf("Swamp")
                carol.library.names shouldBe listOf("Swamp")
            }
        }
    }

    // ---- Selvarun's Wisdom

    // CR 608.2d, 701.20a: up to three of the four enchantment cards, an enchantment creature too; the rest, also an enchantment card not chosen, to the graveyard
    @Test
    fun wisdomKeepsUpToThreeEnchantmentCards() {
        for (chosen in listOf(listOf(Plain.charm, specter, Plain.charm), emptyList())) scenario {
            alice.battlefield(*Array(3) { "Forest" })
            alice.hand(wisdom)
            alice.library(Plain.charm, specter, "Island", Plain.charm, Plain.bear, Plain.charm, "Swamp")
            alice.casts(wisdom)
            resolveAll()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(listOf<Any?>(0, 3, 4), listOf(d.min, d.max, d.options.size))
            alice.chooses(*chosen.toTypedArray())
            resolveAll()
            expect {
                alice.hand.names.map { it!! }.sorted() shouldBe chosen.sorted()
                alice.graveyard.size shouldBe 7 - chosen.size
                alice.library.names shouldBe listOf("Swamp")
            }
        }
    }

    // ---- Specter of the Wild Feast

    // CR 603.2, 202.3e: the caster alone, also its own controller; X counts on the Stack; not the Specter's own cast; the damage comes before the spell resolves
    @Test
    fun theSpecterHurtsWhoeverCastsACheapSpell() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield(*Array(11) { "Mountain" })
        alice.hand(specter, Plain.idol, surge, surge)
        carol.battlefield(*Array(7) { "Forest" })
        carol.hand(Plain.bear, Plain.giant)
        alice.casts(specter)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.casts(Plain.idol)
        assertEquals(2, state.stack.size)
        allPass()
        expect {
            alice.life shouldBe 18
            alice.battlefield lacks Plain.idol
        }
        resolveAll()
        alice.casts(surge, x = 2)
        resolveAll()
        expect { alice.life shouldBe 18 }
        alice.casts(surge, x = 3)
        resolveAll()
        expect { alice.life shouldBe 21 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.casts(Plain.bear)
        resolveAll()
        carol.casts(Plain.giant)
        resolveAll()
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 20, 18) }
    }

    // ---- Halvard, the Coin-Cursed

    // CR 603.2e, 502.4, 118.12: untapped in the untap step, asked in the upkeep; the Gold token only when the creature was exiled
    @Test
    fun halvardTurnsACreatureIntoGold() {
        for (yes in listOf(true, false)) scenario {
            players.forEach { it.library("Island", "Island") }
            alice.battlefield(halvard, tapped = true)
            bob.battlefield(Plain.ogre)
            turn(number = 2, active = bob, step = TurnStep.End)
            advanceTo(TurnStep.Upkeep, turn = 3)
            targets(Plain.ogre)
            resolveAll()
            may(yes)
            resolveAll()
            expect {
                Plain.ogre.zone shouldBe if (yes) Zone.Exile else Zone.Battlefield
                alice.battlefield.names shouldBe if (yes) listOf(halvard, "Gold Token") else listOf(halvard)
            }
        }
    }

    // ---- Scry, then the revealed card's mana value

    /** Scry 3 over [top] between two Swamps: both Swamps go to the bottom. */
    private fun Scenario.scryAwayTheSwamps() {
        alice.chooses("Swamp", "Swamp")
        var guard = 5
        while (pending is Decision.ChooseObjects && guard-- > 0) decision<Decision.ChooseObjects>().let { answer(Answer.Objects(it.options)) }
    }

    // CR 701.22a, 202.3a, 202.3b: the card left on top says how many cards are drawn, itself the first of them; a land none
    @Test
    fun theEntrailsDrawTheRevealedCardsManaValue() {
        for ((top, drawn) in listOf(Plain.giant to 5, "Island" to 0)) scenario {
            alice.battlefield(*Array(6) { "Island" })
            alice.hand(entrails)
            alice.library("Swamp", top, "Swamp", *Array(6) { "Forest" })
            alice.casts(entrails)
            resolveAll()
            scryAwayTheSwamps()
            resolveAll()
            assertNull(pending)
            expect {
                alice.hand.size shouldBe drawn
                if (drawn > 0) alice.hand has top else alice.library.names.first() shouldBe top
            }
        }
    }

    // CR 611.2, 514.2: +X/+0 for the card on top after the scry, until end of turn
    @Test
    fun theChimeraGetsTheRevealedCardsManaValue() = scenario {
        players.forEach { it.library("Swamp", Plain.ogre, "Island", "Island") }
        alice.battlefield(chimera, "Island", "Island", "Mountain", "Mountain")
        alice.activates(chimera)
        allPass()
        alice.chooses("Swamp")
        resolveAll()
        expect {
            chimera.power shouldBe 5
            chimera.toughness shouldBe 3
            alice.library.names.first() shouldBe Plain.ogre
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { chimera.power shouldBe 2 }
    }

    // CR 608.2h, 608.2n: your instant and sorcery cards only; the spell itself is still on the Stack
    @Test
    fun maliceCountsTheInstantsAndSorceriesInYourGraveyard() = scenario {
        alice.battlefield("Mountain")
        alice.hand(malice)
        alice.library("Island", "Swamp")
        alice.graveyard(Plain.shock, Plain.study, Plain.bear, "Island")
        bob.graveyard(Plain.shock)
        bob.battlefield(Plain.giant)
        alice.casts(malice, target = Plain.giant)
        resolveAll()
        alice.chooses("Island")
        resolveAll()
        assertEquals(2, damageOn(Plain.giant))
        expect { alice.library.names shouldBe listOf("Swamp", "Island") }
    }
}
