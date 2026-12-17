package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** IKO chunk 04b: Mythos conditions on the target or the mana spent, you choosing for each player, excess damage with trample, a two-kind cost
 * reduction, prevented damage as counters, mana of a type a nonland permanent produced. */
class IkoChunk04bMythosScenariosTest {
    private val unmaking = Cards.invent("Mythic Unmaking", "{2}{B}", "Instant",
        "Destroy target nonland permanent if it's a creature or if {G}{W} was spent to cast this spell.")
    private val reckoning = Cards.invent("Mythic Reckoning", "{2}{W}{W}", "Sorcery",
        "Each player chooses an artifact, a creature, an enchantment, and a planeswalker from among the nonland permanents they control, then sacrifices the rest. If {B}{R} was spent to cast this spell, you choose the permanents for each player instead.")
    private val gore = Cards.invent("Trampling Gore", "{1}{G}", "Instant",
        "Target creature you control deals damage equal to its power to target creature you don't control. If the creature you control has trample, excess damage is dealt to that creature's controller instead.")
    private val insight = Cards.invent("Kindred Insight", "{2}{U}", "Sorcery", """
        This spell costs {2} less to cast if you control a Human creature and a non-Human creature.
        Draw two cards.
    """)
    private val ibex = Cards.invent("Stormhide Ibex", "{2}{W}", "Creature — Bird Goat", """
        Flying
        If noncombat damage would be dealt to this creature, prevent that damage. Put a +1/+1 counter on this creature for each 1 damage prevented this way.
    """, "1/3")
    private val tavrin = Cards.invent("Tavrin, Bonded Prodigy", "{G}{U}", "Legendary Creature — Human Druid", """
        Whenever you tap a nonland permanent for mana, add one mana of any type that permanent produced.
        {5}{G}{U}: Look at the top five cards of your library. You may put a non-Human creature card from among them onto the battlefield. Put the rest on the bottom of your library in a random order.
    """, "2/2")

    private val totem = Cards.invent("Iko4b Brass Totem", "{3}", "Artifact", "")
    private val bear = Cards.invent("Iko4b Thicket Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Iko4b Plow Ox", "{2}{W}", "Creature — Ox", "", "2/4")
    private val charger = Cards.invent("Iko4b Tusked Charger", "{3}{G}", "Creature — Boar", "Trample", "5/5")
    private val brute = Cards.invent("Iko4b Plain Brute", "{3}{G}", "Creature — Beast", "", "5/5")
    private val venomhorn = Cards.invent("Iko4b Venomhorn", "{2}{B}{G}", "Creature — Beast", "Deathtouch, trample", "3/3")
    private val scout = Cards.invent("Iko4b Village Scout", "{W}", "Creature — Human Scout", "", "1/1")
    private val shot = Cards.invent("Iko4b Ember Shot", "{R}", "Instant", "Iko4b Ember Shot deals 2 damage to target creature.")
    private val sureShot = Cards.invent("Iko4b Sure Shot", "{R}", "Instant", "Damage can't be prevented this turn. Iko4b Sure Shot deals 2 damage to target creature.")
    private val tender = Cards.invent("Iko4b Grove Tender", "{G}", "Creature — Elf Druid", "{T}: Add {G}.", "1/1")

