package arcanum.engine.sets.war

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** War of the Spark chunk 04 in play: two mana of different colours (chosen by hand and by a payment), a card exiled face down cast only as a
 * creature spell, two lands that became legendary and share a new name, spells that target your creatures costing more (three players),
 * creature cards from every graveyard for their total mana value, an opponent choosing which cards stay, a spell copied with a new target and
 * returned, counters for loyalty counters (once for one event), a token count read after the counter, and damage redirected to a chosen
 * creature while it remains, or to the one an Aura enchanted after the Aura is gone. */
class WarChunk04ManaCostsAndChoicesScenariosTest {
    private val urn = Cards.invent("Mindfire Urn", "{4}", "Artifact", """
        This artifact enters tapped.
        {T}: Add two mana of different colors.
    """.trimIndent())
    private val sylvi = Cards.invent("Sylvi, Warden of the Wilds", "{2}{G}", "Legendary Planeswalker — Vivien", """
        You may cast creature spells as though they had flash.
        [+1]: Until your next turn, up to one target creature gains reach and vigilance.
        [−2]: Look at the top three cards of your library. Exile one face down and put the rest on the bottom of your library in any order. For as long as it remains exiled, you may cast it if it's a creature spell.
    """.trimIndent(), loyalty = "4")
    private val awakening = Cards.invent("Awakening of the Cityroot", "{3}{G}{G}", "Instant",
        "Put nine +1/+1 counters on target land you control. It becomes a legendary 0/0 Elemental creature with haste named Vitu-Ghazi. It's still a land.")
    private val awakening2 = Cards.invent("War04 Second Awakening", "{3}{G}{G}", "Instant",
        "Put nine +1/+1 counters on target land you control. It becomes a legendary 0/0 Elemental creature with haste named Vitu-Ghazi. It's still a land.")
    private val kesmira = Cards.invent("Kesmira, Veiled Mentor", "{3}{U}", "Legendary Planeswalker — Kasmina", """
        Spells your opponents cast that target a creature or planeswalker you control cost {2} more to cast.
        [−2]: Create a 2/2 blue Wizard creature token. Draw a card, then discard a card.
    """.trimIndent(), loyalty = "5")
    private val summon = Cards.invent("Summon the Deathless Host", "{4}{B}{B}", "Sorcery",
        "Choose any number of target creature and/or planeswalker cards in graveyards. Summon the Deathless Host deals damage to you equal to the " +
            "total mana value of those cards. Put them onto the battlefield under your control.")
    private val surrender = Cards.invent("Surrender to Darkness", "{2}{B}", "Sorcery", """
        Choose up to four target cards in your graveyard. If you control a Bolas planeswalker, return those cards to your hand. Otherwise, an opponent chooses two of them. Leave the chosen cards in your graveyard and put the rest into your hand.
        Exile Surrender to Darkness.
    """.trimIndent())
    private val reversal = Cards.invent("Spellturn Reversal", "{U}{U}", "Instant",
        "Copy target instant or sorcery spell, then return it to its owner's hand. You may choose new targets for the copy.")
    private val hydra = Cards.invent("Lifeweave Hydra", "{3}{G}{U}", "Creature — Hydra Mutant", """
        Trample
        This creature enters with a +1/+1 counter on it for each loyalty counter on planeswalkers you control.
        Whenever one or more loyalty counters are put on planeswalkers you control, put that many +1/+1 counters on this creature.
    """.trimIndent(), "4/4")
    private val grenko = Cards.invent("Grenko, Back Alley Boss", "{2}{R}", "Legendary Creature — Goblin",
        "Whenever Grenko attacks, put a +1/+1 counter on it, then create a number of 1/1 red Goblin creature tokens equal to Grenko's power.", "1/2")
    private val sacrifice = Cards.invent("Guardian's Sacrifice", "{W}", "Instant",
        "Choose a creature or planeswalker you control. All damage that would be dealt this turn to you and permanents you control is dealt to the " +
            "chosen permanent instead (if it's still on the battlefield).")
    private val bolasWalker = Cards.invent("War04 Dragon Tyrant", "{4}{U}{B}{R}", "Legendary Planeswalker — Bolas", "[+1]: You gain 1 life.", loyalty = "5")
    private val spread = Cards.invent("War04 Spreading Growth", "{G}", "Instant", "Proliferate.")
    private val jolt = Cards.invent("War04 Ember Jolt", "{R}", "Instant", "War04 Ember Jolt deals 2 damage to any target.")
    private val jolt2 = Cards.invent("War04 Second Jolt", "{R}", "Instant", "War04 Second Jolt deals 2 damage to any target.")
    private val jolt3 = Cards.invent("War04 Third Jolt", "{R}", "Instant", "War04 Third Jolt deals 2 damage to any target.")
    private val twinCast = Cards.invent("War04 Twin Insight", "{U}{R}", "Sorcery", "Draw a card.")
    private val greenPair = Cards.invent("War04 Twin Saplings", "{G}{G}", "Sorcery", "Draw a card.")
    private val quickTrick = Cards.invent("War04 Quick Trick", "{U}", "Instant", "Draw a card.")
    private val bear = Cards.invent("War04 Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("War04 Hill Elk", "{2}{G}", "Creature — Elk", "", "3/3")
    private val ox = Cards.invent("War04 Siege Ox", "{3}{W}", "Creature — Ox", "", "4/4")
    private val mercy = Cards.invent("War04 Mercy Ward", "{W}", "Enchantment — Aura", """
        Flash
        Enchant creature you control
        When this Aura enters, all damage that would be dealt this turn to you and permanents you control is dealt to enchanted creature instead.
        Enchanted creature gets +0/+3.
    """.trimIndent())
    private val shatter = Cards.invent("War04 Aura Shatter", "{1}{G}", "Instant", "Destroy target enchantment.")
    private val shifter = Cards.invent("War04 Aura Shifter", "{1}", "Artifact",
        "{1}{U}: Attach target Aura attached to a permanent to another permanent with the same controller.")
    private val ascension = Cards.invent("War04 Verdant Ascension", "{G}{U}", "Enchantment",
        "Whenever one or more +1/+1 counters are put on a creature you control, put that many growth counters on War04 Verdant Ascension.")
    private val massGrowth = Cards.invent("War04 Mass Growth", "{G}", "Sorcery", "Put two +1/+1 counters on each creature you control.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    /** Mana the pool holds, by colour. */
    private fun colorsOf(pool: List<arcanum.engine.state.ManaUnit>): List<Color?> = pool.map { it.color }

    // CR 106.1a, 605.3b: each mana a colour of its own: (owner, 2026-12-23) both colours chosen at once among the five, never one twice
    // nor only one
    @Test
    fun urnAddsTwoManaOfDifferentColors() = scenario {
        alice.battlefield(urn)
        alice.activates(urn)
        val asked = decision<Decision.ChooseColors>()
        assertEquals(5, asked.among.size)
        assertEquals(2 to 2, asked.min to asked.max, "exactly two colours")
        // Every answer listed: the ten pairs of different colours
        val listed = Engine.options(state, alice.id).filterIsInstance<Input.Answer>().map { (it.answer as Answer.Colors).chosen.toSet() }
        assertEquals(10, listed.toSet().size)
        assertTrue(listed.all { it.size == 2 }, "two different colours each: $listed")
        kotlin.test.assertFailsWith<IllegalArgumentException>("one colour twice") { answer(Answer.Colors(listOf(Color.Red, Color.Red))) }
        kotlin.test.assertFailsWith<IllegalArgumentException>("one colour only") { answer(Answer.Colors(listOf(Color.Red))) }
        answer(Answer.Colors(listOf(Color.Red, Color.Green)))
        expect { colorsOf(alice.pool).toSet() shouldBe setOf<Color?>(Color.Red, Color.Green) }
    }

    // CR 106.1a, 601.2g-h: one activation pays {U}{R}
    @Test
    fun urnPaysTwoDifferentColors() = scenario {
        alice.battlefield(urn)
        alice.hand(twinCast)
        alice.library("Island", "Island")
        alice.casts(twinCast)
        allPass()
        expect {
            alice.graveyard has twinCast
            urn.tapped shouldBe true
        }
    }

    // CR 106.1a: it can't make two mana of one colour, so {G}{G} can't be paid with it alone
    @Test
    fun urnCantPayTwoOfOneColor() = scenario {
        alice.battlefield(urn)
        alice.hand(greenPair)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(greenPair) }, "{G}{G} isn't payable")
    }

