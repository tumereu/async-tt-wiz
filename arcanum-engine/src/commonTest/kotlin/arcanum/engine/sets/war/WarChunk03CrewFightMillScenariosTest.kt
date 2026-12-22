package arcanum.engine.sets.war

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** War of the Spark chunk 03 in play: a search an opponent's own spell can't make (and one another player's spell can), creature spells that
 * can't be countered after a loyalty ability that adds mana, spells cast from the top of the library for life, another red source's damage
 * plus one, a spell exiled as it resolves and returned at the next end step, a return with a counter only as a creature, attacking tokens
 * that enter untapped, a win from drawing seven, and a Wolf token that fights as it enters. */
class WarChunk03CrewFightMillScenariosTest {
    private val mirrek = Cards.invent("Mirrek, Dream Render", "{1}{U/B}{U/B}", "Legendary Planeswalker — Ashiok", """
        Spells and abilities your opponents control can't cause their controller to search their library.
        [−1]: Target player mills four cards. Then exile each opponent's graveyard.
    """.trimIndent(), loyalty = "5")
    private val vorra = Cards.invent("Vorra, Anarch of Thorns", "{1}{R}{G}", "Legendary Planeswalker — Domri", """
        Creatures you control get +1/+0.
        [+1]: Add {R} or {G}. Creature spells you cast this turn can't be countered.
        [−2]: Target creature you control fights target creature you don't control.
    """.trimIndent(), loyalty = "3")
    private val bastion = Cards.invent("Tyrant's Bastion", "{3}{B}{B}{B}", "Legendary Artifact", """
        You may look at the top card of your library any time.
        You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost.
        {T}, Sacrifice ten nonland permanents: Each opponent loses 10 life.
    """.trimIndent())
    private val ressa = Cards.invent("Ressa, Venerated Flamecaller", "{4}{R}", "Legendary Planeswalker — Jaya", """
        If another red source you control would deal damage to a permanent or player, it deals that much damage plus 1 to that permanent or player instead.
        [−2]: Ressa deals 2 damage to any target.
    """.trimIndent(), loyalty = "5")
    private val plume = Cards.invent("Plume, the Restored", "{R}{W}{W}", "Legendary Creature — Angel", """
        Flying
        Whenever you cast an instant or sorcery spell that targets a creature you control, exile that card instead of putting it into your graveyard as it resolves. If you do, return it to your hand at the beginning of the next end step.
    """.trimIndent(), "3/4")
    private val sidestepText = "Exile target permanent you control. Return that card to the battlefield under its owner's control at the beginning of the " +
        "next end step. If it enters as a creature, it enters with an additional +1/+1 counter on it."
    private val sidestep = Cards.invent("Chronal Sidestep", "{1}{U}", "Instant", sidestepText)
    private val sidestep2 = Cards.invent("War03 Second Sidestep", "{1}{U}", "Instant", sidestepText)
    private val dreadnought = Cards.invent("Sunspire Dreadnought", "{6}{W}{W}", "Legendary Artifact — Vehicle", """
        Flying, first strike, vigilance
        Whenever Sunspire Dreadnought attacks, create two 4/4 white Angel creature tokens with flying and vigilance that are attacking.
        Crew 4 (Tap any number of creatures you control with total power 4 or more: This Vehicle becomes an artifact creature until end of turn.)
    """.trimIndent(), "5/5")
    private val varo = Cards.invent("Varo, Wielder of Riddles", "{1}{U}{U}{U}", "Legendary Planeswalker — Jace", """
        If you would draw a card while your library has no cards in it, you win the game instead.
        [+1]: Target player mills two cards. Draw a card.
        [−8]: Draw seven cards. Then if your library has no cards in it, you win the game.
    """.trimIndent(), loyalty = "4")
    private val kelvar = Cards.invent("Kelvar, Friend to Hounds", "{2}{G}{G}{W}", "Legendary Creature — Elf Scout", """
        When Kelvar enters, create Oska, Friend to Elves, a legendary 3/3 green and white Wolf creature token.
        Whenever a Wolf you control enters, you gain 3 life and that creature fights up to one target creature you don't control.
    """.trimIndent(), "3/3")
    private val tutor = Cards.invent("War03 Quick Tutor", "{B}", "Instant", "Search your library for a card, put that card into your hand, then shuffle.")
    private val path = Cards.invent("War03 Exile Path", "{W}", "Instant",
        "Exile target creature. Its controller may search their library for a basic land card, put that card onto the battlefield tapped, then shuffle.")
    private val denial = Cards.invent("War03 Flat Denial", "{U}{U}", "Instant", "Counter target spell.")
    private val emberJolt = Cards.invent("War03 Ember Jolt", "{R}", "Instant", "War03 Ember Jolt deals 2 damage to any target.")
    private val frostJolt = Cards.invent("War03 Frost Jolt", "{U}", "Instant", "War03 Frost Jolt deals 2 damage to any target.")
    private val growth = Cards.invent("War03 Sudden Growth", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val cub = Cards.invent("War03 Moss Cub", "{G}", "Creature — Bear", "", "1/1")
    private val elk = Cards.invent("War03 Grove Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val bear = Cards.invent("War03 Hill Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("War03 Siege Ox", "{3}{W}", "Creature — Ox", "", "4/4")
    private val idol = Cards.invent("War03 Brass Idol", "{2}", "Artifact", "")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Bob's own tutor can't make him search his library: no search is asked, nothing is found and his library keeps its cards (the shuffle
     * still happens); his spell that lets Carol search her own library does let her (the restriction is about each opponent's own spells and
     * abilities). */
    // CR 701.23, 101.2, 609.3
    @Test
    fun anOpponentsOwnSpellCantMakeThemSearch() = scenario(players = 3) {
        alice.battlefield(mirrek, counters = listOf(CounterKind.Loyalty to 5))
        bob.battlefield("Swamp", "Plains")
        bob.hand(tutor, path)
        bob.library("Island", "Forest")
        carol.battlefield(bear)
        carol.library("Mountain", "Forest")
        turn(number = 2, active = bob)
        bob.casts(tutor)
        resolveAll()
        assertNull(pending, "Bob isn't asked to search")
        expect {
            bob.hand has path
            bob.hand.size shouldBe 1
            bob.library.size shouldBe 2
        }
        bob.casts(path, target = bear)
        resolveAll()
        assertEquals(carol.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        carol.chooses("Forest")
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            carol.battlefield has "Forest"
            carol.library.size shouldBe 1
        }
    }

    /** The +1 uses the Stack (a loyalty ability is no mana ability); the creature cast with its green mana can't be countered, and gets +1/+0. */
    // CR 605.1a, 606.3; CR 101.2, 611.2c
    @Test
    fun aCreatureCastAfterThePlusOneCantBeCountered() = scenario {
        alice.battlefield(vorra, counters = listOf(CounterKind.Loyalty to 3))
        alice.hand(cub)
        bob.battlefield("Island", "Island")
        bob.hand(denial)
        alice.activates(vorra, ability = 0)
        expect { stack.size shouldBe 1 }
        resolveAll()
        assertEquals(listOf(Color.Red, Color.Green), decision<Decision.ChooseColor>().among)
        answer(Answer.ColorChoice(Color.Green))
        alice.casts(cub)
        alice.passes()
        bob.casts(denial, target = cub)
        resolveAll()
        expect {
            vorra.counters(CounterKind.Loyalty) shouldBe 4
            cub.zone shouldBe Zone.Battlefield
            cub.power shouldBe 2
            denial.zone shouldBe Zone.Graveyard
        }
    }

    /** The top card is cast for life equal to its mana value, with no land to pay mana; the land under it is then played from the top. */
    // CR 118.9, 305.1, 601.2f-h
    @Test
    fun castsFromTheTopForLifeThenPlaysTheLand() = scenario {
        alice.battlefield(bastion)
        alice.library(elk, "Forest")
        alice.casts(elk, way = permitted(elk))
        resolveAll()
        expect {
            alice.life shouldBe 17
            elk.zone shouldBe Zone.Battlefield
        }
        alice.plays("Forest")
        expect {
            alice.life shouldBe 17
            alice.battlefield has "Forest"
        }
    }

    /** A red spell deals one more; a blue spell and Ressa herself don't ("another red source"). */
    // CR 614.1a, 609.7
    @Test
    fun anotherRedSourceDealsOneMore() = scenario {
        alice.battlefield(ressa, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield("Mountain", "Island")
        alice.hand(emberJolt, frostJolt)
        alice.casts(emberJolt, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 17 }
        alice.casts(frostJolt, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 15 }
        alice.activates(ressa, ability = 0, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 13 }
    }

    /** The pump spell targeting Alice's creature is exiled as it resolves (its effect still happens), and comes back to her hand at the
     * beginning of the end step. */
    // CR 614.6, 603.7a, 608.2n
    @Test
    fun theSpellIsExiledAndReturnsAtTheEndStep() = scenario {
        alice.battlefield(plume, bear)
        alice.battlefield("Forest")
        alice.hand(growth)
        alice.casts(growth, target = bear)
        resolveAll()
        expect {
            growth.zone shouldBe Zone.Exile
            bear.power shouldBe 5
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { growth.zone shouldBe Zone.Hand }
    }

    /** At the end step both come back: the creature with a +1/+1 counter, the artifact (not a creature as it enters) without. */
    // CR 614.1c, 614.12, 603.7a
    @Test
    fun onlyTheCreatureReturnsWithACounter() = scenario {
        alice.battlefield(bear, idol)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(sidestep, sidestep2)
        alice.casts(sidestep, target = bear)
        resolveAll()
        alice.casts(sidestep2, target = idol)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            idol.zone shouldBe Zone.Exile
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.counters(p1p1) shouldBe 1
            idol.zone shouldBe Zone.Battlefield
            idol.counters(p1p1) shouldBe 0
        }
    }

    /** Crewed and attacking, it makes two Angels that are attacking too, untapped (vigilance or not, they were never declared as attackers). */
    // CR 508.4, 702.122a
    @Test
    fun attackingMakesTwoUntappedAttackingAngels() = scenario {
        alice.battlefield(dreadnought, ox)
        alice.activates(dreadnought, ability = 0, choosing = listOf(ox))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(dreadnought)
        resolveAll()
        val angels = state.combat!!.attackers.filter { it.id != card(dreadnought) }
        assertEquals(2, angels.size)
        assertTrue(angels.all { state.obj(it.id)?.tapped == false }, "the Angels enter untapped")
    }

    /** Drawing seven from a library of three: the fourth draw, from the empty library, is a win instead. */
    // CR 614.1a, 614.11, 104.2b
    @Test
    fun theMinusEightWinsWhenTheLibraryRunsOut() = scenario {
        alice.battlefield(varo, counters = listOf(CounterKind.Loyalty to 8))
        alice.library("Island", "Island", "Island")
        alice.activates(varo, ability = 1)
        resolveAll()
        assertTrue(state.player(bob.id).lost, "Bob loses when Alice wins")
        assertEquals(false, state.player(alice.id).lost)
    }

    /** Kelvar's Wolf token entering triggers its other ability: Alice gains 3 life and the token (not Kelvar) fights Bob's Bear. */
    // CR 603.2, 608.2c, 701.14a
    @Test
    fun theWolfTokenFightsAsItEnters() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Plains", "Plains")
        alice.hand(kelvar)
        bob.battlefield(bear)
        alice.casts(kelvar)
        resolveAll()
        targets(bear)
        resolveAll()
        expect {
            alice.life shouldBe 23
            bear.zone shouldBe Zone.Graveyard
            kelvar.view.obj?.damage shouldBe 0
        }
        assertEquals(2, state.obj(tokens("Oska, Friend to Elves").single())?.damage)
    }
}