    // CR 608.2b, 608.2c: without {G}{W} spent a creature target is still destroyed
    @Test
    fun mythicUnmakingDestroysACreatureWithoutTheColors() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp")
        bob.battlefield(bear)
        alice.hand(unmaking)
        alice.casts(unmaking, target = bear)
        resolveAll()
        expect { bob.graveyard has bear }
    }

    // CR 608.2c, 601.2h: a noncreature target is spared unless {G}{W} was spent; with both colours spent it is destroyed
    @Test
    fun mythicUnmakingDestroysANoncreatureOnlyWithGreenAndWhiteSpent() {
        scenario {
            alice.battlefield("Swamp", "Swamp", "Forest")
            bob.battlefield(totem)
            alice.hand(unmaking)
            alice.casts(unmaking, target = totem)
            resolveAll()
            expect { bob.battlefield has totem; alice.graveyard has unmaking }
        }
        scenario {
            alice.battlefield("Swamp", "Forest", "Plains")
            bob.battlefield(totem)
            alice.hand(unmaking)
            alice.casts(unmaking, target = totem)
            resolveAll()
            expect { bob.graveyard has totem }
        }
    }

    // CR 608.2c, 101.4, 701.21a: with {B}{R} spent, the caster chooses what each of the other two players keeps; the rest are sacrificed
    @Test
    fun mythicReckoningWithBlackAndRedSpentYouChooseForEachPlayer() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Swamp", "Mountain")
        bob.battlefield(bear, ox, totem)
        carol.battlefield(brute, scout)
        alice.hand(reckoning)
        alice.casts(reckoning)
        resolveAll()
        val choosers = mutableListOf<Any>()
        val questions = mutableSetOf<String>()
        val named = mutableListOf<String>()
        val names = mapOf(alice.id to "Alice", bob.id to "Bob", carol.id to "Carol")
        while (pending is Decision.ChooseObjects) {
            val d = pending as Decision.ChooseObjects
            choosers += d.player
            questions += d.text
            named += d.named { names.getValue(it) }
            if (card(ox) in d.options) alice.chooses(ox) else alice.chooses(scout)
        }
        resolveAll()
        assertEquals(listOf<Any>(alice.id, alice.id), choosers)
        // The questions in the card's words: the permanents are another player's ("they control"), not the chooser's
        assertEquals(setOf("Choose a creature from among the nonland permanents they control."), questions)
        // A host names whom "they" means, in brackets after it: each player chosen for in turn
        assertEquals(listOf("Choose a creature from among the nonland permanents they (Bob) control.",
            "Choose a creature from among the nonland permanents they (Carol) control."), named)
        expect {
            bob.battlefield.names.toSet() shouldBe setOf(ox, totem)
            carol.battlefield.names.toSet() shouldBe setOf(scout)
        }
    }

    // CR 120.4a, 608.2c: the trampler deals 5 to a 2/2; the 3 beyond lethal go to that creature's controller, not to another opponent
    @Test
    fun tramplingGoreSendsExcessToThatCreaturesController() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", charger)
        bob.battlefield(bear)
        carol.battlefield(ox)
        alice.hand(gore)
        alice.casts(gore, targets = listOf(charger, bear))
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.life shouldBe 17
            carol.life shouldBe 20
        }
    }

    // CR 120.4a: without trample all the damage is dealt to the creature
    @Test
    fun tramplingGoreWithoutTrampleDealsNoExcess() = scenario {
        alice.battlefield("Forest", "Forest", brute)
        bob.battlefield(bear)
        alice.hand(gore)
        alice.casts(gore, targets = listOf(brute, bear))
        resolveAll()
        expect {
            bob.graveyard has bear
            bob.life shouldBe 20
        }
    }

    // CR 120.4a, 702.2c: from a source with deathtouch 1 damage is lethal, so 2 of the 3 are excess
    @Test
    fun tramplingGoreWithDeathtouchCountsOneAsLethal() = scenario {
        alice.battlefield("Forest", "Forest", venomhorn)
        bob.battlefield(ox)
        alice.hand(gore)
        alice.casts(gore, targets = listOf(venomhorn, ox))
        resolveAll()
        expect {
            bob.graveyard has ox
            bob.life shouldBe 18
        }
    }

    // CR 601.2f, 601.2h: with a Human and a non-Human creature it costs {U} (one Island tapped); with only the Human it costs {2}{U}
    @Test
    fun kindredInsightCostsLessWithAHumanAndANonHuman() {
        scenario {
            alice.battlefield("Island", "Island", "Island", scout, bear)
            alice.library("Plains", "Plains")
            alice.hand(insight)
            alice.casts(insight)
            resolveAll()
            expect {
                alice.hand.size shouldBe 2
                (0..2).count { card("Island", it).tapped } shouldBe 1
            }
        }
        scenario {
            alice.battlefield("Island", "Island", "Island", scout)
            alice.library("Plains", "Plains")
            alice.hand(insight)
            alice.casts(insight)
            resolveAll()
            expect {
                alice.hand.size shouldBe 2
                (0..2).count { card("Island", it).tapped } shouldBe 3
            }
        }
    }

    // CR 615.1a, 615.5: 2 noncombat damage is prevented and becomes two +1/+1 counters
    @Test
    fun stormhideIbexTurnsPreventedDamageIntoCounters() = scenario {
        alice.battlefield(ibex)
        bob.battlefield("Mountain")
        bob.hand(shot)
        turn(active = bob)
        bob.casts(shot, target = ibex)
        resolveAll()
        expect {
            ibex.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            ibex.view.obj?.damage shouldBe 0
        }
    }

    // CR 615.12: damage that can't be prevented is dealt; nothing was prevented this way, so no counters
    @Test
    fun stormhideIbexGetsNoCountersFromUnpreventableDamage() = scenario {
        alice.battlefield(ibex)
        bob.battlefield("Mountain")
        bob.hand(sureShot)
        turn(active = bob)
        bob.casts(sureShot, target = ibex)
        resolveAll()
        expect {
            ibex.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            ibex.view.obj?.damage shouldBe 2
        }
    }

    // CR 106.12, 605.1b: tapping a nonland permanent for mana adds one more of its type; a land doesn't
    @Test
    fun tavrinAddsManaForNonlandPermanents() = scenario {
        alice.battlefield(tavrin, tender, "Forest")
        alice.activates(tender)
        resolveAll()
        expect { alice.pool.size shouldBe 2 }
        alice.activates("Forest")
        resolveAll()
        expect { alice.pool.size shouldBe 3 }
        assertTrue(alice.pool.all { it.color == arcanum.api.Color.Green })
    }
}
