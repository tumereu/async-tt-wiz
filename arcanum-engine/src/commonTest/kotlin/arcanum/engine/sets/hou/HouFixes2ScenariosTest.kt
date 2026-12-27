package arcanum.engine.sets.hou

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Hour of Devastation's second fixes: what is counted, looked for or acted on "this way" are the objects really put there, whichever zone it is, "that
 * card" is found wherever it went, "exile cards until you exile …" goes on past a card that wasn't exiled, and each player told they may put counters
 * puts their own. */
class HouFixes2ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val creature = ObjectFilter.Type(CardType.Creature)

    /** An enchantment with "If a [filter] you own would be put into [from], put it into [to] instead." */
    private fun diversion(name: String, filter: ObjectFilter, from: Zone, to: Zone) = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{2}"), types = listOf(CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.Replacement(
            EventPattern.ZoneChange(ObjectFilter.And(listOf(filter, ObjectFilter.OwnedBy(PlayerFilter.You))), to = from),
            modify = listOf(Modification.ChangeDestination(Destination(to))))), Affected.Objects(Objects.Self)))))))

    private val graveInstead = diversion("Houfix Barrow", creature, Zone.Exile, Zone.Graveyard)
    private val exiledNotHeld = diversion("Houfix Open Palm", ObjectFilter.Any, Zone.Hand, Zone.Exile)
    private val exiledNotEntering = diversion("Houfix Shut Gate", ObjectFilter.Type(CardType.Land), Zone.Battlefield, Zone.Exile)
    private val stillEarth = Cards.invent("Houfix Still Earth", "{1}{W}", "Enchantment",
        "If a card would be put into a graveyard from anywhere, exile it instead.")

    private val ox = Cards.invent("Houfix Aurochs", "{1}{W}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Houfix Moose", "{4}{G}", "Creature — Elk", "", "3/3")
    private val corsair = Cards.invent("Houfix Corsair", "{1}{U}", "Creature — Human Pirate", "", "2/2")
    private val trinket = Cards.invent("Houfix Trinket", "{1}", "Artifact", "")

    // ---- Counts and conditions (CR 608.2c, 614.6)

    private val fall = Cards.invent("Houfix Sundown", "{0}", "Sorcery",
        "Exile all creatures. Incubate X, where X is the number of creatures exiled this way.")
    private val feed = Cards.invent("Houfix Tomb Raid", "{0}", "Instant",
        "Exile all creature cards from target player's graveyard. You gain 3 life for each card exiled this way.")

    // CR 614.6, 608.2c: Bob's creature goes to his graveyard instead; Alice's token and Carol's creature are exiled (a token too, CR 111.7)
    @Test
    fun onlyCreaturesReallyExiledCount() = scenario(players = 3) {
        val token = Cards.invent("Houfix Muster", "{0}", "Sorcery", "Create a 1/1 white Soldier creature token.")
        alice.hand(token, fall)
        bob.battlefield(graveInstead, ox)
        carol.battlefield(elk)
        alice.casts(token)
        playOut()
        alice.casts(fall)
        playOut()
        expect {
            bob.graveyard has ox
            carol.exile has elk
        }
        assertEquals(2, state.battlefield.sumOf { id -> state.objOrThrow(id).counters.sumOf { it.count } }, "counters on the Incubator")
    }

    // CR 614.6, 608.2c: both creature cards stay in the graveyard they would be put into; with nothing in the way both count
    @Test
    fun cardsNotReallyExiledFromAGraveyardGainNoLife() {
        for ((enchantment, life) in listOf(graveInstead to 20, "Forest" to 26)) scenario {
            alice.hand(feed)
            bob.battlefield(enchantment)
            bob.graveyard(ox, elk)
            alice.casts(feed, target = "bob")
            playOut()
            expect { alice.life shouldBe life }
        }
    }

    // ---- "That card" and "this way" (CR 400.7j, 614.6)

    private val slip = Cards.invent("Houfix Slip", "{0}", "Instant", "Exile target creature you control, then return that card to the battlefield under its " +
        "owner's control. If a Pirate was exiled this way, draw a card.")

    // CR 400.7j, 614.6: put into the graveyard instead, "that card" is found there and returned, but no Pirate was exiled this way
    @Test
    fun theCardIsReturnedThoughItWasntExiled() {
        for ((enchantment, drawn) in listOf(graveInstead to 0, "Forest" to 1)) scenario {
            alice.battlefield(enchantment, corsair)
            alice.hand(slip)
            alice.library("Forest", "Forest")
            val before = card(corsair)
            alice.casts(slip, target = corsair)
            playOut()
            expect { alice.battlefield has corsair }
            assertTrue(card(corsair, zone = Zone.Battlefield) != before, "a new object with $enchantment")
            assertEquals(drawn, state.player(alice.id).hand.size, "drawn with $enchantment")
        }
    }

    private val lord = Cards.invent("Houfix Demonlord", "{0}", "Creature — Demon", "When this creature enters, exile cards from the top of your library until " +
        "you exile a nonland card, then put that card into your hand. If the card's mana value is 4 or greater, repeat this process. This creature deals " +
        "1 damage to you for each card put into your hand this way.", "6/6")

    // CR 400.7j, 614.6: the card that didn't reach the hand still has its mana value (5: again; 1: done), but deals no damage
    @Test
    fun theProcessLooksAtTheCardWhereverItWentAndCountsOnlyTheHand() {
        for ((enchantment, life) in listOf(exiledNotHeld to 20, "Forest" to 18)) scenario {
            alice.battlefield(enchantment)
            alice.hand(lord)
            alice.library("Forest", elk, trinket, ox)
            alice.casts(lord)
            playOut()
            expect { alice.life shouldBe life }
            assertEquals(listOf(ox), state.player(alice.id).library.map { nameOf(state.objOrThrow(it)) }, "with $enchantment")
        }
    }

    // ---- Other zones (CR 614.6)

    private val foray = Cards.invent("Houfix Foray", "{0}", "Sorcery", "Look at the top three cards of your library. You may reveal a creature card from among " +
        "them and put it into your hand. Put the rest on the bottom of your library in a random order. If you didn't put a card into your hand this way, " +
        "you gain 4 life.")
    private val chief = Cards.invent("Houfix Chief", "{0}", "Creature — Goblin", "When this creature enters, look at the top card of your library. If it's a " +
        "land card, you may put it onto the battlefield tapped. If you didn't put a card onto the battlefield this way, create a 1/1 red Goblin creature token.", "3/3")
    private val seer = Cards.invent("Houfix Seer", "{0}", "Sorcery", "Surveil 1. If you put a creature card into your graveyard this way, put that card into your hand.")

    // CR 614.6: exiled instead, the creature card wasn't put into the hand
    @Test
    fun aCardExiledInsteadWasntPutIntoTheHand() {
        for ((enchantment, life) in listOf(exiledNotHeld to 24, "Forest" to 20)) scenario {
            alice.battlefield(enchantment)
            alice.hand(foray)
            alice.library(elk, "Forest", "Forest")
            alice.casts(foray)
            playOut(elk)
            expect { alice.life shouldBe life }
        }
    }

    // CR 614.6: exiled instead, the land wasn't put onto the battlefield
    @Test
    fun aLandExiledInsteadWasntPutOntoTheBattlefield() {
        for ((enchantment, goblins) in listOf(exiledNotEntering to 1, trinket to 0)) scenario {
            alice.battlefield(enchantment)
            alice.hand(chief)
            alice.library("Forest", "Forest")
            alice.casts(chief)
            playOut("Forest")
            assertEquals(goblins, tokens("Goblin Token").size, "with $enchantment")
        }
    }

    // CR 614.6, 701.25a: surveilled into exile instead, the card wasn't put into the graveyard, so it isn't put into the hand
    @Test
    fun aCardSurveilledIntoExileInsteadStaysThere() {
        for ((enchantment, held) in listOf(stillEarth to 0, "Forest" to 1)) scenario {
            alice.battlefield(enchantment)
            alice.hand(seer)
            alice.library(elk, "Forest")
            alice.casts(seer)
            playOut(elk)
            assertEquals(held, state.player(alice.id).hand.size, "with $enchantment")
        }
    }

    // ---- Until (CR 608.2c, 614.6)

    private val hunt = Cards.invent("Houfix Hunt", "{0}", "Sorcery", "Exile cards from the top of your library until you exile a nonland card. Put that card into your hand.")
    private val laughter = Cards.invent("Houfix Laughter", "{0}", "Sorcery",
        "Each opponent exiles cards from the top of their library until that player has exiled cards with total mana value 6 or greater.")
    private val capstone = Cards.invent("Houfix Capstone", "{0}", "Sorcery", "Exile cards from the top of your library until you exile cards with total mana " +
        "value 5 or greater. You may cast any number of spells from among them without paying their mana costs.")

    // CR 614.6: a nonland card put into the graveyard instead wasn't exiled, so the exiling goes on to the next one
    @Test
    fun theExilingGoesOnPastACardPutElsewhere() {
        for ((enchantment, found) in listOf(graveInstead to trinket, "Forest" to elk)) scenario {
            alice.battlefield(enchantment)
            alice.hand(hunt)
            alice.library("Forest", elk, "Forest", trinket, ox)
            alice.casts(hunt)
            playOut()
            assertEquals(listOf(found), state.player(alice.id).hand.map { nameOf(state.objOrThrow(it)) }, "with $enchantment")
        }
    }

    // CR 614.6: only the mana values of cards really exiled add up, each player's own
    @Test
    fun onlyCardsReallyExiledAddToTheTotal() = scenario(players = 3) {
        alice.hand(laughter)
        bob.battlefield(graveInstead)
        bob.library(elk, elk, "Forest")
        carol.library(elk, elk, "Forest")
        alice.casts(laughter)
        playOut()
        assertEquals(listOf(0, 1), listOf(bob, carol).map { state.player(it.id).library.size })
        expect {
            bob.graveyard has elk
            carol.exile has elk
        }
    }

    // CR 614.6: the same for one's own library, five mana value of cards really exiled: the creatures don't count
    @Test
    fun theTotalManaValueSkipsCardsPutElsewhere() = scenario {
        alice.battlefield(graveInstead)
        alice.hand(capstone)
        alice.library(elk, trinket, elk, trinket)
        alice.casts(capstone)
        playOut(may = false)
        assertEquals(0, state.player(alice.id).library.size)
        expect { alice.exile has trinket }
    }

    // ---- Each player may put counters (CR 101.4, 122.6)

    private val advocate = Cards.invent("Houfix Advocate", "{2}{W}", "Creature — Human Advisor", "At the beginning of your upkeep, each player may put two +1/+1 " +
        "counters on a creature they control. If a player does, creatures that player controls can't attack you or planeswalkers you control until your " +
        "next turn.", "1/4")
    private val ledger = Cards.invent("Houfix Ledger", "{1}{G}", "Enchantment", "Whenever you put one or more +1/+1 counters on a creature, you gain 1 life.")

    // CR 101.4, 122.6: each player decides, and the one who does puts the counters: Bob's "whenever you put", not Alice's
    // CR 508.1c, 611.2c: Bob's creatures, one that came later included, can't attack Alice until her next turn, but may attack Carol; Carol's may
    @Test
    fun eachPlayerWhoPutsCountersCantAttackHer() = scenario(players = 3) {
        alice.battlefield(advocate, ledger)
        bob.battlefield(ledger, ox)
        bob.hand(corsair)
        carol.battlefield(elk)
        listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest") }
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 4)
        // each is offered their own creatures; only Bob picks one
        playOut(ox)
        expect {
            ox.counters(p1p1) shouldBe 2
            elk.counters(p1p1) shouldBe 0
            bob.life shouldBe 21
            alice.life shouldBe 20
        }
        move(corsair, Zone.Battlefield)
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        for (creature in listOf(ox, corsair)) assertFailsWith<IllegalArgumentException> { bob.attacks(creature, defender = "alice") }
        bob.attacks(ox, corsair, defender = "carol")
        advanceTo(TurnStep.DeclareAttackers, turn = 6)
        carol.attacks(elk, defender = "alice")
        expect { elk.tapped shouldBe true }
    }
}
