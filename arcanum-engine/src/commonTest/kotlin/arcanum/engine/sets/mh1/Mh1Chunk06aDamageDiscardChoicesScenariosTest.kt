package arcanum.engine.sets.mh1

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.option
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MH1 chunk 06a, played: damage counted from this object's counters as it is dealt, X damage to every creature and player paid with black mana
 * only, two cards discarded by the player dealt combat damage (three players), land cards discarded by choice counted for counters and draws, a
 * pump chosen as it resolves, an emblem that keeps its owner at 1 life against damage (one source or several at once) but not against a loss of
 * life, tokens per nonland card discarded, and an upkeep return that needs this card to be the only creature card in its owner's graveyard. */
class Mh1Chunk06aDamageDiscardChoicesScenariosTest {
    private val aria = Cards.invent("Cantata of Cinders", "{2}{R}", "Enchantment", """
        When this enchantment enters, each opponent gains 10 life.
        Whenever you cast an instant or sorcery spell, put a verse counter on this enchantment, then it deals damage equal to the number of verse counters on it to target player or planeswalker.
    """.trimIndent())
    private val rats = Cards.invent("Barrow Vermin", "{2}{B}", "Creature — Rat",
        "{X}: This creature deals X damage to each creature and each player. Spend only black mana on X.", "1/1")
    private val skelemental = Cards.invent("Stormbone Revenant", "{B}{R}{R}", "Creature — Elemental Skeleton", """
        Trample, haste
        Whenever this creature deals combat damage to a player, that player discards two cards.
        At the beginning of the end step, sacrifice this creature.
    """.trimIndent(), "6/1")
    private val cultivator = Cards.invent("Loam-Sowing Mantis", "{3}{G}", "Creature — Insect Druid",
        "When this creature enters, you may discard any number of land cards. Put that many +1/+1 counters on this creature and draw that many cards.", "2/2")
    private val endling = Cards.invent("Vestige Shifter", "{2}{B}{B}", "Creature — Zombie Shapeshifter", """
        {B}: This creature gains menace until end of turn.
        {B}: This creature gains deathtouch until end of turn.
        {B}: This creature gains undying until end of turn.
        {1}: This creature gets +1/-1 or -1/+1 until end of turn.
    """.trimIndent(), "3/3")
    private val serra = Cards.invent("Alira the Merciful", "{2}{W}{W}", "Legendary Planeswalker — Serra", """
        [+2]: Creatures you control with flying get +1/+1 until end of turn.
        [−3]: Create a 4/4 white Angel creature token with flying and vigilance.
        [−6]: You get an emblem with "If you control a creature, damage that would reduce your life total to less than 1 reduces it to 1 instead."
    """.trimIndent(), loyalty = "4")
    private val pyromancer = Cards.invent("Veteran Flamecaller", "{1}{R}{R}", "Creature — Human Shaman", """
        When this creature enters, discard two cards, then draw two cards. For each nonland card discarded this way, create a 1/1 red Elemental creature token.
        {3}{R}{R}, Exile this card from your graveyard: Create two 1/1 red Elemental creature tokens.
    """.trimIndent(), "2/2")
    private val spirit = Cards.invent("Hollowgrave Wisp", "{1}{B}{B}", "Creature — Spirit",
        "At the beginning of your upkeep, if this card is the only creature card in your graveyard, you may return this card to the battlefield.", "2/2")
    private val warding = Cards.invent("Hushed Warding", "{W}", "Instant", "You gain 1 life.")
    private val strike = Cards.invent("Ashveil Strike", "{R}", "Instant", "Ashveil Strike deals 5 damage to any target.")
    private val drain = Cards.invent("Cinderfall Trickle", "{B}", "Sorcery", "You lose 2 life.")
    private val brute = Cards.invent("Gravelmaw Brute", "{2}{G}", "Creature — Beast", "", "3/3")
    private val ox = Cards.invent("Dunewalker Ox", "{2}{W}", "Creature — Ox", "", "3/3")
    private val sentry = Cards.invent("Mirefen Sentry", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val verse = CounterKind.Named("verse")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Entering, it gives both opponents 10 life; each instant then adds a counter first, so the first deals 1 and the second 2. */
    // CR 603.2, 122.1, 608.2h (the counters on it as the damage is dealt), 115.4
    @Test
    fun ariaDealsDamageEqualToItsCountersAfterAddingOne() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Plains", "Plains")
        alice.hand(aria, warding, warding)
        alice.casts(aria, paying = listOf("Mountain", "Mountain#1", "Mountain#2"))
        resolveAll()
        alice.casts(warding)
        playOut("bob")
        alice.casts(warding)
        playOut("carol")
        expect {
            bob.life shouldBe 29
            carol.life shouldBe 28
            alice.life shouldBe 22
            aria.counters(verse) shouldBe 2
        }
    }