    // CR 406.3 (the exiled card may be looked at), 601.3 (cast as a creature spell only), 400.7, 401.4: the creature card is cast from exile,
    // an instant exiled the same way can't be
    @Test
    fun faceDownExiledCreatureMayBeCast() = scenario {
        alice.battlefield(sylvi, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Forest", "Forest")
        alice.library(bear, "Island", "Island", "Plains")
        alice.activates(sylvi, ability = 1)
        allPass()
        alice.chooses(bear)
        while (pending is Decision.ChooseObjects) answer(Answer.Objects((pending as Decision.ChooseObjects).options))
        expect {
            bear.zone shouldBe Zone.Exile
            alice.library.size shouldBe 3
        }
        alice.casts(bear, way = permitted(bear))
        allPass()
        expect { alice.battlefield has bear }
    }

    // CR 601.3: only as a creature spell; an exiled instant gives no way to cast it
    @Test
    fun faceDownExiledInstantMayNotBeCast() = scenario {
        alice.battlefield(sylvi, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Island")
        alice.library(quickTrick, "Forest", "Forest", "Plains")
        alice.activates(sylvi, ability = 1)
        allPass()
        alice.chooses(quickTrick)
        while (pending is Decision.ChooseObjects) answer(Answer.Objects((pending as Decision.ChooseObjects).options))
        expect { quickTrick.zone shouldBe Zone.Exile }
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(quickTrick) })
    }

