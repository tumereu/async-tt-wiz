package arcanum.engine.sets.dtk

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** DTK chunk 08a: a sacrifice that costs life, a bonus for an only creature, casting from the graveyard for more, becoming a creature for a turn,
 * exiling any number of cards as a cost, and blocking as though with reach. */
class DtkChunk08aConditionsAndCostsScenariosTest {
    private val injury = Cards.invent("Provoked Injury", "{1}{B}", "Sorcery",
        "Target opponent sacrifices a green or white creature of their choice. If that player does, they lose 2 life.")
    private val prowling = Cards.invent("Lonely Prowling", "{3}{B}{B}", "Enchantment",
        "As long as you control exactly one creature, that creature gets +2/+0 and has deathtouch and lifelink.")
    private val headsman = Cards.invent("Ascended Headsman", "{2}{B}{B}", "Creature — Zombie Warrior", """
        This creature can't block.
        Other Zombie creatures you control get +1/+1.
        You may cast this creature from your graveyard if you pay {1} more to cast it for each other creature card in your graveyard.
    """, "4/3")
    private val flight = Cards.invent("Flight of the Wingless", "{1}{U}", "Instant",
        "Until end of turn, target creature you control becomes a blue Dragon Illusion with base power and toughness 4/4, loses all abilities, and gains flying.")
    private val belief = Cards.invent("Belief Embodied", "{W}", "Enchantment", """
        Whenever you cast a noncreature spell, put a lore counter on this enchantment.
        {2}{W}: Put a lore counter on this enchantment.
        {W}: Until end of turn, this enchantment becomes a Monk Avatar creature in addition to its other types and gains "This creature's power and toughness are each equal to the number of lore counters on it."
    """)
    private val weave = Cards.invent("Weave of Corpses", "{2}{B}", "Enchantment",
        "{1}{B}, Exile one or more creature cards from your graveyard: Create a tapped X/X black Zombie Horror creature token, where X is twice the number of cards exiled this way.")
    private val stalker = Cards.invent("Wyrm Stalker", "{W}", "Creature — Human Warrior", """
        Protection from Dragons
        This creature can block Dragons as though it had reach.
    """, "2/1")

    private val bear = Cards.invent("Dtk08 Steppe Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val boar = Cards.invent("Dtk08 Steppe Boar", "{2}{R}", "Creature — Boar", "Trample", "3/3")
    private val dragon = Cards.invent("Dtk08 Ember Dragon", "{4}{R}", "Creature — Dragon", "Flying", "4/4")
    private val hawk = Cards.invent("Dtk08 Steppe Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val sprouting = Cards.invent("Dtk08 Sprouting", "{G}", "Sorcery", "Target opponent creates a 1/1 green Saproling creature token.")
    private val slay = Cards.invent("Dtk08 Sudden Slaying", "{B}", "Instant", "Destroy target creature.")

    private val lore = CounterKind.Lore

    private fun swamps(count: Int): Array<String> = Array(count) { "Swamp" }

    private fun Scenario.waysToCast(name: String): List<CastWay> =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }.distinct()

    // ---- "If that player does"

    // CR 701.21a, 608.2c: the target opponent chooses among their green and white creatures and loses life for it; nobody else does
    @Test
    fun sacrificingCostsTwoLife() = scenario(players = 3) {
        alice.battlefield(*swamps(2))
        alice.hand(injury)
        bob.battlefield(boar, bear)
        carol.battlefield(hawk)
        alice.casts(injury, target = "bob")
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Graveyard
            boar.zone shouldBe Zone.Battlefield
            hawk.zone shouldBe Zone.Battlefield
            bob.life shouldBe 18
            carol.life shouldBe 20
        }
    }

    // CR 608.2c: nothing green or white to sacrifice: no life lost
    @Test
    fun sacrificingNothingCostsNoLife() = scenario {
        alice.battlefield(*swamps(2))
        alice.hand(injury)
        bob.battlefield(boar)
        alice.casts(injury, target = "bob")
        playOut()
        expect {
            boar.zone shouldBe Zone.Battlefield
            bob.life shouldBe 20
        }
    }

    // CR 111.7: a sacrificed token was sacrificed, though it's gone
    @Test
    fun sacrificingATokenCostsLifeToo() = scenario {
        alice.battlefield("Forest", *swamps(2))
        alice.hand(sprouting, injury)
        alice.casts(sprouting, target = "bob")
        playOut()
        expect { bob.battlefield has "Saproling Token" }
        alice.casts(injury, target = "bob")
        playOut("Saproling Token")
        expect { bob.life shouldBe 18 }
    }

    // ---- "exactly one creature"

