package arcanum.engine.sets.m19

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test
import kotlin.test.assertFails
import kotlin.test.assertFalse

/**
 * Core Set 2019 chunk 08 in play: a graveyard return paid by exiling seven other cards that works only in the graveyard (CR 113.6m),
 * a creature card returned tapped from your own graveyard, life equal to an exiled colorless creature's last known power (CR 608.2h),
 * an optional bounce of an opponent's creature among several opponents, a reanimation under your control as a black Zombie in
 * addition to its colors and types (CR 205.1b, 105.3) and a return to hand only while you control a Vivien planeswalker
 * (CR 602.5b). The cards are invented, with the real cards' exact oracle text.
 */
class M19Chunk08MoveScenariosTest {
    private val wyrm = Cards.invent("Ossuary Wyrm", "{3}{B}{B}", "Creature — Dragon Skeleton", """
        Flying
        {3}{B}{B}, Exile seven other cards from your graveyard: Return this card from your graveyard to the battlefield tapped.
    """, "5/4")
    private val roostwing = Cards.invent("Carrion Roostwing", "{4}{B}{B}", "Creature — Bird Spirit", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        {5}{B}{B}: Return target creature card from your graveyard to the battlefield tapped.
    """, "5/5")
    private val tally = Cards.invent("Hellfire Tally", "{B}", "Instant", "Exile target colorless creature. You gain life equal to its power.")
    private val sphinx = Cards.invent("Enigma Keeper Sphinx", "{4}{U}{U}", "Creature — Sphinx", """
        Flying (This creature can't be blocked except by creatures with flying or reach.)
        When Enigma Keeper Sphinx enters, you may return target creature an opponent controls to its owner's hand.
    """, "5/5")
    private val raised = Cards.invent("Raised from Dust", "{4}{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control. That creature is a black Zombie in addition to its other colors and types.")
    private val stalkcat = Cards.invent("Vivien's Stalkcat", "{2}{G}", "Creature — Cat Spirit", """
        Reach (This creature can block creatures with flying.)
        {2}{G}: Return this card from your graveyard to your hand. Activate only if you control a Vivien planeswalker.
    """, "3/2")

    private val vivien = Cards.invent("Vivien, Grove Warden", "{2}{G}{G}", "Legendary Planeswalker — Vivien", "[+1]: You gain 1 life.", loyalty = "3")
    private val mite = Cards.invent("Clockwork Mite", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val sentry = Cards.invent("Copper Sentry", "{3}{W}", "Artifact Creature — Golem", "", "2/2")
    private val tortoise = Cards.invent("Moss Tortoise", "{1}{G}", "Creature — Turtle", "", "1/4")

    // CR 113.6m, 602.2: activated from the graveyard, seven of the eight other cards exiled to pay; it returns tapped (CR 110.5b)
    @Test
    fun wyrmReturnsTappedByExilingSevenOtherCards() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(wyrm, "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.activates(wyrm, choosing = List(7) { "Island" })
        resolveAll()
        expect {
            wyrm.zone shouldBe Zone.Battlefield
            wyrm.tapped shouldBe true
            alice.graveyard.size shouldBe 1
            alice.exile.size shouldBe 7
        }
    }

    // CR 118.3, 601.2h: "seven other cards": the Wyrm itself doesn't count, so six others can't pay
    @Test
    fun wyrmNeedsSevenOtherCards() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(wyrm, "Island", "Island", "Island", "Island", "Island", "Island")
        assertFails { alice.activates(wyrm, choosing = List(7) { "Island" }) }
    }

    // CR 113.6m (audit false alarm): an ability whose effect returns this card from the graveyard works only there, not on the
    // battlefield
    @Test
    fun wyrmOnTheBattlefieldOffersNoReturn() = scenario {
        alice.battlefield(wyrm, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard("Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        assertFalse(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(wyrm) })
    }

    // CR 115.1, 400.7: only a creature card in your own graveyard can be chosen; it returns tapped under your control
    @Test
    fun roostwingReturnsACreatureCardFromYourGraveyardTapped() = scenario {
        alice.battlefield(roostwing, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(tortoise, "Island")
        bob.graveyard(mite)
        alice.activates(roostwing)
        expect { decision<Decision.Targets>().options.toSet() shouldBe setOf(target(tortoise)) }
        answer(Answer.Targets(listOf(target(tortoise))))
        paySuggested() // answering the target by hand leaves the payment open
        resolveAll()
        expect {
            tortoise.zone shouldBe Zone.Battlefield
            tortoise.tapped shouldBe true
            tortoise.controller shouldBe alice.id
            bob.graveyard has mite
        }
    }

    // CR 105.2c: only a colorless creature can be targeted; CR 608.2h: the life gained is its power as it last existed on the
    // battlefield (+1/+1 counters included), not the exiled card's
    @Test
    fun tallyGainsTheExiledCreaturesLastKnownPower() = scenario {
        alice.battlefield("Swamp")
        alice.hand(tally)
        bob.battlefield(mite, counters = listOf(CounterKind.PowerToughness(1, 1) to 2))
        bob.battlefield(tortoise)
        alice.casts(tally, target = mite)
        resolveAll()
        expect {
            bob.exile has mite
            alice.life shouldBe 23
        }
    }

    // CR 105.2c: a colored creature is no legal target, an artifact creature without color is
    @Test
    fun tallyTargetsOnlyColorlessCreatures() = scenario {
        alice.battlefield("Swamp")
        alice.hand(tally)
        bob.battlefield(mite, tortoise, sentry)
        alice.casts(tally)
        expect { decision<Decision.Targets>().options.toSet() shouldBe setOf(target(mite)) }
    }

    // CR 603.5 (may), 400.3 (its owner's hand), 109.5 with 3 players: either opponent's creature can be chosen, not your own
    @Test
    fun sphinxMayBounceEitherOpponentsCreature() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", tortoise)
        alice.hand(sphinx)
        bob.battlefield(mite)
        carol.battlefield(sentry)
        alice.casts(sphinx)
        resolveAll()
        expect { decision<Decision.Targets>().options.toSet() shouldBe setOf(target(mite), target(sentry)) }
        answer(Answer.Targets(listOf(target(sentry))))
        resolveAll()
        alice.answers(Answer.YesNo(true))
        resolveAll()
        expect {
            carol.hand has sentry
            bob.battlefield has mite
            alice.battlefield has tortoise
        }
    }

    // CR 603.5: declining leaves the creature where it is
    @Test
    fun sphinxMayDecline() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(sphinx)
        bob.battlefield(mite)
        alice.casts(sphinx)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(mite))))
        resolveAll()
        alice.answers(Answer.YesNo(false))
        resolveAll()
        expect { bob.battlefield has mite }
    }

    // CR 110.2a, 611.2e: an opponent's creature card enters under your control as a black Zombie, keeping its green color and Turtle
    // type (CR 105.3, 205.1b; audit false alarm)
    @Test
    fun raisedTakesAnOpponentsCreatureAsABlackZombie() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(raised)
        bob.graveyard(tortoise)
        alice.casts(raised, target = tortoise)
        resolveAll()
        expect {
            tortoise.zone shouldBe Zone.Battlefield
            tortoise.controller shouldBe alice.id
            tortoise.colors.toSet() shouldBe setOf(Color.Green, Color.Black)
            tortoise.subtypes.toSet() shouldBe setOf(Subtype("Turtle"), Subtype("Zombie"))
            tortoise.types shouldBe listOf(CardType.Creature)
        }
    }

    // CR 602.5b, 113.6m: from the graveyard to hand while you control a Vivien planeswalker
    @Test
    fun stalkcatReturnsWhileYouControlAVivien() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.battlefield(vivien, counters = listOf(CounterKind.Loyalty to 3))
        alice.graveyard(stalkcat)
        alice.activates(stalkcat)
        resolveAll()
        expect { alice.hand has stalkcat }
    }

    // CR 602.5b, 109.5: an opponent's Vivien isn't one you control
    @Test
    fun stalkcatNeedsYourOwnVivien() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        bob.battlefield(vivien, counters = listOf(CounterKind.Loyalty to 3))
        alice.graveyard(stalkcat)
        assertFails { alice.activates(stalkcat) }
    }
}
