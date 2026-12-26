package arcanum.engine.sets.war

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** War of the Spark chunk 05 in play: opponents' spells that can't make you discard or sacrifice (three players, a discard to pay their "unless"
 * included), a named card revealed into hand, opponents held to one draw a turn, attackers of you or your planeswalkers dealt damage by your
 * Dragons, planeswalkers that become Dragons (no longer planeswalkers), loyalty for each planeswalker destroyed, permanents sacrificed or
 * returned as a creature enters, a face-down card returned when a token leaves, noncombat damage to you and your other permanents
 * prevented, power doubled with vigilance, cards discarded for red mana that stays, and a hand discarded for one more card. */
class WarChunk05PlaneswalkersAndShieldsScenariosTest {
    private val sarkhan = Cards.invent("Sarkhan the Wingbound", "{3}{R}{R}", "Legendary Planeswalker — Sarkhan", """
        Whenever a creature attacks you or a planeswalker you control, each Dragon you control deals 1 damage to that creature.
        [+1]: Until end of turn, each planeswalker you control becomes a 4/4 red Dragon creature and gains flying.
        [−3]: Create a 4/4 red Dragon creature token with flying.
    """.trimIndent(), loyalty = "5")
    private val eldersigil = Cards.invent("The Eldersigil", "{B}{B}", "Sorcery",
        "Destroy any number of target planeswalkers. Choose a planeswalker you control. Put two loyalty counters on it for each planeswalker destroyed this way.")
    private val reunion = Cards.invent("Heartwarming Reunion", "{2}{R}{W}", "Instant",
        "Discard all the cards in your hand, then draw that many cards plus one. You gain life equal to the number of cards in your hand.")
    private val neheb = Cards.invent("Neheb, Dreadhorde Brute", "{2}{R}{R}", "Legendary Creature — Zombie Minotaur Warrior", """
        Trample
        Whenever Neheb deals combat damage to a player or planeswalker, you may discard any number of cards. If you do, draw that many cards and add that much {R}. Until end of turn, you don't lose this mana as steps and phases end.
    """.trimIndent(), "5/4")
    private val tamiyo = Cards.invent("Tamiyo, Keeper of Tales", "{2}{G}{U}", "Legendary Planeswalker — Tamiyo", """
        Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents.
        [+1]: Choose a nonland card name, then reveal the top four cards of your library. Put all cards with the chosen name from among them into your hand and the rest into your graveyard.
        [−3]: Return target card from your graveyard to your hand.
    """.trimIndent(), loyalty = "5")
    private val rhamun = Cards.invent("God-Eternal Rhamun", "{3}{G}{G}", "Legendary Creature — Zombie God", """
        Deathtouch
        When God-Eternal Rhamun enters, double the power of each other creature you control until end of turn. Those creatures gain vigilance until end of turn.
        When God-Eternal Rhamun dies or is put into exile from the battlefield, you may put it into its owner's library third from the top.
    """.trimIndent(), "5/5")
    private val narset = Cards.invent("Narset, Veil Parter", "{1}{U}{U}", "Legendary Planeswalker — Narset", """
        Each opponent can't draw more than one card each turn.
        [−2]: Look at the top four cards of your library. You may reveal a noncreature, nonland card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
    """.trimIndent(), loyalty = "5")
    private val hellion = Cards.invent("Ravenous Hellion", "{2}{R}", "Creature — Hellion",
        "As this creature enters, you may sacrifice any number of creatures and/or planeswalkers. If you do, it enters with twice that many +1/+1 counters on it.",
        "2/2")
    private val sphinx = Cards.invent("Rescuing Sphinx", "{2}{U}{U}", "Creature — Sphinx", """
        Flying
        As this creature enters, you may return a nonland permanent you control to its owner's hand. If you do, this creature enters with a +1/+1 counter on it.
    """.trimIndent(), "3/2")
    private val ugin = Cards.invent("Ugin, the Unknowable", "{6}", "Legendary Planeswalker — Ugin", """
        Colorless spells you cast cost {2} less to cast.
        [+1]: Exile the top card of your library face down and look at it. Create a 2/2 colorless Spirit creature token. When that token leaves the battlefield, put the exiled card into your hand.
        [−3]: Destroy target permanent that's one or more colors.
    """.trimIndent(), loyalty = "4")
    private val drifter = Cards.invent("The Drifter", "{3}{W}", "Legendary Planeswalker", """
        Prevent all noncombat damage that would be dealt to you and other permanents you control.
        [−2]: Exile target creature with power 4 or greater.
    """.trimIndent(), loyalty = "5")