    // CR 611.3a, 613.4c: opponents' creatures don't count; a second creature ends it for both, and the one left has it again
    @Test
    fun onlyTheOnlyCreatureIsStronger() = scenario {
        alice.battlefield(prowling, bear, "Mountain", "Mountain", "Mountain", "Swamp")
        bob.battlefield(hawk, dragon)
        alice.hand(boar, slay)
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 2
            bear hasKeyword Keyword.Deathtouch
            bear hasKeyword Keyword.Lifelink
            hawk.power shouldBe 1
        }
        alice.casts(boar, paying = listOf("Mountain", "Mountain", "Mountain"))
        playOut()
        expect {
            bear.power shouldBe 2
            bear lacksKeyword Keyword.Lifelink
            boar.power shouldBe 3
        }
        alice.casts(slay, target = bear)
        playOut()
        expect {
            boar.power shouldBe 5
            boar hasKeyword Keyword.Deathtouch
        }
    }

    // ---- Cast from the graveyard for more

    // CR 601.2f: two other creature cards there make it cost {4}{B}{B}; a noncreature card and an opponent's card don't count
    @Test
    fun castFromTheGraveyardForEachOtherCreatureCard() = scenario {
        alice.battlefield(*swamps(5))
        alice.graveyard(headsman, bear, boar, slay)
        bob.graveyard(hawk)
        assertEquals(emptyList(), waysToCast(headsman))
        alice.battlefield("Swamp")
        alice.casts(headsman, way = waysToCast(headsman).single())
        playOut()
        expect {
            headsman.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == "Swamp" } shouldBe 6
            state.objects.values.count { it.zone == Zone.Battlefield && it.tapped } shouldBe 6
        }
    }

    // CR 601.2f: alone there it costs only its mana cost, and so it does from the hand whatever the graveyard holds
    @Test
    fun noMoreWhenAloneOrFromTheHand() {
        scenario {
            alice.battlefield(*swamps(4))
            alice.graveyard(headsman)
            alice.casts(headsman, way = waysToCast(headsman).single())
            playOut()
            expect { headsman.zone shouldBe Zone.Battlefield }
        }
        scenario {
            alice.battlefield(*swamps(4))
            alice.hand(headsman)
            alice.graveyard(bear, boar)
            alice.casts(headsman)
            playOut()
            expect { headsman.zone shouldBe Zone.Battlefield }
        }
    }

    // ---- Becoming a creature

    // CR 205.1a, 613.1d–f, 613.4b, 514.2
    @Test
    fun aDragonIllusionForATurn() = scenario {
        alice.battlefield("Island", "Island", boar)
        alice.hand(flight)
        alice.casts(flight, target = boar)
        playOut()
        expect {
            boar.power shouldBe 4
            boar.toughness shouldBe 4
            boar.subtypes.toSet() shouldBe setOf(Subtype("Dragon"), Subtype("Illusion"))
            boar.colors shouldBe listOf(Color.Blue)
            boar hasKeyword Keyword.Flying
            boar lacksKeyword Keyword.Trample
        }
    }

    // CR 611.2a, 613.4b, 514.2: its size follows its counters, also those put on it later; it stops being a creature as the turn ends
    @Test
    fun theEnchantmentIsAsBigAsItsLore() = scenario {
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.battlefield(belief, counters = listOf(lore to 2))
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        expect { belief.types shouldBe listOf(CardType.Enchantment) }
        alice.activates(belief, ability = 1)
        playOut()
        expect {
            belief.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
            belief.subtypes.toSet() shouldBe setOf(Subtype("Monk"), Subtype("Avatar"))
            belief.power shouldBe 2
        }
        alice.activates(belief, ability = 0)
        playOut()
        expect {
            belief.power shouldBe 3
            belief.toughness shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            belief.types shouldBe listOf(CardType.Enchantment)
            belief.counters(lore) shouldBe 3
        }
    }

    // ---- Exiling one or more cards

    // CR 602.2b, 608.2h: X is twice the cards the cost exiled, even when one of them has left exile by then; noncreature cards can't be exiled for it
    @Test
    fun theHorrorIsTwiceTheCardsExiled() = scenario {
        alice.battlefield(weave, *swamps(2))
        alice.graveyard(bear, boar, hawk, slay)
        alice.activates(weave, choosing = listOf(bear, boar))
        expect {
            bear.zone shouldBe Zone.Exile
            boar.zone shouldBe Zone.Exile
            hawk.zone shouldBe Zone.Graveyard
        }
        move(bear, Zone.Hand)
        playOut()
        expect {
            "Zombie Horror Token".power shouldBe 4
            "Zombie Horror Token".toughness shouldBe 4
            "Zombie Horror Token".tapped shouldBe true
            slay.zone shouldBe Zone.Graveyard
        }
    }

    // CR 118.3: with no creature card there the cost can't be paid
    @Test
    fun oneCardAtLeastIsExiled() = scenario {
        alice.battlefield(weave, *swamps(2))
        alice.graveyard(slay)
        assertEquals(0, Engine.options(state, alice.id).filterIsInstance<Input.Activate>().count { it.source == card(weave) })
        alice.graveyard(bear)
        assertEquals(1, Engine.options(state, alice.id).filterIsInstance<Input.Activate>().count { it.source == card(weave) })
    }

    // ---- As though it had reach

    // CR 609.4, 702.9b, 509.1b: a Dragon with flying, but no other creature with flying
    @Test
    fun blocksFlyingDragonsOnly() = scenario {
        alice.battlefield(dragon, hawk)
        bob.battlefield(stalker, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dragon, hawk)
        advanceTo(TurnStep.DeclareBlockers)
        expect { stalker lacksKeyword Keyword.Reach }
        assertFailsWith<IllegalArgumentException> { bob.blocks(stalker to hawk) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to dragon) }
        bob.blocks(stalker to dragon)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        // CR 702.16e: protection prevents the Dragon's damage
        expect { stalker.zone shouldBe Zone.Battlefield }
    }
}
