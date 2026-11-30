package arcanum.engine.sets.stx

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * STX chunk 05: an opponent chosen as a Mastery resolves (CR 608.2d), a searched card judged in the graveyard (CR 400.7), a destroyed target's
 * mana value (CR 608.2h), a chosen form (CR 205.1a), mana for each permanent destroyed (CR 106.1a) and cost reductions for spells that target a
 * creature and for the next instant or sorcery (CR 601.2f). Invented cards with the real cards' oracle text.
 */
class StxChunk05ConditionsAndCastingScenariosTest {
    private val grim = Cards.invent("Grim Proficiency", "{3}{B}", "Instant", """
        You may pay {1}{B} rather than pay this spell's mana cost.
        If the {1}{B} cost was paid, an opponent draws a card.
        Exile target creature or planeswalker.
    """)
    private val lorecaller = Cards.invent("Vault Lorecaller", "{2}{B}{B}", "Creature — Human Warlock",
        "{T}: Search your library for a card, put it into your graveyard, then shuffle. If it's an instant or sorcery card, put a +1/+1 counter on this creature.", "3/3")
    private val spill = Cards.invent("Warded Spill", "{2}{G}", "Sorcery — Lesson",
        "Destroy target artifact or enchantment. If its mana value is 2 or less, create a 1/1 black and green Pest creature token with \"When this token dies, you gain 1 life.\"")
    private val reshaping = Cards.invent("Fickle Reshaping", "{1}{U}", "Sorcery — Lesson",
        "Until end of turn, target nonland permanent loses all abilities and becomes your choice of a blue Frog creature with base power and toughness 1/1 or a blue Octopus creature with base power and toughness 4/4.")
    private val rite = Cards.invent("Thinning Rite", "{2}{B}{G}", "Sorcery",
        "Destroy each nonland permanent with mana value 2 or less. Add {B} or {G} for each permanent destroyed this way.")
    private val isolde = Cards.invent("Quill Fencer Isolde", "{W}{B}", "Legendary Creature — Human Warlock", """
        Lifelink
        Menace (This creature can't be blocked except by two or more creatures.)
        Spells you cast that target a creature cost {2} less to cast.
    """, "2/2")
    private val muse = Cards.invent("Squall Muse", "{1}{U}{U/R}{R}", "Creature — Djinn Wizard", """
        Flying
        Whenever this creature attacks, the next instant or sorcery spell you cast this turn costs {X} less to cast, where X is this creature's power as this ability resolves.
    """, "2/4")
    private val ox = Cards.invent("Quadrangle Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val abacus = Cards.invent("Copper Abacus", "{1}", "Artifact", "{T}: Add {C}.")
    private val orrery = Cards.invent("Brass Lecture Orrery", "{3}", "Artifact", "{T}: Add {C}.")
    private val spark = Cards.invent("Seminar Spark", "{2}{R}", "Instant", "Seminar Spark deals 2 damage to any target.")
    private val essay = Cards.invent("Footnote Essay", "{1}{U}", "Sorcery", "Draw a card.")

    // CR 118.9: cast for {1}{B}; CR 608.2d: with two opponents Alice chooses Carol, who draws; the creature is exiled either way
    @Test
    fun alternativeCostAChosenOpponentDraws() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(ox)
        alice.hand(grim)
        carol.library("Island", "Forest")
        alice.casts(grim, target = ox, way = ownAlternative(grim))
        allPass()
        val choose = pending as Decision.ChoosePlayer
        assertTrue(bob.id in choose.options && carol.id in choose.options && alice.id !in choose.options, "only opponents: ${choose.options}")
        answer(Answer.Player(carol.id))
        playOut()
        expect {
            carol.hand.size shouldBe 1
            bob.hand.size shouldBe 0
            bob.battlefield.size shouldBe 0
        }
    }

    // CR 400.7, 608.2c: the card put into the graveyard is judged there: a sorcery gives the counter, a land doesn't
    @Test
    fun searchedSorceryInTheGraveyardGivesACounter() = scenario {
        alice.battlefield(lorecaller)
        alice.library(essay, "Forest", "Island")
        alice.activates(lorecaller)
        allPass()
        alice.chooses(essay)
        expect {
            alice.graveyard has essay
            card(lorecaller).counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
        }
    }