    /** X = 2 paid with two Swamps: 2 damage to every creature (its own included) and to every player. */
    // CR 107.3a, 120.2 (one event to every creature and player), 704.5g
    @Test
    fun ratsDealXDamageToEveryCreatureAndPlayer() = scenario(players = 3) {
        alice.battlefield(rats, brute, "Swamp", "Swamp")
        bob.battlefield(sentry)
        alice.activates(rats, x = 2)
        resolveAll()
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.graveyard has rats
            bob.graveyard has sentry
            brute.zone shouldBe Zone.Battlefield
        }
    }

    /** With only Mountains untapped, X = 1 can't be paid: only black mana may be spent on X. */
    // CR 107.3, 601.2h
    @Test
    fun ratsCantSpendOtherManaOnX() = scenario {
        alice.battlefield(rats, "Mountain", "Mountain")
        alice.battlefield("Swamp", tapped = true)
        alice.activates(rats, x = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    /** Carol, the player it hits, discards two cards of her choice; Bob keeps his hand. */
    // CR 510.2, 701.9a
    @Test
    fun skelementalMakesThePlayerItHitDiscardTwo() = scenario(players = 3) {
        alice.battlefield(skelemental)
        bob.hand("Island", "Forest")
        carol.hand("Island", "Forest", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skelemental, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        if (state.priority.holder == null) carol.blocks()
        advanceTo(TurnStep.CombatDamage)
        playOut("Island", "Plains")
        expect {
            carol.life shouldBe 14
            carol.hand.names shouldBe listOf("Forest")
            bob.hand.size shouldBe 2
        }
    }

    /** Only the land cards in hand are offered; two discarded give two counters and two cards. */
    // CR 701.9a, 608.2c
    @Test
    fun cultivatorCountsTheLandCardsDiscarded() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(cultivator, "Island", "Mountain", warding)
        alice.library("Plains", "Swamp", "Plains")
        alice.casts(cultivator)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card("Island"), card("Mountain")), choice.options.toSet())
        assertEquals(0, choice.min)
        alice.chooses("Island", "Mountain")
        resolveAll()
        expect {
            cultivator.counters(p1p1) shouldBe 2
            cultivator.power shouldBe 4
            alice.hand.size shouldBe 3
            alice.hand has warding
            alice.graveyard has "Island"
            alice.graveyard has "Mountain"
        }
    }

    /** Its controller picks -1/+1 as the ability resolves. */
    // CR 608.2d, 613.4c
    @Test
    fun endlingPumpIsChosenAsItResolves() = scenario {
        alice.battlefield(endling, "Swamp")
        alice.activates(endling, ability = 3)
        resolveAll()
        option("-1/+1")
        expect {
            endling.power shouldBe 2
            endling.toughness shouldBe 4
        }
    }

    /** With the emblem and a creature, 5 damage at 3 life leaves 1, twice; losing life isn't damage, so 2 life lost then takes her to -1. */
    // CR 114.1, 614.1a, 120.3a, 119.3, 704.5a
    @Test
    fun serraEmblemKeepsYouAtOneAgainstDamageOnly() = scenario {
        alice.battlefield(serra, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield(sentry, "Mountain", "Mountain", "Swamp")
        alice.hand(strike, strike, drain)
        alice.life = 3
        alice.activates(serra, ability = 2)
        resolveAll()
        alice.casts(strike, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 1 }
        alice.casts(strike, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 1 }
        alice.casts(drain)
        resolveAll()
        expect { state.player(alice.id).lost shouldBe true }
    }

    /** Without a creature the emblem does nothing: 5 damage at 3 life loses the game. */
    // CR 614.1a (the condition as the damage would be dealt), 704.5a
    @Test
    fun serraEmblemNeedsACreature() = scenario {
        alice.battlefield(serra, counters = listOf(CounterKind.Loyalty to 6))
        alice.battlefield("Mountain")
        alice.hand(strike)
        alice.life = 3
        alice.activates(serra, ability = 2)
        resolveAll()
        alice.casts(strike, target = "alice")
        resolveAll()
        expect { state.player(alice.id).lost shouldBe true }
    }

    /** Two unblocked 3/3s at once against Bob at 4 life with the emblem: one reduction, to 1. */
    // CR 510.2 (combat damage dealt at once), 614.1a, 120.3a
    @Test
    fun serraEmblemCapsSimultaneousCombatDamage() = scenario {
        bob.battlefield(serra, counters = listOf(CounterKind.Loyalty to 6))
        bob.battlefield(sentry)
        alice.battlefield(brute, ox)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        bob.life = 4
        turn(number = 1, active = bob)
        bob.activates(serra, ability = 2)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        hits(brute, ox)
        expect { bob.life shouldBe 1 }
    }

    /** Discarding a land and an instant makes one Elemental. */
    // CR 701.9a, 608.2c
    @Test
    fun pyromancerMakesATokenPerNonlandCardDiscarded() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(pyromancer, "Island", warding)
        alice.library("Plains", "Swamp")
        alice.casts(pyromancer)
        playOut("Island", warding)
        expect {
            alice.graveyard has "Island"
            alice.graveyard has warding
            alice.hand.size shouldBe 2
            alice.battlefield has "Elemental Token"
            alice.battlefield.names.count { it == "Elemental Token" } shouldBe 1
        }
    }

    /** Alone among the creature cards in her graveyard (a land beside it, a creature card in Bob's), it may return. */
    // CR 603.4, 113.6b
    @Test
    fun netherSpiritReturnsWhenItIsTheOnlyCreatureCard() = scenario {
        alice.graveyard(spirit, "Plains")
        bob.graveyard(sentry)
        aliceUpkeep()
        playOut()
        expect { spirit.zone shouldBe Zone.Battlefield }
    }

    /** Another creature card in her graveyard: it doesn't trigger. */
    // CR 603.4
    @Test
    fun netherSpiritStaysWithAnotherCreatureCard() = scenario {
        alice.graveyard(spirit, sentry)
        aliceUpkeep()
        expect {
            stack.isEmpty()
            spirit.zone shouldBe Zone.Graveyard
        }
    }
}