    // CR 205.4, 612.8, 704.5j: each land becomes a legendary 9/9 named Vitu-Ghazi that is still a Forest; with two, the legend rule keeps one
    @Test
    fun twoAwakenedLandsMeetTheLegendRule() = scenario {
        alice.battlefield("Forest", "Plains")
        alice.hand(awakening, awakening2)
        alice.castsWithoutCosts(awakening, target = "Forest")
        allPass()
        expect {
            "Forest".power shouldBe 9
            "Forest".types.containsAll(listOf(CardType.Land, CardType.Creature)) shouldBe true
            "Forest".subtypes.containsAll(listOf(Subtype("Forest"), Subtype("Elemental"))) shouldBe true
            "Forest".view.characteristics!!.supertypes.contains(Supertype.Legendary) shouldBe true
            "Forest".view.characteristics!!.name shouldBe "Vitu-Ghazi"
            "Forest" hasKeyword Keyword.Haste.kind
        }
        alice.castsWithoutCosts(awakening2, target = "Plains")
        allPass()
        answer(Answer.Keep(card("Plains")))
        expect {
            alice.battlefield has "Plains"
            alice.graveyard has "Forest"
        }
    }

    // CR 601.2f, 115.1: bob's spell that targets alice's creature costs {2} more; his spell that targets carol's creature doesn't
    @Test
    fun opponentsSpellsTargetingYourCreaturesCostMore() = scenario(players = 3) {
        alice.battlefield(kesmira, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(ox)
        carol.battlefield(elk)
        bob.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.hand(jolt, jolt2)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = ox)
        expect { (0..3).count { card("Mountain", it).tapped } shouldBe 3 }
        allPass()
        bob.casts(jolt2, target = elk)
        allPass()
        expect {
            ox.view.obj?.damage shouldBe 2
            elk.view.obj?.damage shouldBe 2
        }
    }

    // CR 608.2b, 202.3, 120.3, 110.2: the damage is the total mana value of the targets still in graveyards; they enter under alice's control
    @Test
    fun returnsCardsFromEveryGraveyardForTheirTotalManaValue() = scenario(players = 3) {
        alice.graveyard(bear)
        bob.graveyard(elk)
        carol.graveyard(ox)
        alice.hand(summon)
        alice.castsWithoutCosts(summon, targets = listOf(bear, elk, ox))
        move(bear, Zone.Exile)
        allPass()
        expect {
            alice.life shouldBe 20 - 3 - 4
            elk.controller shouldBe alice.id
            ox.controller shouldBe alice.id
            bear.zone shouldBe Zone.Exile
        }
    }