    private val bear = Cards.invent("War05 Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("War05 Hill Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val whelp = Cards.invent("War05 Ember Whelp", "{1}{R}", "Creature — Dragon", "Flying", "1/1")
    private val adept = Cards.invent("War05 Spark Adept", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: Draw a card.", loyalty = "3")
    private val rival = Cards.invent("War05 Rival Mage", "{2}{B}", "Legendary Planeswalker — Liliana", "[+1]: You gain 1 life.", loyalty = "4")
    private val mindRot = Cards.invent("War05 Mind Rot", "{2}{B}", "Sorcery", "Target player discards two cards.")
    private val discord = Cards.invent("War05 Wild Discord", "{1}{R}", "Sorcery", "Each player discards a card.")
    private val edict = Cards.invent("War05 Grim Edict", "{1}{B}", "Sorcery", "Each opponent sacrifices a creature.")
    private val toll = Cards.invent("War05 Weeping Toll", "{1}{B}", "Sorcery", "Each player loses 2 life unless they discard a card.")
    private val insight = Cards.invent("War05 Twin Insight", "{1}{U}", "Instant", "Draw two cards.")
    private val jolt = Cards.invent("War05 Ember Jolt", "{R}", "Instant", "War05 Ember Jolt deals 2 damage to any target.")
    private val strike = Cards.invent("War05 Final Strike", "{1}{B}", "Instant", "Destroy target creature.")
    private val relic = Cards.invent("War05 Bronze Relic", "{2}", "Artifact", "")
    private val loyalty = CounterKind.Loyalty
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Resolves the Stack, answering the open decisions: yes to a may, the options named [names] for a choice of objects (else the first
     * options it needs). */
    private fun Scenario.chooseAlong(vararg names: String) {
        var guard = 0
        while (guard++ < 12) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ChooseObjects -> {
                    val wanted = names.mapNotNull { n -> d.options.firstOrNull { nameOf(state.objOrThrow(it)) == n } }.distinct()
                    answer(Answer.Objects(if (wanted.isNotEmpty()) wanted.take(d.max ?: wanted.size) else d.options.take(maxOf(d.min, 1))))
                }
                is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
                null -> if (state.stack.isEmpty()) return else allPass()
                else -> return
            }
        }
    }