    @Test
    fun searchedLandGivesNoCounter() = scenario {
        alice.battlefield(lorecaller)
        alice.library(essay, "Forest", "Island")
        alice.activates(lorecaller)
        allPass()
        alice.chooses("Forest")
        expect {
            alice.graveyard has "Forest"
            card(lorecaller).counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 608.2h: the destroyed artifact's mana value as it last existed: 1 makes a Pest, 3 doesn't
    @Test
    fun cheapArtifactDestroyedMakesAPest() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        bob.battlefield(abacus)
        alice.hand(spill)
        alice.casts(spill, target = abacus)
        allPass()
        expect {
            bob.graveyard has abacus
            alice.battlefield has "Pest Token"
        }
    }

    @Test
    fun costlyArtifactDestroyedMakesNoPest() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        bob.battlefield(orrery)
        alice.hand(spill)
        alice.casts(spill, target = orrery)
        allPass()
        expect {
            bob.graveyard has orrery
            alice.battlefield.size shouldBe 3
        }
    }

    // CR 608.2d: the form is chosen as it resolves; CR 205.1a: the artifact becomes only a creature, a blue Octopus 4/4 without abilities;
    // CR 514.2: it ends with the turn
    @Test
    fun artifactBecomesTheChosenOctopus() = scenario {
        alice.battlefield("Island", "Island")
        bob.battlefield(orrery)
        alice.hand(reshaping)
        alice.casts(reshaping, target = orrery)
        allPass()
        assertEquals(listOf("Frog", "Octopus"), (pending as Decision.ChooseOption).options)
        answer(Answer.Option("Octopus"))
        expect {
            card(orrery).power shouldBe 4
            card(orrery).toughness shouldBe 4
            val c = card(orrery).view.characteristics!!
            assertEquals(listOf(CardType.Creature), c.types)
            assertEquals(listOf(Color.Blue), c.colors)
            assertTrue(c.abilities.isEmpty(), "loses all abilities: ${c.abilities}")
        }
    }

    // CR 701.8a, 106.1a: two permanents of mana value 2 or less are destroyed (the 3 stays), and each of the two mana is black or green as chosen
    @Test
    fun manaForEachPermanentDestroyed() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest")
        bob.battlefield(ox, abacus, orrery)
        alice.hand(rite)
        alice.casts(rite)
        allPass()
        val colors = mutableListOf(Color.Black, Color.Green)
        while (pending is Decision.ChooseColor) answer(Answer.ColorChoice(colors.removeAt(0)))
        expect {
            bob.graveyard has ox
            bob.graveyard has abacus
            bob.battlefield has orrery
        }
        assertEquals(listOf(Color.Black, Color.Green), alice.pool.map { it.color }.sortedBy { if (it == Color.Black) 0 else 1 })
    }

    // CR 601.2c, 601.2f: targeting a creature, the spell costs {2} less: one Mountain pays it
    @Test
    fun spellTargetingACreatureCostsLess() = scenario {
        alice.battlefield(isolde, "Mountain")
        bob.battlefield(ox)
        alice.hand(spark)
        alice.casts(spark, target = ox)
        allPass()
        expect { bob.graveyard has ox }
    }

    // CR 601.2f: targeting a player it costs its full {2}{R}: one Mountain can't pay
    @Test
    fun spellTargetingAPlayerCostsFull() = scenario {
        alice.battlefield(isolde, "Mountain")
        alice.hand(spark)
        alice.casts(spark, target = "bob")
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "{2}{R} with one Mountain")
    }

    // CR 608.2h, 601.2f: the attack trigger makes the next instant cost {2} less (the Muse's power), so one Mountain casts it
    @Test
    fun attackMakesTheNextInstantCheaper() = scenario {
        alice.battlefield(muse, "Mountain")
        alice.hand(spark)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(muse)
        allPass()
        alice.casts(spark, target = "bob")
        allPass()
        expect { bob.life shouldBe 18 }
    }
}