    // CR 608.2d: with no Bolas planeswalker an opponent (alice picks which, three players) chooses two of the targets to stay; the rest return
    @Test
    fun anOpponentChoosesTwoThatStay() = scenario(players = 3) {
        alice.graveyard(bear, elk, ox)
        alice.hand(surrender)
        alice.castsWithoutCosts(surrender, targets = listOf(bear, elk, ox))
        resolveAll()
        val who = decision<Decision.ChoosePlayer>()
        assertEquals(setOf(bob.id, carol.id), who.options.toSet())
        answer(Answer.Player(carol.id))
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, choice.player)
        carol.chooses(bear, elk)
        resolveAll()
        expect {
            alice.hand has ox
            alice.graveyard has bear
            alice.graveyard has elk
            alice.exile has surrender
        }
    }

    // CR 608.2b, 609.3: with one legal target left the opponent chooses it: it stays and nothing returns
    @Test
    fun withOneLegalTargetLeftItStays() = scenario {
        alice.graveyard(bear, elk)
        alice.hand(surrender)
        alice.castsWithoutCosts(surrender, targets = listOf(bear, elk))
        move(bear, Zone.Exile)
        resolveAll()
        if (pending is Decision.ChooseObjects) bob.chooses(elk)
        resolveAll()
        expect {
            alice.graveyard has elk
            alice.hand lacks elk
            alice.exile has surrender
        }
    }

    // CR 608.2b: with a Bolas planeswalker every target returns
    @Test
    fun withABolasPlaneswalkerEveryTargetReturns() = scenario {
        alice.battlefield(bolasWalker, counters = listOf(CounterKind.Loyalty to 5))
        alice.graveyard(bear, elk)
        alice.hand(surrender)
        alice.castsWithoutCosts(surrender, targets = listOf(bear, elk))
        allPass()
        expect {
            alice.hand has bear
            alice.hand has elk
            alice.exile has surrender
        }
    }

    // CR 707.10c, 608.2c: the copy gets a new target as it is made; then bob's spell returns to his hand
    @Test
    fun copiesWithANewTargetThenReturnsTheSpell() = scenario {
        alice.battlefield(bear, "Island", "Island")
        bob.battlefield(ox)
        bob.hand(jolt)
        alice.hand(reversal)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(jolt, target = bear)
        bob.passes()
        alice.casts(reversal, target = jolt)
        allPass()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(target(ox))))
        resolveAll()
        expect {
            bob.hand has jolt
            ox.view.obj?.damage shouldBe 2
            bear.view.obj?.damage shouldBe 0
        }
    }

    // CR 614.1c, 614.12: it enters with a counter for each loyalty counter on planeswalkers you control; CR 122.6, 603.2c: proliferating two
    // planeswalkers triggers it once, for two
    @Test
    fun countsLoyaltyAsItEntersAndOnceForOneProliferate() = scenario {
        alice.battlefield(sylvi, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(kesmira, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(hydra, spread)
        alice.castsWithoutCosts(hydra)
        allPass()
        expect { hydra.counters(p1p1) shouldBe 9 }
        alice.castsWithoutCosts(spread)
        allPass()
        answer(Answer.Targets(listOf(target(sylvi), target(kesmira))))
        assertEquals(1, state.stack.size, "one trigger for the one event")
        allPass()
        expect {
            sylvi.counters(CounterKind.Loyalty) shouldBe 5
            hydra.counters(p1p1) shouldBe 11
        }
    }

    // CR 122.6, 306.5b: a planeswalker entering with loyalty counters has them put on it: as many +1/+1 counters for the Hydra
    @Test
    fun aPlaneswalkerEnteringWithLoyaltyCounts() = scenario {
        alice.battlefield(hydra)
        alice.hand(kesmira)
        alice.castsWithoutCosts(kesmira)
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 5 }
    }

    // CR 603.2c, 122.6: counters put on two creatures at once trigger "on a creature you control" once for each creature, and "that many" is
    // that creature's counters (Simic Ascendancy's wording, read since this chunk): 2 + 2 growth counters, not 4 + 4
    @Test
    fun thatManyCountsEachCreaturesOwnCounters() = scenario {
        alice.battlefield(ascension, bear, elk)
        alice.hand(massGrowth)
        alice.castsWithoutCosts(massGrowth)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 2
            elk.counters(p1p1) shouldBe 2
            ascension.counters(CounterKind.Named("growth")) shouldBe 4
        }
    }

    // CR 608.2c: the counter first, then as many Goblins as its power is then
    @Test
    fun countsPowerAfterTheCounter() = scenario {
        alice.battlefield(grenko)
        alice.library("Mountain", "Mountain")
        bob.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grenko)
        resolveAll()
        expect {
            grenko.counters(p1p1) shouldBe 1
            tokens("Goblin Token").size shouldBe 2
        }
    }

    // CR 608.2h: killed before its trigger resolves, it gets no counter and its power as it last existed (1) counts
    @Test
    fun countsLastKnownPowerWhenItLeftFirst() = scenario {
        alice.battlefield(grenko)
        alice.library("Mountain", "Mountain")
        bob.library("Island", "Island")
        bob.hand(jolt)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(grenko)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.castsWithoutCosts(jolt, target = grenko)
        resolveAll()
        expect {
            grenko.zone shouldBe Zone.Graveyard
            tokens("Goblin Token").size shouldBe 1
        }
    }

    // CR 614.9: this turn damage to alice and her permanents is dealt to the chosen creature; once it has left, damage is dealt as usual
    // (CR 120.1)
    @Test
    fun damageGoesToTheChosenCreatureWhileItRemains() = scenario {
        alice.battlefield(ox, bear)
        alice.hand(sacrifice)
        bob.hand(jolt, jolt2, jolt3)
        alice.castsWithoutCosts(sacrifice)
        allPass()
        alice.chooses(ox)
        bob.castsWithoutCosts(jolt, target = "alice")
        allPass()
        bob.castsWithoutCosts(jolt2, target = bear)
        allPass()
        expect {
            alice.life shouldBe 20
            ox.zone shouldBe Zone.Graveyard
            bear.view.obj?.damage shouldBe 0
        }
        bob.castsWithoutCosts(jolt3, target = "alice")
        allPass()
        expect { alice.life shouldBe 18 }
    }

    // CR 608.2h, 614.9: the Aura's redirection goes to the creature it enchanted as its trigger resolved, still after the Aura is destroyed
    @Test
    fun damageStillGoesToTheCreatureTheAuraEnchantedAfterItLeaves() = scenario {
        alice.battlefield(ox)
        alice.hand(mercy)
        bob.hand(shatter, jolt)
        alice.castsWithoutCosts(mercy, target = ox)
        resolveAll()
        bob.castsWithoutCosts(shatter, target = mercy)
        resolveAll()
        expect { mercy.zone shouldBe Zone.Graveyard }
        bob.castsWithoutCosts(jolt, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 20
            ox.view.obj?.damage shouldBe 2
        }
    }

    // CR 608.2h, 614.9: also after the Aura is moved to another creature, the redirection keeps the creature it enchanted as its trigger resolved
    @Test
    fun damageStillGoesToTheCreatureTheAuraEnchantedAfterItMoves() = scenario {
        alice.battlefield(ox, bear, shifter)
        alice.hand(mercy)
        bob.hand(jolt)
        alice.castsWithoutCosts(mercy, target = ox)
        resolveAll()
        // the bear is the only other permanent the Aura can enchant (CR 303.4d), so it moves there without a choice
        alice.activatesWithoutCosts(shifter, target = mercy)
        resolveAll()
        expect { bear.toughness shouldBe 5 }
        bob.castsWithoutCosts(jolt, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 20
            ox.view.obj?.damage shouldBe 2
            bear.view.obj?.damage shouldBe 0
        }
    }
}