    // CR 101.2, 609.3, 701.9a, 701.21a: an opponent's "each player discards" and "each opponent sacrifices" don't make alice discard or
    // sacrifice; carol, also bob's opponent, does both, and bob discards to his own spell
    @Test
    fun tamiyoKeepsOpponentsFromMakingYouDiscardOrSacrifice() = scenario(players = 3) {
        alice.battlefield(tamiyo, counters = listOf(loyalty to 5))
        alice.battlefield(bear)
        alice.hand(elk)
        carol.battlefield(bear)
        carol.hand(elk)
        bob.battlefield("Mountain", "Mountain", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        bob.hand(discord, edict, mindRot, whelp)
        turn(number = 2, active = bob)
        bob.casts(discord)
        chooseAlong(whelp)
        bob.casts(edict)
        chooseAlong()
        expect {
            alice.hand has elk
            alice.battlefield has bear
            carol.graveyard has elk
            carol.graveyard has bear
            bob.graveyard has whelp
        }
        bob.casts(mindRot, target = "alice")
        chooseAlong()
        expect { alice.hand has elk }
    }

    // CR 118.1, 118.12a, 614.17b (rulings register; the official release notes, 2019-04-19): the discard of an opponent's "unless they discard a card" is a cost that
    // spell contains, so it is one the spell would cause: alice can't choose to pay it and loses the life
    @Test
    fun tamiyosControllerCantDiscardToPayAnOpponentsUnless() = scenario(players = 3) {
        alice.battlefield(tamiyo, counters = listOf(loyalty to 5))
        alice.hand(elk)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(toll)
        turn(number = 2, active = bob)
        bob.casts(toll)
        var guard = 0
        while (guard++ < 10) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(d.player == alice.id && d.payable))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(maxOf(d.min, 1))))
                null -> if (state.stack.isEmpty()) break else allPass()
                else -> break
            }
        }
        expect {
            alice.hand has elk
            alice.life shouldBe 18
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 201.3 (a nonland card name), 701.20a: all revealed cards with the chosen name go to hand, the rest to the graveyard
    @Test
    fun tamiyoPutsTheNamedCardsIntoHand() = scenario {
        alice.battlefield(tamiyo, counters = listOf(loyalty to 5))
        alice.library(bear, "Island", bear, elk, "Forest")
        alice.activates(tamiyo)
        resolveAll()
        decision<Decision.ChooseCardName>()
        answer(Answer.CardName(bear))
        resolveAll()
        expect {
            alice.hand.names.count { it == bear } shouldBe 2
            alice.graveyard has "Island"
            alice.graveyard has elk
            alice.library has "Forest"
            alice.library.size shouldBe 1
            tamiyo.counters(loyalty) shouldBe 6
        }
    }

    // CR 121.2, 101.2: each opponent draws only their first card of the turn; Narset's controller draws both
    @Test
    fun narsetHoldsOpponentsToOneDrawEachTurn() = scenario(players = 3) {
        alice.battlefield(narset, counters = listOf(loyalty to 5))
        alice.battlefield("Island", "Island")
        alice.hand(insight)
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield("Island", "Island")
        bob.hand(insight)
        bob.library("Swamp", "Swamp", "Swamp")
        carol.battlefield("Island", "Island")
        carol.hand(insight)
        carol.library("Forest", "Forest", "Forest")
        turn(number = 2, active = bob)
        bob.casts(insight)
        resolveAll()
        bob.passes()
        carol.casts(insight)
        resolveAll()
        bob.passes()
        carol.passes()
        alice.casts(insight)
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            carol.hand.size shouldBe 1
            alice.hand.size shouldBe 2
            bob.library.size shouldBe 2
            carol.library.size shouldBe 2
        }
    }

    // CR 508.1, 603.2: only the attack on alice's planeswalker triggers (not the one on carol); each Dragon alice controls deals it 1 damage
    // (CR 120.3), so the 2/2 dies before blocks
    @Test
    fun sarkhanPunishesAnAttackOnItsController() = scenario(players = 3) {
        alice.battlefield(sarkhan, counters = listOf(loyalty to 5))
        alice.battlefield(whelp, whelp)
        bob.battlefield(bear, elk)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), TargetRef.Object(card(sarkhan))), Attack(card(elk), TargetRef.Player(carol.id)))))
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.battlefield has elk
            card(elk).view.obj?.damage shouldBe 0
        }
    }

    // CR 205.1a: until end of turn each planeswalker alice controls is a 4/4 red Dragon creature with flying and no longer a planeswalker;
    // its loyalty counters stay, and damage dealt to it doesn't remove them (CR 120.3c, 306.8 are for planeswalkers)
    @Test
    fun sarkhanTurnsPlaneswalkersIntoDragons() = scenario {
        alice.battlefield(sarkhan, counters = listOf(loyalty to 5))
        alice.battlefield(adept, counters = listOf(loyalty to 3))
        bob.battlefield("Mountain")
        bob.hand(jolt)
        alice.activates(sarkhan)
        resolveAll()
        expect {
            sarkhan.types shouldBe listOf(CardType.Creature)
            sarkhan.subtypes shouldBe listOf(Subtype("Dragon"))
            sarkhan.colors shouldBe listOf(Color.Red)
            sarkhan.power shouldBe 4
            sarkhan.toughness shouldBe 4
            sarkhan hasKeyword Keyword.Flying.kind
            adept.types shouldBe listOf(CardType.Creature)
            adept.power shouldBe 4
            sarkhan.counters(loyalty) shouldBe 6
        }
        alice.passes()
        bob.casts(jolt, target = sarkhan)
        resolveAll()
        expect {
            sarkhan.zone shouldBe Zone.Battlefield
            sarkhan.counters(loyalty) shouldBe 6
        }
    }

    // CR 701.8a, 608.2c: two loyalty counters for each of the two planeswalkers destroyed (bob's and carol's), on the one alice chooses
    @Test
    fun eldersigilAddsLoyaltyForEachDestroyedPlaneswalker() = scenario(players = 3) {
        alice.battlefield(adept, counters = listOf(loyalty to 3))
        alice.battlefield("Swamp", "Swamp")
        alice.hand(eldersigil)
        bob.battlefield(rival, counters = listOf(loyalty to 4))
        carol.battlefield(narset, counters = listOf(loyalty to 5))
        alice.casts(eldersigil, targets = listOf(rival, narset))
        resolveAll()
        chooseAlong(adept)
        expect {
            bob.graveyard has rival
            carol.graveyard has narset
            adept.counters(loyalty) shouldBe 7
        }
    }

    // CR 614.1c, 614.12, 701.21a: the creature and planeswalker sacrificed as it enters give it four +1/+1 counters
    @Test
    fun hellionEntersWithTwiceTheSacrificedCount() = scenario {
        alice.battlefield(bear, elk)
        alice.battlefield(adept, counters = listOf(loyalty to 3))
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(hellion)
        alice.casts(hellion)
        resolveAll()
        chooseAlong(bear, adept)
        expect {
            alice.graveyard has bear
            alice.graveyard has adept
            alice.battlefield has elk
            hellion.counters(p1p1) shouldBe 4
            hellion.power shouldBe 6
        }
    }

    // CR 614.1c, 614.12: returning a nonland permanent as it enters gives it a +1/+1 counter
    @Test
    fun sphinxReturnsAPermanentForACounter() = scenario {
        alice.battlefield(relic)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(sphinx)
        alice.casts(sphinx)
        resolveAll()
        chooseAlong(relic)
        expect {
            alice.hand has relic
            sphinx.counters(p1p1) shouldBe 1
            sphinx.power shouldBe 4
        }
    }

    // CR 406.3 (alice may go on looking at the face-down card), 603.7a, 603.7c: when the Spirit leaves, the exiled card goes to her hand
    @Test
    fun uginReturnsTheExiledCardWhenTheTokenLeaves() = scenario {
        alice.battlefield(ugin, counters = listOf(loyalty to 4))
        alice.library(elk, "Forest")
        bob.battlefield("Swamp", "Swamp")
        bob.hand(strike)
        alice.activates(ugin)
        resolveAll()
        expect {
            alice.exile has elk
            card(elk).view.obj?.faceDown shouldBe true
            alice.hand lacks elk
            ugin.counters(loyalty) shouldBe 5
        }
        assertEquals(1, tokens("Spirit Token").size)
        alice.passes()
        bob.casts(strike, target = "Spirit Token")
        chooseAlong()
        expect { alice.hand has elk }
    }

    // CR 615.1, 615.6: bob's noncombat damage to alice and to her creature is prevented, to the Drifter itself and to carol's creature it isn't
    @Test
    fun drifterPreventsNoncombatDamageToYouAndYourOtherPermanents() = scenario(players = 3) {
        alice.battlefield(drifter, counters = listOf(loyalty to 5))
        alice.battlefield(bear)
        carol.battlefield(elk)
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(jolt, jolt, jolt, jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "alice")
        resolveAll()
        bob.casts(jolt, target = bear)
        resolveAll()
        bob.casts(jolt, target = drifter)
        resolveAll()
        bob.casts(jolt, target = elk)
        resolveAll()
        expect {
            alice.life shouldBe 20
            card(bear).view.obj?.damage shouldBe 0
            drifter.counters(loyalty) shouldBe 3
            card(elk).view.obj?.damage shouldBe 2
        }
    }

    // CR 701.10b (+X/+0, X its power), 611.2c: the creatures alice controls as it resolves get it and vigilance; Rhamun doesn't
    @Test
    fun rhamunDoublesPowerAndGrantsVigilance() = scenario {
        alice.battlefield(bear, elk)
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(rhamun)
        alice.casts(rhamun)
        resolveAll()
        chooseAlong()
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 2
            elk.power shouldBe 6
            bear hasKeyword Keyword.Vigilance.kind
            elk hasKeyword Keyword.Vigilance.kind
            rhamun.power shouldBe 5
            rhamun lacksKeyword Keyword.Vigilance.kind
        }
    }

    // CR 701.9a, 608.2c ("that many" is the number discarded), 106.4 (the mana stays through steps and phases until end of turn)
    @Test
    fun nehebTradesDiscardsForCardsAndRedMana() = scenario {
        alice.battlefield(neheb)
        alice.hand(bear, elk, whelp)
        alice.library("Mountain", "Mountain", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(neheb)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        assertTrue(pending is Decision.May || pending is Decision.ChooseObjects, "Neheb asks what to discard: $pending")
        chooseAlong(bear, elk)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has bear
            alice.graveyard has elk
            alice.hand has whelp
            alice.hand.size shouldBe 3
            alice.pool.count { it.color == Color.Red } shouldBe 2
            bob.life shouldBe 15
        }
    }

    // CR 701.9a, 608.2c: three cards discarded, four drawn, and the life gained is the hand's size then
    @Test
    fun reunionDrawsOneMoreThanItDiscards() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains")
        alice.hand(reunion, bear, elk, whelp)
        alice.library("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.casts(reunion)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.graveyard has elk
            alice.graveyard has whelp
            alice.hand.size shouldBe 4
            alice.life shouldBe 24
        }
        assertEquals(1, alice.library.size)
    }
}
